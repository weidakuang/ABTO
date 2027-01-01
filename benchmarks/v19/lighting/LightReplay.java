import com.abto.core.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

public final class LightReplay {
    record Update(int kind,byte[] data){}
    static void require(boolean ok){if(!ok)throw new IllegalStateException("Replay check failed");}
    static Snapshot read(Path dir,String phase,int x,int z)throws IOException {
        try(var in=new GZIPInputStream(Files.newInputStream(dir.resolve("server-"+phase+"-"+x+"-"+z+".snapshot.gz")))){
            return Snapshot.decode(in.readNBytes(Snapshot.MAX_BYTES+1));
        }
    }
    static void varint(DataOutputStream out,long value)throws IOException {
        require(value>=0);while(value>=128){out.writeByte((int)value|128);value>>>=7;}out.writeByte((int)value);
    }
    static int length(Snapshot base,Snapshot target,List<Update> updates)throws IOException {
        byte[] changes=Binary.write(o->{
            o.write(base.digest());o.write(target.digest());
            Correction.writeMetadata(o,base,target);o.writeInt(updates.size());
            for(Update u:updates){o.writeByte(u.kind);Binary.bytes(o,u.data);}
        });
        byte[] payload=Correction.compress(base,changes);
        byte[] wire=Binary.write(o->{o.write(new byte[32]);o.write(payload);});
        require(Arrays.equals(changes,Correction.expand(base,wire)));
        return wire.length;
    }
    public static void main(String[] args)throws Exception {
        int protocol=Protocol.class.getField("VERSION").getInt(null);
        require(protocol==18||protocol==19);
        Path dir=Path.of(args[0]);
        long[] changes=new long[4096];
        try(var dst=new PrintWriter(args[1])){
            dst.println("sample,protocol,block_edits,light_mode,light_raw_B,light_field_B,correction_B,without_light_B,light_increment_B,light_field_sha256");
            int sample=0;
            for(int x=65520;x<65552;x++)for(int z=65520;z<65552;z++){
                var a=read(dir,"pristine",x,z);var b=read(dir,"authority",x,z);
                var in=Binary.input(a.part(0));
                require(in.readInt()==x&&in.readInt()==z);
                int min=in.readInt(),n=in.readInt();require(n==24);
                List<Update> u=new ArrayList<>();int edits=0;
                for(int s=0;s<n;s++){
                    if(a.samePart(b,s+1))continue;
                    byte[] old=a.part(s+1),cur=b.part(s+1);
                    require(Arrays.equals(old,16384,old.length,cur,16384,cur.length));
                    var before=ByteBuffer.wrap(old);var after=ByteBuffer.wrap(cur);
                    int count=0;
                    for(int i=0;i<4096;i++){
                        int state=after.getInt();if(before.getInt()==state)continue;
                        require(state>=0&&state<32366);
                        changes[count++]=((long)state<<12)|((i&15)<<8)|(i&240)|(i>>>8);
                    }
                    if(count==0)continue;
                    edits+=count;
                    if(protocol==19){
                        var packed=SectionPatch.encode(s,changes,count);
                        if(packed!=null){
                            var parts=new HashMap<Integer,byte[]>();
                            require(SectionPatch.apply(packed,n,32366,a,new BitSet(),parts)==s);
                            require(Arrays.equals(cur,parts.get(s+1)));u.add(new Update(5,packed));continue;
                        }
                    }
                    long pos=((long)x&4194303)<<42|((long)z&4194303)<<20|((min+s)&1048575);
                    int entries=count;
                    u.add(new Update(1,Binary.write(o->{
                        o.writeLong(pos);varint(o,entries);for(int j=0;j<entries;j++)varint(o,changes[j]);
                    })));
                }
                require(!a.samePart(b,255));
                byte[] raw=b.part(255),packed=LightPacking.pack(raw,n+2);
                require(Arrays.equals(raw,LightPacking.unpack(packed,n+2)));
                boolean small=packed.length<raw.length;
                int xx=x,zz=z;
                byte[] field=Binary.write(o->{varint(o,xx);varint(o,zz);o.write(small?packed:raw);});
                int without=length(a,b,u);
                u.add(new Update(small?4:2,field));
                int all=length(a,b,u);
                dst.printf("%d,%d,%d,%d,%d,%d,%d,%d,%d,%s%n",++sample,protocol,edits,small?4:2,raw.length,field.length,all,without,all-without,HexFormat.of().formatHex(Snapshot.sha256(field)));
            }
            require(sample==1024);
        }
    }
}

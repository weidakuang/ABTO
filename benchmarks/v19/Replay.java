import com.abto.core.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Offline replay of one fixed square from the earlier V5 field audit. */
public final class Replay {
    private static Snapshot read(Path root,String kind,int x,int z)throws IOException{
        Path f=root.resolve(kind+"-"+x+"-"+z+".snapshot.gz");
        try(var in=new GZIPInputStream(Files.newInputStream(f))){
            return Snapshot.decode(in.readNBytes(Snapshot.MAX_BYTES+1));
        }
    }
    private static void check(boolean ok){
        if(!ok)throw new IllegalStateException("audit failed");
    }
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]);
        var cache=new VerifiedCache(4096,64L*1024*1024);
        var config=new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),
                Proof.randomKey(),Proof.randomKey(),"{}");
        cache.bind("audit",config);
        int count=0,sections=0,edits=0,nativeUses=0;
        long oldBytes=0,newBytes=0,original=0;
        Map<Proof.Context,byte[]> expected=new LinkedHashMap<>();
        long[] changes=new long[4096];
        for(int x=65520;x<65552;x++)for(int z=65520;z<65552;z++){
            var base=read(root,"server-pristine",x,z);
            var target=read(root,"server-authority",x,z);
            check(base.sameContent(read(root,"client-pristine",x,z)));
            check(target.sameContent(read(root,"client-authority",x,z)));
            check(target.keys().equals(base.keys()));
            Map<Integer,byte[]> parts=new HashMap<>();
            var seen=new BitSet();
            for(int k:target.keys()){
                if(base.samePart(target,k))continue;
                if(k==255){
                    byte[] data=target.part(k);
                    parts.put(k,LightPacking.unpack(LightPacking.pack(data,26),26));
                    continue;
                }
                if(k==0){
                    var meta=Binary.write(o->Correction.writeMetadata(o,base,target));
                    parts.put(0,Correction.readMetadata(Binary.input(meta),base));
                    continue;
                }
                check(k>=1 && k<=24);
                byte[] a=base.part(k),b=target.part(k);
                check(Arrays.equals(a,16384,a.length,b,16384,b.length));
                var before=ByteBuffer.wrap(a);
                var after=ByteBuffer.wrap(b);
                int n=0;
                int nativeBytes=8;
                for(int j=0;j<4096;j++){
                    int id=after.getInt();
                    if(before.getInt()==id)continue;
                    long value=((long)id<<12)|((j&15)<<8)|(j&240)|(j>>>8);
                    changes[n++]=value;
                    do { nativeBytes++; value>>>=7; } while(value!=0);
                }
                nativeBytes+=n<128?1:2;
                oldBytes+=nativeBytes;
                edits+=n;sections++;
                byte[] packed=SectionPatch.encode(k-1,changes,n);
                if(packed==null){
                    nativeUses++;
                    newBytes+=nativeBytes;
                    for(int j=0;j<n;j++){
                        int loc=(int)changes[j];
                        int index=((loc&15)<<8)|(loc&240)|((loc>>>8)&15);
                        before.putInt(index*4,(int)(changes[j]>>>12));
                    }
                    parts.put(k,a);
                }else{
                    newBytes+=packed.length;
                    SectionPatch.apply(packed,24,Integer.MAX_VALUE,base,seen,parts);
                }
                check(Arrays.equals(parts.get(k),b));
            }
            var restored=base.withChanges(parts,Set.of());
            check(restored.sameContent(target));
            var context=Protocol.offer(config,++count,"minecraft:overworld",x,z,0,Proof.randomKey());
            cache.remember(context,restored);
            original+=restored.size();
            expected.put(context,target.digest());
        }
        long stored=cache.bytes();
        for(var entry:expected.entrySet()){
            var value=cache.take(entry.getKey());
            check(value!=null && value.hasDigest(entry.getValue()));
        }
        check(cache.bytes()==0 && count==1024);
        System.out.println("targets,changed_sections,changed_states,native_fallbacks,old_section_bytes,new_section_bytes,snapshot_bytes,cache_payload_bytes");
        System.out.printf("%d,%d,%d,%d,%d,%d,%d,%d%n",count,sections,edits,nativeUses,oldBytes,newBytes,original,stored);
    }
}

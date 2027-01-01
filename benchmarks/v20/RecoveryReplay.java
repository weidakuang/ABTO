import java.util.*;
import java.util.zip.*;
import java.io.*;
import java.nio.file.*;
import com.abto.core.*;
public class RecoveryReplay {
    static final UUID U=new UUID(0,1);
    static final Proof.Context C=new Proof.Context(U,U,U,"minecraft:overworld",0,0,1,2,new byte[32],new byte[32]);
    public static void main(String... args)throws Exception {
        var dir=Path.of(args[0]);long[] t=new long[9];
        try(var dst=new PrintWriter(args[1])){
            dst.println("index,canonical_B,light_B,legacy_B,packed_B,legacy_encode_ns,packed_encode_ns,legacy_decode_ns,packed_decode_ns");
            for(int k=-160;k<1024;k++){
                int x=65520+Math.abs(k)/32,z=65520+Math.abs(k)%32;
                Snapshot snap;
                try(var file=new GZIPInputStream(Files.newInputStream(dir.resolve("server-authority-"+x+"-"+z+".snapshot.gz")))){
                    snap=Snapshot.decode(file.readNBytes(Snapshot.MAX_BYTES+1));
                }
                long a=System.nanoTime();
                var def=Compression.compress(snap.encode(),3);var old=new byte[33+def.length];
                old[32]=1;System.arraycopy(def,0,old,33,def.length);
                long b=System.nanoTime();
                var packed=Recovery.encode(C,snap);
                long c=System.nanoTime();
                var prev=Recovery.decode(old);
                long d=System.nanoTime();
                var now=Recovery.decode(packed);
                long e=System.nanoTime();
                if(packed[32]!=3||!prev.sameContent(snap)||!now.sameContent(snap)||!now.hasDigest(snap.digest()))throw new Error("recovery");
                if(k<0)continue;
                long[] result={k,snap.size(),snap.part(255).length,old.length,packed.length,b-a,c-b,d-c,e-d};
                for(int i=0;i<result.length;i++){if(i>0)dst.print(',');dst.print(result[i]);t[i]+=result[i];}
                dst.println();
            }
        }
        System.out.println(Arrays.toString(Arrays.stream(t).map(x->x/1024).toArray()));
    }
}

import com.abto.core.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
public class CrossArch {
    public static void main(String... files)throws Exception{
        System.out.println(System.getProperty("os.arch")+" Java "+Runtime.version());
        UUID id=new UUID(0,1);
        try(var stream=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(files[0]))))){
        for(String folder:Arrays.copyOfRange(files,1,files.length)){
            Path path=Path.of(folder);
            var chunks=MessageDigest.getInstance("SHA-256");
            var bodies=MessageDigest.getInstance("SHA-256");
            long total=0;
            for(int k=0;k<1024;k++){
                int x=65520+k/32,z=65520+k%32;
                var context=new Proof.Context(id,id,id,"minecraft:overworld",x,z,k+1,Recovery.REVISION,new byte[32],new byte[32]);
                try(var in=new GZIPInputStream(Files.newInputStream(path.resolve("server-authority-"+x+"-"+z+".snapshot.gz")))){
                    byte[] raw=in.readNBytes(Snapshot.MAX_BYTES+1);
                    Snapshot original=Snapshot.decode(raw);
                    byte[] wire=Recovery.encode(context,original);
                    var recovered=Recovery.decode(wire);
                    if(wire[32]!=3||!Arrays.equals(raw,recovered.encode())||!original.hasDigest(recovered.digest()))throw new AssertionError("sample "+k);
                    stream.writeInt(wire.length);
                    stream.write(wire);
                    total+=wire.length;
                    chunks.update(recovered.digest());
                    bodies.update(wire);
                }
            }
            System.out.printf("1024 %d %s %s%n",total,HexFormat.of().formatHex(chunks.digest()),HexFormat.of().formatHex(bodies.digest()));
        }
        }
    }
}

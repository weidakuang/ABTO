import com.abto.core.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
public class Receive {
    public static void main(String... files)throws Exception{
        System.out.println(System.getProperty("os.arch")+" Java "+Runtime.version());
        try(var stream=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(files[0]))))){
        for(String folder:Arrays.copyOfRange(files,1,files.length)){
            Path path=Path.of(folder);
            var chunks=MessageDigest.getInstance("SHA-256");
            var bodies=MessageDigest.getInstance("SHA-256");
            long total=0;
            for(int k=0;k<1024;k++){
                int x=65520+k/32,z=65520+k%32;

                try(var in=new GZIPInputStream(Files.newInputStream(path.resolve("server-authority-"+x+"-"+z+".snapshot.gz")))){
                    byte[] raw=in.readNBytes(Snapshot.MAX_BYTES+1);
                    Snapshot original=Snapshot.decode(raw);
                    int length=stream.readInt();
                    if(length<34||length>Snapshot.MAX_BYTES+33)throw new IOException();
                    byte[] wire=stream.readNBytes(length);
                    var recovered=Recovery.decode(wire);
                    if(wire[32]!=3||!Arrays.equals(raw,recovered.encode())||!original.hasDigest(recovered.digest()))throw new AssertionError("sample "+k);
                    total+=wire.length;
                    chunks.update(recovered.digest());
                    bodies.update(wire);
                }
            }
            System.out.printf("1024 %d %s %s%n",total,HexFormat.of().formatHex(chunks.digest()),HexFormat.of().formatHex(bodies.digest()));
        }
        if(stream.read()!=-1)throw new IOException("trailing frames");
        }
    }
}

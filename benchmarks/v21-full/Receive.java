import com.abto.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Use the separately packaged client on the classpath, without the server JAR. */
public final class Receive {
    public static void main(String... args)throws Exception {
        int x0=Integer.parseInt(args[1]),z0=Integer.parseInt(args[2]),width=Integer.parseInt(args[3]);
        try(var stream=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[4]))))){
            for(int mode=3;mode<=4;mode++)for(int i=0;i<1024;i++){
                int x=x0+i/width,z=z0+i%width;
                try(var in=new GZIPInputStream(Files.newInputStream(Path.of(args[0],"server-authority-"+x+"-"+z+".snapshot.gz")))){
                    byte[] raw=in.readNBytes(Snapshot.MAX_BYTES+1);
                    int n=stream.readInt();
                    if(n<34||n>Snapshot.MAX_BYTES+33)throw new IOException("invalid wire length");
                    byte[] wire=stream.readNBytes(n);
                    if(wire.length!=n||wire[32]!=mode)throw new IOException("invalid stream");
                    Snapshot restored=Recovery.decode(wire,true);
                    if(!Arrays.equals(raw,restored.encode())||!restored.hasDigest(Snapshot.sha256(raw)))throw new AssertionError("mismatch "+i);
                }
            }
            if(stream.read()!=-1)throw new IOException("trailing data");
        }
        System.out.println(System.getProperty("os.arch")+" "+Runtime.version()+" 1024 legacy and 1024 compact frames verified");
    }
}

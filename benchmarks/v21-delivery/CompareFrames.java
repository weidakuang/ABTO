import com.abto.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Compare complete frames with the private stream produced by v21-full/Replay.java. */
public final class CompareFrames {
    public static void main(String... args) throws IOException {
        if (args.length != 5) throw new IllegalArgumentException("directory x0 z0 width prior-stream");
        int x0=Integer.parseInt(args[1]), z0=Integer.parseInt(args[2]), width=Integer.parseInt(args[3]);
        UUID id=new UUID(0,1);
        try (var stream=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[4]))))) {
            for (int mode=3; mode<=4; mode++) {
                long bytes=0;
                for (int i=0; i<1024; i++) {
                    int x=x0+i/width, z=z0+i%width;
                    var file=Path.of(args[0],"server-authority-"+x+"-"+z+".snapshot.gz");
                    var context=new Proof.Context(id,id,id,"minecraft:overworld",x,z,i+1,Recovery.REVISION,new byte[32],new byte[32]);
                    try (var in=new GZIPInputStream(Files.newInputStream(file))) {
                        byte[] data=in.readNBytes(Snapshot.MAX_BYTES+1);
                        var packet=Recovery.encode(context,Snapshot.decode(data),mode==4);
                        int size=stream.readInt();
                        if (size!=packet.length || packet[32]!=mode || !Arrays.equals(packet,stream.readNBytes(size)))
                            throw new AssertionError("frame changed at "+i+" mode "+mode);
                        if (!Arrays.equals(data,Recovery.decode(packet,mode==4).encode()))
                            throw new AssertionError("snapshot changed at "+i+" mode "+mode);
                        bytes+=size;
                    }
                }
                System.out.println(System.getProperty("os.arch")+" mode="+mode+" identical=1024 bytes="+bytes);
            }
            if (stream.read()!=-1) throw new IOException("unexpected trailing data");
        }
    }
}

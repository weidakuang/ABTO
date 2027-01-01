import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.io.*;
import java.lang.management.ManagementFactory;
public class Measure{
    static volatile int used;
    static java.lang.management.ThreadMXBean clock=ManagementFactory.getThreadMXBean();
    static byte[] read(Path f)throws IOException{
        try(var stream=new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(f))))){
            if(stream.readInt()!=0x41425431)throw new IOException("format");
            int count=stream.readInt();
            for(int i=0;i<count;i++){
                int part=stream.readInt(),len=stream.readInt();
                if(part==255)return stream.readNBytes(len);
                stream.skipNBytes(len);
            }
            throw new EOFException();
        }
    }
    static Codec load(int v)throws Exception{
        var loader=new URLClassLoader(new URL[]{Path.of("../p"+v).toUri().toURL(),Path.of("apps/"+v).toUri().toURL()});
        var c=(Codec)loader.loadClass("Runner").getDeclaredConstructor().newInstance();
        if(c.version()!=v)throw new IllegalStateException("wrong version");
        return c;
    }
    static void batch(Codec c,byte[][] in,boolean pack,int round,int order)throws Exception{
        int acc=0;
        long cpu=clock.getCurrentThreadCpuTime(),wall=System.nanoTime();
        for(int k=0;k<in.length;k++){
            byte[] out=pack?c.pack(in[k]):c.unpack(in[k]);
            acc+=out.length+out[(k*127)%out.length];
        }
        long elapsed=System.nanoTime()-wall,taken=clock.getCurrentThreadCpuTime()-cpu;
        used=acc;
        if(round>0)System.out.printf("%d,%d,%d,%s,%d,%d,%d%n",round,order,c.version(),pack?"pack":"unpack",in.length,taken,elapsed);
    }
    public static void main(String[] args)throws Exception{
        if(!clock.isCurrentThreadCpuTimeSupported())throw new IllegalStateException();
        if(!clock.isThreadCpuTimeEnabled())clock.setThreadCpuTimeEnabled(true);
        var c=Boolean.getBoolean("reverse")?new Codec[]{load(19),load(18)}:new Codec[]{load(18),load(19)};
        byte[][] a=new byte[2048][],b=new byte[2048][];int i=0;
        for(String set:args)for(int x=65520;x<65552;x++)for(int z=65520;z<65552;z++){
            a[i]=read(Path.of(set,"server-authority-"+x+"-"+z+".snapshot.gz"));
            b[i]=c[0].pack(a[i]);
            if(!Arrays.equals(b[i],c[1].pack(a[i]))||!Arrays.equals(a[i],c[0].unpack(b[i]))||!Arrays.equals(a[i],c[1].unpack(b[i]))||b[i].length>=a[i].length)throw new IOException("bad roundtrip");
            i++;
        }
        System.out.println("round,order,protocol,operation,observations,thread_cpu_ns,wall_ns");
        for(int round=-11;round<=20;round++){
            for(int order=0;order<2;order++){
                var version=c[order^(round&1)];
                if((round&2)==0){batch(version,a,true,round,order);batch(version,b,false,round,order);}
                else {batch(version,b,false,round,order);batch(version,a,true,round,order);}
            }
        }
    }
}

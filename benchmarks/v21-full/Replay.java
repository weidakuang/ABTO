import com.abto.core.*;
import com.sun.management.ThreadMXBean;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Offline, paired replay on one thread. Run separately from the game. */
public final class Replay {
    static final int COUNT=1024, BATCH=32, ROUNDS=4;
    static final UUID ID=new UUID(0,1);
    static final ThreadMXBean MX=(ThreadMXBean)ManagementFactory.getThreadMXBean();
    static final Snapshot[] originals=new Snapshot[COUNT];
    static final Proof.Context[] contexts=new Proof.Context[COUNT];
    static final byte[][][] reference=new byte[2][COUNT][];
    static final byte[][] wire=new byte[BATCH][];
    static final Snapshot[] restored=new Snapshot[BATCH];
    static final long[] enc=new long[BATCH],dec=new long[BATCH];

    static void process(int round,int start,int mode,PrintWriter out,PrintWriter batches) throws Exception {
        long cpu=MX.getCurrentThreadCpuTime(),alloc=MX.getCurrentThreadAllocatedBytes();
        for(int j=0;j<BATCH;j++){
            int i=start+j;
            long begin=System.nanoTime();
            wire[j]=Recovery.encode(contexts[i],originals[i],mode==1);
            enc[j]=System.nanoTime()-begin;
        }
        long middle=MX.getCurrentThreadCpuTime(),midAlloc=MX.getCurrentThreadAllocatedBytes();
        for(int j=0;j<BATCH;j++){
            long begin=System.nanoTime();
            restored[j]=Recovery.decode(wire[j],mode==1);
            dec[j]=System.nanoTime()-begin;
        }
        long end=MX.getCurrentThreadCpuTime(),endAlloc=MX.getCurrentThreadAllocatedBytes();
        for(int j=0;j<BATCH;j++){
            int i=start+j;
            if(wire[j][32]!=mode+3||!originals[i].sameContent(restored[j])||
                !originals[i].hasDigest(restored[j].digest()))throw new AssertionError("content "+i);
            if(reference[mode][i]==null)reference[mode][i]=wire[j];
            if(!Arrays.equals(reference[mode][i],wire[j]))throw new AssertionError("unstable payload "+i);
            if(round>=0)out.println(round+","+i+","+(mode+3)+","+originals[i].size()+","+wire[j].length+","+enc[j]+","+dec[j]);
        }
        if(round>=0)batches.println(round+","+start+","+(mode+3)+","+(middle-cpu)+","+(end-middle)+","+(midAlloc-alloc)+","+(endAlloc-midAlloc));
    }

    public static void main(String... args)throws Exception {
        if(args.length!=6)throw new IllegalArgumentException("directory x0 z0 width output-prefix private-stream");
        if(!MX.isCurrentThreadCpuTimeSupported()||!MX.isThreadAllocatedMemorySupported())throw new UnsupportedOperationException();
        MX.setThreadCpuTimeEnabled(true);
        MX.setThreadAllocatedMemoryEnabled(true);
        int x0=Integer.parseInt(args[1]),z0=Integer.parseInt(args[2]),width=Integer.parseInt(args[3]);
        var hash=MessageDigest.getInstance("SHA-256");
        for(int i=0;i<COUNT;i++){
            int x=x0+i/width,z=z0+i%width;
            contexts[i]=new Proof.Context(ID,ID,ID,"minecraft:overworld",x,z,i+1,Recovery.REVISION,new byte[32],new byte[32]);
            try(var in=new GZIPInputStream(Files.newInputStream(Path.of(args[0],"server-authority-"+x+"-"+z+".snapshot.gz")))){
                originals[i]=Snapshot.decode(in.readNBytes(Snapshot.MAX_BYTES+1));
            }
            hash.update(originals[i].digest());
        }
        System.out.println(System.getProperty("os.arch")+" "+Runtime.version()+" "+HexFormat.of().formatHex(hash.digest()));
        try(var out=new PrintWriter(args[4]+".csv");var batches=new PrintWriter(args[4]+"-batches.csv")){
            out.println("round,index,mode,canonical_B,wire_B,encode_ns,decode_ns");
            batches.println("round,start,mode,encode_cpu_ns,decode_cpu_ns,encode_alloc_B,decode_alloc_B");
            for(int round=-1;round<ROUNDS;round++){
                for(int start=0;start<COUNT;start+=BATCH){
                    int first=(start/BATCH+round)&1;
                    process(round,start,first,out,batches);
                    process(round,start,1-first,out,batches);
                }
            }
            if(out.checkError()||batches.checkError())throw new IOException("CSV output");
        }
        try(var stream=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(args[5]))))){
            for(var records:reference){
                long total=0;
                for(var data:records){
                    stream.writeInt(data.length);stream.write(data);total+=data.length;hash.update(data);
                }
                System.out.println(records[0][32]+" "+total+" "+HexFormat.of().formatHex(hash.digest()));
            }
        }
    }
}

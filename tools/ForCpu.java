import java.io.*;
import java.lang.management.*;
import java.nio.file.*;
import java.util.*;
import java.time.*;

public class ForCpu {
    private static final ThreadMXBean tm=ManagementFactory.getThreadMXBean();
    private static final com.sun.management.OperatingSystemMXBean os=ManagementFactory.getPlatformMXBean(com.sun.management.OperatingSystemMXBean.class);
    public static void premain(String path) throws Exception {
        if(!tm.isThreadCpuTimeSupported())throw new IllegalStateException("Thread CPU time unavailable");
        if(!tm.isThreadCpuTimeEnabled())tm.setThreadCpuTimeEnabled(true);
        var output=new PrintWriter(Files.newBufferedWriter(Path.of(path)));
        output.println("epoch_ms,elapsed_ns,jvm_ns,workers_ns,candidates_ns,codec_ns,io_ns,workers,visible");
        Thread.ofPlatform().daemon().name("LoadRecording").start(()->{
            var last=new HashMap<Long,long[]>();
            while(true) {
                long cpu=os.getProcessCpuTime();
                long epoch=System.currentTimeMillis(),mono=System.nanoTime();
                int workers=0;
                for(ThreadInfo info:tm.getThreadInfo(tm.getAllThreadIds(),0)){
                    if(info==null)continue;
                    String n=info.getThreadName();
                    int role=n.startsWith("ABTO-worldgen-")?0:n.startsWith("ABTO-candidate-")?1:n.startsWith("ABTO-")&&n.contains("-codec-")?2:n.startsWith("ABTO-")&&n.contains("-io-")?3:-1;
                    if(role<0)continue;
                    if(role==0)workers++;
                    long t=tm.getThreadCpuTime(info.getThreadId());
                    if(t>=0)last.put(info.getThreadId(),new long[]{role,t});
                }
                long[] sums=new long[4];
                for(var a:last.values())sums[(int)a[0]]+=a[1];
                output.println(epoch+","+mono+","+cpu+","+sums[0]+","+sums[1]+","+sums[2]+","+sums[3]+","+workers+","+os.getAvailableProcessors());output.flush();
                try{Thread.sleep(245);}catch(InterruptedException ex){output.close();return;}
            }
        });
    }
}

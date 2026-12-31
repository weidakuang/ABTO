import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import jdk.jfr.consumer.RecordingFile;

/** Offline aggregate for one dedicated server. Does not require a synchronized client clock. */
public final class ServerCpuWindow {
    private record Point(Instant time,double share) {}
    private record Accepted(Instant time,double offerMs) {}
    private static double seconds(Instant a,Instant b){return Duration.between(a,b).toNanos()*1e-9;}
    public static void main(String[] args)throws Exception {
        if(args.length==0)throw new IllegalArgumentException("java ServerCpuWindow.java server.jfr [more.jfr ...]");
        System.out.println("file_index,logical_cpus,interval_s,cpu_s_estimate,jvm_pct_estimate,accepts,cpu_ms_per_accept_estimate,offer_to_accept_p95_ms,largest_sample_gap_s");
        for(int i=0;i<args.length;i++)report(Path.of(args[i]),i+1);
    }
    private static void report(Path file,int number)throws Exception{
        var samples=new ArrayList<Point>();
        var accepted=new ArrayList<Accepted>();
        int threads=0;
        try(var reader=new RecordingFile(file)){
            while(reader.hasMoreEvents()){
                var event=reader.readEvent();
                switch(event.getEventType().getName()){
                    case "jdk.CPUInformation" -> {
                        int count=((Number)event.getValue("hwThreads")).intValue();
                        if(count<=0||threads!=0&&threads!=count)throw new IllegalStateException("CPU topology changed");
                        threads=count;
                    }
                    case "jdk.CPULoad" -> {
                        double use=event.getFloat("jvmUser")+event.getFloat("jvmSystem");
                        if(!Double.isFinite(use)||use<0||use>1.01)throw new IllegalStateException("invalid CPU sample");
                        samples.add(new Point(event.getStartTime(),use));
                    }
                    case "abto.Transfer" -> {
                        if(!"strict_match".equals(event.getString("result")))throw new IllegalStateException("mixed transfer modes");
                        accepted.add(new Accepted(event.getStartTime(),event.getDouble("milliseconds")));
                    }
                    case "abto.Pipeline" -> {
                        if("strict_mismatch".equals(event.getString("result")))throw new IllegalStateException("generation mismatch");
                    }
                    case "jdk.DataLoss" -> throw new IllegalStateException("incomplete recording");
                }
            }
        }
        if(threads==0||samples.size()<3)throw new IllegalArgumentException("need CPU topology and at least 3 CPU samples");
        samples.sort(Comparator.comparing(Point::time));
        double integrated=0,maxGap=0;
        for(int i=1;i<samples.size();i++){
            var point=samples.get(i);
            double dt=seconds(samples.get(i-1).time(),point.time());
            if(dt<=0)throw new IllegalStateException("overlapping samples");
            maxGap=Math.max(maxGap,dt);
            integrated+=dt*point.share();
        }
        var from=samples.getFirst().time();
        var to=samples.getLast().time();
        var offers=accepted.stream().filter(a->a.time().isAfter(from)&&!a.time().isAfter(to))
                .mapToDouble(Accepted::offerMs).sorted().toArray();
        if(offers.length==0)throw new IllegalArgumentException("no ABTO strict accepts in sampled interval");
        double duration=seconds(from,to);
        System.out.printf(Locale.ROOT,"%d,%d,%.3f,%.3f,%.2f,%d,%.3f,%.3f,%.3f%n",number,threads,duration,
                integrated*threads,integrated*100/duration,offers.length,integrated*threads*1000/offers.length,
                offers[(int)Math.ceil(offers.length*.95)-1],maxGap);
    }
}

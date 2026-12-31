import java.nio.file.Path;
import java.util.List;
import jdk.jfr.consumer.RecordingFile;
public final class LoadMemory {
    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args.length % 4 != 0) {
            throw new IllegalArgumentException("Expected one or more groups of TRIAL DIRECTORY START_NS END_NS");
        }
        System.out.println("trial,side,gc_count,total_gc_pause_ns,longest_gc_pause_ns,sampled_allocation_bytes,allocation_samples,peak_heap_at_gc_bytes,heap_samples");
        for(int n=0;n<args.length;n+=4)for(var side:List.of("server","client")){
            long start=Long.parseLong(args[n+2]),end=Long.parseLong(args[n+3]);
            if (end <= start) throw new IllegalArgumentException("Empty time window");
            long alloc=0,bytes=0,peak=0,heapEvents=0,gc=0,total=0,longest=0;
            try(var f=new RecordingFile(Path.of(args[n+1],side+".jfr"))){
                while(f.hasMoreEvents()){
                    var e=f.readEvent();
                    var t=e.getStartTime();long stamp=t.getEpochSecond()*1000000000+t.getNano();
                    if(stamp<start||stamp>end)continue;
                    switch(e.getEventType().getName()) {
                        case "jdk.GarbageCollection" -> {
                            if(e.getEndTime().getEpochSecond()*1000000000+e.getEndTime().getNano()<=end){
                                gc++;
                                total+=e.getDuration("sumOfPauses").toNanos();
                                longest=Math.max(longest,e.getDuration("longestPause").toNanos());
                            }
                        }
                        case "jdk.ObjectAllocationSample" -> {alloc++; bytes+=e.getLong("weight");}
                        case "jdk.GCHeapSummary" -> {heapEvents++;peak=Math.max(peak,e.getLong("heapUsed"));}
                    }
                }
            }
            System.out.printf("%s,%s,%d,%d,%d,%d,%d,%d,%d%n",args[n],side,gc,total,longest,bytes,alloc,peak,heapEvents);
        }
    }
}

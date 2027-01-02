import java.nio.file.*;
import java.util.*;
import jdk.jfr.consumer.*;
public final class Pauses {
    public static void main(String... args)throws Exception{
        for(String name:args) {
            Path dir=Path.of(name);
            long start=Long.parseLong(Files.readString(dir.resolve("start")).trim())*1000L;
            try(var f=new RecordingFile(dir.resolve("sv.jfr"));
                var out=Files.newBufferedWriter(Path.of(dir.getFileName()+".gc.csv"))){
                out.write("begin_us,duration_us\n");
                while(f.hasMoreEvents()){
                    var e=f.readEvent();
                    if(!e.getEventType().getName().equals("jdk.GCPhasePause")) continue;
                    var s=e.getStartTime();
                    long us=s.getEpochSecond()*1000000L+s.getNano()/1000-start;
                    out.write(us+","+e.getDuration().toNanos()/1000+"\n");
                }
            }
        }
    }
}

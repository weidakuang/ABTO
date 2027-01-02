import java.nio.file.*;
import java.io.*;
import jdk.jfr.consumer.*;
import java.util.*;

public class TickReader {
    public static void main(String... args) throws Exception {
        for (String name : args) {
            Path dir = Path.of(name);
            long base = Long.parseLong(Files.readString(dir.resolve("start")).trim())*1000L;
            var ticks = new TreeMap<Long, Double>();
            try (var input = new RecordingFile(dir.resolve("sv.jfr"))) {
                while(input.hasMoreEvents()) {
                    var event = input.readEvent();
                    if(!"abto.ServerTick".equals(event.getEventType().getName()))continue;
                    var stamp = event.getStartTime();
                    long us = stamp.getEpochSecond()*1000000L + stamp.getNano()/1000 - base;
                    if (ticks.put(us, event.getDouble("milliseconds"))!=null)
                        throw new IOException("duplicate post-tick timestamp");
                }
            }
            try (var out=Files.newBufferedWriter(Path.of(dir.getFileName()+".ticks.csv"))) {
                out.write("relative_us,server_rolling_mspt\n");
                for(var entry:ticks.entrySet())out.write(entry.getKey()+","+entry.getValue()+"\n");
            }
        }
    }
}

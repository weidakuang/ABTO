import java.nio.file.*;
import java.util.*;
import jdk.jfr.consumer.*;

/** Flight interval only. Each row summarizes samples, not uniquely timed requests. */
public class Queues {
    static double p95(List<Double> values){
        values.sort(null);
        return values.isEmpty()?0:values.get((int)Math.ceil(.95*values.size())-1);
    }
    public static void main(String... args)throws Exception {
        System.out.println("trial,samples,offered,authority_pending,preparing,matched,send_p95_ms,reproof_p95_ms");
        for(int i=0;i<args.length;i+=4){
            var dir=Path.of(args[i+1]);
            long begin=Long.parseLong(args[i+2]),end=Long.parseLong(args[i+3]);
            long samples=0,offers=0,pending=0,encoding=0,matched=0;
            var sent=new ArrayList<Double>();
            var proved=new ArrayList<Double>();
            for(String name:List.of("sv.jfr","cli.jfr"))try(var file=new RecordingFile(dir.resolve(name))){
                while(file.hasMoreEvents()){
                    var e=file.readEvent();
                    long t=e.getStartTime().toEpochMilli();
                    if(t<=begin||t>end)continue;
                    switch(e.getEventType().getName()){
                        case "abto.StrictQueue" -> {
                            samples++;
                            offers+=e.getInt("offered");
                            pending+=e.getInt("authorityPending");
                            encoding+=e.getInt("preparing");
                            matched+=e.getInt("matched");
                        }
                        case "abto.Pipeline" -> {
                            if("verified_full_sent".equals(e.getString("result")))sent.add(e.getDouble("milliseconds"));
                            if("full_reproved".equals(e.getString("result")))proved.add(e.getDouble("milliseconds"));
                        }
                    }
                }
            }
            System.out.printf(Locale.ROOT,"%s,%d,%d,%d,%d,%d,%.3f,%.3f%n",args[i],samples,offers,pending,encoding,matched,p95(sent),p95(proved));
        }
    }
}

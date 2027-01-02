import java.nio.file.*;
import java.util.*;
import jdk.jfr.consumer.*;

public class GenerationStats {
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        long start = Long.parseLong(args[1]), end = Long.parseLong(args[2]);
        int empty = 0, nativeScan = 0, captures = 0;
        long maxPause = 0, maxPark = 0;
        ArrayList<Long> ticks = new ArrayList<>();
        try (var file = new RecordingFile(Path.of(args[0]))) {
            while (file.hasMoreEvents()) {
                var e = file.readEvent();
                long ms = e.getStartTime().toEpochMilli();
                if (ms < start || ms > end) continue;
                switch (e.getEventType().getName()) {
                    case "abto.Pipeline" -> {
                        switch (e.getString("result")) {
                            case "region_empty" -> empty++;
                            case "region_native" -> nativeScan++;
                            case "authoritative_pristine_capture" -> captures++;
                        }
                    }
                    case "abto.ServerTick" -> ticks.add(ms);
                    case "jdk.GCPhasePause" -> maxPause = Math.max(maxPause, e.getDuration().toNanos());
                    case "jdk.ThreadPark" -> {
                        var stack = e.getStackTrace();
                        if (stack != null && e.getThread().getJavaName().startsWith("ABTO-worldgen-")
                            && stack.getFrames().stream().anyMatch(f -> f.getMethod().getName().equals("isOldChunkAround")))
                            maxPark = Math.max(maxPark, e.getDuration().toNanos());
                    }
                }
            }
        }
        Collections.sort(ticks);
        List<Long> gaps = new ArrayList<>();
        for (int i = 1; i < ticks.size(); i++) gaps.add(ticks.get(i) - ticks.get(i-1));
        Collections.sort(gaps);
        if (captures == 0 || gaps.isEmpty()) throw new IllegalStateException("No measured generation");
        System.out.printf("tick_samples=%d gaps_over_100ms=%d gaps_over_250ms=%d ",
            gaps.size(), gaps.stream().filter(t -> t > 100).count(), gaps.stream().filter(t -> t > 250).count());
        System.out.printf("empty=%d native_scan=%d captures=%d max_gc_ms=%.3f max_old_park_ms=%.3f tick_p95_ms=%d tick_max_ms=%d%n",
            empty, nativeScan, captures, maxPause/1e6, maxPark/1e6,
            gaps.get((int)Math.ceil(gaps.size()*0.95)-1), gaps.getLast());
    }
}

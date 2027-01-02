import java.nio.file.*;
import java.util.*;
import jdk.jfr.consumer.*;

public class FlightStats {
    private final Map<String, List<Double>> data = new HashMap<>();
    private final Map<String, Integer> totals = new TreeMap<>();
    private final List<Long> tick = new ArrayList<>(), installs = new ArrayList<>();
    private final long start, takeoff, end;

    FlightStats(long start, long takeoff, long end) {
        this.start = start;
        this.takeoff = takeoff;
        this.end = end;
    }
    private void record(String key, double value) {
        data.computeIfAbsent(key, ignored -> new ArrayList<>()).add(value);
    }
    private void inc(String key) {
        totals.merge(key, 1, Integer::sum);
    }
    private void scan(Path path, boolean client) throws Exception {
        try (RecordingFile file = new RecordingFile(path)) {
            while (file.hasMoreEvents()) {
                var event = file.readEvent();
                var time = event.getStartTime();
                long ms = time.toEpochMilli();
                if (ms < start) continue;
                if (event.getEventType().getName().equals("abto.Candidate")
                        && "installed".equals(event.getString("result"))) inc("all_installed");
                if (event.getEventType().getName().equals("abto.Transfer")
                        && "strict_match".equals(event.getString("result"))) inc("all_strict_match");
                if (ms > end) continue;
                long us = ms * 1000 + time.getNano() / 1000 % 1000;
                boolean flying = ms > takeoff;
                switch (event.getEventType().getName()) {
                    case "abto.ServerTick" -> { if (flying) tick.add(us); }
                    case "abto.FrameInterval" -> { if (flying) record("frame", event.getDouble("milliseconds")); }
                    case "jdk.GCPhasePause" -> record(client ? "client_gc" : "server_gc", event.getDuration().toNanos()/1e6);
                    case "abto.Candidate", "abto.Pipeline", "abto.Transfer" -> {
                        if (!event.hasField("result")) continue;
                        String what = event.getString("result");
                        if ("strict_match".equals(what) && !event.getEventType().getName().equals("abto.Transfer")) continue;
                        inc(what);
                        if (flying) {
                            inc("moving_" + what);
                            record(what, event.getDouble("milliseconds"));
                            if ("installed".equals(what)) installs.add(us);
                        }
                    }
                }
            }
        }
    }
    private void gaps(String key, List<Long> times) {
        Collections.sort(times);
        for (int i = 1; i < times.size(); i++) record(key, (times.get(i) - times.get(i-1))/1000.0);
    }
    private void print() {
        gaps("gap", installs);
        gaps("tick", tick);
        for (String name : List.of("installed", "generated", "confirmed", "cancelled", "strict_match",
                "strict_mismatch", "verified_full_sent", "full_reproved", "failed", "authoritative_pristine_capture")) {
            for (String prefix : List.of("", "moving_")) {
                String key = prefix + name;
                System.out.print(key + "=" + totals.getOrDefault(key, 0) + " ");
            }
        }
        for (String name : List.of("all_installed", "all_strict_match"))
            System.out.print(name + "=" + totals.getOrDefault(name, 0) + " ");
        for (String name : List.of("gap", "tick", "frame", "generated", "confirmed", "installed",
                "interest_to_offer", "client_gc", "server_gc")) {
            var values = data.getOrDefault(name, new ArrayList<>());
            Collections.sort(values);
            int size = values.size();
            if (size == 0 && !name.endsWith("_gc") && !name.equals("generated")) throw new IllegalStateException("Missing " + name);
            System.out.printf(Locale.ROOT, "%s_p95=%.3f %s_max=%.3f ", name,
                size == 0 ? 0 : values.get((int)Math.ceil(0.95 * size) - 1), name, size == 0 ? 0 : values.getLast());
        }
        System.out.println();
    }
    public static void main(String[] args) throws Exception {
        var stats = new FlightStats(Long.parseLong(args[1]), Long.parseLong(args[2]), Long.parseLong(args[3]));
        Path run = Path.of(args[0]);
        stats.scan(run.resolve("cli.jfr"), true);
        stats.scan(run.resolve("sv.jfr"), false);
        stats.print();
    }
}

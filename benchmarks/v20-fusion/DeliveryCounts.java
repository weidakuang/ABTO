import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import jdk.jfr.consumer.RecordingFile;

/** Count route transitions in one JVM recording. Emit no identities or coordinates. */
public class DeliveryCounts {
    public static void main(String[] args) throws Exception {
        Map<String, Integer> counts = new HashMap<>();
        try (var recording = new RecordingFile(Path.of(args[0]))) {
            while (recording.hasMoreEvents()) {
                var e = recording.readEvent();
                switch (e.getEventType().getName()) {
                    case "abto.Pipeline" -> counts.merge(e.getString("result"), 1, Integer::sum);
                    case "abto.ChunkJourney" -> {
                        String name = e.getString("phase");
                        counts.merge(name, 1, Integer::sum);
                        if (name.equals("client_installed") && e.getLong("revision") == 2) {
                            counts.merge("full_installs", 1, Integer::sum);
                        }
                    }
                }
            }
        }
        for (String key : new String[]{"client_offer_received", "client_candidate_ready", "full_requested",
                "client_accept_received", "client_installed", "full_installs", "strict_offered",
                "verified_full_sent", "strict_mismatch", "server_matched"}) {
            System.out.println(key + "=" + counts.getOrDefault(key, 0));
        }
    }
}

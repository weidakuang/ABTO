# Measuring protocol 19

[Results](README.md) · [Trials](trials.csv) · [CPU samples](cpu.csv) · [Verifier](verify.py) · [Offline replay](Replay.java)

## Scope

The baseline uses the protocol 18 code from ABTO 0.1.3 Beta. The candidate uses this protocol 19 development snapshot. Both run the same ordered V5 terrain preset. Each endpoint independently computes the initial terrain. The server checks it, supplies changes and requires final verification. A session with a different protocol must use a matching pair.

The network measurements used instrumented builds with the same local benchmark observer and a test-only, loopback-bound login fixture. The fixture ran on a dedicated port forwarded over the LAN. The performance numbers apply to that fixture. Public account lookup, a shared server, remote Internet routing, multiplayer contention and an end-to-end run of the signed development archives are outside this study. The private harness, account data, identities, original saves and logs are excluded. The data below support independent arithmetic checks. Repeating the gameplay experiment requires equivalent instrumentation.

## Test systems

| | Dedicated server | Client |
|---|---|---|
| Machine | Intel Core i5-14600KF, x86-64, Debian, 20 logical processors | Apple M4, arm64, macOS, 10 logical processors, AC power |
| Java | OpenJDK 25.0.5.1, 512 MiB initial and 5 GiB maximum heap | OpenJDK 25.0.3, 2,304 MiB maximum heap |
| Game | Minecraft Java 26.2, Forge 65.1.3, one spectator | Minecraft Java 26.2, Forge 65.1.3, 640 × 360 background window, 60 FPS cap |
| Observation | Profile JFR and JVM process counters | Chunk install events, game TCP counters, frame intervals and JVM process counters |

Both game processes ran at nice level 7. This is one hardware pair. Throughput and frame times are sensitive to JIT compilation, other applications, GC, tick timing and local network load. No CPU pinning was applied.

## Settings and run order

* **P18-default** uses the unmodified defaults. Each endpoint requests four generation workers. The server has one codec worker and a transfer window of 16.
* **P19-tuned** uses the [server arguments](../../docs/p19-throughput-server.args) and [client arguments](../../docs/p19-throughput-client.args). These request seven and six generation workers respectively, a 64-transfer window, asynchronous client snapshot encoding, compact object headers, compiler settings and Parallel GC. The server retains adaptive admission. This profile is opt-in and changes neither render distance nor simulation distance. Do not combine GC selections.
* **P18-tuned** runs the same two argument files on the older code. This single comparison helps identify effects of configuration. Its P19 counterpart was a tuning trial. It is excluded from the main medians.

* **P19-latency** uses the same server profile and the [client profile without a forced collector](../../docs/p19-latency-client.args). It omits the three client GC arguments. It retains the same protocol, generation workers, snapshot encoding, compiler settings and transfer window.

The throughput profile was selected during exploratory trials. New 1,024-target runs then followed the order P18/P19, P19/P18, P18/P19. Each pair uses the default baseline and the tuned candidate. The 1,600-target extension ran P19 then P18 once each. After inspecting the long frames in the main experiment, three additional P19-latency runs used the same 32 × 32 workload in a separate block. Those runs were not interleaved with the original baseline. The order column ranks the included trials, excluding other tuning attempts.

## Workload

1. Start fresh server and client JVMs and clean game directories for each run. Use a new `abto:ordered_v5` Overworld, seed 0, spectator mode, spawn radius 0 and simulation distance 5. Keep render distance and server view distance at 22 for 32 × 32 targets, or 28 for 40 × 40.
2. From the title screen start joining at chunk (65536, 65536). Use a centered square with offsets −16 through +15 along both axes, or −20 through +19 in the larger test. Track distinct installed coordinates. Mark the first installation, the complete 7 × 7 center, progress about every ten seconds and the full square once the player chunk is visible.
3. Check the connected count, wait approximately two seconds, arm the client observer and teleport to block (1050624, 180, 1050624), 128 chunks away along each axis. Measure from the observer reset before dispatch, including the wait for the command and destination. Use the same square at the new location.
4. Check the player count again. After a short hold disconnect and rejoin the destination in the same JVMs. Start the final timer at reconnect. This phase can use RAM retained by both endpoints. A server restart, a different identity or a different world can invalidate the cache.
5. Check the connected count, stop cleanly and retain the counters. A run needs all three complete target marks, two logins, no timeout or failure marks, the expected player count and a clean stop.

The observer stops each measured interval at the target milestone. Startup, the inter-phase holds, the disconnected gap and final world saves are outside these windows. The next phase can benefit from work in a hold. Rendering a final complete frame can take longer. This workload does not model continuous high-speed flight.

## Counters

* The time column uses a monotonic client clock. The progress count comes from the first progress event at or just after ten seconds. It is capped at the target count when the phase finishes earlier. The exact observation times appear in `progress_s`. The counts exclude extra installed columns. Their traffic and CPU remain in the measurement.
* RX and TX are game TCP payload as observed at the client. The sum includes game protocol messages, session setup within the measured phase, ABTO messages, live updates and nearby extra columns. It excludes SSH encapsulation, retransmissions and transport headers. Transfer reductions compare equal target counts within each series.
* Process CPU time uses JVM counters sampled approximately every 250 ms. The average of two server clock offset estimates aligns intervals. Each estimate uses the fastest of six probes taken before or after the run. The probe duration includes process launch overhead. The samples use phase-relative time and an arbitrary zero for CPU. The verifier linearly interpolates cumulative CPU at the two boundaries. CPU seconds can exceed wall seconds. Smaller differences near the sampling or alignment error are inconclusive.
* Frame p95 is the client observer's 95th percentile interval between visible frames for one phase. A lower value is better. The aggregate p95 in the report is the median of the per-run percentiles.
* The JFR event counts cover the aligned measurement window. Cache hits and patches can include extra positions and pending transfers. They are not unique target counts. A zero recovery count only means the measured traffic did not exercise that path. The separate recovery fixture deliberately forces discrepancies.
* Medians are independent per metric. The combined row adds times, bytes and CPU **within each run** before taking the median. Throughput is targets divided by elapsed seconds per run. Relative changes divide the difference by the baseline median. There are 3,072 or 4,800 target installations per three-phase run. Returning to the destination reuses coordinates.

## Log diagnostics

[Log counts](diagnostics.csv) cover complete JVM runs, including holds and cleanup. Repeated messages can describe the same location. The main samples include a Minecraft error-level warning about reading terrain two chunks from the center during `minecraft:sculk_patch_deep_dark`, outside the native write radius of one. Both versions produced it. Minecraft's `WorldGenRegion.warnIfReadOutsideWriteZone` reports distance and the write radius. The warning alone cannot establish whether two workers overlapped or whether a field diverged.

ABTO schedules lower-ranked feature dependencies within a radius of two. Its ordered feature execution footprint in `C2meGeneration` uses a radius of one before accounting for the native write radius. The dependency order and the execution footprint serve different purposes. The diagnostic was left enabled. The replay and transfer checks cover the observed targets only. Original live canary logs and credentials are excluded. The observer used a numeric loopback address and the local login fixture. Service discovery and Realms errors in this setup are outside the workload.

## Rechecking the data

Run `python3 benchmarks/v19/verify.py` from the source root. It checks the order, sample coverage, CPU interpolation, target counts, milestones, both traffic directions and series membership. It prints the primary, configuration-control and scale comparisons. The script needs only the Python standard library.

The separate [historical field replay](field-replay.csv) uses pristine and authoritative V5 snapshots from both endpoints, generated during the earlier audit. Each input file has a name such as `server-pristine-65520-65520.snapshot.gz`. With JDK 25, compile `Replay.java` against the unmodified core API and put the core classes and Minecraft's `lz4-java-1.10.1.jar` on the runtime classpath. Run `Replay` with the containing directory as its argument. It compares canonical fields, replays changed sections and metadata, unpacks light and restores each cache entry. Section counts measure record bodies before outer compression and framing. Snapshot sizes exclude object overhead and scratch buffers. The replay is a finite regression test.

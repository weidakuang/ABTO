# Reproducing the full chunk measurements

The two builds are successive 0.2.1-dev snapshots. The [record of checks](checks.txt) identifies their signed development JARs by SHA-256. The earlier development build is the control for the game trials. The encoder can also select its original wire format in the new build. ABTO protocol 20 and the existing world generators are unchanged.

## Paired replay

The unit is one frozen, server-authoritative snapshot. A sample includes the section contents, biome data, metadata, heightmaps and captured light. A complete recovery payload includes a 32-byte challenge, a one-byte encoding selector and the losslessly encoded data. The measurements stop at that boundary. TCP, Forge, TLS, the outer ABTO frame, proof handling, world generation and rendering are outside the replay.

- V5 A and V5 B come from two captures of the same 32 × 32 area. Each covers x and z from 65520 to 65551 inclusive. These are the two recordings used in the earlier protocol 20 study. Their 2,048 old payload sizes agree individually with that archive. The aggregate canonical and old payload digests also agree.
- Relief V6 uses seed 0 and the 64 × 16 area from x 65528 through 65591 and z 65528 through 65543. A dedicated test server captured the original authoritative snapshots immediately before encoding during a separate full-delivery flight at four blocks per client tick. No capture I/O ran in the measured game trials.
- There are 3,072 observations across three recordings. The two V5 areas overlap fully. No inference about 3,072 independent worlds or arbitrary modded terrain follows from this sample.

On an Apple M4 with 16 GiB of memory and Java 25.0.3, each set used a fresh AArch64 JVM. [Replay.java](Replay.java) preloads the canonical bytes, warms both formats over the full set, then measures four passes. Batches contain 32 chunks. The starting format alternates every batch and reverses on the next pass. Each sample is encoded and decoded in both formats with the same context. The challenge is fixed only in this offline test. Normal sessions continue to use fresh challenges.

The replay calls the public recovery methods in the new signed server JAR for both modes. It checks the selector, every restored part, the canonical digest and repeatable wire bytes after timing. The [separate client reader](Receive.java) checks the packaged client independently against every original byte. The legacy and compact frame streams were produced on both AArch64 and x86_64 and read by the opposite architecture. Rosetta runs the Intel JVM on the M4. Only AArch64 numbers are used for timing. No native Intel or AMD result is claimed.

Per-packet elapsed times use `System.nanoTime()`. P95 uses the nearest rank over all timed observations including pauses. Thread CPU time and allocated Java heap bytes come from `ThreadMXBean` on the codec thread, measured over each batch and divided by 32. These costs exclude other JVM threads, native zlib memory and the rest of the game. Allocation is cumulative, distinct from peak resident memory. Repeated observations of the same payload count once for size comparisons.

### Running with your own captures

Use an isolated directory with your own GZIP files named `server-authority-X-Z.snapshot.gz`. Each file contains the result of `Snapshot.encode()` for the frozen authority passed to `Recovery.encode` in `StrictTransfers.recover`. Only collect snapshots in a disposable world you control. The raw captures and generated wire streams contain world data and stay private. No capture code runs in the distributed mod.

Set `SERVER` and `CLIENT` to the included JAR paths and `DATA` to the capture directory. The last number before the output paths is the number of z positions per x. Use 65520, 65520 and 32 for V5. Use a separate working directory for each dataset and architecture.

```sh
mkdir -p classes
javac -proc:none -cp "$SERVER" -d classes Replay.java Receive.java
java -XX:ActiveProcessorCount=5 -XX:+UseParallelGC -XX:+UseCompactObjectHeaders \
  -Xms1500m -Xmx2200m -cp "$SERVER:classes" Replay "$DATA" 65528 65528 16 v6 private.bin
java -Xmx650m -cp "$CLIENT:classes" Receive "$DATA" 65528 65528 16 private.bin
```

Use the opposite architecture for the second Java command to check interoperability. Windows uses a semicolon between classpath entries. The two original recordings cannot be regenerated from the CSV files alone. The tables can be recomputed without a game installation with `python3 verify.py`. The verification script checks the archived inputs and their known sizes. Use new reference totals for an independent dataset.

[Native reference](native.csv) contains the capture label, index, protocol 20 size and zlib-6 Minecraft size from the project's historical `benchmarks/v20/recovery.csv`. That reference rebuilt a Minecraft chunk-with-light packet from the same V5 snapshot, including the packet ID and excluding outer framing. The ABTO column includes the recovery challenge. This is a reconstructed content comparison. It cannot establish total savings on a live Vanilla or C2ME connection.

## Game trials

Follow the [flight procedure](../v21-flight/METHOD.md) with the two builds identified above. Use Java 25, Forge 65.1.3, Minecraft 26.2, seed 0, a fresh Relief V6 world, view distance 12 and simulation distance 5. The Mac runs a local dedicated server and a separate spectator client, both with five visible processors, compact object headers and Parallel GC. Test instances use a loopback-only login fixture on the server and the packaged client. The fixture is excluded from both JARs. Normal server login, TOFU identity, whitelist and proof requirements remain in the distributed build.

Use the same observer, TCP payload relay and JFR settings for both builds. Start at the initial square and move eight blocks per client tick when advancing. Wait for all targets after each 128-block leg. The initial area contains 256 targets and the six legs add 768 unique targets. The relay includes both directions and extra chunks through the last observation. The timing endpoint is client cache installation. Some additional packets may already be in flight. Counts prefixed with `all_` include the shutdown tail.

| Series | Client options | Purpose |
| --- | --- | --- |
| full | `-Dabto.preferFullChunks=true -Dflight.hold=0` | Exercise the complete recovery path throughout the flight |
| plain | `-Dflight.hold=0` | Default dual generation |
| stress | `-Dflight.hold=1650` | Hold client worker slots on three legs to check progress under contention |
| mixed | `-Dabto.preferFullChunks=true -Dflight.hold=0` | Pair each previous component with the other new component |

Each series uses `-Dflight.blocks=8`. The mixed trials ran alongside development checks and are for compatibility only. The performance series ran separately from codec replay and build tests. All completed performance trials are retained, including movement corrections and long waits. The A/B order is preserved in [flight.csv](flight.csv).

The summary reports medians across processes. Target throughput divides the 768 additional targets by flight time. It includes movement and waiting. It is distinct from raw server generation per second. Client confirmation and installation P95 come from the recorded events, with separate start times as described in the flight procedure. Missing client predictions in full mode are represented by a zero count and an unused zero timing field. They are excluded from timing comparisons. A low sample count and the varying number of extra chunks limit conclusions about small changes.

## Follow-up scheduling experiment

The first four pairs of full-delivery runs in `flight.csv` compare the earlier build with the codec-only candidate. A separate follow-up uses three fresh controls and three runs of the same compact codec with readiness-aware scheduling. The labels in [ready.csv](ready.csv) begin with `old` and `ready`. Each set uses its own controls. The client is unchanged. Only negotiated, explicitly full-delivery sessions are eligible for this scheduling change. The default path and the mixed-version paths do not enter this branch.

[Queues.java](Queues.java) reads `abto.StrictQueue` and `abto.Pipeline` events over the same flight interval. Give it one or more successive groups of four arguments. Each group contains the trial label, JFR directory, first readiness timestamp and last readiness timestamp in Unix milliseconds. The timestamp bounds are exclusive at the start and inclusive at the end. It emits [codec-only queues](queues.csv) and [follow-up queues](ready-queues.csv). The pending ratio is the sum of observed pending counts divided by the sum of observed offers. One offer can appear in many samples. This ratio measures occupancy at admission passes, with no inference about the percentage of unique requests or wall time.

The full interest queue may wait longer when fewer offers are speculative. Report interest-to-offer P95 alongside offer-to-confirmation P95 and the time to install all targets. The two P95 values describe separate distributions and cannot be added to calculate end-to-end P95. Use the full-route clock to evaluate player-visible progress.

# Repeating the delivery comparison

## What is being compared

Each named build is an unpublished ABTO 0.2.1-dev snapshot for Minecraft Java 26.2, Forge 65.1.3, protocol 20. [Checks](checks.txt) lists the distribution hashes. Names in the CSV files have a build prefix, a workload and a trial number.

| Prefix | Full recovery | Scheduling and generation |
| --- | --- | --- |
| `prior` | Earlier mode 3 | Development build before compact recovery |
| `old` | Compact mode 4 | Previous development package, including readiness checks in full mode |
| `fixed` | Compact mode 4 | Trial build with `-Dabto.server.generationCeiling=2` on the server |
| `new` | Compact mode 4 | Trial build, three workers in `plain`, two in `full` and `stress` |
| `ship` | Compact mode 4 | Rebuilt candidate with unchanged default settings |

The earlier [4.87% observation](../v21-full/README.md) concerned three **default dual-generation** sessions per build, with medians of 15.641 and 16.402 seconds. It compared the mode 3 build with a codec-only candidate. The subsequent full-only scheduling change in `old` does not run on the default dual path. Use `prior` as the early reference and `old` as the immediate control. Absolute times from the earlier session are not thresholds for this one.

The automatic server generation ceiling was experimentally raised from two to three with five visible CPUs in `new-plain`. The `fixed-plain` group kept the original two-worker limit on the same signed client and server fixture. After the ordinary trials, we dropped the increase because of the CPU cost. Before beginning the full and stress comparisons, we explicitly set the trial build to two workers on the server, matching both controls. The final rebuild reverted only the experimental ceiling and associated settings text and tests. Its automatic setting is two in this environment. Explicit operator limits and smaller general generation-thread settings still win. Adaptive backoff is enabled in every group. These limits are counts of generation workers. Lighting, IO, rendering, and the main thread are separate. A decrease in CPU seconds can coexist with higher instantaneous load.

## Flight experiment

One Apple M4 Mac with 10 CPU cores, 16 GiB RAM and macOS 26.6.2 ran two AArch64 Java 25.0.3 processes on loopback. One spectator joined one fresh Relief V6 world per trial. The compute budget was five JVM-visible processors each, nice 5, initial heap 512 MiB, maximum heaps of 2,800 MiB on the server and 2,600 MiB on the client, compact object headers and Parallel GC. These are process measurements on a shared host. Load, sustained power limits, JIT compilation, GC, renderer scheduling and native movement corrections vary over time.

Follow the [flight procedure](../v21-flight/METHOD.md#client-installation-during-flight), with these details.

1. Use seed 0, view distance 12, simulation distance 5, spectator spawn at (1048576, 180, 1048576), a 640 × 360 client at a 60 FPS limit, and a direct unshaped TCP relay on the same host. Keep the native movement checks enabled. The benchmark used a signed client with a disposable loopback-only login fixture on the server. That fixture is excluded from the distribution. To repeat in a normal installation, use a permitted account on an authenticated server. Login timings may differ.
2. Use this [observer](observer/Flight.java), [mod metadata](observer/mods.toml), [pack metadata](observer/pack.mcmeta) and [JFR configuration](bench.jfc). Enable `-Dabto.diagnosticJourney=true` on both sides. The observer takes control, hides the window and stops the client. Reserve it for a disposable test instance. Use `-Dflight.blocks=8` in all workloads. A nominal eight blocks per tick does not imply a guaranteed movement speed.
3. For `plain` use normal dual generation. For `full` set `-Dabto.preferFullChunks=true` on the client, forcing the complete verified delivery path. For `stress` enable `-Dflight.hold=1650` during dual generation, parking the client's shared workers at the start of legs 2, 4 and 6. That workload checks forward progress under contention.
4. Start the clock and count game TCP payload in both directions at connection. Use cumulative CPU time of each process. Record the first initial chunk, the completion of the initial 16 × 16 square, then the six overlapping 16 × 16 squares after each 128-block leg east. Pause until all 256 targets are present at each stop. The targets total 1,024 distinct chunks including 768 new in flight. Count all extra work and all movement corrections in the elapsed time, CPU and payload.
5. Sample process times and TCP counters at each marker. Record the resident set size in MiB for each process as `srss` and `crss` in each marker. Take one more cumulative reading about one second after the final target, prior to client shutdown. Store a `tail.json` object with `case`, `after_ms`, `down`, `up`, `scpu`, `ccpu`, `srss` and `crss`. Cumulative values start at the same connection. The maximum of eight RSS samples is a lower bound on peak memory. The extra second includes continued exploration of the view and is a limited check on deferred work.
6. Use identical settings across builds within a workload. Run fresh sequential JVM pairs, including slow trials in the results. The scheduled order was as follows.

```text
prior-plain-2  old-plain-6    new-plain-1    fixed-plain-1
new-plain-2    prior-plain-3  fixed-plain-2  old-plain-7
fixed-plain-3  old-plain-8    new-plain-3    prior-plain-4
old-full-3     new-full-1     new-full-2     old-full-4
old-stress-1   new-stress-1
```

After restoring the previous default, a separate [signed-client confirmation](confirm.csv) used `ship-plain-1 old-plain-9 old-plain-10 ship-plain-2` in that order. Its [per-target samples](confirm-waits.csv), [leg breakdown](confirm-legs.csv) and [follow-up counters](confirm-followup.csv) remain separate. No pooling across time blocks or selection of the best runs is required to reproduce the comparison.

## Reading the measurements

- Target throughput equals 768 divided by elapsed flight seconds. Overall installation throughput uses all in-flight client installations divided by the same duration. Both include movement and pauses. Neither is a raw terrain generator benchmark.
- [Target waits](flight-waits.csv) measure each of the 768 new targets at client tick boundaries. Start when its column first enters the moving 16 × 16 target square, stop when the chunk is available in the client cache. This square is smaller than the configured view. An already available chunk contributes zero. A pause or correction remains in the timer. These times include waiting before protocol offers. They do not measure when the GPU draws a mesh.
- `confirmed_p95` measures the original client request through confirmation. `installed_p95` starts with the final candidate, which can be created after a correction. `interest_to_offer_p95` is a server-side queue metric. These percentiles describe different intervals and populations and cannot be added. Server tick and frame figures are intervals. Flight P95 uses nearest rank within each trial, followed by the median across trials.
- `down` and `up` are TCP payload bytes. They include both handshake and in-game data, extra chunks, corrections, proof traffic and lighting. Decimal MB uses 1,000,000 bytes. IP and link overhead, retransmissions and unrelated account services are outside the counter. A session can deliver different numbers of extra chunks, so compare both total bytes and bytes per installed chunk.
- Use [flight.csv](flight.csv), [phase deltas](legs.csv), [followup.csv](followup.csv) and the per-target waits to recompute all main statistics. The [exploratory trials](exploratory.csv) and [exploratory waits](exploratory-waits.csv) describe the optimization search. They are excluded from the scheduled comparison. Candidate clients in exploration were development builds without the final packaging step. The control clients and all clients in the scheduled comparison were signed builds.
- Exploration `a` studied ore row traversal and a window of speculative offers during flight. `b` explored candidate cleanup and packet reassembly. `c` grouped client residency maintenance. `d` tried a negotiated direct full offer. `e` biased prioritization towards the direction of movement. `f` also tested contained ore spheres and a lower speculation cap. The `f3` and `old3` trials explicitly used three server generation workers as the ceiling. No direct full offer protocol extension, direction bias or client residency change is in the candidate.

## Correctness checks

Run these in the source tree with the Forge development dependencies installed. The test fixtures use disposable worlds. The V6 digest comparison uses two independent runs with 768 samples each. Both V5 and V6 recovery suites exercise the palette and NBT round trip for pure air, stone and water, then for the same sections after one block is replaced.

```sh
./gradlew verify :core:testObfuscated
python3 tools/test-recovery.py --relief --pristine
python3 tools/test-recovery.py --relief --pristine --reference
python3 tools/test-recovery.py --relief --matrix
python3 tools/test-recovery.py --relief
python3 tools/test-recovery.py
```

For the [ore differential test](ore_check.py), give the script trusted source directories for the earlier and candidate builds, then a text file with the absolute local Java runtime classpath for Minecraft 26.2. It extracts the two raster loops and feeds them the same synthetic data, using `Mth` from the local game and a deterministic `java.util.Random` test source. This isolates the geometric union, touched row order and random draw count. The Forge checks above cover the integrated generator.

## Recalculation

In this directory run `python3 verify.py` with Python 3.10 or newer and assertions enabled. To extract new trials, follow the earlier [file layout](../v21-flight/METHOD.md) using this observer and include the follow-up sample. Pass trial directories in chronological order.

```sh
javac -d classes ../v21-flight/FlightStats.java
python3 ../v21-flight/summarize.py classes "$@" > flight.csv
python3 waits.py "$@" > flight-waits.csv
python3 followup.py "$@" > followup.csv
python3 legs.py "$@" > legs.csv
python3 verify.py
```

To repeat the confirmation separately, use the four confirmation trials with the same commands, prefixing every CSV name with `confirm-` except `flight.csv`, which becomes `confirm.csv`.

For an independent byte comparison, follow the [capture and replay steps](../v21-full/METHOD.md) to produce private reference streams. Compile [CompareFrames.java](CompareFrames.java) against the candidate server JAR. Its arguments are the capture directory, starting x, starting z, width and reference stream in the same order as the earlier [Receive.java](../v21-full/Receive.java) client check. Run the latter against the candidate client JAR separately. Each stream contains 1,024 mode 3 frames and 1,024 mode 4 frames. The V5 sets revisit the same coordinates. Two CPU architectures replaying these sets do not double the independent sample size. Raw world data, diagnostic recordings, account information, keys and local launch fixtures stay out of the package.

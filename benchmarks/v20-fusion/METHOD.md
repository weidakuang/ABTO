# How to repeat the hybrid delivery tests

## Hardware and targets

One Apple M4 Mac (10 CPU cores, 16 GiB, macOS 26.6.2) on AC power ran separate AArch64 Temurin 25.0.3+9 processes. Each used `-XX:ActiveProcessorCount=5 -Xms512M`. The maximum heaps were 2,800 MiB for the dedicated server and 2,600 MiB for the client. The JVM setting changes the reported processor count. Both processes shared the physical hardware. The test includes no native Intel/AMD timings, external network, injected latency, jitter or packet loss.

Minecraft Java 26.2, seed 0, view distance 12, simulation distance 5. Each sequence started with a fresh world, no stored target regions, and new JVMs. Each of three phases targeted a 16 × 16 square from `center - 8` through `center + 7` on both chunk axes. Centers were 65536, 65664 and 65792. The first phase includes cold player loading. The teleports used disjoint regions in the same process. JIT state and loaded neighboring chunks can change over the sequence.

## Four configurations

| CSV entry | Dedicated server | Client |
|---|---|---|
| Dual | Previous ABTO speed build, Forge 65.1.3, Relief V6 | Matching build, default dual generation |
| Full | Same as Dual | Same client with `-Dabto.preferFullChunks=true` |
| Hybrid | New ABTO hybrid build, Forge 65.1.3, Relief V6 | Matching build with default arrival assistance |
| C2ME | C2ME 0.4.2-alpha.0.79+26.2, Fabric Loader 0.19.3, standard Overworld | Forge 65.1.3 without ABTO |

Both ABTO builds use version 0.1.5-dev, protocol 20 and identical filenames. [builds.csv](builds.csv) lists the signed distribution files. The incremental source patch uses the previous speed build tree as its base. All ABTO delivery servers used `-Dabto.server.generationCeiling=4 -Dabto.server.adaptiveGeneration=false` for comparison. C2ME used `globalExecutorParallelism = 4` in `config/c2me.toml`. The normal ABTO server governor remains available for everyday use.

The two four-worker settings affect different queues. They do not set process-wide CPU quotas. ABTO's client had four generation workers. Its dedicated server can run native generation, lighting and other work outside the ABTO admission ceiling. Server-only generation does not create player transfer requests. A timing gap between V6 server-only runs cannot be attributed to the admission setting alone.

The three ABTO profiles provide a same-preset comparison. Hybrid includes code changes as well as the center selection policy. C2ME generates standard terrain, with different work and different chunks for the same seed. Treat it as a complete configuration comparison. Conclusions about the effects of the policy alone would require an additional within-build A/B test.

## What the client sees

A single spectator client ran on Forge 65.1.3 with the matching signed ABTO client for ABTO configurations and no ABTO for C2ME. The same timing observer ran throughout. Client settings were 640 × 360, cap 60 FPS, pause on focus loss disabled, hidden window. ABTO's monitor was enabled. Frame intervals reflect these settings. A local automation fixture handled the login on isolated loopback servers. Standard gameplay, chunk generation, server verification, corrections, recovery and client installation remained active. The package excludes the automation login fixture. The distributed server keeps account and allowlist checks.

1. Set the default mode to spectator, `minecraft:respawn_radius` to 0 and world spawn to (1048576, 180, 1048576). Connect via the loopback relay. Start the join timer when the relay opens the game connection.
2. [Timing.java](Timing.java) waits until the player is within one chunk of the relevant center. After each client tick it calls `getChunk(x,z,false)` on all targets. The first nonempty sample records the first target time. All 256 must be present in the same sample to stop a phase. Mesh construction and rendering may continue.
3. After the completion marker wait 0.8 seconds and teleport to (1050624, 180, 1050624). Repeat for (1052672, 180, 1052672). Teleport timers start at console command submission.
4. Sum the three windows for a sequence. The summary uses the median of each per-sequence metric across repetitions. Ranges cover whole-sequence elapsed times. Targets/s is 768 divided by the median duration. Join first is the first phase only. Per-column medians need not sum. The two gaps, JVM startup and later activity are excluded from timed totals.

5. [delivery.csv](delivery.csv) lists the run order and raw observations. The unshaped group rotates four profiles over three rounds. At 2 Mbps the three ABTO profiles each have three runs in rotated order, and C2ME has one reference run. These groups use separate fresh processes. The two teleports within a run share a JVM. An early pilot, tuning trials, mixed builds and multi-client checks are excluded from the timing tables.

### Counters and interpretation

- `Mbps` is the per-direction cap in decimal megabits per second. Zero means unshaped. [pacer.py](pacer.py) runs one forwarding thread in each direction. Capped reads are at most 1,460 bytes. The schedule allows a 2 ms catch-up. Unshaped reads allow 65,536 bytes. TCP_NODELAY is set on both relay sockets. [calibration.txt](calibration.txt) lists cap, payload size, seconds and achieved Mbps for a synthetic socket pair. Run `python3 calibrate.py` to repeat. These are link ceilings. Game batching, acknowledgments and sender scheduling can leave the link idle.
- `down` and `up` count relayed game TCP payload bytes per window, including lighting, control messages, retries and extra chunks. MB uses 1,000,000 bytes. The counter excludes TCP/IP headers, the launcher and external account services. The observer polls the log about every 15 ms. Counter reads can include data just after the marker. The last row's `session_s` and `total_down + total_up` cover the entire connection through the last completion, including both gaps. `wall_clock` is diagnostic time since the harness started waiting for the client.
- `installed` is the client’s total resident chunk count when all targets are present. It can include old and neighboring chunks. Dividing bytes by 768 would include these extra transfers. Proof traffic may raise upstream bytes even when total traffic falls.
- `scpu` and `ccpu` are CPU seconds from the process time reported by `ps`. The combined value sums both JVMs. `srss` and `crss` are peak sampled resident MiB for the individual processes, sampled about every 250 ms. Short spikes can be missed.
- `p95` is the render interval at zero-based sorted index `floor(0.95 × frames)` in milliseconds between the first and last installation markers of that phase. The report takes the largest phase P95 per sequence, then its median. Raw combined-frame percentiles cannot be recovered from these summaries.

For relative changes use the ratio of per-profile medians. Throughput uses 768 divided by the median sum of window lengths. The session columns include both 0.8 s pauses and any transfer during them. The frame statistic is a per-sequence maximum of three reported percentiles. Each summary column has its own median. A small number of runs gives no confidence bound on future performance.

### Repeating a live run

Use a disposable test instance with your own Minecraft account and an authorized, allowlisted server. Build [Timing.java](Timing.java) as a client-only Forge observer, placing [mods.toml](mods.toml) in `META-INF/` and [pack.mcmeta](pack.mcmeta) at the JAR root. The observer hides the window, takes a screenshot and closes the game after the third measurement. Keep it out of normal installations.

Start the server on 127.0.0.1 and use `python3 relay.py --listen 25566 --server 25565 --mbps 2` for the two-megabit case. This standalone wrapper reuses the measured pacing code. Use 0 for the unshaped control. Connect to 127.0.0.1:25566 with Quick Play. Use the relay's start timestamp, the command submission timestamps and the client's `TEST_FIRST` and `TEST_ALL` epoch milliseconds. Subtract byte counters at the begin and end of each interval. Use the connection lasting through all three markers. A manual run can include different account authentication delays. Use a fresh server identity and test profile, or verify the operator's identity through a trusted channel when it changes.

## Additional unshaped profiles

[profiles.csv](profiles.csv) is a separate exploratory series on the same seed with the same four-worker test settings. Window and Compact each have three unshaped repetitions. The first pair ran after the main group and before the second and third 2 Mbps ABTO rounds. The last two pairs ran after those rounds, with one extra Hybrid and Full control between them. The extra controls do not replace runs in the main table. Runtime load and thermal drift can affect comparisons across groups.

- **Window** uses the hybrid build with `-Dabto.server.codecCeiling=2 -Dabto.transferWindow=20` on the server and `-Dabto.experimentalCandidateCodec=true` on the client. Both additions are above the common fixed four-worker server settings. The private generation owner detaches snapshots before the codec workers serialize them.
- **Compact** uses the hybrid build with `-XX:+UseCompactObjectHeaders -XX:+UseParallelGC` on both JVMs. The delivery window, codecs and terrain settings match the main Hybrid profile. The collector and object layout were changed together. This is an experiment on the specific JDK used here.
- **Hybrid** and **Full** use the same settings as their main-table counterparts. Performance differences between these two repeats and the main series help indicate run-to-run variation.

## Dedicated server only

[generate.py](generate.py) starts a dedicated server with no client, using the actual signed ABTO server JARs for ABTO rows. A data pack tests 16 rows of 16 `execute if loaded` conditions. A `forceload add` console command starts each region. Checks run every 85 ms plus command and polling overhead. The timer stops after a single function call sees all 256 loaded. Each phase ends with `forceload remove all` and a 1.5 second pause. This measures readiness including dependencies, ticket processing and sampling delay. It does not measure a pure block-fill kernel.

Use Python 3.10+, JDK 25 on PATH, a Forge server directory containing its libraries and your previously accepted EULA, and a Fabric server directory with `lib/`, `mc/` and the C2ME JAR. Use separate directories for the two ABTO versions. The test starts on loopback and keeps account and allowlist checks enabled.

```sh
python3 generate.py --forge "$FORGE" --fabric "$FABRIC" --work "$SCRATCH/hybrid" --candidate "$HYBRID_SERVER" v6x4
python3 generate.py --forge "$FORGE" --fabric "$FABRIC" --work "$SCRATCH/dual" --candidate "$PREVIOUS_SERVER" v6x4
python3 generate.py --forge "$FORGE" --fabric "$FABRIC" --work "$SCRATCH/control" c2me4
```

The results are in [generation.csv](generation.csv). Both ABTO client preferences use the same server generation path. Each temporary world remains in its own scratch directory.

## Correctness and platform checks

The following commands run from a development checkout with cached dependencies. They cover the ordinary core tests, tests against the obfuscated build, the transfer state machine, native authority comparisons and snapshot digests.

```sh
./gradlew --offline :core:test :core:testObfuscated
python3 tools/test-recovery.py --offline
python3 tools/test-recovery.py --offline --relief
python3 tools/test-recovery.py --offline --relief --matrix
python3 tools/test-recovery.py --offline --pristine
python3 tools/test-recovery.py --offline --relief --pristine
python3 tools/test-recovery.py --offline --relief --pristine --reference
```

[checks.txt](checks.txt) records the Forge results. For V6, reference mode switches off fast ore placement, direct rock writes, tile sampling, predictor lighting deferral and dependency reduction. The digest covers pristine canonical snapshots before player edits or server lighting. The original V5 and V6 digests provide another comparison. These are samples, with no claim about every chunk, data pack or seed.

[ReliefCheck.java](ReliefCheck.java) checks 327,680 columns at five seeds with a synthetic depth field. It compares point and grid heights, checks every cave interval and the exact bit pattern of the soil value, then hashes the results with floor and slate values. [architectures.txt](architectures.txt) compares a signed Arm server JAR and signed client JAR on an x86_64 JVM under Rosetta. This tests the sampler across architectures. It gives no native x64 timing or full-world equivalence guarantee.

```sh
mkdir -p out
"$JDK_ARM/bin/javac" -proc:none -cp "$HYBRID_SERVER" -d out ReliefCheck.java
"$JDK_ARM/bin/java" -cp "out:$HYBRID_SERVER" ReliefCheck
"$JDK_X64/bin/java" -cp "out:$HYBRID_CLIENT" ReliefCheck
```

### Sampler timing

[TileCost.java](TileCost.java) runs six unreported warm-up pairs and ten measured pairs, alternating which implementation runs first. Each pass evaluates the soil value and cave intervals for every column in 768 synthetic tiles and checks a rolling checksum. This small single-threaded test isolates arithmetic and scratch reuse. It omits the rest of world generation. Run `java -cp "$HYBRID_SERVER" TileCost.java` under the Arm JDK to repeat the timing. The raw observations are in [sampling.csv](sampling.csv).

## Compatibility fixtures

Use a fresh profile for each pair. The mixed-build check repeats all three target windows with a hybrid client against a previous V6 server, then with a previous V6 client against the hybrid server. To audit the delivery paths, set `-Dabto.diagnosticJourney=true` and `-XX:StartFlightRecording=settings=/absolute/path/to/routes.jfc,filename=routes.jfr,dumponexit=true` on both processes in separate working directories. Run `java DeliveryCounts.java /path/to/routes.jfr` after shutdown. This diagnostic counts the entire session including extra chunks and time after the third marker. It is separate from the measured runs. Do not publish the recordings.

The [external Forge probe](probe/Addon.java) registers a block. Build both Java files in the probe directory with its own `mods.toml` in `META-INF` and its `pack.mcmeta` at the root. Add the probe on both sides. Add a world data pack with a function which emits `INDEPENDENT_PACK_RAN`. Use render distance 6, simulation distance 5. Once the [client observer](probe/ClientProbe.java) reports `SEND_MARKER`, place `independent_terrain_probe:marker` at the requested position with the server console. Check the registration, data pack output, 49 resident chunks, block identity and disconnect. The second scenario adds a dimension `independent:alternate` with the standard Overworld type, noise settings and fixed plains biome. Use client option `-Dsmoke.dimension=true` and teleport the player into that dimension after the first 49 chunks. This exercises native delivery on an unsupported mixed descriptor. Keep both probes out of normal play.

The two-player smoke test uses seed 4271, the adaptive server and separate client profiles. Both clients request the same three regions together. One client chooses hybrid and the other full. Each client uses a 2,200 MiB heap cap, four visible processors and three generation workers. The server uses a 2,750 MiB heap cap and five visible processors. Wait for both 256-target markers before each teleport. The completion check covers overlapping views. Dispersed players need a separate workload.

The separate-view smoke test starts two hybrid clients at the same location with the Window codec and transfer settings. The server retains its adaptive governor and uses seed 4271. For stages 1 and 2, client A uses the regular test centers. Client B uses the negated center on both axes. To repeat, make a second copy of the timing observer and add `if (stage > 0) c = -c;` immediately after computing `c` for client B. Submit both player teleports together, then wait until both observers report all 256 targets. Both tests use spectators. They cannot establish long-term survival-server capacity, mod-pack compatibility or behavior under packet loss.

## Recalculate

Use `python3 verify.py` from this directory. It validates phase counts and target observations and prints the tables from [delivery.csv](delivery.csv) and [generation.csv](generation.csv). Server-only data and client delivery data have separate denominators and stopping rules.

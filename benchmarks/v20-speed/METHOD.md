# How the 0.1.5-dev speed build was measured

## Scope and equipment

One Apple M4 Mac (10 CPU cores, 16 GiB, macOS 26.6.2) on AC power ran separate AArch64 Temurin 25.0.3+9 processes. Each used `-XX:ActiveProcessorCount=5 -Xms512M`. The maximum heaps were 2,800 MiB for the dedicated server and 2,600 MiB for the client. The JVM setting changes the reported processor count. Both processes shared the physical hardware. The test includes no native Intel/AMD timings, external network, injected latency, jitter or packet loss.

Minecraft Java 26.2, seed 0, view distance 12, simulation distance 5. Each sequence started with a fresh world, no stored target regions, and new JVMs. Each of three phases targeted a 16 × 16 square from `center - 8` through `center + 7` on both chunk axes. Centers were 65536, 65664 and 65792. The first phase includes cold player loading. The teleports used disjoint regions in the same process. JIT state and loaded neighboring chunks can change over the sequence.

| CSV name | Dedicated server | Overworld | Generation settings |
|---|---|---|---|
| `c2me` | C2ME 0.4.2-alpha.0.79+26.2, Fabric Loader 0.19.3 | Standard | Default global parallelism evaluated to 2 |
| `c2me4` | Same C2ME | Standard | `globalExecutorParallelism = 4` in config/c2me.toml |
| `p20` | Earlier 0.1.5-dev, Forge 65.1.3 | Ordered V5 | Adaptive, server ceiling 2 |
| `v5` | Speed build, Forge 65.1.3 | Ordered V5 | Adaptive, server ceiling 2 |
| `v6` | Speed build, Forge 65.1.3 | Relief V6 | Adaptive, server ceiling 2 |
| `v6x4` | Speed build, Forge 65.1.3 | Relief V6 | `-Dabto.server.generationCeiling=4 -Dabto.server.adaptiveGeneration=false` |

Two additional open-link profiles used `-Dabto.preferFullChunks=true` on the client. `v6full` used the default V6 server settings and `v6fullx4` used the fixed V6 ceiling. These exploratory runs followed the dual-generation sequence. Each used three new worlds in alternating order. Both request complete verified snapshots instead of generating the client baseline. The server still requires client proof before installation.

The two four-worker settings affect different queues. They do not set process-wide CPU quotas. ABTO's client had four generation workers. Its dedicated server can run native generation, lighting and other work outside the ABTO admission ceiling. Server-only generation does not create player transfer requests. A timing gap between V6 server-only runs cannot be attributed to the admission setting alone.

Standard, V5 and V6 produce different terrain for the same input. This study compares whole configurations. The same-preset V5 comparison is the closest control for isolating the speed build's implementation changes. Do not pool these measurements with the earlier on-battery experiments.

## What the client sees

A single spectator client ran on Forge 65.1.3 with the matching signed ABTO client for ABTO configurations and no ABTO for C2ME. The same timing observer ran throughout. Client settings were 640 × 360, cap 60 FPS, pause on focus loss disabled, hidden window. ABTO's monitor was enabled. On some long capped runs the inactive client reported 30 FPS at the final screenshot. Frame intervals reflect these settings. A local automation fixture handled the login on isolated loopback servers. Standard gameplay, chunk generation, server verification, corrections, recovery and client installation remained active. The package excludes the automation login fixture. The distributed server keeps account and allowlist checks.

1. Set the default mode to spectator, `minecraft:respawn_radius` to 0 and world spawn to (1048576, 180, 1048576). Connect via the loopback relay. Start the join timer when the relay opens the game connection.
2. [Timing.java](Timing.java) waits until the player is within one chunk of the relevant center. After each client tick it calls `getChunk(x,z,false)` on all targets. The first nonempty sample records the first target time. All 256 must be present in the same sample to stop a phase. Mesh construction and rendering may continue.
3. After the completion marker wait 0.8 seconds and teleport to (1050624, 180, 1050624). Repeat for (1052672, 180, 1052672). Teleport timers start at console command submission.
4. Sum the three windows for a sequence. The summary uses the median of each per-sequence metric across repetitions. Ranges cover whole-sequence elapsed times. Targets/s is 768 divided by the median duration. Join first is the first phase only. Per-column medians need not sum. The two gaps, JVM startup and later activity are excluded from timed totals.
5. See [delivery.csv](delivery.csv) for the order, phase values and sample counts. Open-link V6 in each delivery mode and C2ME each have three sequences per parallelism setting. The starting order changes between rounds. V5 and throttled rows have one sequence per setting. Three phases of one sequence are never treated as independent repetitions.

### Interpreting the columns

- `Mbps` is the per-direction cap in decimal megabits per second. Zero means unshaped. [pacer.py](pacer.py) runs one forwarding thread in each direction. Capped reads are at most 1,460 bytes. The schedule allows a 2 ms catch-up. Unshaped reads allow 65,536 bytes. TCP_NODELAY is set on both relay sockets. [calibration.txt](calibration.txt) lists cap, payload size, seconds and achieved Mbps for a synthetic socket pair. Run `python3 calibrate.py` to repeat. These are link ceilings. Game batching, acknowledgments and sender scheduling can leave the link idle.
- `down` and `up` count relayed game TCP payload bytes per window, including lighting, control messages, retries and extra chunks. MB uses 1,000,000 bytes. The counter excludes TCP/IP headers, the launcher and external account services. The observer polls the log about every 15 ms. Counter reads can include data just after the marker. The last row's `session_s` and `total_down + total_up` cover the entire connection through the last completion, including both gaps. `wall_clock` is diagnostic time since the harness started waiting for the client.
- `installed` is the resident chunk count at completion. It can include neighbors and old chunks. For example, at 2 Mbps the first C2ME completion had 405 resident chunks and V6 had 287. This affects actual bytes and wait time. The byte totals cannot be divided by 768 to estimate isolated packet sizes. Download savings can coexist with larger uploads from client proofs.
- `scpu` and `ccpu` are CPU seconds from the process time reported by `ps`. The combined value sums both JVMs. `srss` and `crss` are peak sampled resident MiB for the individual processes, sampled about every 250 ms. Short spikes can be missed.
- `p95` is the render interval at zero-based sorted index `floor(0.95 × frames)` in milliseconds between the first and last installation markers of that phase. The report takes the largest phase P95 per sequence, then its median. Raw combined-frame percentiles cannot be recovered from these summaries.

### Repeating a live run

Use a disposable test instance with your own Minecraft account and an authorized, allowlisted server. Build [Timing.java](Timing.java) as a client-only Forge observer, placing [mods.toml](mods.toml) in `META-INF/` and [pack.mcmeta](pack.mcmeta) at the JAR root. The observer hides the window, takes a screenshot and closes the game after the third measurement. Keep it out of normal installations.

Start the server on 127.0.0.1 and use `python3 relay.py --listen 25566 --server 25565 --mbps 2` for the two-megabit case. This standalone wrapper reuses the measured pacing code. Change the cap to 5 or 0 for the other cases. Connect to 127.0.0.1:25566 with Quick Play. Use the relay's start timestamp, the command submission timestamps and the client's `TEST_FIRST` and `TEST_ALL` epoch milliseconds. Subtract byte counters at the begin and end of each interval. Use the connection lasting through all three markers. A manual run can include different account authentication delays. Use a fresh server identity and test profile, or verify the operator's identity through a trusted channel when it changes.

## Dedicated server only

[generate.py](generate.py) starts a dedicated server with no client, using the actual signed ABTO server JARs for ABTO rows. A data pack tests 16 rows of 16 `execute if loaded` conditions. A `forceload add` console command starts each region. Checks run every 85 ms plus command and polling overhead. The timer stops after a single function call sees all 256 loaded. Each phase ends with `forceload remove all` and a 1.5 second pause. This measures readiness including dependencies, ticket processing and sampling delay. It does not measure a pure block-fill kernel.

Use Python 3.10+, JDK 25 on PATH, a local Forge server directory including libraries and the operator's accepted EULA, and a matching Fabric server directory with `lib/`, `mc/` and one C2ME JAR. The earlier and revised ABTO JARs have identical filenames, so use separate input directories. From this benchmark directory, run the following with paths set to your installations.

```sh
python3 generate.py --forge "$FORGE" --fabric "$FABRIC" --work "$SCRATCH" \
  --baseline "$PREVIOUS_SERVER" --candidate "$SPEED_SERVER" v6 c2me p20 v5 c2me4 v6x4
```

Omit the `p20` profile and `--baseline` option if only the new pair is available. Each temporary world remains under the scratch directory for inspection.

## Check terrain, recovery and platform behavior

Use a JDK 25 development checkout with the Forge dependencies cached. Run these commands from the repository root. The offline switch can be omitted to allow dependency resolution.

```sh
./gradlew --offline :core:test
python3 tools/test-recovery.py --offline
python3 tools/test-recovery.py --offline --relief
python3 tools/test-recovery.py --offline --relief --matrix
python3 tools/test-recovery.py --offline --pristine
python3 tools/test-recovery.py --offline --pristine --reference
python3 tools/test-recovery.py --offline --relief --pristine
python3 tools/test-recovery.py --offline --relief --pristine --reference
```

The build passed 127 core tests, the obfuscated core test task, the distribution build and JAR signature checks. Both JARs are self-signed development artifacts without a timestamp. Use the included manifest to check file integrity.

[checks.txt](checks.txt) records the Forge checks. The pristine tests digest canonical pre-simulation snapshots in coordinate order, once with optimized writes and once with the standard ore placement loop and native rock writes. Each pair matched at the 768 tested positions within its own preset. The two different presets are expected to have different digests. An independent V6 authority fixture checked 18 comparisons across three dimensions. Neither test proves universal agreement. An early attempt to refill offers immediately on demand failed a transfer fixture. The measured revision restricts the extra pass to once per tick after generation credit is returned. Both V5 and V6 passed the transfer, stale-cache and bounded retry tests after that change.

[content.csv](content.csv) summarizes the 768 target coordinates in the saved Overworld after each build's first open-link default run. Every target was at full status. The count of biomes is the union of names in section palettes. Structure starts exclude INVALID entries. Block totals use palette indices in each section for IDs ending in `_ore`, `_log` or `_leaves` and the exact water ID. Use [content.py](content.py) with NumPy on your own saved worlds, for example `python3 content.py v6=/path/to/world/dimensions/minecraft/overworld/region`. These are descriptive counts in a live world where ticks continue. They do not imply identical geometry or resource balance.

[ReliefCheck.java](ReliefCheck.java) uses a synthetic depth input at five seeds over 327,680 columns. It checks both height paths and hashes height, bedrock, slate, soil and cave intervals. The signed server on AArch64 and signed client on an x86_64 JDK under Rosetta produced [matching digests](architectures.txt). This cross-JVM test covers the terrain field only. It does not run a native x86 game or verify all Minecraft features.

```sh
mkdir -p out
"$JDK_ARM/bin/javac" -proc:none -cp "$SPEED_SERVER" -d out ReliefCheck.java
"$JDK_ARM/bin/java" -cp "out:$SPEED_SERVER" ReliefCheck
"$JDK_X64/bin/java" -cp "out:$SPEED_CLIENT" ReliefCheck
```

From this directory, `python3 verify.py` validates the recorded rows and reproduces the report tables. The raw inputs contain no account data, server identity, capture payloads or world files.

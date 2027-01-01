# Protocol 20 development measurements

## Scope

These experiments answer three different questions.

1. How long does one player wait, and how many bytes cross the game connection?
2. How long does an empty dedicated server take to make 256 specified chunks available?
3. How large is the recovery body for an identical authoritative chunk?

Vanilla and C2ME used the standard Overworld. ABTO used `abto:ordered_v5`. The same seed and target coordinates produce different terrain across those presets. The live rows compare complete configurations. They cannot isolate codec efficiency or prove that one engine generates the same blocks faster. The replay holds the source snapshot constant.

## Machine and builds

- Apple M4, 10 CPU cores, 16 GiB RAM, macOS 26.6.2 on battery. All timing rows used AArch64 Temurin 25.0.3+9. There was no remote server, bandwidth shaping or injected latency.
- Minecraft Java 26.2 dedicated server, C2ME 0.4.2-alpha.0.79+26.2 on Fabric Loader 0.19.3, ABTO 0.1.4 Beta (protocol 19) and 0.1.5-dev (protocol 20) on Forge 65.1.3.
- Each JVM used `-XX:ActiveProcessorCount=5 -Xms512M`. Server maximum heap was 2,800 MiB and client maximum heap was 2,600 MiB. Processor count is a JVM setting. Both processes could run on the same cores.
- One new world and process set per profile. Seed 0, view distance 12, simulation distance 5. Each window targeted 256 chunks with both coordinates from `center - 8` through `center + 7` inclusive. The three centers were 65536, 65664 and 65792 on both axes.
- One sequence per profile. Later windows inherit JIT warm-up and process state. The windows are different places in one world. There are no repeated-run confidence intervals. Background work, thermal state, tick timing and the extra chunks delivered at the stopping point can change the rankings.

## Client delivery

All servers were measured with a single Forge spectator client and the same timing observer. ABTO clients used the corresponding signed JAR. A private localhost test fixture handled logins during automation. The ABTO gameplay and verification paths were active. The distributed server JAR keeps online authentication and its allowlist. The fixture is excluded from the package.

The client ran at 640 × 360 with a 60 FPS cap, a hidden window and pause-on-focus-loss disabled. The protocol 20 HUD was enabled. The server set the respawn radius to zero and world spawn to (1048576, 180, 1048576). Subsequent teleports went to (1050624, 180, 1050624) and (1052672, 180, 1052672), with 0.8 seconds between windows.

The first timer started when the loopback relay opened the game connection. Subsequent timers started at teleport command submission. JVM startup and the gaps between windows were excluded. On each client tick, the observer waited for the player to enter the target area and counted `getChunk(x, z, false)` results. First and all refer to the first nonempty sample and the first complete 16 × 16 set. These are installation times. Rendering and mesh completion can continue later.

- `down` and `up` count TCP payload bytes relayed in both directions, including protocol overhead, extra chunks, lighting and any retries. TCP/IP headers and external account services are excluded. The relay read counters when it observed the completion log, typically polling every 25 ms. Values can include traffic just after the marker.
- `installed` records client chunks resident at completion, including retained and neighboring chunks. It is not a denominator for per-chunk cost. Decimal MB and kB use 1,000,000 and 1,000 bytes.
- `scpu` and `ccpu` are process CPU seconds from `ps` sampled across the window. `srss` and `crss` are peak sampled resident MiB at roughly 250 ms intervals. These measurements can miss short spikes. Total CPU adds both JVMs.
- `p95` is the interval in milliseconds at zero-based index `floor(0.95 × frames)` after sorting render event intervals between first and final target installation. The sample count is `frames`. A lower value means shorter long frames. The 60 FPS cap limits interpretation.
- Order was C2ME, dual, 0.1.4, full, Vanilla, then dual 4, C2ME 4, full 4. Runs were sequential. Default server generation limits were two for C2ME and up to two for ABTO. The ABTO client had four generation workers. Full mode sets `-Dabto.preferFullChunks=true` on the client while keeping cache verification.

To repeat the client measurement with your own accounts, build [Timing.java](Timing.java) as a local client-only Forge observer with [mods.toml](mods.toml) under `META-INF/` and [pack.mcmeta](pack.mcmeta) at the JAR root. Use disposable game directories. This observer hides the test window, captures a screenshot and closes the game after the third window. Keep it out of everyday installations. Connect through a byte-counting loopback relay, read `TEST_FIRST` and `TEST_ALL`, and submit the two teleports after each completion. Use normal authenticated accounts and report login conditions separately. The included measurements do not benchmark public authentication latency.

## Server-only generation

The unmodified signed ABTO dedicated JARs were tested without a client. Each fresh world ran a timing data pack and a console `forceload add` for a 16 × 16 target region. A function checked 16 rows of 16 `execute if loaded` conditions every 85 ms plus polling overhead. The timer stopped only when all 16 rows passed in the same function call. Each window ended with `forceload remove all` and a 1.5 second gap. CPU and RSS were sampled at the edges and RSS also every fifth poll. These windows include ticket processing, generation, lighting and readiness checks. Extra generated chunks are excluded from the target count. Small timing differences near a poll interval are inconclusive.

The retained order was C2ME, 0.1.4, Vanilla, adaptive 4, adaptive 2, fixed 2, fixed 4, C2ME 4. An earlier protocol 20 pilot overlapping another JVM test was excluded and repeated in isolation. The four-worker live and server-only comparisons used the same profile settings.

| Profile | Configuration |
|---|---|
| `p19`, `p20` | Defaults with adaptive admission, maximum two workers at this JVM capacity |
| `fast` | `-Dabto.server.generationCeiling=4` with adaptive admission |
| `fixed2` | `-Dabto.server.adaptiveGeneration=false` |
| `fixed4`, `dual4`, `full4` | `-Dabto.server.generationCeiling=4 -Dabto.server.adaptiveGeneration=false` on the server |
| `c2me4` | `globalExecutorParallelism = 4` in C2ME configuration, confirmed at startup |

The fixed profiles disable admission reductions under tick pressure. No multiplayer tick stability conclusion follows from empty-server throughput.

[generate.py](generate.py) is the standalone version of the server-only harness. Use Python 3.10+ on macOS with Java 25 on PATH, symlink support and a fresh output directory. Supply a local Forge server install with `libraries/`, the 65.1.3 shim JAR and your own accepted `eula.txt`. Supply a second directory containing the extracted Minecraft server and dependencies in `mc/`, Fabric Loader and dependencies in `lib/`, and one matching `c2me-*.jar` at the root. The game files are excluded. A run creates a separate world and `results.json` for each profile.

```sh
python3 generate.py --forge "$FORGE_DIR" --fabric "$FABRIC_DIR" --work "$TEST_DIR" \
  --server014 "$SERVER_014" --server015 "$SERVER_015" \
  c2me p19 vanilla fast p20 fixed2 fixed4 c2me4
```

The packaged harness also ran the default protocol 20 server again as a separate [runner check](runner-check.json). It recorded 20.771 s, 52.51 CPU seconds and a sampled peak of 1,876 MiB. The comparison uses the original isolated measurement. The repeat illustrates the uncertainty in a single run.

## Recovery replay

Two previously captured V5 authority sets A and B covered the same 32 × 32 coordinates from 65520 to 65551 on each axis. There were 2,048 samples at 1,024 unique positions. These are saved server snapshots, separate from the live tests above. Raw world files are omitted. The supplied CSV reproduces the reported statistics. Repeating the codec experiment on other worlds requires your own captures.

[RecoveryReplay.java](RecoveryReplay.java) reads each canonical snapshot and warms up on 160 samples per set. Each iteration times the previous recovery encoding (canonical bytes and zlib level 3), protocol 20 encoding (structured fields and zlib level 5), previous decoding and protocol 20 decoding in that order. The old envelope is constructed in the replay. Both size columns include 32 challenge bytes and one mode byte. Both decoders must restore the original content. File I/O, client installation, protocol round trips, frame headers and packet authentication are outside the timing intervals. These are single-JVM elapsed microbenchmarks with a fixed order. They cannot predict whole-process CPU savings.

The Minecraft comparison uses the same V5 content. The original 0.1.4 `ChunkSnapshots.packet(snapshot, registries, x, z, -4, 24)` rebuilt a Minecraft chunk-with-light packet in a Forge registry test. `ChunkSnapshots.wire` encoded the clientbound packet including the ID. The measurement used zlib level 6 and omitted the outer length fields. This reconstructed reference is separate from the bytes measured on actual Vanilla and C2ME game connections.

[CrossArch.java](CrossArch.java) uses the signed AArch64 server JAR to create length-prefixed recovery bodies. [Receive.java](Receive.java) uses the signed client JAR on an x86_64 JVM under Rosetta on the same Mac. Both sides compared reconstructed bytes and content digests with the originals. [architectures.txt](architectures.txt) records the JVM, count, payload bytes, SHA-256 of concatenated snapshot digests and SHA-256 of the bodies in capture order. This tests codec interoperability. It does not test native x64 game performance, cross-platform terrain generation or all possible worlds.

To repeat on archived authority data, supply directories with `server-authority-X-Z.snapshot.gz` files for the coordinates above and run the following in the benchmark directory. Each JVM path points to a JDK 25 installation. Adjust the JAR paths for your installation.

```sh
mkdir -p out-arm out-x64
"$JDK_ARM/bin/javac" -proc:none -cp "$SERVER_015" -d out-arm RecoveryReplay.java CrossArch.java
"$JDK_X64/bin/javac" -proc:none -cp "$CLIENT_015" -d out-x64 Receive.java
"$JDK_ARM/bin/java" -cp "out-arm:$SERVER_015" RecoveryReplay "$CAPTURE_A" replay-a.csv
"$JDK_ARM/bin/java" -cp "out-arm:$SERVER_015" RecoveryReplay "$CAPTURE_B" replay-b.csv
"$JDK_ARM/bin/java" -cp "out-arm:$SERVER_015" CrossArch frames.bin "$CAPTURE_A" "$CAPTURE_B"
"$JDK_X64/bin/java" -cp "out-x64:$CLIENT_015" Receive frames.bin "$CAPTURE_A" "$CAPTURE_B"
```

## Validation and limits

The development build passed 124 core tests and the obfuscated test task, the distribution build and both signature checks. Game tests covered bounded recovery, incorrect results, strict authorization, stale caches, ready selection, generation demand and baseline reconstruction. A signed server booted with a third-party test mod and data pack. A separate mixed-generator loopback test confirmed the registered block, identity and 49 installations. The HUD was exercised in the game with an on/off/on F8 sequence.

This is a development sample. No sustained multiplayer load, public WAN, native Intel or AMD timing, edited high-entropy world corpus or long-term memory soak is included. The process GPU counter was exercised on Apple Silicon. Other hardware can fall back to the game's timing estimate or show an unavailable reading. The packaged JARs do not include the timing observer.

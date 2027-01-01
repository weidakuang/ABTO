# Comparing ABTO 0.1.4 Beta and the 0.1.5-dev hybrid build

## Which comparison answers which question?

| Profile | Build | Overworld | JVM | On a cache miss |
|---|---|---|---|---|
| Beta | 0.1.4-beta, protocol 19 | Ordered V5 | Stock | Dual generation |
| Beta Compact | 0.1.4-beta, protocol 19 | Ordered V5 | Compact | Dual generation |
| Dev V5 Compact | 0.1.5-dev, protocol 20 | Ordered V5 | Compact | Dual generation |
| Dev V6 Compact | 0.1.5-dev, protocol 20 | Relief V6 | Compact | Hybrid delivery |

The first and last rows compare the two complete configurations. Beta Compact controls for the JVM settings. Compare it with Dev V5 Compact to keep the terrain preset constant. Compare the two development rows to see the combined effect of switching preset and delivery policy. No pair isolates the arrival policy alone. A new V5 world represents the generator retained on an existing V5 save, with no old builds, player edits or cache entries carried over.

The V6 client can request a verified full snapshot for a cold center chunk on arrival. Other misses use local generation and server corrections. Automatic center assistance does not apply to V5. In V6 the cave, material and terrain algorithms differ from V5. Changing the mod files does not convert an existing V5 world.

## Build identity

The [0.1.4-beta release](https://github.com/weidakuang/ABTO/releases/tag/v0.1.4-beta) points to commit `9c2d2e9ba3934a6dfc919c63a30e16f9516f54c13be30255bbe321295fac9652`. The local distribution JARs have the published SHA-256 digests. The development distribution is the 0.1.5-dev hybrid pair. Its JAR filenames match earlier development builds, so check the hashes in [artifacts.csv](artifacts.csv).

Each comparison used the corresponding signed client and a dedicated server built from that version's source with the project's local loopback login fixture. The server fixture is a separate binary from the signed distribution. The only main-source difference from its respective checkout was in `ServerRuntime.java` for local login. Chunk generation, proof verification, recovery and client installation remained active. The fixture, account data, world files and raw process logs are excluded. Use the normal signed pair with online authentication and an allowlist to repeat the scenario manually. Login time may differ.

The 0.1.4 Beta release page figures use an Intel server, an M4 client, 1,024 targets per phase and a reconnect with a warm cache. None of those figures are combined with the observations here. This test covers fresh arrivals and teleports. It cannot establish the change in reconnect cost.

## Environment

One AC-powered 10-core Apple M4 with 16 GiB RAM hosted separate client and dedicated server JVMs on macOS 26.6.2. Minecraft Java 26.2, Forge 65.1.3 and AArch64 Temurin 25.0.3+9 ran in every case. A loopback TCP relay counted the game connection in both directions. It imposed no bandwidth cap, latency or packet loss. These measurements do not establish native x64 performance, behavior under congestion or multi-player server capacity.

Both JVMs used `-XX:ActiveProcessorCount=5 -Xms512M`. The client heap limit was `-Xmx2600M` and the server limit was `-Xmx2800M`. The visible processor count does not reserve physical cores. All servers used `-Dabto.server.generationCeiling=4 -Dabto.server.adaptiveGeneration=false`. Startup logs confirmed four generation workers per endpoint, with one server and two client codec workers. This holds the worker ceiling constant for comparison. A normally configured server may instead adapt to tick load.

Stock uses the normal JVM collector and object layout with the shared test flags. Compact adds `-XX:+UseCompactObjectHeaders -XX:+UseParallelGC` to both processes. These two options are evaluated together. No separate contribution for either one is inferred.

Each trial used a new world, game profile and JVM pair. Each round ran every configuration once. See the `order` column in [windows.csv](windows.csv) for chronological order. The seed was 0, render and view distances were 12 chunks and simulation distance was 5. The spectator client used a hidden 640 × 360 window, 60 FPS cap and no pause on focus loss. The development client's built-in monitor kept its normal default. Its frame cost is included.

## Repeat the workload

1. In a disposable Forge test installation set `level-type=abto:ordered_v5` or `level-type=abto:relief_v6` **before** creating the world. Use the designated matching JARs. Set spectator as the default game mode, `minecraft:respawn_radius` to 0 and world spawn to (1048576, 180, 1048576).
2. Build [Timing.java](Timing.java) as a separate client-only Forge observer. Include [mods.toml](mods.toml) under `META-INF/` and [pack.mcmeta](pack.mcmeta) at its root. The observer hides the window, captures a screenshot and closes the test client after all three windows. Exclude this observer from normal gameplay.
3. Run `python3 relay.py --listen 25566 --server 25565 --mbps 0` against a local server on port 25565. Connect to 127.0.0.1:25566. Use the relay's game connection start time for join. Count target availability with the observer after each client tick.
4. At each center, both chunk axes cover `center - 8` through `center + 7`. The first nonempty sample sets the first-target marker. All 256 targets must be present in the same sample to finish the phase. The client may still have meshes to render. The three centers are 65536, 65664 and 65792 on both axes.
5. Wait 0.8 seconds after the join marker and teleport to (1050624, 180, 1050624). Wait 0.8 seconds after that completion and teleport to (1052672, 180, 1052672). Teleport timers start at command submission. Read the observer's `TEST_FIRST` and `TEST_ALL` times and the relay counters on these boundaries. A manual run adds operator timing error.
6. To check the published numbers, run `python3 verify.py` in this directory. It validates all 36 phase observations and recomputes the tables from [windows.csv](windows.csv) without additional Python packages.

## Interpret the numbers

- `first` and `all` use seconds. A run comprises three windows. The main time metric sums those windows. Throughput divides 768 by their total duration. Each summary column takes the median of the three whole-run values. Percent changes compare those medians. Median subtotals can differ from the median total.
- `down` and `up` include the TCP payload in the three windows, with lighting, controls, corrections and neighboring chunks. Decimal MB means 1,000,000 bytes. The observer polls log lines roughly every 15 ms. Byte reads may include traffic just after an event. Game TCP payload excludes IP/TCP headers and external account traffic.
- `session_s` and the final `total_down + total_up` cover the connection through the third completion, **including both pauses**. The difference between session and window traffic is the traffic in those gaps. `installed` counts all resident chunks at the boundary, including neighbors and previously loaded chunks. No per-chunk packet size is inferred.
- `scpu` and `ccpu` are process CPU seconds from `ps` over the windows. Combined CPU is their sum per run. These values are distinct from elapsed time. `srss` and `crss` are peak sampled resident MiB over approximately 250 ms intervals. Brief peaks may be missed.
- `p95` is the render interval in milliseconds at sorted zero-based index `floor(0.95 × frames)` during each phase from first target through completion. The reported value is the median of the three per-run worst phase P95s. This is sensitive to window visibility and the frame cap. It does not represent a pooled frame percentile or server tick time.
- Three rotations are a small sample. Scheduling, thermal drift, JVM compilation and extra visible chunks affect the results. The raw observations support this workload only.

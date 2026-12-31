# Measurement protocol

[Four-way results](README.md) · [Per-phase measurements](trials.csv) · [Server sessions](sessions.csv) · [CPU samples](cpu.csv) · [Server events](server-events.csv) · [Offline verification](verify.py)

The question is how much game traffic, time and CPU each stack needs to deliver the same number of target columns on two hosts. The client opens one connection to a fresh server, moves to another area and reconnects there. Each server configuration gets four independent world directories. The three phases inside a world are related observations.

## Environment

| Component | Setting |
|---|---|
| Game | Minecraft Java 26.2, one spectator per timed server |
| Server | Debian on Intel Core i5-14600KF, x86-64, 20 logical CPUs, Temurin 25.0.5.1, 512 MiB initial and 5 GiB maximum heap |
| Client | Apple M4, ARM64, 10 logical CPUs, 16 GB system memory, Temurin 25.0.3, 2,304 MiB maximum heap |
| Display | Hidden 640 × 360 game window, 60 FPS cap, a separate game directory for every trial |
| World | Seed 0, Overworld, view distance 12, simulation distance 5, spawn radius 0 |
| Transport | Game TCP over the same LAN and SSH forwarding. Benchmark servers bound to loopback only |
| Recording | Client install and network observer, process CPU samples at about 250 ms, server Java Flight Recorder with the profile configuration |
| Scheduling | Both test processes ran with niceness increased by 7. No forced CPU affinity or fixed clocks |

Measurements ran on December 31, 2026 UTC. All sixteen client launches used AC power. A separate play session on the same machines remained active during the study. Its game packets are outside the counters. It can still affect CPU scheduling, memory pressure, rendering and the network. The source data include the starting power state and clock probes. Treat close differences cautiously.

## Server configurations

- **Vanilla** runs the Mojang 26.2 server on its normal libraries, with no mod loader or gameplay mods. All four servers have the same process CPU observer and JFR settings.
- **Forge** runs Forge 65.1.3 with an empty server mods directory. This is the comparable category for earlier runs labeled vanilla in the original Forge experiments.
- **C2ME** runs Fabric Loader 0.19.3 and [C2ME Fabric 0.4.2-alpha.0.79 for 26.2](https://modrinth.com/mod/c2me-fabric/version/AwlLBKzp) at defaults. The Linux server reported AVX2 and a global executor parallelism of 13. Earlier 1,024-target trials reported different parallelism.
- **ABTO** runs the protocol 18 diagnostic implementation of 0.1.3 on Forge 65.1.3. The logged generation thread setting was four on both endpoints, with one server and two client codec threads. The default transfer settings and 64 MiB server cache budget were left in place. No optional F flags were applied. The worker settings across projects refer to different pools.

The client uses Forge 65.1.3 with identical observer classes for every stack. The ABTO client also performs local generation, verification and installation. “Vanilla” describes the server. The three controls use standard terrain. ABTO uses ordered V5, whose decoration rules can change the contents and costs of a chunk. The same coordinates do not guarantee identical terrain or equal computation.

All timed sessions use disposable test identities in an isolated fixture. The timings exclude retail account authentication. The diagnostic binaries and any private identities are excluded from this dataset. Keep authentication and the allowlist enabled on deployed ABTO servers. See [signed release checks](../v18/RELEASE-CHECKS.md).

### Component hashes

| Component | SHA-256 |
|---|---|
| Mojang 26.2 inner server JAR | `183c0499c5f855570ee487dd38e141a53f0121f83a0b07a3bac2d8b6698823e8` |
| C2ME JAR | `aa23a5a117b52ed1fedbfdd78ced41ac9ddb847c9e4e354c9554048a159f9be3` |
| Fabric Loader | `73eed8c34bbad0320a2a3cba5346351e822f74f82b3f3c060574068474132958` |
| ABTO instrumented server | `f59367a5b3fccd3ab3cd187ba992899d6fa1d3c8f7aed0aa3c344e6cbda2b591` |
| ABTO instrumented client | `1d43098b01864065e401462a1d127b3324a87a68ba76993de3bdd6e9e1643fed` |
| Control observer | `0561afb6c84c90cb38482f9dd8d493e84b58eef6a1f512069b344f06a5877ec7` |
| Server CPU recorder | `ecf80cd8689fbe2ca1a308ec6c2fccb1458aec5cffeb22010f94cb3a0d233583` |

These hashes identify the test files. For downloads use the [signed release checksums](../v18/RELEASE-CHECKS.md#files-and-integrity).

## Workload

Start a new server JVM and world for each row of the following schedule. Read across each block from left to right. Each stack occupies each position once. We added block 4 after the first three blocks to complete this rotation. The order of preceding stacks is not fully balanced.

| Block | First | Second | Third | Fourth |
|---|---|---|---|---|
| 1 | Vanilla | ABTO | C2ME | Forge |
| 2 | C2ME | Forge | ABTO | Vanilla |
| 3 | Forge | C2ME | Vanilla | ABTO |
| 4 | ABTO | Vanilla | Forge | C2ME |

1. **Join.** Start the clock at connection after the title screen is ready. Target a 16 × 16 square centered at chunk (65536, 65536), from 65528 through 65543 on each axis. The server had already booted and loaded its ordinary spawn area. Each test sets the spectator spawn at block X and Z 1048576 before connecting.
2. **Teleport.** After full target installation, check the online list, wait two seconds, reset the observer and issue a console teleport to (1050624, 180, 1050624). The target center shifts to chunk (65664, 65664), 128 chunks along each axis. Timing includes dispatch and the server handling the command. In-flight packets from the first area can arrive after the reset.
3. **Reconnect.** Check the online list and wait two seconds. Disconnect, wait about 2.4 seconds, then reset counters and reconnect to the second square. The deliberate disconnected interval is outside the timing window. Both JVMs, the world and the game directory remain in place. A warm world does not imply a verified cache hit.
4. Check the online list once more, close the client and stop the dedicated server. Each run must finish all three target squares. Retain cancellation, correction, recovery and warning counts when reported by the corresponding counter.

A continuous flight, a remote Internet connection, an edited world, gameplay with multiple active players and a clean server restart are different workloads. This experiment cannot estimate savings in those settings.

## What the files count

- **Target time** starts at the phase boundary. First is the first target column installed, nearby is all 49 columns of the centered 7 × 7, and all is completion of the 256 target positions. On join and reconnect, `visible_ms` records the first callback with the loading screen gone, a player in the world and the player’s current chunk available. The teleport timer runs in an already visible world. Installation does not measure completion of mesh uploads or the first fully rendered frame. Each world covers two target squares, with a second visit to the teleport destination.
- **Traffic** counts the game TCP stream in both directions until target completion. Login, control messages, other game packets and traffic outside the target square stay in the totals. TCP/IP headers, SSH framing and retransmission overhead are excluded. The first and nearby byte counters are cumulative. Columns ending in `_up_B` count the upload component. Subtract it to recover downloads at either boundary. Extra counts distinct installed positions outside the target within 64 chunks of the phase center on each axis. An incoming native full packet can precede installation. ABTO corrections and complete recovery snapshots use a separate path from native full packets.
- **CPU** is process time on each endpoint. The client observer records the boundary wall clock and monotonic elapsed time. For each run take six SSH clock probes on either side, keep the shortest round trip per side, then average the two offset estimates. Subtract that offset from server timestamps. Export each trial relative to the rounded client start and remove each counter's initial value. Interpolate the adjacent samples to both boundaries. Clock uncertainty and 250 ms sampling matter most in short phases. CPU share divides CPU seconds by elapsed seconds and the endpoint's logical CPU count. Combined CPU is the sum of the two processes, even though the processors differ.
- **Frame times** use in-world callbacks with the loading UI excluded. The observer sorts the intervals and selects zero-based indexes `floor(n × 0.50)` and `floor(n × 0.95)`. Tables report the median of each run's P95. Few frames are visible during fast reconnects. A frame P95 and a server tick statistic measure different things.
- **Server GC and tick samples** use JFR. GC pause intervals are clipped to their intersection with the phase. The peak sampled rolling mean tick time comes from the game's periodic ServerTickTime event. It can include work from before a short phase and cannot describe individual tick stalls. A missing tick sample leaves the metric blank.
- **ABTO counters** use JFR event times. The full-session totals in `sessions.csv` include work after a target cutoff. Initial corrections include lighting and metadata. A cache hit, an initial correction, a mismatch, an ABTO full recovery and a native full packet have separate counters. The `accepted` column counts `abto.Transfer` events with result `strict_match`. Corrections, cache events, mismatches and recoveries come from `abto.Pipeline`. A zero mismatch count is limited to this trace. No new byte-for-byte snapshot audit was performed in this study.

The [window sums](windows.csv) add the three timed intervals within the same world. They exclude the idle gaps, boot and teardown. Each row covers 768 target visits and 512 distinct target positions. The [summary](summary.csv) gives a range and median across worlds for each phase. In [comparisons](comparisons.csv), `change_pct` compares the two medians and `lower_blocks` counts same-block pairs in which the ABTO value was lower. A zero reference leaves the percentage blank. A lower value is favorable for time and bytes, while higher throughput is favorable.

## Check the data

Run `python3 -B benchmarks/four-way/verify.py` with Python 3.10 or later. The script checks trial order, target and packet boundaries, timing and CPU sample coverage, then regenerates the derived CSV files in memory and compares them with the published files and checksums. The optional `--write` flag rebuilds those files after an input change. Run `report.py` to check the figure and detailed tables. Use `archive.py` in the same directory for the older comparisons.

The offline check requires no Minecraft files or network. The logs have been reduced to relative counters. Repeating the workload requires equivalent event instrumentation and independently installed game files. Keep model, seed, generator, loader, process priority and background load with any new results.

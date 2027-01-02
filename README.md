# ABTO 0.2.1

ABTO reduces the amount of terrain data sent to Minecraft Java players. The client generates nearby terrain while the dedicated server computes the authoritative world. The server verifies each prediction and sends the changes, including edits and lighting. The client installs the result only after verification.

**Minecraft Java 26.2 · Forge 65.1.3 · Java 25 · Protocol 20**

[Client JAR](https://github.com/weidakuang/ABTO/releases/download/v0.2.1/ABTO-client-0.2.1.jar) · [Server JAR](https://github.com/weidakuang/ABTO/releases/download/v0.2.1/ABTO-server-0.2.1.jar) · [Combined ZIP](https://github.com/weidakuang/ABTO/releases/download/v0.2.1/ABTO-0.2.1.zip) · [SHA256SUMS](https://github.com/weidakuang/ABTO/releases/download/v0.2.1/SHA256SUMS) · [Release notes](docs/releases/v0.2.1.md)

## Get started

1. Stop both ends. Back up the world and `config/abto/`. Remove the previous ABTO JARs. Protocol 19 clients and servers cannot connect to protocol 20.
2. Install only `ABTO-client-0.2.1.jar` in the player's `mods/` and only `ABTO-server-0.2.1.jar` in the dedicated server's `mods/`.
3. Use a full JDK 25 on the server. Keep `online-mode=true` and `white-list=true`. Add players with `whitelist add <player>`. The server creates its own identity on first start. Players should verify unexpected key changes with the operator.
4. To try **Relief V6**, choose a new `level-name` and set `level-type=abto:relief_v6` before creating the world. **Existing Ordered V5 worlds stay on V5.** To start another V5 world, use `abto:ordered_v5`. The same seed gives different terrain in V6.

[Installation, upgrades and trust](docs/setup.md) · [Mods and data packs](docs/mod-compatibility.md) · [Security](SECURITY.md)

## Changes in 0.2.1

- **Fast flight.** On Relief V6, the server reserves capacity for ready chunks while the player moves. The client can skip unnecessary disk probes in its private prediction world. Verification remains mandatory.
- **Complete recovery.** Compatible peers negotiate a smaller, self-contained full-chunk format. Older protocol 20 peers can still use the previous encoding. A fresh proof is required before installation.
- **Generation and saving.** The generator avoids redundant tests in overlapping vanilla ore veins. The server can save a uniform block section without expanding all 4,096 cells. Worker defaults stay unchanged.

Use **F8** to toggle the client performance monitor. See [flight, recovery and rollback](docs/flight-0.2.1.md) and [hybrid delivery and JVM settings](docs/v20-fusion.md).

## Benchmarks

[Benchmark PDF](https://github.com/weidakuang/ABTO/releases/download/v0.2.1/ABTO-0.2.1-benchmarks.pdf) · [Trial CSV](https://github.com/weidakuang/ABTO/releases/download/v0.2.1/ABTO-0.2.1-trials.csv) · [Offline benchmark kit](https://github.com/weidakuang/ABTO/releases/download/v0.2.1/ABTO-0.2.1-benchmarks.zip)

### What the tests measured

- **Full packets.** In 3,072 paired observations, the average payload fell from 4,090.15 to 3,835.77 bytes (6.22%). This saving applies to full recovery packets. Each ordinary flight in the delivery comparison sent only one such packet.
- **Flight.** In the final two pairs on one M4, the candidate delivered 97.47 new target chunks/s versus 90.79 for the previous compact development build. Median target wait P95 fell from 904 to 552 ms. Total game traffic rose 2.47% and combined CPU time rose 4.39%. In the earlier three-pair rotation, target wait P95 was roughly flat (+0.57%). The results vary across runs.
- **Server cadence.** One spectator crossed 8,192 blocks in 68.875 seconds of flight, including stops. The server delivered about 20 ticks/s on average. The slowest 10 seconds averaged 19.4 TPS and the slowest second contained 14 ticks. Two gaps over 100 ms overlapped server garbage collection.
- **Checks.** All 22 short flights in the delivery study completed without a recorded strict mismatch or failed candidate. Finite tests do not establish correctness for every world, mod set or workload.

[Release checks](benchmarks/v21-release/README.md) · [Delivery results](benchmarks/v21-delivery/README.md) · [Full packets](benchmarks/v21-full/README.md) · [Server TPS](benchmarks/v21-tps/README.md) · [Early comparison with 0.2.0](benchmarks/v21-flight/README.md)

## Previous 0.2.0 measurements

[Benchmark PDF](https://github.com/weidakuang/ABTO/releases/download/v0.2.0/ABTO-0.2.0-benchmarks.pdf) · [Full comparison with 0.1.4 Beta](benchmarks/v20-release/README.md) · [Method](benchmarks/v20-release/METHOD.md) · [Raw measurements](benchmarks/v20-release/windows.csv) · [Release checks](benchmarks/v20-release/RELEASE-CHECKS.md) · [Download the data and scripts](https://github.com/weidakuang/ABTO/releases/download/v0.2.0/ABTO-0.2.0-benchmarks.zip)

One Apple M4 ran separate client and server processes. Each session covered 768 target chunks across a join and two distant teleports. Each row gives the median of three runs. The release candidate was recorded as `0.1.5-dev`. All 751 Java class files in the signed pair match the final 0.2.0 pair byte for byte.

| Build and profile | Join first | All targets | Targets/s | Load traffic | Session traffic | Combined CPU | Worst phase P95 frame interval |
|---|---:|---:|---:|---:|---:|---:|---:|
| 0.1.4 Beta · V5 | 3.810 s | 23.211 s | 33.1 | 1.328 MB | 1.413 MB | 183.08 s | 26.17 ms |
| 0.1.4 Beta · V5 Compact | 3.528 s | 21.097 s | 36.4 | 1.313 MB | 1.405 MB | 161.10 s | 26.11 ms |
| 0.2.0 candidate · V5 Compact | 3.714 s | 19.782 s | 38.8 | 1.281 MB | 1.386 MB | 152.23 s | 27.88 ms |
| 0.2.0 candidate · V6 hybrid Compact | 3.051 s | 14.038 s | 54.7 | 1.262 MB | 1.483 MB | 108.44 s | 32.79 ms |

**V6 Compact vs 0.1.4 Beta V5** took 39.52% less loading time and 40.77% fewer combined CPU seconds. Bidirectional game TCP payload fell 4.96% during loading. Including both 0.8 s pauses, session traffic rose 5.00%. The worst phase P95 frame interval rose 25.30%. Compact adds `-XX:+UseCompactObjectHeaders -XX:+UseParallelGC` to both JVMs. All profiles fixed the server at four generation workers. The comparison changes terrain, delivery and JVM settings together.

**Keeping V5** with both builds on Compact yielded 6.65% higher median throughput. The newer build finished sooner in one of three paired rounds. The sample does not establish a consistent speedup for existing saves.

### Historical comparison with C2ME

The [delivery study](benchmarks/v20-fusion/README.md) used the normal JVM collector. On unshaped loopback, V6 hybrid delivered **48.0 targets/s at 1.260 MB** versus **53.9 targets/s at 5.245 MB** for C2ME with standard terrain. Hybrid used 76.0% less loading traffic and took 16.009 s versus 14.242 s. Combined CPU time was higher for hybrid. At 2 Mbps per direction, hybrid delivered 40.9 targets/s. C2ME recorded 11.9 targets/s in a single limited run.

The delivery tests used signed clients and separate local server builds for loopback login. They measure client installation, excluding final rendering. They cannot establish native x64 speed, performance on a live network or sustained multiplayer capacity.

[Benchmark archive](benchmarks/README.md) · [Protocol 20 recovery costs](benchmarks/v20/README.md) · [V5 and V6 experiments](benchmarks/v20-speed/README.md) · [0.1.4 two-host study](benchmarks/v19/README.md) · [Historical Vanilla, Forge, C2ME and ABTO comparison](benchmarks/four-way/README.md)

## Before hosting

Both generators share the world seed with authorized clients. Assume players can inspect the client, reproduce the protocol or build a compatible server. Signing and obfuscation cannot guarantee protection against manual or AI-assisted reverse engineering. Protect the server identity and its backups.

Third-party mods and data packs can change terrain and recovery traffic. A different generator in any dimension can select native Minecraft delivery for the connection. Verify your specific mod pack and back up saves before upgrading.

## How ABTO builds on C2ME

ABTO adapts parts of the scheduler and world generation optimizations from [RelativityMC’s C2ME](https://github.com/RelativityMC/C2ME-fabric/tree/276cf8d17fb7801023c23ee0cecdab29fce2877e) for Forge. These include chunk priorities, noise sampling, density function compilation and surface rules. ABTO adds two-sided generation, difference transfer and server authorization. [Attribution and licenses](THIRD_PARTY.md)

## Build and verify

Use JDK 25 to build from source. Python 3 can recompute the benchmark tables from the recorded data.

```sh
./gradlew verify dist :core:testObfuscated
python3 -B benchmarks/v21-delivery/verify.py
python3 -B benchmarks/v21-full/verify.py
python3 -B benchmarks/v21-flight/verify.py
python3 -B benchmarks/v21-tps/stats.py
python3 -B benchmarks/v20-release/verify.py
python3 -B benchmarks/v20-fusion/verify.py
```

[Contribute a test](CONTRIBUTING.md) · [Report an issue](https://github.com/weidakuang/ABTO/issues)

## License and credits

Original ABTO material is source-available under a [custom MITNC-1.0 license with a noncommercial condition](LICENSE). Eligible users may use, modify and redistribute the work for noncommercial purposes subject to the license, including the exclusions in Section 2. Commercial use requires separate written permission. Section 2 excludes Anthropic and the related parties and systems defined there. Independent users may choose their own tools for non-Anthropic purposes, subject to the noncommercial condition.

Thanks to C2ME for work on scheduling and world generation and to Jimfs for its in-memory filesystem. [Third-party licenses](THIRD_PARTY.md) apply separately.

ABTO is an independent community project. It is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.

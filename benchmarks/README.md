# ABTO benchmark archive

**0.2.1** · [Release evidence](v21-release/README.md) · [TPS and GC](v21-tps/README.md) · [Full chunk codec](v21-full/README.md) · [Flight and generation](v21-flight/README.md) · [Delivery comparison](v21-delivery/README.md)

**0.2.0** · [Benchmark PDF](https://github.com/weidakuang/ABTO/releases/download/v0.2.0/ABTO-0.2.0-benchmarks.pdf) · [Comparison with 0.1.4 Beta](v20-release/README.md) · [Test conditions and reproduction](v20-release/METHOD.md) · [36 phase measurements](v20-release/windows.csv) · [Recalculate](v20-release/verify.py) · [Release checks](v20-release/RELEASE-CHECKS.md)

The 0.2.0 comparison uses the last hybrid build labeled `0.1.5-dev`. The earlier reports below describe separate experiments with different generators, delivery policies and JVM settings. Use comparisons within each report. The Compact, C2ME and two-machine results came from different runs.

**0.1.5-dev hybrid build** · [Hybrid, dual, full and C2ME](v20-fusion/README.md) · [Method](v20-fusion/METHOD.md) · [Raw delivery data](v20-fusion/delivery.csv) · [Recompute](v20-fusion/verify.py)

**0.1.5-dev speed build** · [C2ME and ABTO V5/V6](v20-speed/README.md) · [Method](v20-speed/METHOD.md) · [Delivery](v20-speed/delivery.csv) · [Dedicated server](v20-speed/generation.csv)

**0.1.5 development** · [Protocol 20 delivery and recovery](v20/README.md) · [Method](v20/METHOD.md)

**0.1.4 Beta** · [Protocol 19 results](v19/README.md) · [Methods](v19/METHOD.md) · [39 measurement windows](v19/trials.csv) · [Lighting](v19/lighting/README.md) · [Release checks](v19/RELEASE-CHECKS.md)

**Vanilla, Forge, C2ME and ABTO** · [Overview](four-way/README.md) · [Full tables](four-way/TABLES.md) · [Method](four-way/METHOD.md) · [48 measurements](four-way/measured.csv) · [75 historical runs](four-way/HISTORY.md)

The four-way study uses 256 target positions per phase and four independent worlds per server. The earlier studies used different target sizes and settings. Historical files labeled `vanilla` in the original two-host trial used Forge without ABTO. The new Vanilla group runs the Mojang server without a mod loader.

**0.1.3 Beta** · [Traffic](v18/TRAFFIC.md) · [Nine confirmation runs](v18/rotation.csv) · [Full methods and evidence](v18/README.md) · [Release checks](v18/RELEASE-CHECKS.md) · [Earlier reconnect test](v18/reconnect.csv)

**0.1.2 Beta** · [Traffic breakdown](v16/TRAFFIC.md) · [12 traffic trials](v16/traffic.csv) · [Protocol 16 performance and audit](v16/README.md) · [PDF](https://github.com/weidakuang/ABTO/releases/download/v0.1.2-beta/ABTO-0.1.2-beta-traffic.pdf)

[Project home](../README.md) · [C2ME comparison](c2me/README.md) · [Protocol 15 study](v15/README.md) · [Reproduction](REPRODUCE.md)

## Earlier x64 server and ARM64 client experiment

December 31, 2026 · 0.1.60-dev · Minecraft Java 26.2 · Forge 65.1.3

| Median of three | First | Player visible | 7×7 | All installed | Targets per second |
|---|---:|---:|---:|---:|---:|
| Forge singleplayer | 7.52 s | 7.55 s | 8.78 s | 35.46 s | 28.88 |
| Forge multiplayer | 6.15 s | 6.21 s | 6.88 s | 22.00 s | 46.55 |
| ABTO V5 | 4.75 s | 4.77 s | 5.78 s | 18.29 s | 55.98 |

| Median of three | Forge multiplayer | ABTO V5 |
|---|---:|---:|
| Download | 6,401,367 B | 1,561,109 B |
| Upload | 3,073 B | 466,388 B |
| Total game TCP payload | 6,404,390 B | 2,027,497 B |
| Server CPU | 83.46 s | 66.88 s |
| Client CPU | 24.69 s | 95.72 s |
| Mean server CPU share | 18.97% | 18.50% |
| Mean client CPU share | 12.02% | 52.40% |

The server ran Debian 13 on an i5-14600KF (14 cores, 20 threads) with native amd64 Temurin 25.0.5.1. A 10-core M4 with ARM64 Temurin 25.0.3 ran the client and singleplayer trials on battery power. Each new world used seed 0, center (65536, 65536), view 22 and simulation distance 5. Multiplayer used two computers. Singleplayer used one. V5 decoration differs from vanilla.

Client timing starts at connection or world open and ends after installation. Traffic covers game TCP payload including login, excluding SSH encapsulation, headers and retransmits. Each JVM sampled CPU around every 250 ms. Clock offsets used the lowest-latency observation of five probes before and after each run. Interpolation aligned the two hosts with client JFR events.

Four server generation workers and five client workers were observed. The main ABTO runs took 16.10 to 18.41 seconds. A separate six-worker trial took 17.46 seconds and 70.82 server CPU seconds. Of 4,445 server generation stack samples, 36.5% involved decoration and 32.0% involved column fill. These samples do not predict the savings available from a change.

[Trial rows](x64-arm64/trials.csv) · [Timing events](x64-arm64/metrics.json) · [Snapshot pairs](x64-arm64/audit/equality.tsv) · [Independent sessions](x64-arm64/audit/arm-compare.json)

The nine timed trials cover three new worlds each for Forge singleplayer, Forge multiplayer and ABTO V5. The client used an Apple M4 on battery and the dedicated server used an i5-14600KF running Debian. Both multiplayer groups used SSH forwarding. Seed 0, distance 22, simulation distance 5, target 32×32 centered on chunk (65536, 65536). V5 decoration differs from vanilla. Times end when all target chunks are installed.

Bidirectional game payload fell from 6,404,390 to 2,027,497 bytes including login traffic and excluding SSH and network headers. Server CPU time fell 19.87% while client CPU time rose to 3.88× the Forge multiplayer figure. The single six-worker trial and snapshot audit are excluded from the medians. A separate audit matched all 2,048 same-session snapshot pairs from 1,024 distinct coordinates checked twice. Results are limited to this sample. Across independent runs, all initial chunks matched, while 139 chunks differed after simulation progressed.

Run `python3 benchmarks/verify.py` from the repository root to verify recorded results. This check reads the published measurements and hashes. It does not launch Minecraft or reproduce the live test.

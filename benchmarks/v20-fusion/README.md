# ABTO 0.1.5-dev hybrid delivery

The hybrid client asks for a verified full snapshot of at most one uncached center chunk when entering a Relief V6 world or jumping to a disjoint view. Other misses use local generation and server corrections. Cache proofs, authority, recovery and the protocol version are unchanged. V5 retains its previous behavior.

## Findings

- On **unshaped loopback**, Hybrid delivered 48.0 target chunks/s, compared with 50.7 for the previous dual build and 59.4 for full delivery. Its traffic was 71.6% lower than Full and 1.2% higher than Dual. The median first target after the first teleport took 1.21 s versus 2.01 s with Dual. Initial join took 3.24 s versus 3.06 s.
- At **2 Mbps per direction**, Hybrid delivered 40.9 targets/s. Throughput was 16.3% higher than Full and 6.1% lower than Dual. Traffic was 70.0% lower than Full and 3.7% higher than Dual. C2ME has only one rate-limited run.
- Hybrid's unshaped **combined CPU time** was 63.6% higher than Full. The worst phase P95 frame interval was 43.35 ms for Hybrid and 29.16 ms for Full. Saving bandwidth continues to consume client CPU. These data do not establish a stable speed lead on a fast network.

The optional Compact JVM profile delivered 51.8 targets/s with 1.236 MB in a separate unshaped series. The Window profile had a wide spread. Neither experiment establishes a sustained advantage over full delivery. The runtime settings for normal play remain unchanged.

## Reading the numbers

One 10-core Apple M4 hosted the server and one client in separate JVMs. A fresh join and two disjoint teleports each waited for a 16 × 16 target area in the client cache. Targets/s equals 768 divided by the median sum of these three windows. Each window includes all bidirectional game TCP payload, including extra chunks and lighting. Session values include the two pauses. Rendering can continue after the client has all targets.

All three ABTO modes use the same V6 terrain. C2ME uses standard terrain. The same seed produces different worlds. The server worker limits were fixed at four for this comparison. Production defaults use adaptive scheduling. The small sample and shared CPU limit generalization to physical networks, native x64 hardware and sustained multiplayer workloads.

[Method and test settings](METHOD.md) · [Ordered delivery samples](delivery.csv) · [Extra profiles](profiles.csv) · [Server samples](generation.csv) · [Recompute tables](verify.py) · [Build hashes](builds.csv)

## Unshaped loopback

| Mode | Runs | 768 targets, s | Range, s | Targets/s | Down, MB | Up, MB | Total, MB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Dual | 3 | 15.141 | 14.452–16.229 | 50.7 | 1.132 | 0.113 | 1.245 |
| Full | 3 | 12.939 | 11.847–13.625 | 59.4 | 4.368 | 0.079 | 4.443 |
| Hybrid | 3 | 16.009 | 13.499–16.270 | 48.0 | 1.150 | 0.113 | 1.260 |
| C2ME | 3 | 14.242 | 13.184–14.327 | 53.9 | 5.242 | 0.003 | 5.245 |

### First target, whole session and resource use

| Mode | Join, s | TP1, s | TP2, s | Session, s | Session, MB | Server CPU, s | Client CPU, s | CPU sum, s | Worst phase P95, ms | Peak RSS, MiB (S / C) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Dual | 3.061 | 2.006 | 2.157 | 16.842 | 1.391 | 58.05 | 56.15 | 114.20 | 33.76 | 1838 / 1643 |
| Full | 2.665 | 1.851 | 1.311 | 14.624 | 5.676 | 56.63 | 19.62 | 76.25 | 29.16 | 2074 / 1164 |
| Hybrid | 3.242 | 1.207 | 1.904 | 17.685 | 1.443 | 65.61 | 59.12 | 124.73 | 43.35 | 1803 / 1499 |
| C2ME | 1.990 | 0.857 | 0.775 | 15.920 | 6.270 | 82.70 | 15.08 | 97.78 | 22.69 | 1386 / 1146 |

### Hybrid relative to each control

| Control | Targets/s | Window time | Window bytes | Session bytes | Server CPU | Client CPU | Total CPU |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Dual | -5.42% | +5.73% | +1.23% | +3.74% | +13.02% | +5.29% | +9.22% |
| Full | -19.18% | +23.73% | -71.64% | -74.58% | +15.86% | +201.33% | +63.58% |
| C2ME | -11.04% | +12.41% | -75.98% | -76.99% | -20.67% | +292.04% | +27.56% |

## 2 Mbps per direction

| Mode | Runs | 768 targets, s | Range, s | Targets/s | Down, MB | Up, MB | Total, MB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Dual | 3 | 17.655 | 16.722–17.726 | 43.5 | 1.206 | 0.124 | 1.330 |
| Full | 3 | 21.870 | 21.498–22.337 | 35.1 | 4.470 | 0.121 | 4.592 |
| Hybrid | 3 | 18.800 | 18.047–19.308 | 40.9 | 1.250 | 0.129 | 1.378 |
| C2ME | 1 | 64.483 | — | 11.9 | 7.794 | 0.014 | 7.808 |

### First target, whole session and resource use

| Mode | Join, s | TP1, s | TP2, s | Session, s | Session, MB | Server CPU, s | Client CPU, s | CPU sum, s | Worst phase P95, ms | Peak RSS, MiB (S / C) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Dual | 3.678 | 2.408 | 2.034 | 19.409 | 1.529 | 69.71 | 64.59 | 135.60 | 32.97 | 2150 / 1656 |
| Full | 3.254 | 1.300 | 1.072 | 23.557 | 5.007 | 59.22 | 21.84 | 79.98 | 21.84 | 1968 / 1191 |
| Hybrid | 3.822 | 1.834 | 1.628 | 20.528 | 1.594 | 74.59 | 67.64 | 142.23 | 27.25 | 1990 / 1683 |
| C2ME | 2.031 | 0.610 | 0.618 | 66.147 | 8.002 | 128.40 | 29.32 | 157.72 | 37.71 | 1402 / 1136 |

### Hybrid relative to each control

| Control | Targets/s | Window time | Window bytes | Session bytes | Server CPU | Client CPU | Total CPU |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Dual | -6.09% | +6.49% | +3.65% | +4.23% | +7.00% | +4.72% | +4.89% |
| Full | +16.33% | -14.04% | -69.98% | -68.16% | +25.95% | +209.71% | +77.83% |
| C2ME | +242.99% | -70.85% | -82.35% | -80.08% | -41.91% | +130.70% | -9.82% |

## Additional unshaped profiles

These exploratory tests ran separately after the main rotation. The Hybrid and Full rows in this table are one later repeat each. Use the main rotation for the default comparison. The profiles change multiple settings together. See [method](METHOD.md) for the JVM arguments.

| Profile | Runs | 768 targets, s | Range, s | Targets/s | Total, MB | Join, s | TP1, s | TP2, s | Server CPU, s | Client CPU, s | Worst phase P95, ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Hybrid | 1 | 16.970 | — | 45.3 | 1.257 | 3.437 | 2.290 | 2.070 | 71.27 | 62.44 | 36.60 |
| Full | 1 | 13.660 | — | 56.2 | 4.548 | 2.797 | 1.930 | 1.353 | 60.01 | 23.65 | 37.12 |
| Window | 3 | 17.368 | 12.913–17.484 | 44.2 | 1.315 | 3.540 | 1.647 | 1.540 | 72.59 | 61.24 | 40.17 |
| Compact | 3 | 14.824 | 12.857–15.143 | 51.8 | 1.236 | 2.950 | 1.361 | 1.521 | 60.39 | 52.32 | 39.59 |

## Dedicated server generation

One sequence per build. Both modes of the previous build use the same server JAR. The client delivery setting has no effect on this workload.

| Build | 768 targets, s | Targets/s | Server CPU, s | Peak RSS, MiB |
| --- | ---: | ---: | ---: | ---: |
| Hybrid | 7.156 | 107.3 | 28.58 | 1525 |
| Previous V6 | 7.214 | 106.5 | 28.25 | 1432 |
| C2ME | 8.455 | 90.8 | 51.58 | 1099 |

## Isolated terrain sampling

The median over ten alternating pairs on 768 tiles was 13.185 ms with the scalar sampler and 3.574 ms with the tile sampler (-72.90% elapsed time). Only soil and cave intervals are timed. Actual delivery also includes decorations, structures, lighting, proof exchange and installation.

## Compatibility and correctness

- The [core and integration checks](integration.txt) cover the normal and obfuscated build, an external Forge block, an independent data pack, native delivery in a mixed dimension setup, two concurrent clients with different modes in the same area and two hybrid clients traveling to disjoint areas. Both pairs completed all three windows. The external block test is a small compatibility probe. It does not validate every terrain overhaul.
- [Mixed V6 builds](compatibility.csv) completed the 768 targets in both directions on protocol 20. The hybrid client with the previous server installed 1461 chunks across the recorded session, including 3 verified full snapshots. This count includes neighbors and post-measurement traffic. Pair the matching client and server in normal use.
- [Forge tests](checks.txt) include 18 authority comparisons, independent reconstruction, ready-queue selection, exact and stale cache entries, invalid proofs, full correction and ordered post-snapshot changes. The V6 digest matched the reference and previous build at 768 sampled positions. The V5 digest matched the preceding V5 sample.
- [Sampler checks](architectures.txt) matched across AArch64 and translated x86_64 JVMs at 327,680 columns. [Raw timing samples](sampling.csv) refer only to the terrain sampler.

The source and JARs are development artifacts. Use a backup and verify the matching pair against the included manifest.

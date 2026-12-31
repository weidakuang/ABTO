# ABTO 0.1.2 Beta · Protocol 16 benchmark

[Traffic report](TRAFFIC.md) · [Traffic CSV](traffic.csv) · [All trials](trials.csv) · [Example CPU samples](samples/r62c-4-server.csv) · [Release](https://github.com/weidakuang/ABTO/releases/tag/v0.1.2-beta)

On one Apple M4, median TCP payload fell **7.17%**, time to first chunk fell **6.69%**, time to install all 1,024 targets fell **5.99%**, and combined CPU time fell **3.07%** from protocol 15. Each of those four metrics improved in all three paired comparisons. The separate historical Forge traffic reference gives a **75.47%** reduction.

We timed the 0.1.2-dev diagnostic implementation. Its generation and synchronization Java sources match the signed beta. The signed packages received separate launch and connection checks. Online authentication, native x64 servers, concurrent players and WAN connections have yet to be timed with this version.

## What changed

- Prioritize already queued work for the player chunk as soon as the server reads the saved position. Select from verified offers and skip building full packets that strict mode would discard. Preserve Forge tracking notifications.
- Reuse the stationary request order, stop scanning at 256 missing positions and encode consecutive positions as runs when smaller. Reuse the verified baseline and coordinates for corrections. Keep TLS, fresh challenges, final digest checks, HMACs and server authorization.
- Freeze initial chunk data directly. Reuse permitted biome lookups during decoration, simplify ore visit tracking and select the four closest aquifer centers while preserving tie order. Keep general fallbacks for unsupported coordinates and factories. V5 terrain rules and the seed are unchanged.

## Time and data

| Three-run medians | 0.1.1-dev | 0.1.2 diagnostic | Change | Lower in |
|---|---:|---:|---:|---:|
| First target, s | 8.165 | 7.619 | -6.69% | 3/3 |
| Player chunk visible, s | 8.215 | 7.638 | -7.02% | 3/3 |
| Nearby 7×7 ready, s | 11.244 | 10.086 | -10.30% | 3/3 |
| First to last target, s | 24.303 | 22.893 | -5.80% | 2/3 |
| All 1,024 installed, s | 32.455 | 30.512 | -5.99% | 3/3 |
| Visible frame interval P95, ms | 19.36 | 18.61 | -3.86% | 2/3 |

| Three-run medians | 0.1.1-dev | 0.1.2 diagnostic | Change | Lower in |
|---|---:|---:|---:|---:|
| Download, B | 1,419,195 | 1,342,553 | -5.40% | 3/3 |
| Upload, B | 279,151 | 230,142 | -17.56% | 3/3 |
| **Combined, B** | 1,694,175 | 1,572,695 | -7.17% | 3/3 |
| Through first chunk, B | 84,161 | 85,480 | +1.57% | 1/3 |
| After first chunk, B | 1,610,557 | 1,490,881 | -7.43% | 3/3 |
| B per installed chunk including extras | 1,578.91 | 1,464.01 | -7.28% | 3/3 |
| Mean rate, Mbit/s | 0.4222 | 0.4123 | -2.33% | 2/3 |

Each row has its own median. The last column counts paired comparisons in which protocol 16 had a lower value. First chunk time ranged from 8.15 to 8.53 s on protocol 15 and 7.38 to 7.73 s on protocol 16. The corresponding all-target ranges were 31.44 to 32.95 s and 29.54 to 30.84 s. See [definitions and all traffic rows](TRAFFIC.md).

## CPU cost on both sides

| Three-run medians | 0.1.1-dev | 0.1.2 diagnostic | Change | Lower in |
|---|---:|---:|---:|---:|
| Server CPU s | 100.38 | 96.95 | -3.42% | 3/3 |
| Client CPU s | 113.90 | 110.27 | -3.19% | 2/3 |
| **Combined CPU s** | 213.78 | 207.23 | -3.07% | 3/3 |
| Server generation workers, CPU s | 33.35 | 31.99 | -4.08% | 3/3 |
| Server codecs, CPU s | 3.45 | 3.38 | -2.06% | 3/3 |
| Server through first chunk, CPU s | 22.26 | 21.76 | -2.23% | 3/3 |
| Client through first chunk, CPU s | 25.32 | 23.78 | -6.09% | 3/3 |
| Combined through first chunk, CPU s | 47.45 | 45.54 | -4.03% | 3/3 |
| Combined CPU ms per installed chunk | 198.50 | 193.02 | -2.76% | 3/3 |
| Server, % of host CPU | 30.78 | 31.78 | +3.25% | 1/3 |
| Client, % of host CPU | 35.46 | 36.31 | +2.40% | 0/3 |
| Combined, % of host CPU | 66.19 | 67.92 | +2.62% | 1/3 |
| Server from startup to final sample, CPU s | 155.84 | 153.86 | -1.27% | 3/3 |
| Client from startup to final sample, CPU s | 162.59 | 155.90 | -4.11% | 2/3 |
| Combined from startup to final sample, CPU s | 318.42 | 309.76 | -2.72% | 3/3 |
| Combined outside the loading window, CPU s | 104.02 | 102.08 | -1.86% | 2/3 |

The client used 0.32 more CPU seconds in the first pair. Combined CPU time during loading fell in all three pairs, while average CPU utilization rose by 1.73 percentage points. We also summed the last cumulative CPU sample from each JVM, covering startup and part of shutdown. This total fell 2.72%. The final unsampled tail may be missing. No extra JIT thresholds were applied. These samples cannot rule out shifts in cost under other workloads.

CPU seconds sum thread execution time, including compilation and garbage collection. Worker and codec counters are subsets. Host share is CPU seconds divided by elapsed seconds and ten logical processors. Percentage changes use unrounded medians. Add CPU times within each trial before computing the combined median.

## Memory and pauses

| Three-run medians | Protocol 15 | Protocol 16 | Change |
|---|---:|---:|---:|
| Estimated cumulative allocations, both JVMs | 19.747 GB | 19.419 GB | -1.66% |
| Server GC pauses | 430.33 ms | 431.72 ms | +0.32% |
| Client GC pauses | 397.01 ms | 346.73 ms | -12.66% |
| Sum of GC pauses | 793.74 ms | 758.58 ms | -4.43% |
| Largest used heap seen at server GC | 943.72 MB | 947.24 MB | +0.37% |
| Largest used heap seen at client GC | 1,147.25 MB | 1,148.40 MB | +0.10% |

[Recorded counters](pressure.csv) cover allocation sample weights, completed GC events and used heap at collection boundaries. Pauses on different JVMs may overlap. We did not measure resident memory, native memory peaks or energy. To analyze same-host recordings, run `java tools/LoadMemory.java TRIAL DIRECTORY START_NS END_NS` with Unix epoch nanoseconds and a directory containing `server.jfr` and `client.jfr`.

## Six timed runs in order

All timing and CPU columns are in seconds. Extras count installed chunks outside the target.

| Pair | Protocol | First | Visible | 7×7 | All | Bytes | Server CPU | Client CPU | Sum | Sum through last sample | Extras |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 4 | 15 | 8.528 | 8.543 | 11.655 | 31.441 | 1,693,079 | 100.38 | 111.67 | 212.06 | 308.35 | 49 |
| 4 | 16 | 7.732 | 7.755 | 10.086 | 30.844 | 1,549,615 | 94.92 | 111.99 | 206.92 | 304.68 | 48 |
| 5 | 16 | 7.619 | 7.638 | 10.037 | 30.512 | 1,572,695 | 96.95 | 110.27 | 207.23 | 311.29 | 48 |
| 5 | 15 | 8.151 | 8.215 | 11.073 | 32.455 | 1,712,670 | 99.88 | 113.90 | 213.78 | 318.42 | 53 |
| 6 | 15 | 8.165 | 8.209 | 11.244 | 32.952 | 1,694,175 | 101.23 | 116.85 | 218.08 | 322.11 | 49 |
| 6 | 16 | 7.379 | 7.403 | 10.145 | 29.542 | 1,576,738 | 97.54 | 110.13 | 207.68 | 309.76 | 53 |

The first exploratory runs crossed a change in power source. We kept those records and scheduled three new pairs in advance, alternating 15/16, 16/15, 15/16. Both endpoints of each new run were on battery power. Median non-Java process load was 490.4% for protocol 15 and 457.5% for 16, with one core at 100%. Background load and thermal conditions may explain part of the observed improvement.

## Correctness and package tests

- A separate audit checked 1,024 unique coordinates twice. All [2,048 same-session pairs](pairs.tsv) matched byte for byte. Each phase covered 100,663,296 block states and 1,572,864 biome entries. Another 1,024 native packet field checks passed. Timed runs had no strict mismatches or full-chunk fallback.
- All 1,024 original server snapshots matched [protocol 15](pristine-v15.tsv). [Independent simulations](prior-run.json) differed at 85 coordinates after advancing. Their ticks were not aligned. Results on one region cannot establish universal agreement.
- Aquifer parity passed 884,736 comparisons, including fluid update flags. Forge tests covered structures, lighting, mixed biome and block updates, isolated snapshots, corrupt target rejection and verified send order.
- Native ARM64 passed 107 core tests each for plain and obfuscated code. The same core sources also passed 107 tests per variant on a translated x86-64 JVM. Translation does not measure native x64 throughput.
- The signed beta server started and saved a V5 world. The unchanged signed beta client connected to an isolated diagnostic server, with 157 strict matches. Independent generation resolved all nine missing baseline artifacts.

## Reproduction

Run `python3 benchmarks/v16/verify.py` and `python3 benchmarks/v16/traffic.py` from the project root using Python 3.10+. The data includes six timed runs, six exploratory runs, two prototypes and a snapshot audit. Checksums and digests verify archived records. They cannot recreate raw world saves.

The two ARM64 processes used Temurin 25.0.3 and a 3 GiB maximum heap each, with 512 MiB initial server heap. Use a fresh world per run, one stationary spectator, 60 FPS cap, view 22, simulation distance 5, adaptive server generation capped at four and five client generation workers. See [traffic conditions](TRAFFIC.md) and [event definitions](../REPRODUCE.md). Count time from connect through installation with the player chunk visible. Full GPU rendering and JVM startup are outside this window.

Build the CPU sampler from the source repository using JDK 25.

```sh
mkdir -p build/cpu-observer/classes
javac -d build/cpu-observer/classes tools/ForCpu.java
printf 'Premain-Class: ForCpu\n\n' > build/cpu-observer/MANIFEST.MF
jar --create --file build/cpu-observer/observe.jar --manifest build/cpu-observer/MANIFEST.MF -C build/cpu-observer/classes .
```

Pass `-javaagent:/path/observe.jar=/path/server.csv` and `-javaagent:/path/observe.jar=/path/client.csv` to the respective test JVMs using absolute paths. Interpolate the roughly 250 ms samples at client JFR timestamps. Live testing also requires instrumentation for client installation events and game bytes. The release excludes the automated login environment, raw JFR files, private keys and worlds.

# ABTO 0.2.0 benchmarks against 0.1.4 Beta

We measured the hybrid build under its original name, `0.1.5-dev`. ABTO 0.2.0 ships the same compiled classes in both JARs. The [release checks](RELEASE-CHECKS.md) cover the final files. Historical build names and hashes identify the exact artifacts used in the trials. The final release has separate package hashes.

One Apple M4 ran twelve fresh client and server sessions in three rotations. Each run included a join and two teleports to disjoint regions, with 256 targets per phase. [Benchmark PDF](https://github.com/weidakuang/ABTO/releases/download/v0.2.0/ABTO-0.2.0-benchmarks.pdf) · [Method and controls](METHOD.md) · [Raw phase data](windows.csv) · [Build hashes](artifacts.csv) · [Recalculate](verify.py)

## Findings

- For **new V6 worlds**, the hybrid build with Compact JVM settings delivered 54.7 target chunks/s versus 33.1 for the [0.1.4 Beta](https://github.com/weidakuang/ABTO/releases/tag/v0.1.4-beta) control. Its median time to all 768 targets was 39.5% lower. First arrival at join took 3.051 s versus 3.810 s. The two endpoints consumed 40.8% lower combined CPU time.
- During the **three load windows** V6 carried 1.262 MB, 5.0% lower than Beta. Over the connection through the last target, it carried 1.483 MB, 5.0% higher than Beta. In the two 0.8 s gaps V6 carried a median 0.222 MB versus 0.085 MB. Use the session total when estimating traffic for this sequence.
- When **keeping V5** with the same Compact settings, V5 throughput on the development build was 6.6% higher than on Beta. The newer V5 build finished sooner in only one of three paired rounds. The medians do not establish consistent improvement. The V6 result bundles a new world generator and an arrival policy. Installing new JARs alone preserves the generator of an existing world. A same-seed V6 world has different terrain.
- The median of the **worst phase P95 frame intervals** was 32.79 ms for V6 and 26.17 ms for Beta. Lower is better. This is a small hidden-window test with a 60 FPS cap.

## Reading the tables

All server generation ceilings were fixed at four with adaptive scaling disabled. **Beta** uses Ordered V5 and the standard JVM settings for this test. **Beta Compact** adds `-XX:+UseCompactObjectHeaders -XX:+UseParallelGC` on both endpoints. **Dev V5 Compact** uses the 0.1.5-dev build with V5 dual generation. **Dev V6 Compact** uses the same development build with Relief V6 hybrid delivery. The latter two share the Compact settings.

Each summary cell is the median of three per-run values. Decimal MB counts game TCP payload in both directions, including additional chunks. The main clock excludes the two pauses. Session columns include them. Frame and CPU measurements cover the loading windows. TP1 and TP2 denote the first and second distant teleports.

This matched loopback experiment uses signed clients and local server builds with a login fixture. It does not use the 0.1.4 Beta release page's two-device reconnect workload. Three repetitions cannot establish long-term stability or performance on a separate x64 server.

## Delivery across 768 targets

| Profile | Time, s | Range, s | Targets/s | Down, MB | Up, MB | Both, MB | Session, s | Session, MB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Beta | 23.211 | 19.526–24.088 | 33.1 | 1.210 | 0.118 | 1.328 | 24.904 | 1.413 |
| Beta Compact | 21.097 | 18.732–24.253 | 36.4 | 1.196 | 0.117 | 1.313 | 22.781 | 1.405 |
| Dev V5 Compact | 19.782 | 19.597–22.373 | 38.8 | 1.170 | 0.115 | 1.281 | 21.479 | 1.386 |
| Dev V6 Compact | 14.038 | 13.278–15.136 | 54.7 | 1.153 | 0.108 | 1.262 | 15.729 | 1.483 |

## Time to the first and last target in each phase

| Profile | Join first, s | Join all, s | TP1 first, s | TP1 all, s | TP2 first, s | TP2 all, s |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Beta | 3.810 | 8.654 | 3.512 | 8.431 | 3.207 | 6.064 |
| Beta Compact | 3.528 | 7.777 | 3.151 | 7.761 | 2.753 | 5.559 |
| Dev V5 Compact | 3.714 | 7.699 | 2.883 | 7.134 | 2.842 | 5.159 |
| Dev V6 Compact | 3.051 | 5.622 | 1.743 | 4.369 | 1.462 | 4.064 |

## Process and frame measurements

| Profile | Server CPU, s | Client CPU, s | Combined CPU, s | Worst phase P95, ms | Server peak, MiB | Client peak, MiB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Beta | 94.36 | 88.72 | 183.08 | 26.17 | 1907 | 2042 |
| Beta Compact | 84.05 | 77.05 | 161.10 | 26.11 | 2045 | 2020 |
| Dev V5 Compact | 78.34 | 73.89 | 152.23 | 27.88 | 2013 | 2115 |
| Dev V6 Compact | 58.11 | 50.33 | 108.44 | 32.79 | 2140 | 2023 |

## Change relative to each control

Positive numbers mean more of the named quantity. Lower time and traffic are preferable. Higher throughput is preferable.

| Profile vs control | Elapsed | Targets/s | Window traffic | Session traffic | Server CPU | Client CPU | Combined CPU | Join first | Worst phase P95 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Dev V6 Compact vs Beta | -39.52% | +65.34% | -4.96% | +5.00% | -38.42% | -43.27% | -40.77% | -19.92% | +25.30% |
| Dev V6 Compact vs Beta Compact | -33.46% | +50.28% | -3.87% | +5.55% | -30.86% | -34.68% | -32.69% | -13.52% | +25.58% |
| Dev V6 Compact vs Dev V5 Compact | -29.04% | +40.92% | -1.51% | +7.05% | -25.82% | -31.89% | -28.77% | -17.85% | +17.61% |
| Dev V5 Compact vs Beta Compact | -6.23% | +6.65% | -2.39% | -1.40% | -6.79% | -4.10% | -5.51% | +5.27% | +6.78% |
| Beta Compact vs Beta | -9.11% | +10.02% | -1.14% | -0.52% | -10.93% | -13.15% | -12.01% | -7.40% | -0.23% |

## Within-round comparisons

The counts show how many of three rounds the first profile used less time, traffic or CPU than the second. Medians can rank builds differently when results vary by round.

| Profile vs control | Faster delivery | Less window traffic | Less session traffic | Lower combined CPU time |
| --- | ---: | ---: | ---: | ---: |
| Dev V6 Compact vs Beta | 3 | 3 | 0 | 3 |
| Dev V6 Compact vs Beta Compact | 3 | 3 | 0 | 3 |
| Dev V5 Compact vs Beta Compact | 1 | 1 | 3 | 1 |
| Beta Compact vs Beta | 2 | 2 | 3 | 3 |

## Individual runs in execution order

| Run | Round | Profile | Time, s | Targets/s | Window MB | Pause MB | Session MB | Combined CPU, s |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | 1 | Beta | 19.526 | 39.3 | 1.296 | 0.094 | 1.390 | 146.61 |
| 2 | 1 | Dev V6 Compact | 13.278 | 57.8 | 1.262 | 0.250 | 1.512 | 99.57 |
| 3 | 1 | Beta Compact | 18.732 | 41.0 | 1.263 | 0.120 | 1.383 | 139.15 |
| 4 | 1 | Dev V5 Compact | 19.597 | 39.2 | 1.271 | 0.089 | 1.360 | 147.62 |
| 5 | 2 | Dev V6 Compact | 14.038 | 54.7 | 1.262 | 0.222 | 1.483 | 108.44 |
| 6 | 2 | Dev V5 Compact | 19.782 | 38.8 | 1.281 | 0.105 | 1.386 | 152.23 |
| 7 | 2 | Beta Compact | 24.253 | 31.7 | 1.328 | 0.081 | 1.409 | 185.44 |
| 8 | 2 | Beta | 24.088 | 31.9 | 1.328 | 0.085 | 1.413 | 192.89 |
| 9 | 3 | Dev V5 Compact | 22.373 | 34.3 | 1.316 | 0.089 | 1.405 | 173.04 |
| 10 | 3 | Beta Compact | 21.097 | 36.4 | 1.313 | 0.093 | 1.405 | 161.10 |
| 11 | 3 | Beta | 23.211 | 33.1 | 1.360 | 0.077 | 1.437 | 183.08 |
| 12 | 3 | Dev V6 Compact | 15.136 | 50.7 | 1.254 | 0.216 | 1.470 | 113.81 |

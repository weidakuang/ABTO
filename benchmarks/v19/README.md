# ABTO 0.1.4-dev · chunk loading and traffic

The 0.1.4 Beta release includes these development measurements. The timed builds predate the compatibility change. See [signed release checks](RELEASE-CHECKS.md) and the [lighting analysis](lighting/README.md).

**Local protocol 19 experiment** · Minecraft Java 26.2 · Forge 65.1.3 · JDK 25

[Build checks](VALIDATION.md) · [Method and workload](METHOD.md) · [Trial data](trials.csv) · [CPU samples](cpu.csv) · [Verifier](verify.py) · [Field replay](field-replay.csv)

| Setup | All three windows (s) | Targets/s | Game payload (B) | Server CPU (s) | Client CPU (s) |
|---|---:|---:|---:|---:|---:|
| 0.1.3 default | 38.504 | 79.783 | 3,658,588 | 159.057 | 123.731 |
| 0.1.4-dev throughput | 27.530 | 111.586 | 2,865,910 | 112.845 | 92.120 |
| 0.1.4-dev latency client | 26.784 | 114.693 | 2,855,657 | 111.157 | 98.988 |

**Recommended for a local trial.** The server throughput profile and latency client profile recorded -30.44% elapsed time, -21.95% bidirectional game payload and -25.96% combined CPU time against the default baseline. This three-run follow-up came after the primary experiment. It includes both code and JVM changes. At first join, the median number installed near 10 seconds rose from 693 to 988. First arrival after teleport took 2.526 s versus 2.409 s, and the first-join frame p95 rose from 18.35 ms to 19.91 ms. The cache saved the most traffic on the return visit.

## Primary interleaved experiment

The largest saving came from reconnecting while the two JVMs still held relevant chunks. For the three measured windows together, the median time changed from **38.50 s to 27.53 s** (-28.50%). Total game payload changed by **-21.67%** and combined CPU time by **-27.29%**. Each run counted 3,072 installations across two distinct 1,024-chunk areas. The combined figure depends on this particular mix of new terrain and one return visit.

**For local playtesting** use the server throughput arguments with the latency client arguments. The [follow-up](#follow-up-on-frame-stalls) examines the long first-join frames observed with the original throughput client. See the [settings](METHOD.md#settings-and-run-order) and [known warnings](METHOD.md#log-diagnostics).

## Default 0.1.3 Beta versus tuned 0.1.4-dev

Each entry shows the median of three fresh runs per setup. The left side uses protocol 18 defaults. The right side uses protocol 19 with the optional throughput settings on both endpoints. That comparison includes JVM settings and worker counts. The configuration control below helps separate their effects. All traffic is bidirectional game TCP payload at the client.

| Phase | All targets (s) | Targets/s | Game payload (B) | CPU, both ends (s) |
|---|---:|---:|---:|---:|
| First connection | 12.765 → 10.847 | 80.216 → 94.401 | 1,402,529 → 1,380,858 | 121.418 → 106.980 |
| Distant teleport | 12.249 → 12.160 | 83.599 → 84.214 | 1,130,823 → 1,083,626 | 91.116 → 82.539 |
| Same-location reconnect | 13.348 → 4.586 | 76.718 → 223.280 | 1,121,590 → 388,712 | 69.771 → 16.634 |
| All three windows | 38.504 → 27.530 | 79.783 → 111.586 | 3,658,588 → 2,865,910 | 283.814 → 206.353 |

### Changes in the candidate

* A bounded per-section palette encodes changed block states and consecutive position gaps. The sender keeps the native record when the palette does not reduce the raw size or needs more than 64 states. The receiver checks sizes, IDs and positions before applying the record to a detached copy. The existing final digest check still covers the whole target.
* Both endpoints keep verified snapshots in bounded RAM. Large entries are compressed with LZ4 when smaller. Restored entries are checked before reuse. A matching cache hint can skip speculative client generation. It grants no installation permission. The server still checks the client's proof and can correct, regenerate or send a verified full image.
* The server stores compressed native generation artifacts. Matching entries avoid redundant recompression. The client skips redundant state writes in air and avoids repeating identical registry lookups when reconstructing a section.
* Ready chunks are ordered by ring and then distance. A single player's large jump to a disjoint view restarts the existing staged loading policy. It returns to the configured distance. The final view size, target, terrain preset, quota and proof requirements are unchanged.

### First connection

| Metric | P18 default | P19 tuned | Change |
|---|---:|---:|---:|
| First installation (s) | 3.599 | 3.452 | -4.10% |
| Nearby 7 × 7 (s) | 4.561 | 4.405 | -3.43% |
| All targets (s) | 12.765 | 10.847 | -15.03% |
| Targets per second | 80.216 | 94.401 | +17.68% |
| Targets at ~10 s | 693 | 912 | +31.60% |
| Client download (B) | 1,271,696 | 1,258,102 | -1.07% |
| Client upload (B) | 130,833 | 122,756 | -6.17% |
| Game payload (B) | 1,402,529 | 1,380,858 | -1.55% |
| Server CPU (s) | 59.465 | 50.614 | -14.88% |
| Client CPU (s) | 61.953 | 55.973 | -9.65% |
| Combined CPU (s) | 121.418 | 106.980 | -11.89% |
| Frame p95 (ms) | 18.346 | 21.596 | +17.72% |
| Longest frame (ms) | 34.387 | 200.325 | +482.56% |
| Extra columns observed | 59 | 49 | -16.95% |

### Distant teleport

| Metric | P18 default | P19 tuned | Change |
|---|---:|---:|---:|
| First installation (s) | 2.409 | 2.777 | +15.27% |
| Nearby 7 × 7 (s) | 3.134 | 3.417 | +9.02% |
| All targets (s) | 12.249 | 12.160 | -0.73% |
| Targets per second | 83.599 | 84.214 | +0.74% |
| Targets at ~10 s | 829 | 752 | -9.29% |
| Client download (B) | 996,913 | 956,316 | -4.07% |
| Client upload (B) | 132,478 | 127,355 | -3.87% |
| Game payload (B) | 1,130,823 | 1,083,626 | -4.17% |
| Server CPU (s) | 57.236 | 51.985 | -9.18% |
| Client CPU (s) | 34.087 | 30.632 | -10.13% |
| Combined CPU (s) | 91.116 | 82.539 | -9.41% |
| Frame p95 (ms) | 17.702 | 18.086 | +2.17% |
| Longest frame (ms) | 37.769 | 47.436 | +25.60% |
| Extra columns observed | 59 | 9 | -84.75% |

### Same-location reconnect

| Metric | P18 default | P19 tuned | Change |
|---|---:|---:|---:|
| First installation (s) | 2.148 | 1.547 | -27.99% |
| Nearby 7 × 7 (s) | 2.510 | 1.822 | -27.41% |
| All targets (s) | 13.348 | 4.586 | -65.64% |
| Targets per second | 76.718 | 223.280 | +191.04% |
| Targets at ~10 s | 734 | 1,024 | +39.51% |
| Client download (B) | 986,304 | 288,854 | -70.71% |
| Client upload (B) | 135,286 | 98,588 | -27.13% |
| Game payload (B) | 1,121,590 | 388,712 | -65.34% |
| Server CPU (s) | 42.078 | 11.119 | -73.58% |
| Client CPU (s) | 27.692 | 5.353 | -80.67% |
| Combined CPU (s) | 69.771 | 16.634 | -76.16% |
| Frame p95 (ms) | 17.963 | 19.770 | +10.06% |
| Longest frame (ms) | 55.669 | 30.970 | -44.37% |
| Extra columns observed | 65 | 73 | +12.31% |

### Combined cost

| Metric | P18 default | P19 tuned | Change |
|---|---:|---:|---:|
| All targets (s) | 38.504 | 27.530 | -28.50% |
| Targets per second | 79.783 | 111.586 | +39.86% |
| Client download (B) | 3,259,538 | 2,514,287 | -22.86% |
| Client upload (B) | 398,163 | 351,623 | -11.69% |
| Game payload (B) | 3,658,588 | 2,865,910 | -21.67% |
| Server CPU (s) | 159.057 | 112.845 | -29.05% |
| Client CPU (s) | 123.731 | 92.120 | -25.55% |
| Combined CPU (s) | 283.814 | 206.353 | -27.29% |

### Same-settings check

One run per protocol with identical throughput arguments, ordered P18 → P19 in this table. This pair was collected while tuning. P18 finished the first connection and teleport faster in this pair. The new cache helped most on reconnect. Assigning the full cold-start gain above to the code would overstate the evidence.

| Phase | All targets (s) | Targets/s | Game payload (B) | CPU, both ends (s) |
|---|---:|---:|---:|---:|
| First connection | 10.588 → 11.010 | 96.718 → 93.006 | 1,420,312 → 1,391,006 | 103.836 → 103.932 |
| Distant teleport | 10.146 → 11.448 | 100.926 → 89.451 | 1,088,011 → 1,097,504 | 78.150 → 80.393 |
| Same-location reconnect | 9.202 → 4.112 | 111.280 → 249.004 | 1,092,998 → 388,353 | 61.128 → 16.286 |
| All three windows | 29.936 → 26.570 | 102.620 → 115.619 | 3,601,321 → 2,876,863 | 243.115 → 200.611 |

## Larger target

One run per setup, using a 40 × 40 square with view distance 28. P18 defaults → P19 tuned. The target is 56.25% larger than in the primary test. These runs are exploratory and excluded from all primary medians.

| Phase | All targets (s) | Targets/s | Game payload (B) | CPU, both ends (s) |
|---|---:|---:|---:|---:|
| First connection | 16.664 → 13.943 | 96.013 → 114.751 | 2,017,948 → 2,004,287 | 145.984 → 124.073 |
| Distant teleport | 23.354 → 23.146 | 68.511 → 69.128 | 1,652,727 → 1,641,828 | 157.235 → 131.506 |
| Same-location reconnect | 18.619 → 5.847 | 85.933 → 273.654 | 1,650,307 → 523,304 | 90.590 → 20.550 |
| All three windows | 58.637 → 42.936 | 81.859 → 111.795 | 5,320,982 → 4,169,419 | 393.809 → 276.130 |

## Follow-up on frame stalls

This follow-up ran three more fresh JVM pairs using the same P19 code and server arguments. The client kept its normal collector selection. It used the [latency profile](../../docs/p19-latency-client.args). This comparison is exploratory. All three runs came after the primary and scale runs, so their differences can include time-dependent effects.

| Phase | First (s) | Full (s) | Targets/s | At ~10 s | Game payload (B) | CPU, both ends (s) | Frame p95 (ms) | Longest frame (ms) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| First connection | 3.553 | 10.457 | 97.925 | 988 | 1,386,024 | 106.786 | 19.914 | 32.526 |
| Distant teleport | 2.526 | 11.558 | 88.596 | 842 | 1,089,583 | 85.460 | 17.939 | 55.575 |
| Same-location reconnect | 1.342 | 4.567 | 224.197 | 1,024 | 391,590 | 17.456 | 18.582 | 41.175 |

The median longest frame at first connection was 34.4 ms with default P18, 200.3 ms with tuned P19 and 32.5 ms with the follow-up profile. Across the three measured windows, P19-latency recorded a median 26.78 s, 2,855,657 B and 210.15 CPU s. The profile names describe their intended use. Neither profile applies automatically.

### Follow-up versus the default baseline

P18 defaults → P19 with the latency client arguments. These groups were measured separately. The change includes JVM and scheduling settings.

| Phase | All targets (s) | Targets/s | Game payload (B) | Server CPU (s) | Client CPU (s) | CPU, both ends (s) |
|---|---:|---:|---:|---:|---:|---:|
| First connection | 12.765 → 10.457 | 80.216 → 97.925 | 1,402,529 → 1,386,024 | 59.465 → 47.752 | 61.953 → 57.877 | 121.418 → 106.786 |
| Distant teleport | 12.249 → 11.558 | 83.599 → 88.596 | 1,130,823 → 1,089,583 | 57.236 → 51.424 | 34.087 → 34.259 | 91.116 → 85.460 |
| Same-location reconnect | 13.348 → 4.567 | 76.718 → 224.197 | 1,121,590 → 391,590 | 42.078 → 11.159 | 27.692 → 6.297 | 69.771 → 17.456 |
| All three windows | 38.504 → 26.784 | 79.783 → 114.693 | 3,658,588 → 2,855,657 | 159.057 → 111.157 | 123.731 → 98.988 | 283.814 → 210.145 |

## Validation and limitations

Across the primary candidate runs, the observer reached 9,216 target installations. The measured windows contained 0 strict mismatch events, 0 verified full recoveries and 0 native full deliveries. Reconnect windows recorded 3,080 exact-cache events and 320 patch events, including surrounding chunks. These counters describe sampled runs. They cannot prove equality in every world.

The [replay program](Replay.java) read 1,024 previously captured pairs of pristine and authoritative V5 columns from each endpoint. Reconstructed bytes matched the targets. The 403 changed sections contained 13,059 changed states. Section record bodies shrank from 44,975 B to 19,995 B (55.54%). The 452,219,129 B of canonical snapshots occupied 23,574,750 B of counted cache payload. These are isolated codec and storage measurements. The live tables include the other traffic and the outer compression.

Both versions logged an out-of-radius read while generating deep-dark sculk. Both larger-area runs also logged a server tick delay. See the [per-run diagnostics](diagnostics.csv) and the [warning analysis](METHOD.md#log-diagnostics). No warnings were suppressed. Use a test world.

Frame time can rise during a faster delivery burst. Check the frame p95 and maximum rows before adopting the throughput settings. The observations cover one spectator, one seed and one device pair. The harness uses a local login fixture. It does not establish release performance, multiplayer scalability, lower latency on every phase or a lead over C2ME. The [earlier comparison](https://github.com/weidakuang/ABTO/blob/v0.1.3-beta/benchmarks/v18/README.md) used a different campaign and is excluded from this calculation.

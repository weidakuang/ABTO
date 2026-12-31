# ABTO 0.1.3 Beta performance report

[Four-way study at 256 chunks](../four-way/README.md) · [Traffic summary](TRAFFIC.md) · [Signed artifact checks](RELEASE-CHECKS.md) · [Download the report](https://github.com/weidakuang/ABTO/releases/download/v0.1.3-beta/ABTO-0.1.3-beta-traffic.pdf)

**Scope.** Protocol 18 (P18) ships in the beta. The performance measurements come from instrumented development builds. The signed release files were checked separately. Protocol 17 (P17) was an earlier installation and cache experiment. Its single-machine and reconnect figures are historical. The performance targets remain unmet. This beta is available for testing.

## Confirmation with three new rotations

**F still takes longer to load the full view than C2ME.** Profile F uses six generation workers per endpoint and asynchronous client snapshot encoding. F and both controls each ran once in every new block. We selected F using the earlier trials below, then measured it again without changing the settings. Each setup ran first, second and third once. This table uses those nine new trials only. The times measure chunk installation from connection. They exclude the wait for the final rendered frame.

| Median per fresh world | 0.1.2 | P18 profile F | C2ME | F vs 0.1.2 | F vs C2ME |
|---|---:|---:|---:|---:|---:|
| Both directions, B | 1,506,986 | 1,423,514 | 6,723,803 | -5.54% | -78.83% |
| Download, B | 1,306,811 | 1,301,265 | 6,722,607 | -0.42% | -80.64% |
| Upload, B | 201,584 | 121,460 | 1,196 | -39.75% | +10055.52% |
| Through first chunk, B | 81,555 | 85,023 | 78,822 | +4.25% | +7.87% |
| After first chunk, B | 1,425,431 | 1,339,455 | 6,644,952 | -6.03% | -79.84% |
| First install, s | 3.558 | 3.599 | 3.753 | +1.17% | -4.09% |
| Nearby 7×7, s | 4.407 | 4.453 | 3.885 | +1.05% | +14.64% |
| All 1,024, s | 12.450 | 10.497 | 8.058 | -15.69% | +30.27% |
| Server process CPU, s | 62.693 | 55.895 | 67.612 | -10.84% | -17.33% |
| Client process CPU, s | 57.885 | 57.205 | 13.759 | -1.17% | +315.76% |
| Combined CPU, s | 119.847 | 113.100 | 81.371 | -5.63% | +38.99% |
| Frame time p95, ms | 17.19 | 19.14 | 19.71 | +11.37% | -2.88% |
| Longest sampled frame, ms | 26.02 | 30.87 | 29.90 | +18.66% | +3.24% |

Compared with 0.1.2, median CPU time fell by **10.84%** on the server, **1.17%** on the client and **5.63%** overall. F beat 0.1.2 on all six cost measurements in **2 of 3** matched blocks. Client CPU rose in the first block. The small median reduction is uncertain. Server and client CPU utilization and the CPU time reported by both generation thread groups increased, even as total process CPU seconds fell.

F installed the first chunk earlier than C2ME in all three blocks. The median lead was 154 ms. The earlier profile selection found a first-chunk delay of 132 ms instead. The new result does not establish a consistent first-chunk advantage. F trailed C2ME in every block at both the nearby 7×7 and the full square. **No block passed every requirement.**

Total game payload fell by **5.54%** against 0.1.2 and **78.83%** against C2ME. The upload was 101.6× the C2ME upload. The client consumed 4.16× the C2ME client CPU. Dividing the median game payload by the target count gives 1.36 KiB per target, including traffic for login and extra columns. Each metric uses an independent median. The two direction medians may come from different trials.

### Where does the wait occur?

| Setup | First install to full, s | 7×7 to full, s | Targets per second | Server CPU utilization | Client CPU utilization |
|---|---:|---:|---:|---:|---:|
| 0.1.2 | 8.906 | 8.209 | 82.25 | 24.19% | 46.87% |
| F | 6.869 | 6.044 | 97.55 | 26.53% | 55.00% |
| C2ME | 4.306 | 4.144 | 127.07 | 42.59% | 16.85% |

Durations above are differences within each trial, followed by a median. Throughput is 1,024 divided by total elapsed seconds, including the first wait. To match the median C2ME time, F would have to cut its full load time by 23.2% at this workload. CPU utilization is the share of the logical processor capacity used during the test. It can rise when a run gets shorter even as CPU seconds fall.

| ABTO setup | Server generation, CPU s | Server codec, CPU s | Client generation, CPU s | Client candidate, CPU s | Client codec, CPU s |
|---|---:|---:|---:|---:|---:|
| 0.1.2 | 15.906 | 2.427 | 18.214 | 1.865 | 0.835 |
| F | 18.963 | 1.739 | 21.671 | 3.009 | 0.996 |

These named worker groups capture only part of process time. They exclude other threads such as the game loop, compilation and garbage collection. C2ME uses different thread groups. Their CPU figures are unavailable in this breakdown.

### Did the result hold in each block?

| Metric | Reference | Block 1 | Block 2 | Block 3 | Lower in |
|---|---|---:|---:|---:|---:|
| Server process CPU, s | 0.1.2 | -10.38% | -12.41% | -7.73% | 3/3 |
| Client process CPU, s | 0.1.2 | +3.68% | -4.21% | -1.18% | 2/3 |
| Combined CPU, s | 0.1.2 | -3.68% | -8.44% | -4.51% | 3/3 |
| Download, B | 0.1.2 | -0.36% | -0.96% | -0.91% | 3/3 |
| Upload, B | 0.1.2 | -39.32% | -39.25% | -40.15% | 3/3 |
| Both directions, B | 0.1.2 | -5.54% | -6.08% | -6.18% | 3/3 |
| First install, s | C2ME | -0.20% | -4.57% | -4.09% | 3/3 |
| Nearby 7×7, s | C2ME | +18.30% | +17.45% | +12.10% | 0/3 |
| All 1,024, s | C2ME | +36.05% | +29.04% | +29.10% | 0/3 |

Each percentage in this table compares F with the named reference in the same block. A negative number is favorable. Percentages in the preceding table compare medians over three trials. These summaries need not agree.

| Block | Setup | Extra | First, s | 7×7, s | Full, s | Server CPU, s | Client CPU, s | Both ways, B |
|---|---|---:|---:|---:|---:|---:|---:|---:|
| 1 | 0.1.2 | 66 | 3.720 | 5.272 | 13.987 | 62.693 | 57.154 | 1,506,986 |
| 1 | F | 49 | 3.580 | 4.453 | 10.497 | 56.184 | 59.255 | 1,423,514 |
| 1 | C2ME | 32 | 3.587 | 3.764 | 7.716 | 65.703 | 14.244 | 6,688,010 |
| 2 | C2ME | 44 | 3.846 | 4.023 | 8.167 | 67.612 | 13.759 | 6,754,340 |
| 2 | 0.1.2 | 66 | 3.544 | 4.241 | 12.450 | 63.812 | 59.718 | 1,516,751 |
| 2 | F | 50 | 3.670 | 4.725 | 10.539 | 55.895 | 57.205 | 1,424,478 |
| 3 | F | 48 | 3.599 | 4.355 | 10.403 | 55.136 | 57.201 | 1,407,856 |
| 3 | C2ME | 32 | 3.753 | 3.885 | 8.058 | 68.772 | 13.552 | 6,723,803 |
| 3 | 0.1.2 | 63 | 3.558 | 4.407 | 12.355 | 59.757 | 57.885 | 1,500,633 |

All runs used the same Core i5-14600KF dedicated server and Apple M4 client. AC power was recorded at both ends of 9 of 9 trials. The ABTO runs used Forge 65.1.3 and V5 terrain. The [C2ME](https://github.com/RelativityMC/C2ME-fabric) control used Fabric, its default server configuration and standard terrain. F used the six-worker and JVM settings documented below. 0.1.2 and C2ME used the original JVM settings. This comparison covers complete configurations. Terrain, loader, JVM and threading differences preclude attributing the changes to a single optimization.

[Confirmation trials](rotation.csv) · [Process and worker samples](rotation-cpu.csv) · [Recompute each block](rotation.py)

## Earlier profile selection on the two machines

The speed target covers the first chunk, the nearest 7×7 and the full 1,024-chunk square. The cost target requires lower server, client and combined CPU seconds plus lower download, upload and total bytes than 0.1.2. We also require at least 60% less total game payload than C2ME. No profile passed all of these checks.

The table uses fresh-world medians. The controls come from the earlier stock-JVM blocks 1, 4 and 5 with AC power recorded at both ends. We kept all runs for each preset. Tuning followed the rotations, so these are exploratory comparisons. The confirmation above reran F and both controls in three fresh blocks.

| Median | 0.1.2 | E · 6 trials | F · 3 trials | K · 3 trials | C2ME |
|---|---:|---:|---:|---:|---:|
| Both directions, B | 1,510,525 | 1,420,075 | 1,425,445 | 1,418,100 | 6,883,224 |
| Download, B | 1,301,843 | 1,297,320 | 1,299,476 | 1,296,985 | 6,882,008 |
| Upload, B | 201,947 | 122,839 | 124,788 | 121,115 | 1,216 |
| Through first chunk, B | 83,441 | 88,530 | 90,464 | 142,176 | 79,299 |
| After first chunk, B | 1,427,084 | 1,329,612 | 1,336,559 | 1,275,601 | 6,800,393 |
| First install, s | 3.781 | 3.879 | 3.525 | 3.742 | 3.393 |
| Nearby 7×7, s | 4.688 | 4.735 | 4.469 | 4.151 | 3.553 |
| All 1,024, s | 12.740 | 11.037 | 10.705 | 10.592 | 7.716 |
| Server process CPU, s | 62.254 | 53.082 | 55.539 | 55.690 | 68.964 |
| Client process CPU, s | 59.984 | 59.316 | 58.965 | 61.783 | 13.851 |
| Combined CPU, s | 122.238 | 112.558 | 115.172 | 118.236 | 82.814 |
| Frame time p95, ms | 17.39 | 18.44 | 18.09 | 18.52 | 20.03 |
| Longest sampled frame, ms | 25.94 | 27.67 | 28.10 | 26.96 | 43.99 |

F was the fastest profile to lower all six cost medians against both selections of 0.1.2. That result did not hold in every trial. Its first chunk took **132 ms longer** than the C2ME median in blocks 1, 4 and 5. The full set of targets and nearby dependencies left a **2.99 s** gap at full installation. K shortened the full load by 113 ms relative to F, but its median client CPU exceeded 0.1.2 by +3.00%.

Most of F's traffic reduction against 0.1.2 came from the upload. The median upload fell by **77,159 bytes**, while the download fell by **2,367 bytes**. Traffic up to the first installed chunk increased by **+8.42%**. The total includes extra columns and login packets. Dividing by 1,024 gives 1.36 KiB per target, including that overhead.

### What each setting costs

| Profile | Server CPU vs 0.1.2 | Client CPU vs 0.1.2 | Combined vs 0.1.2 | Bytes vs 0.1.2 | Bytes vs C2ME | First vs C2ME | 7×7 vs C2ME | Full vs C2ME |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| E | -14.73% | -1.11% | -7.92% | -5.99% | -79.37% | +14.31% | +33.25% | +43.04% |
| F | -10.79% | -1.70% | -5.78% | -5.63% | -79.29% | +3.88% | +25.76% | +38.74% |
| K | -10.54% | +3.00% | -3.27% | -6.12% | -79.40% | +10.29% | +16.82% | +37.27% |

Percentages use independently computed medians. Negative values mean lower use or a shorter wait. A difference of a few milliseconds or a fraction of a percent in this sample is inconclusive. ABTO still spends much more client CPU and sends more upstream bytes than C2ME.

| Profile | Server utilization | Client utilization | Full time range, s | Client CPU range, s | Trials below all 0.1.2 cost medians | Trials faster at all three C2ME milestones |
|---|---:|---:|---:|---:|---:|---:|
| E | 23.74% | 55.14% | 10.542–11.595 | 54.925–62.345 | 3/6 | 0/6 |
| F | 26.20% | 57.17% | 10.305–10.808 | 58.558–61.177 | 2/3 | 0/3 |
| K | 26.13% | 58.46% | 10.308–11.044 | 60.876–64.541 | 0/3 | 0/3 |

The comparison script repeats the checks against both sets of control blocks. No control measurements are discarded from the archive. Extra columns count towards traffic. Install time ends before the player sees the fully rendered view. Process CPU time excludes SSH. These trials did not measure total energy use or peak system memory.

### Settings for reproduction

All three optional profiles use the corrected P18 build. It allows up to 32 concurrent baseline requests with larger transfer windows, bounded by the configured window. The default window remains 16 with eight baseline slots. Windows and thread counts refer to different limits. More in-flight snapshots can increase peak memory use.

- E sets the server generation ceiling to 4, client generation workers to 5 and transfer window to 48. The server requests 5 generation threads before the ceiling applies. The trial IDs e1–e3 and h1–h3 used the same settings. The second set came from an additional pass through the same configuration.
- F requests 6 workers per endpoint and a window of 64. It uses three client compiler threads and sets `-Dabto.experimentalCandidateCodec=true` on the client. This enables asynchronous snapshot encoding.
- K uses F and adds `-Dabto.experimentalPrewarmRadius=3` and `-Dabto.experimentalStagedPrewarm=true`. It requests the center before expanding to 7×7. A prewarmed chunk still requires authorization.
- The one-run probes are included for transparency. JIT kept the default window. Window used 48 with default JVM settings. Staged used 32 with 24 waiting slots and radius 2. Parallel used 48 with 32 slots, six server workers, seven client workers and radius 2. Both radius-2 probes used center-first prewarming. G used five server workers, six client workers, a window of 64 and three client compiler threads without asynchronous encoding. Single probes are excluded from the profile medians.

Both endpoints in E, F and K use the following HotSpot 25 options. JIT, Staged, Parallel and G also use these options. The dedicated server adds `-XX:CICompilerCount=4`. See the [JDK 25 documentation on compact object headers](https://docs.oracle.com/en/java/javase/25/gctuning/other-considerations.html).

```text
-XX:Tier4InvocationThreshold=20000
-XX:Tier4MinInvocationThreshold=2400
-XX:Tier4CompileThreshold=60000
-XX:Tier4BackEdgeThreshold=160000
-XX:+UseCompactObjectHeaders
```

### What runs after the first chunk?

These [client stage events](stages.csv) come from Flight Recorder. Each row uses the median event count and the median sum of elapsed service time for work completed between first installation and target installation. The event counts include dependencies and surrounding columns. Tasks run concurrently and may wait for asynchronous work. These numbers overlap and cannot be added to obtain CPU seconds or the time the player waited.

| Stage | F events | F elapsed sum, s | K events | K elapsed sum, s |
|---|---:|---:|---:|---:|
| features | 1,451 | 8.036 | 1,363 | 8.500 |
| noise | 1,691 | 6.509 | 1,603 | 5.905 |
| biomes | 1,816 | 3.801 | 1,713 | 3.593 |
| carvers | 1,701 | 2.088 | 1,603 | 1.984 |
| surface | 1,701 | 0.400 | 1,603 | 0.379 |

The features and noise stages accounted for the largest sums among these client stages. Surface work was smaller. These measurements identify places to profile. They do not measure the potential speedup of any one change.

### Recovery during a reconnect

A separate local fault-injection test exposed a disconnect on a cached chunk. The client incorrectly rejected an authoritative full snapshot during reconnect. The fix accepts a recovery in that state only with the expected session, revision and candidate context. Installation still requires decoding, a digest match and server approval. The test injected a proof mismatch and a broken correction per connection. After the fix, 81 targets installed on the initial connection and 81 on reconnect. All four recoveries completed fresh verification. These fault trials are separate from the traffic medians.

Each separate [field audit for F and K](tuning-audit.csv) checked 1,024 initial pairs and 1,024 final pairs at the same 1,024 coordinates, plus 1,024 installed packet field sets. Neither run found missing or unequal pairs. These results apply to one seed and area. The two profiles reused the same coordinates.

[All tuning trials](tuning.csv) · [CPU counters](tuning-cpu.csv) · [Recompute the comparison](tuning.py)

## Stock JVM on the Intel x64 server and Apple M4 client

These rotations used P18 before the cached-recovery correction and optional increase in concurrent baseline requests. The default transfer window still uses the same number of slots.

**The Mac changed from AC to battery during the P18 trial in block 2 and back to AC during the 0.1.2 trial in block 3.** The first table retains every planned run. Two supplementary blocks repeat the affected orders. Timings are sensitive to this choice and to other host activity. We did not change the user's power settings.

Across three fresh worlds, P18 transferred **1,403,118 bytes** in both directions. That is **-7.09%** relative to 0.1.2 and **-79.41%** relative to C2ME. It required **2.11×** the time to install the full view and **4.14×** the client process CPU time of the C2ME setup.

| Median per run | 0.1.2 | P18 | C2ME | P18 vs 0.1.2 | P18 vs C2ME |
|---|---:|---:|---:|---:|---:|
| Both directions, B | 1,510,253 | 1,403,118 | 6,814,851 | -7.09% | -79.41% |
| Download, B | 1,302,210 | 1,272,030 | 6,813,679 | -2.32% | -81.33% |
| Upload, B | 204,877 | 131,089 | 1,193 | -36.02% | +10888.18% |
| Through first chunk, B | 81,499 | 81,260 | 79,681 | -0.29% | +1.98% |
| After first chunk, B | 1,428,349 | 1,320,107 | 6,735,704 | -7.58% | -80.40% |
| First install, s | 3.550 | 4.225 | 3.536 | +19.00% | +19.48% |
| Nearby 7×7, s | 4.417 | 5.186 | 3.668 | +17.40% | +41.37% |
| All 1,024, s | 13.363 | 16.348 | 7.760 | +22.34% | +110.68% |
| Server process CPU, s | 62.129 | 63.756 | 68.102 | +2.62% | -6.38% |
| Client process CPU, s | 72.012 | 60.897 | 14.713 | -15.44% | +313.91% |
| Combined CPU, s | 133.429 | 123.849 | 82.815 | -7.18% | +49.55% |
| Frame time p95, ms | 17.39 | 17.76 | 20.36 | +2.16% | -12.73% |
| Longest sampled frame, ms | 33.38 | 26.88 | 41.47 | -19.45% | -35.17% |

Each metric uses its own median. Negative changes mean fewer bytes or less time. Download and upload medians can come from different trials. The first-chunk byte count includes connection setup. The later byte count is the difference within each trial. Frame figures are client observations during loading. The table reports medians of three per-run statistics.

### How much did runs vary?

| Build | Both ways, B | First, s | All, s | Server CPU, s | Client CPU, s |
|---|---:|---:|---:|---:|---:|
| 0.1.2 | 1,503,561–1,512,339 | 3.473–6.434 | 12.507–22.649 | 61.416–68.357 | 58.990–111.451 |
| P18 | 1,401,364–1,410,362 | 3.479–5.654 | 12.598–20.100 | 62.107–64.980 | 60.093–110.711 |
| C2ME | 6,751,434–6,883,224 | 3.393–3.632 | 7.716–7.902 | 68.028–70.337 | 14.600–24.413 |

### Repeats of the two affected blocks

Blocks 4 and 5 repeat the original order of blocks 2 and 3. The following table retains block 1 and replaces both affected blocks in full. Each trial in this selection recorded AC power at both endpoints. Power was sampled at the endpoints. The change in power source cannot by itself explain the timing differences. Neither selection establishes a consistent speedup over both controls.

| Median for blocks 1, 4 and 5 | 0.1.2 | P18 | C2ME | P18 vs 0.1.2 | P18 vs C2ME |
|---|---:|---:|---:|---:|---:|
| Both directions, B | 1,510,525 | 1,403,118 | 6,883,224 | -7.11% | -79.62% |
| Download, B | 1,301,843 | 1,272,229 | 6,882,008 | -2.27% | -81.51% |
| Upload, B | 201,947 | 130,553 | 1,216 | -35.35% | +10636.27% |
| Through first chunk, B | 83,441 | 83,090 | 79,299 | -0.42% | +4.78% |
| After first chunk, B | 1,427,084 | 1,319,185 | 6,800,393 | -7.56% | -80.60% |
| First install, s | 3.781 | 3.929 | 3.393 | +3.89% | +15.79% |
| Nearby 7×7, s | 4.688 | 4.828 | 3.553 | +2.98% | +35.86% |
| All 1,024, s | 12.740 | 12.952 | 7.716 | +1.67% | +67.86% |
| Server process CPU, s | 62.254 | 63.083 | 68.964 | +1.33% | -8.53% |
| Client process CPU, s | 59.984 | 62.382 | 13.851 | +4.00% | +350.39% |
| Combined CPU, s | 122.238 | 125.465 | 82.814 | +2.64% | +51.50% |
| Frame time p95, ms | 17.39 | 17.08 | 20.03 | -1.78% | -14.69% |
| Longest sampled frame, ms | 25.94 | 26.61 | 43.99 | +2.59% | -39.50% |

### Where did CPU time go?

These values use blocks 1 through 3.

| Build | Server utilization | Client utilization | Server worldgen, s | Server codec, s | Client worldgen, s | Client candidate, s | Client codec, s |
|---|---:|---:|---:|---:|---:|---:|---:|
| 0.1.2 | 22.99% | 49.22% | 15.788 | 2.486 | 23.252 | 2.147 | 0.983 |
| P18 | 19.50% | 48.35% | 15.851 | 2.019 | 19.432 | 1.913 | 0.835 |
| C2ME | 43.90% | 18.97% | — | — | — | — | — |

Utilization is process CPU seconds divided by elapsed seconds and the logical processor count of that machine. A faster run can use a higher percentage while consuming fewer CPU seconds. The named ABTO worker groups cover only part of the process. The remaining time includes other game threads, compilation, rendering and garbage collection. C2ME uses different thread names, so its worker breakdown is unavailable. Combined seconds add two different CPUs and describe accumulated time, with no adjustment for processor speed or energy.

The native control uses [upstream C2ME](https://github.com/RelativityMC/C2ME-fabric) on the server. ABTO adapts C2ME scheduling and world generation ideas as described in [the attribution notes](../../THIRD_PARTY.md). ABTO runs V5 terrain and generates the initial terrain independently on the client. The control runs standard terrain and sends full chunks. The comparison measures two complete setups with different loaders and terrain rules. It cannot isolate a single algorithm.

### What changed in P18?

- For a common initial or corrected result, the client sends the full 32-byte authentication tag. The server checks it against the expected digest. If the check cannot succeed, the client must send the digest and the original tag. Conflicting details are rejected. Cache proofs and full recovery retain the complete record.
- Each correction carries the target digest outside the compressed block. Sparse changes to equal-length public metadata can be represented as a bytewise difference. The client rebuilds the metadata and checks the resulting snapshot before installation.
- The encoder reads a detached section in bulk when its storage layout is supported. The scalar path remains available. Encoding reuses a temporary section buffer and a bounded pool of reset compression objects. A terrain interpolation shortcut avoids evaluating an unused branch for qualifying rows.
- Both endpoints must run P18. A P17 or 0.1.2 client cannot be paired with this build. The benchmark data exclude server identities, credentials, game files and world saves.

### Reliability checks and limits

For stock P18, a separate field decoder checked **1,024 distinct coordinates** twice. It compared 1,024 initial snapshot pairs and 1,024 final snapshot pairs. No target pair was missing or different. Each phase covered 100,663,296 block states and 1,572,864 biome samples as well as coordinates, height maps, block entities and light. The instrumented run also checked 1,024 native packet field sets. The audit ran separately from the timing trials. These observations apply only to the sampled area and conditions.

The same 115 core tests passed on ARM64 and native Linux x64, in regular and obfuscated builds. A Forge GameTest checked deferred proofs, changed details, stale cache entries, correction failure, bounded full recovery, recovery failure and ordered updates. A complete snapshot can raise traffic. A second disagreement or authentication failure can still disconnect the player. Authorized clients receive the generation seed. The protocol cannot guarantee seed secrecy or prevent independent implementations.

[Native trials](native.csv) · [Process and worker counters](native-cpu.csv) · [Field coverage](native-audit.csv) · [Exploratory runs](exploratory.csv) · [Native checks](native.py)

## Historical versions on one M4

This series used **P17** for 0.1.3. Compare rows within this table only. P18 and the separate Intel system were outside this series.

| Median per run | 0.1.0 | 0.1.2 | P17 | C2ME | P17 vs 0.1.2 | P17 vs 0.1.0 |
|---|---:|---:|---:|---:|---:|---:|
| Both directions, B | 2,082,086 | 1,579,258 | 1,585,036 | 6,863,133 | +0.37% | -23.87% |
| Download, B | 1,598,131 | 1,351,617 | 1,352,028 | 6,858,763 | +0.03% | -15.40% |
| Upload, B | 483,955 | 234,020 | 229,353 | 4,370 | -1.99% | -52.61% |
| Through first chunk, B | 89,949 | 81,776 | 83,832 | 79,019 | +2.51% | -6.80% |
| After first chunk, B | 1,992,137 | 1,492,166 | 1,501,729 | 6,784,240 | +0.64% | -24.62% |
| First install, s | 7.107 | 8.544 | 7.725 | 6.353 | -9.59% | +8.68% |
| Nearby 7×7, s | 9.613 | 11.425 | 10.202 | 7.357 | -10.70% | +6.12% |
| All 1,024, s | 29.154 | 32.704 | 30.553 | 30.200 | -6.57% | +4.80% |
| Server process CPU, s | 97.936 | 96.721 | 96.205 | 122.807 | -0.53% | -1.77% |
| Client process CPU, s | 109.667 | 110.535 | 112.455 | 41.346 | +1.74% | +2.54% |
| Combined CPU, s | 208.226 | 206.426 | 209.047 | 164.153 | +1.27% | +0.39% |

The P17 candidate used +0.37% total traffic and +1.74% client CPU time relative to 0.1.2. This result prompted the separate P18 experiment. The 0.1.0 row uses the 0.1.60-dev implementation behind the beta. The C2ME control ran after the nine interleaved ABTO runs. Its default worker count was six on this host.

[ABTO trials](fresh.csv) · [CPU counters](cpu-samples.csv) · [C2ME trials](c2me.csv) · [C2ME counters](c2me-cpu.csv) · [Comparison](compare.py) · [Readiness check](readiness.py)

## Reconnects on one M4

P17 returned to 81 chunks about three seconds after disconnecting. The median fell from 259,406 to 181,089 bytes with 64 MiB per side, a **30.19% reduction**. Median first-entry traffic changed by +0.02%. This compares cache settings within P17. It cannot be added to the fresh-world savings above. [All twelve connections](reconnect.csv) · [Cache check](verify.py)

## Reproduce the measurements

1. Use Minecraft Java 26.2, one spectator, seed 0, spawn radius 0, render distance 22 and simulation distance 5. Start separate fresh JVMs and a clean world per run. Set the spawn to block (1048576, 180, 1048576). Count each chunk once within X and Z 65520 through 65551 inclusive.
2. For ABTO use Forge 65.1.3 and `abto:ordered_v5`. For the stock rotations, use a ceiling of four adaptive generation workers on the server and five on the client. Keep parallel generation, the density compiler and default cache settings. The 0.1.2 test pair used the public identity of the disposable fixture. An initial 0.1.2 attempt correctly rejected an unmatched pin before gameplay. We paired that test build with the correct test identity and excluded the failed setup attempt from timing.
3. For C2ME use Fabric Loader 0.19.3, C2ME Fabric 0.4.2-alpha.0.79 for 26.2, stock terrain and the same Forge observer client. Use the default configuration. Linux reported seven workers and detected AVX2. The M4 control had native math disabled. The native server ran Debian on a Core i5-14600KF with 20 logical processors and Temurin 25.0.5.1. The 10-core M4 used Temurin 25.0.3. The dedicated server heap ranged from 512 MiB to 3 GiB.
4. Run the two-host tests through the same SSH forward to a loopback-only fixture. For the nine confirmation runs, use [client F](../../docs/p18-f-client.args) and [server F](../../docs/p18-f-server.args) for P18 only. Leave 0.1.2 and C2ME on stock JVM settings. Rotate 0.1.2, F, C2ME, then C2ME, 0.1.2, F, then F, C2ME, 0.1.2. The earlier stock-JVM trials used the same order with the untuned P18 build in place of F. The M4-only ABTO blocks used protocols 17/16/14, 16/14/17 and 14/17/16 over loopback.
5. Start the timer at connection and stop at the first observed installation of all 1,024 targets. Log the first chunk and the centered 7×7 as separate milestones. Count bidirectional game TCP payload through each milestone, including login and extra columns. Exclude TCP/IP headers, retransmissions and SSH encapsulation. The stop point precedes complete scene rendering.
6. Sample cumulative process and worker CPU counters about every 250 ms. Interpolate at the client Flight Recorder boundaries. For the Intel host, collect five round trips before and after each run. Use the midpoint of the lowest-latency sample in each group to estimate the clock offset, then average both offsets. The CSV gives relative times, the applied offset and the larger of the two selected round trips. Small timing differences may reflect scheduler or clock variation.
7. For the P17 cache control use a 9×9 square, view distance 3, and the same two running JVMs for both visits. Reset byte counts at each connection. Use 64 or 0 MiB per process in the order on, off, off, on, on, off. Background build activity overlapped some earlier measurements.
8. Run the field audit separately using matching client and server captures. Check both the initial and authoritative stages against the same coordinate list. The diagnostic observer, game installation and raw worlds are local. The scripts below validate the exported results and recompute statistics. They do not launch the game or recreate raw captures.

The [exploratory runs](exploratory.csv) were used to select changes. P18-A reduced redundant proof traffic. P18-B added encoding and terrain changes before a packaging fix. The final P18 rotation uses the revised reader. The two tuned exploratory rows used [higher tier-4 thresholds](../v15/server-cpu.args) and [compact object headers](https://docs.oracle.com/en/java/javase/25/gctuning/other-considerations.html) on the server. These isolated runs cannot establish a JVM flag benefit. No tuned row enters the headline medians. A few exploratory runs overlapped local build work. The fifteen native performance trials have their own counters and run order. Three trials per build cannot establish long-run stability or performance on other hardware.

## Check the tables with Python 3.10 or newer

Run these commands from the extracted combined package or the tagged source tree. The scripts use the Python standard library. The default commands check the exported arithmetic and data integrity. A numerical target miss is a separate result. With `--require-improvement`, an exit code of 1 after the printed target summary is expected for this beta. Historical scripts that print `HOLD` refer to the performance criterion. The beta is available for testing.

```sh
python3 -B benchmarks/v18/rotation.py
python3 -B benchmarks/v18/tuning.py
python3 -B benchmarks/v18/native.py
python3 -B benchmarks/v18/readiness.py
python3 -B benchmarks/v18/compare.py
python3 -B benchmarks/v18/verify.py
```

Pass `--require-improvement` to `native.py` or `readiness.py` to flag any tracked median that fails to improve. With this option, `tuning.py` returns status 1 if no single profile meets the specified cost, timing and payload checks across both control selections. The same option on `rotation.py` requires the new medians and all three matched blocks to pass, including the traffic floor and AC endpoint checks. A clean numerical check would still require review of variation, correctness, stability and compatibility before release.

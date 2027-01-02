# ABTO 0.2.1-dev delivery comparison

The compact full-chunk format is unchanged. The candidate reduced confirmation latency and CPU time per installed chunk in the main dual-generation comparison. **A sustained reduction in player waiting time, total traffic and CPU on each machine has not been established.** The 0.2.1 release uses the same Java classes as the final signed development pair. The build labels below identify the measured artifacts.

[Complete tables and individual runs](TABLES.md) · [Procedure and sample definitions](METHOD.md) · [Correctness checks](checks.txt) · [Builds used per run](builds.csv)

## Did the 4.87% slowdown recur?

The [earlier study](../v21-full/README.md) measured 15.641 s before compact recovery and 16.402 s after it for 1,024 targets, a 4.87% increase. Those values came from three ordinary dual-generation flights per version. In this new rotation both compact builds finished sooner at the median than the earlier reference. The previous compact build itself beat the reference, so the original difference cannot be attributed to a particular defect or its removal.

These measurements use a single M4 Mac running a dedicated server and a spectator client in separate JVMs. The table uses the median of three trials per group with the same two-worker generation ceiling on the server. Each flight covered 768 new targets after a 256-chunk initial load. The last column compares the candidate with the previous compact build.

| Metric | Before compact | Previous compact | Candidate | Change |
| --- | ---: | ---: | ---: | ---: |
| First target (s) | 3.790 | 3.704 | 3.532 | −4.64% |
| All 1,024 targets (s) | 18.132 | 16.933 | 16.726 | −1.22% |
| New targets/s in flight | 71.78 | 76.81 | 76.99 | +0.24% |
| All installs/s in flight | 94.39 | 101.71 | 104.66 | +2.90% |
| Target wait P95 (ms) | 1,248.64 | 847.61 | 852.41 | +0.57% |
| Server interest to offer P95 (ms) | 4,713.65 | 4,501.11 | 4,687.48 | +4.14% |
| Client confirmation P95 (ms) | 1,307.71 | 1,069.61 | 721.24 | −32.57% |
| Final candidate to install P95 (ms) | 119.72 | 100.74 | 87.86 | −12.79% |
| Server tick interval P95 (ms) | 59.00 | 59.25 | 60.88 | +2.76% |
| Longest installation gap (ms) | 347.35 | 348.50 | 327.98 | −5.89% |
| Server CPU (s) | 62.28 | 58.58 | 60.34 | +3.00% |
| Client CPU (s) | 74.94 | 73.35 | 72.52 | −1.13% |
| Combined CPU (s) | 137.22 | 131.93 | 131.54 | −0.30% |
| Server CPU per install (ms) | 48.02 | 45.69 | 45.54 | −0.34% |
| Client CPU per install (ms) | 59.16 | 57.22 | 54.86 | −4.12% |
| Combined CPU per install (ms) | 105.80 | 102.91 | 99.50 | −3.31% |
| Installed chunks including extras | 1,283 | 1,282 | 1,322 | +3.12% |
| TCP payload both ways (MB) | 1.858 | 1.865 | 1.896 | +1.63% |
| TCP bytes per install | 1,461.30 | 1,453.35 | 1,438.79 | −1.00% |
| Combined CPU through one extra second (s) | 143.31 | 138.32 | 139.07 | +0.54% |
| TCP payload through one extra second (MB) | 2.001 | 2.001 | 2.052 | +2.53% |

The flight-only target rate improved in all three matched blocks by 1.20%, 0.16% and 0.24%. Including the initial load, the candidate finished sooner in only one of the three blocks. The median target wait rose by 4.8 ms, less than the observer's typical tick interval. Server CPU rose in all three pairs. Some time is spent waiting before the server offers a chunk, so the drop in confirmation P95 overstates the difference a player would see.

Each ordinary group had a median of one complete recovery. Total session bytes include all other traffic and varied with the number of extra chunks. An extended reading one second after completion is included because work can continue past the last target. Differences at this scale are sensitive to scheduling and sampling.

## Verified complete chunks

The two paired full-delivery flights per build exercised the same compact format on both sides. Median complete-route time changed from 13.313 to 13.244 s. Target wait P95 fell from 723.77 to 629.41 ms. Target rate fell from 97.26 to 96.08/s. The maximum installation gap rose from 366 to 398 ms. Combined CPU fell from 80.49 to 79.12 seconds. TCP payload rose from 5.482 to 5.518 MB while bytes per installed chunk fell from 4,107.84 to 4,088.57. These forced trials are separate from ordinary dual generation.

## Worker contention

The single stress flight per build held shared client workers for 1,650 ms on three legs. Both completed all 1,024 targets. Time fell from 16.410 to 16.085 s, target wait P95 from about 1,107 to 906 ms and combined CPU from 128.34 to 125.54 s. Traffic grew from 1.843 to 1.908 MB. This checks forward progress under the specified disturbance. It does not establish a bound for long flights or multiplayer sessions.

## Implementation decisions

- During sustained Relief V6 flight with compact recovery negotiated, the server limits speculative offers waiting for authority. Chunks ready for capture can use the remaining slots. Client credits, total transfers, view checks, proof requirements and the existing four-speculation limit in full mode are unchanged.
- The ore rasterizer reuses squared distances and replacement decisions, tests uncovered cells, and skips spheres safely inside an already processed sphere. The random draw precedes the containment check. The existing eligibility checks still route unsupported rules to native generation.
- The dedicated server saves a zero-bit block section as its single palette entry with no packed data. The fast path rechecks the storage after acquisition. Nonuniform sections, biome palettes and incompatible containers use the normal implementation.
- At the higher experimental ceiling of three workers, the median target wait was 800 ms and the full route took 17.605 s. Server CPU was 66.45 s and client CPU 77.41 s. The final build retains the original automatic worker policy. No change to authentication, generation seed, view distance, proof logic, or full-frame negotiation is required.

## Final signed-client confirmation

After restoring the original automatic generation limit, the final signed client was checked against two fresh controls using the original ceiling. The two pairs ran in opposite order in a later time block. Their absolute times are compared only within this block.

| Median | Previous compact | Final build | Change |
| --- | ---: | ---: | ---: |
| First target (s) | 2.990 | 2.876 | -3.81% |
| All targets (s) | 13.902 | 13.293 | -4.38% |
| New targets/s | 90.79 | 97.47 | +7.35% |
| All installs/s | 121.00 | 133.85 | +10.62% |
| Target wait P95 (ms) | 903.68 | 552.09 | -38.91% |
| Interest to offer P95 (ms) | 3,551.68 | 3,709.27 | +4.44% |
| Confirmation P95 (ms) | 890.70 | 409.15 | -54.06% |
| Final candidate to install P95 (ms) | 85.07 | 85.87 | +0.93% |
| Server tick interval P95 (ms) | 59.09 | 58.18 | -1.54% |
| Server CPU (s) | 42.76 | 44.41 | +3.86% |
| Client CPU (s) | 52.49 | 55.03 | +4.83% |
| Combined CPU (s) | 95.25 | 99.43 | +4.39% |
| CPU per install (ms) | 72.71 | 74.01 | +1.78% |
| TCP payload (MB) | 1.8338 | 1.8792 | +2.47% |
| Bytes per install | 1,399.85 | 1,397.76 | -0.15% |
| Combined CPU through one extra second (s) | 99.69 | 104.24 | +4.56% |
| TCP payload through one extra second (MB) | 1.9945 | 2.0441 | +2.48% |

In this later confirmation the target wait fell in both pairs, but only one pair was faster from connection to completion. Both processes used more CPU at the median. The candidate installed 1,344.5 chunks including extras at the median, compared with 1,310 previously. The lower per-install traffic did not offset the larger number of installs. The extra second of accounting did not remove the CPU or traffic increases.

The 18 scheduled flights and four confirmation flights completed all target checks. Their timed windows contained 28,693 install events including extra chunks and 28,712 strict matches. No strict mismatch or candidate failure was recorded. Match and install events can cross the timing boundary at different times.

## Verification and limits

- The final server generated **byte-identical** mode 3 and mode 4 frames against the previous private reference streams on AArch64 and x86-64. For 3,072 observations from three saved sets, mode 4 totaled 11,783,496 bytes, versus 12,564,952 bytes for mode 3. That preserves the **6.22%** reduction, from 4,090.15 to 3,835.77 bytes on average. Each candidate client decoded the other architecture's reference stream and reproduced every canonical snapshot. These are the [same observations](../v21-full/README.md), including two V5 visits to the same coordinates.
- Two independent V6 runs matched the earlier 768-sample digest, including the reference implementation. The authority matrix passed 18 comparisons. The V5 and V6 strict-transfer suites passed baseline reconstruction, cache, verified recovery and update ordering checks. The uniform-section tests covered six sections, each with 4,096 cells, per suite.
- The geometry comparison used 57,000 synthetic veins, 2,052,000 spheres and 12,065,596 covered cells. Row masks, traversal order and random draw counts matched the previous code. These are finite checks. They cannot guarantee identical output in every world or mod combination.
- Each of the ordinary and obfuscated core suites passed 144 tests on both AArch64 and a translated x86-64 Java runtime on the same Mac. The x86-64 result is a compatibility check. All gameplay timings here come from AArch64. No physical x86-64 server, remote client, multiplayer load or new Vanilla or C2ME comparison is represented in this study.
- One attempted confirmation was interrupted by host sleep and timed out. Its last recorded harness checkpoint was 384 targets. The log showed the next checkpoint after the host woke, about 927 seconds later. That incomplete attempt has no completion time. The full confirmation block was restarted on an awake host. The 18 scheduled runs had already finished before sleep.

Use `python3 verify.py` in this directory to validate the records. Use `python3 tables.py` to regenerate the detailed table. Data, build identifiers and the [test procedure](METHOD.md) are included. The distribution contains the regular authenticated server. The gameplay harness used an isolated login fixture built from the same gameplay sources.

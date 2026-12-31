# ABTO 0.1.1-dev · Protocol 15 study

January 1, 2027 · Minecraft Java 26.2 · Forge 65.1.3 · Temurin 25.0.3 · Apple M4

The original protocol 15 study measured 18.78% less game traffic than protocol 14. This is a separate series from the [protocol 16 retest](../v16/TRAFFIC.md). Relative to the historical 6,411,948-byte Forge baseline, protocol 15 saved 73.34% here.

## Three runs per configuration

| Metric | 14 | 15 | Change | 15 tuned | Change vs 14 |
|---|---:|---:|---:|---:|---:|
| Total bytes | 2,104,575 | 1,709,416 | -18.78% | 1,701,783 | -19.14% |
| Download bytes | 1,610,922 | 1,422,959 | -11.67% | 1,419,430 | -11.89% |
| Upload bytes | 493,653 | 285,331 | -42.20% | 282,353 | -42.80% |
| TLS records | 7,671 | 3,589 | -53.21% | 3,563 | -53.55% |
| Server CPU s | 113.90 | 111.04 | -2.51% | 100.86 | -11.45% |
| Server generation CPU s | 36.84 | 37.05 | +0.57% | 35.02 | -4.93% |
| Server codec CPU s | 4.27 | 3.72 | -12.84% | 3.73 | -12.64% |
| Client CPU s | 127.08 | 122.06 | -3.95% | 122.94 | -3.25% |
| First chunk, s | 8.75 | 8.66 | -1.06% | 8.92 | +1.90% |
| Nearby 7×7, s | 11.94 | 11.58 | -3.05% | 11.23 | -5.96% |
| All installed, s | 36.21 | 34.55 | -4.58% | 34.00 | -6.10% |

## Matched JVM settings

| Metric | 14 tuned | 15 tuned | Change |
|---|---:|---:|---:|
| Server CPU s | 112.82 | 100.86 | -10.60% |
| Server codec CPU s | 4.40 | 3.73 | -15.32% |
| Total bytes | 2,118,361 | 1,701,783 | -19.67% |
| First chunk, s | 9.26 | 8.92 | -3.71% |
| All installed, s | 39.45 | 34.00 | -13.81% |

The optional [server flags](server-cpu.args) increase the HotSpot tier-4 thresholds. This can defer compilation. With the same thresholds on both builds, median server CPU fell 10.60%. The default CPU ranges overlapped. Protocol 16 benchmarks use default compilation settings. No flags are automatically enabled.

The transport combined frequent header fields, grouped offers and proofs, skipped identical snapshot sections and encoded repeated lighting strips. Authentication, full digests and server authorization were retained. The historical audit matched 2,048 pairs across 1,024 coordinates checked twice. Independent runs matched initially and differed at 99 coordinates after unaligned simulation. Both ordinary and obfuscated core code passed 101 tests on ARM64 and translated x64.

Three fresh worlds per configuration ran on a 10-core M4 on AC power, separate JVMs, TCP loopback, 3 GiB heaps, 512 MiB initial server heap. One spectator, seed 0, view 22, simulation distance 5, V5. Server generation ceiling four, client five. The 32×32 target centered on (65536, 65536). Count game bytes from connection through installation including extras. Interpolate CPU samples at JFR boundaries. Timed runs exclude audit, intermediate and overlapping work. No native x64 or multiplayer claim is made for this build.

Run `python3 benchmarks/v15/verify.py` from the root to check [trial data](trials.csv), checksums and snapshot pairs. See [reproduction notes](../REPRODUCE.md).

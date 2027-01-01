# ABTO 0.1.5-dev speed build

**Relief V6's clearest advantage was loading a full area on a limited connection.** In the 2 Mbps test the client had all 768 targets installed in 17.06 seconds across three windows, compared with 65.38 seconds for default C2ME. Total game traffic was 1.406 MB versus 8.105 MB. Default C2ME still delivered the first target earlier. These timings describe one M4 running both endpoints and a paced loopback relay.

[How to reproduce](METHOD.md) · [Client windows](delivery.csv) · [Server regions](generation.csv) · [Content](content.csv) · [Integrity tests](checks.txt) · [Recompute tables](verify.py)

## How to choose

- **New worlds with bandwidth limits.** V6 dual generation reduced timed bytes by 82.65% at 2 Mbps and 83.42% at 5 Mbps versus default C2ME. With the 5 Mbps cap, all three windows took 17.07 seconds instead of 50.42 seconds. ABTO sends more upstream proof data. In the 2 Mbps test V6 used 0.81% more timed bytes than the earlier V5 development pair. The savings depend on the baseline and the network.
- **Fast local networks.** The default V6 median was 16.706 seconds versus 18.138 seconds for C2ME. Timed bytes fell 75.93%, but the first target took 1.024 seconds longer and combined CPU time rose 55.16%. The ranges for total time overlapped. Explicit four-worker settings reversed the result for total time, with V6 taking 15.774 seconds and C2ME 13.908 seconds. V6 saved 76.46% of bytes in that comparison.
- **Existing V5 saves.** In this sample the speed build took longer in all three client comparisons with the previous development pair. Its isolated server run finished in 16.76 seconds, down from 18.04 seconds. There is no demonstrated V5 loading advantage for players. Keep a backup and a known-good matching pair.
- **Complete snapshots.** With adaptive settings, V6 full took 14.336 seconds and 4.571 MB, using 20.96% less time, 14.25% less traffic and 0.05% more combined CPU time than C2ME. With four workers configured, V6 full took 11.902 seconds and 4.498 MB, using 14.42% less time, 14.41% less traffic and 27.09% less combined CPU time than C2ME · 4. These runs used the same JARs with a client switch. They send substantially more than dual generation. In the four-worker comparison the first target took 2.782 seconds versus 2.040 for C2ME. The median of the worst per-window P95 frame times rose from 22.12 to 30.70 ms. Peak server RSS rose from 1,376 to 1,976 MiB. Counting the gaps as well, the entire session used 5.578 MB versus 6.216 MB.
- **Host capacity.** The isolated V6 server completed 768 target positions in 9.06 seconds with 27.20 CPU seconds. Default C2ME used 12.65 seconds and 43.30 CPU seconds. Peak sampled memory was higher for V6. Dual generation also spends CPU on the client, so a server-only win can coexist with a higher total cost during play.

## What changed

Relief V6 is an opt-in Overworld preset for new worlds. It reuses climate samples on an eight-block grid, samples biomes in four vertical bands and builds rock, cave intervals, water and surface material together. It retains the structure and decoration pipeline. Ore placement batches simple replacement rules by row. A bounded extra admission pass can start more work as generation credits return. The protocol, client proofs, authoritative corrections and recovery limits remain in place.

The new preset changes terrain. In these three regions the saved V6 world had the same number of biome names and valid structure starts as V5, more ores and logs, and about 59% fewer water blocks. These observations are specific to this seed and location. The paired V5 and V6 pre-simulation checks compared optimized and reference writes **within** each preset. They do not imply equivalence between presets or universal correctness.

## Reading the tables

All modes use a join and two teleports, with 256 new target coordinates per phase. All time and bytes sum the three timed windows. The session columns include the gaps. Bytes cover both directions, extra chunks, corrections and lighting. On repeated runs each metric uses its own median. The reported range is for the total time. Open means no link cap. The 4 suffix indicates an explicit worker setting. Default ABTO uses adaptive admission. Full indicates the client requested complete verified snapshots.

All open-link V6 and C2ME rows have three runs each per parallelism setting. Other link and server rows are single trials. The same seed gives different terrain under standard Minecraft, Ordered V5 and Relief V6. All timings come from macOS on Apple Silicon. The x86_64 check used Rosetta to compare the terrain field. Multiplayer saturation, real WAN conditions and native Intel/AMD speed remain unmeasured.

## End-to-end delivery

| Link | Build | Runs | Join first, s | All 768, s | Range, s | Targets/s | Down, MB | Up, MB | Both, MB |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Open | C2ME | 3 | 2.256 | 18.138 | 17.268–18.912 | 42.3 | 5.328 | 0.003 | 5.331 |
| Open | C2ME · 4 | 3 | 2.040 | 13.908 | 13.620–15.566 | 55.2 | 5.253 | 0.003 | 5.256 |
| Open | Previous V5 | 1 | 3.858 | 25.488 | — | 30.1 | 1.280 | 0.122 | 1.403 |
| Open | Revised V5 | 1 | 4.789 | 26.614 | — | 28.9 | 1.318 | 0.123 | 1.441 |
| Open | Relief V6 | 3 | 3.280 | 16.706 | 16.552–17.364 | 46.0 | 1.167 | 0.115 | 1.283 |
| Open | Relief V6 · 4 | 3 | 3.163 | 15.774 | 15.286–16.032 | 48.7 | 1.124 | 0.115 | 1.237 |
| Open | Relief V6 · full | 3 | 3.196 | 14.336 | 11.253–14.599 | 53.6 | 4.495 | 0.077 | 4.571 |
| Open | Relief V6 · full · 4 | 3 | 2.782 | 11.902 | 11.255–13.061 | 64.5 | 4.422 | 0.075 | 4.498 |
| 5 Mbps | C2ME | 1 | 2.136 | 50.422 | — | 15.2 | 7.944 | 0.011 | 7.955 |
| 5 Mbps | Previous V5 | 1 | 4.654 | 26.649 | — | 28.8 | 1.279 | 0.123 | 1.403 |
| 5 Mbps | Revised V5 | 1 | 4.935 | 28.097 | — | 27.3 | 1.281 | 0.124 | 1.405 |
| 5 Mbps | Relief V6 | 1 | 3.840 | 17.066 | — | 45.0 | 1.200 | 0.119 | 1.319 |
| 2 Mbps | C2ME | 1 | 2.323 | 65.377 | — | 11.7 | 8.090 | 0.014 | 8.105 |
| 2 Mbps | C2ME · 4 | 1 | 2.016 | 64.400 | — | 11.9 | 7.709 | 0.014 | 7.723 |
| 2 Mbps | Previous V5 | 1 | 3.857 | 21.419 | — | 35.9 | 1.268 | 0.127 | 1.395 |
| 2 Mbps | Revised V5 | 1 | 5.281 | 27.126 | — | 28.3 | 1.325 | 0.127 | 1.452 |
| 2 Mbps | Relief V6 | 1 | 3.349 | 17.056 | — | 45.0 | 1.275 | 0.131 | 1.406 |

## Relative changes

A negative percentage means less time or fewer bytes. Throughput is the reference time divided by the candidate time.

| Link | Candidate | Reference | Throughput | All time | First time | Bytes | Server CPU | Client CPU | Combined CPU |
|---|---|---|---:|---:|---:|---:|---:|---:|---:|
| Open | Relief V6 | C2ME | 1.09× | -7.90% | +45.39% | -75.93% | -3.30% | +293.77% | +55.16% |
| Open | Relief V6 | C2ME · 4 | 0.83× | +20.12% | +60.78% | -75.59% | -22.78% | +272.50% | +29.65% |
| Open | Relief V6 · 4 | C2ME · 4 | 0.88× | +13.42% | +55.05% | -76.46% | -22.06% | +264.27% | +29.18% |
| Open | Relief V6 · full | C2ME | 1.27× | -20.96% | +41.67% | -14.25% | -8.87% | +37.90% | +0.05% |
| Open | Relief V6 · full · 4 | C2ME · 4 | 1.17× | -14.42% | +36.37% | -14.41% | -35.83% | +10.68% | -27.09% |
| Open | Relief V6 · full | Relief V6 | 1.17× | -14.19% | -2.56% | +256.25% | -5.76% | -64.98% | -35.52% |
| Open | Relief V6 · full · 4 | Relief V6 · 4 | 1.33× | -24.55% | -12.05% | +263.59% | -17.67% | -69.62% | -43.57% |
| Open | Relief V6 | Previous V5 | 1.53× | -34.46% | -14.98% | -8.51% | -27.49% | -36.11% | -31.19% |
| Open | Relief V6 | Revised V5 | 1.59× | -37.23% | -31.51% | -10.94% | -31.73% | -37.41% | -33.88% |
| Open | Revised V5 | Previous V5 | 0.96× | +4.42% | +24.13% | +2.72% | +6.21% | +2.08% | +4.06% |
| Open | Revised V5 | C2ME | 0.68× | +46.73% | +112.28% | -72.98% | +41.63% | +529.14% | +134.64% |
| 5 Mbps | Relief V6 | C2ME | 2.95× | -66.15% | +79.78% | -83.42% | -30.76% | +155.49% | +6.19% |
| 5 Mbps | Relief V6 | Previous V5 | 1.56× | -35.96% | -17.49% | -5.96% | -30.19% | -39.57% | -35.00% |
| 5 Mbps | Relief V6 | Revised V5 | 1.65× | -39.26% | -22.19% | -6.11% | -33.91% | -43.10% | -38.64% |
| 5 Mbps | Revised V5 | Previous V5 | 0.95× | +5.43% | +6.04% | +0.16% | +5.63% | +6.21% | +5.93% |
| 5 Mbps | Revised V5 | C2ME | 1.79× | -44.28% | +131.04% | -82.34% | +4.76% | +349.01% | +73.07% |
| 2 Mbps | Relief V6 | C2ME | 3.83× | -73.91% | +44.17% | -82.65% | -33.85% | +140.34% | +2.77% |
| 2 Mbps | Relief V6 | C2ME · 4 | 3.78× | -73.52% | +66.12% | -81.79% | -46.23% | +123.63% | -14.19% |
| 2 Mbps | Relief V6 | Previous V5 | 1.26× | -20.37% | -13.17% | +0.81% | -12.37% | -19.91% | -16.24% |
| 2 Mbps | Relief V6 | Revised V5 | 1.59× | -37.12% | -36.58% | -3.16% | -33.09% | -39.08% | -36.17% |
| 2 Mbps | Revised V5 | Previous V5 | 0.79× | +26.64% | +36.92% | +4.10% | +30.97% | +31.47% | +31.22% |
| 2 Mbps | Revised V5 | C2ME | 2.41× | -58.51% | +127.34% | -82.08% | -1.13% | +294.50% | +61.01% |

## Process costs and entire connection

The last two columns include both gaps. The other columns cover timed windows. Each P95 value is the highest of three per-window P95 frame intervals, then the median across runs.

| Link | Build | Server CPU s | Client CPU s | Both CPU s | Server MiB | Client MiB | Max P95, ms | Session s | Session MB |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Open | C2ME | 65.36 | 15.41 | 80.77 | 1556 | 1148 | 20.71 | 19.813 | 6.043 |
| Open | C2ME · 4 | 81.84 | 16.29 | 96.66 | 1376 | 1149 | 22.12 | 15.578 | 6.216 |
| Open | Previous V5 | 87.16 | 94.97 | 182.13 | 2051 | 1850 | 28.12 | 27.202 | 1.529 |
| Open | Revised V5 | 92.57 | 96.95 | 189.52 | 1888 | 2034 | 29.31 | 28.339 | 1.524 |
| Open | Relief V6 | 63.20 | 60.68 | 125.32 | 1438 | 1639 | 34.81 | 18.396 | 1.451 |
| Open | Relief V6 · 4 | 63.79 | 59.34 | 124.87 | 1685 | 1602 | 38.14 | 17.459 | 1.393 |
| Open | Relief V6 · full | 59.56 | 21.25 | 80.81 | 1903 | 1188 | 30.68 | 16.010 | 5.425 |
| Open | Relief V6 · full · 4 | 52.52 | 18.03 | 70.47 | 1976 | 1182 | 30.70 | 13.569 | 5.578 |
| 5 Mbps | C2ME | 94.20 | 23.32 | 117.52 | 1180 | 1136 | 18.92 | 52.092 | 8.156 |
| 5 Mbps | Previous V5 | 93.42 | 98.59 | 192.01 | 1548 | 1827 | 25.66 | 28.341 | 1.512 |
| 5 Mbps | Revised V5 | 98.68 | 104.71 | 203.39 | 1913 | 1778 | 31.82 | 29.800 | 1.509 |
| 5 Mbps | Relief V6 | 65.22 | 59.58 | 124.80 | 1499 | 1623 | 34.84 | 18.778 | 1.509 |
| 2 Mbps | C2ME | 97.06 | 25.83 | 122.89 | 1300 | 1144 | 35.63 | 67.049 | 8.306 |
| 2 Mbps | C2ME · 4 | 119.41 | 27.76 | 147.17 | 1196 | 1168 | 35.91 | 66.069 | 7.919 |
| 2 Mbps | Previous V5 | 73.27 | 77.51 | 150.78 | 1765 | 1773 | 23.26 | 23.096 | 1.518 |
| 2 Mbps | Revised V5 | 95.96 | 101.90 | 197.86 | 1669 | 1822 | 26.88 | 28.815 | 1.551 |
| 2 Mbps | Relief V6 | 64.21 | 62.08 | 126.29 | 1664 | 1608 | 25.32 | 18.732 | 1.621 |

## Dedicated server with no player

One fresh world per row. Each region contains 256 target coordinates. Readiness includes generation dependencies and the observation delay.

| Build | Region 1, s | Region 2, s | Region 3, s | All 768, s | Targets/s | CPU s | Peak MiB |
|---|---:|---:|---:|---:|---:|---:|---:|
| C2ME | 5.272 | 4.101 | 3.278 | 12.651 | 60.7 | 43.30 | 1367 |
| C2ME · 4 | 4.877 | 3.109 | 2.667 | 10.653 | 72.1 | 64.19 | 1492 |
| Previous V5 | 6.449 | 7.329 | 4.266 | 18.044 | 42.6 | 42.21 | 1521 |
| Revised V5 | 5.782 | 6.827 | 4.155 | 16.764 | 45.8 | 42.90 | 1870 |
| Relief V6 | 3.759 | 2.914 | 2.387 | 9.060 | 84.8 | 27.20 | 1730 |
| Relief V6 · 4 | 3.391 | 2.126 | 2.132 | 7.649 | 100.4 | 29.39 | 1668 |

## Saved target regions

From the first unshaped run for each profile. These are post-simulation observations in the saved world. The pristine comparison is in [checks.txt](checks.txt).

| Build | Chunks | Biomes | Structure starts | Ore blocks | Logs | Leaves | Water blocks |
|---|---:|---:|---:|---:|---:|---:|---:|
| C2ME | 768 | 15 | 5 | 301,167 | 19,952 | 169,257 | 876,927 |
| Previous V5 | 768 | 15 | 5 | 306,207 | 17,387 | 144,571 | 945,055 |
| Revised V5 | 768 | 15 | 5 | 306,207 | 17,387 | 144,571 | 945,023 |
| Relief V6 | 768 | 15 | 5 | 331,646 | 18,592 | 158,106 | 383,509 |

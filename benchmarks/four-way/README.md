# Vanilla, Forge, C2ME and ABTO 0.1.3

[Detailed tables](TABLES.md) · [Conditions and method](METHOD.md) · [48 phase measurements](measured.csv) · [75 historical runs](HISTORY.md) · [Project home](../../README.md)

**ABTO used the least game traffic. C2ME finished loading all 256 targets first.** Both outcomes held in every phase of every block. Over the three timed windows, ABTO used **1.209 MB** compared with **5.711 MB** for Vanilla, **5.823 MB** for Forge and **6.028 MB** for C2ME. That saved 78.83%, 79.23% and 79.94%, respectively. The cost was higher upload and CPU use, especially on the client.

![Median game traffic, time to install 256 target chunks and combined CPU time for four server stacks, with ranges across four runs](overview.svg)

We ran four blocks on an Intel Core i5-14600KF server and an Apple M4 client. Each block started four separate worlds, one per server. Each world had one spectator join, teleport to another fresh area and reconnect there. All 48 stages finished. Each server ran in every launch position once.

**Vanilla** is the Mojang server without a mod loader. **Forge** is Forge 65.1.3 without server mods. **C2ME** runs on Fabric with its default settings. **ABTO** is the instrumented 0.1.3 implementation on Forge using the default settings. The client always used a Forge observer. ABTO generates V5 terrain while the other servers generate standard terrain. The comparison includes those differences. A separate play session remained active on the same hardware.

## Time and traffic by phase

Each cell is a median across four worlds. Times are seconds from the start of the phase to installation. Traffic is game TCP payload in decimal MB, including uploads, downloads, control messages and extra chunks. Completion can precede the final rendered frame.

| Phase | Server | First | Nearby 7×7 | All 256 | Both ways (MB) | Server CPU (s) | Client CPU (s) |
|---|---|---:|---:|---:|---:|---:|---:|
| Join | Vanilla | 4.208 | 4.890 | 9.052 | 1.807 | 37.06 | 9.40 |
| Join | Forge | 4.648 | 5.349 | 9.506 | 1.840 | 39.63 | 10.27 |
| Join | C2ME | 3.577 | 3.799 | 5.043 | 2.183 | 40.86 | 7.84 |
| Join | ABTO | 3.643 | 4.785 | 7.300 | 0.527 | 35.89 | 44.22 |
| Teleport | Vanilla | 1.067 | 2.327 | 6.856 | 1.687 | 27.19 | 3.08 |
| Teleport | Forge | 1.107 | 2.446 | 7.079 | 1.745 | 28.00 | 3.08 |
| Teleport | C2ME | 0.502 | 0.835 | 1.547 | 1.554 | 23.06 | 1.54 |
| Teleport | ABTO | 2.227 | 2.783 | 5.804 | 0.318 | 30.17 | 21.18 |
| Reconnect | Vanilla | 0.369 | 0.777 | 2.172 | 2.231 | 11.25 | 1.30 |
| Reconnect | Forge | 0.894 | 1.254 | 2.572 | 2.247 | 11.40 | 1.93 |
| Reconnect | C2ME | 0.344 | 0.535 | 1.452 | 2.277 | 6.48 | 0.95 |
| Reconnect | ABTO | 2.326 | 2.702 | 5.757 | 0.369 | 19.76 | 14.70 |

## How much traffic did ABTO save?

| Compared with | Join | Teleport | Reconnect | Three windows combined |
|---|---:|---:|---:|---:|
| Vanilla | 70.84% | 81.18% | 83.46% | 78.83% |
| Forge | 71.37% | 81.80% | 83.58% | 79.23% |
| C2ME | 75.87% | 79.56% | 83.80% | 79.94% |

The combined column sums the three windows within each world first, then compares medians. This gives equal workloads of 768 target visits to 512 distinct positions per world. The figures exclude SSH overhead, TCP/IP headers, retransmissions and the gaps between windows. Results for continuous flight, multiple active players and public Internet connections remain unmeasured by this experiment.

- **Uploads grew.** On entry the ABTO client sent 39,021 bytes, compared with 887 for Vanilla and 535 for C2ME. The reduction in downloads outweighed the extra upload. [Breakdown by direction](TABLES.md#traffic-by-direction)
- **The servers sent different amounts of surrounding terrain.** On reconnect the client installed a median of 31 extra positions with ABTO and 162.5 with C2ME. Dividing by all observed installations gives 1,287 B per position with ABTO and 5,428 B with C2ME, a 76.29% reduction. That normalization still includes connection overhead. [Traffic by milestone](TABLES.md#traffic-by-milestone)

## Where did the time go?

- **Join.** ABTO’s median completion time was 19.35% shorter than Vanilla’s and 44.78% longer than C2ME’s. The first target was installed about 66 ms later than C2ME. The gap grew to 2.26 s by the last target. ABTO used 12.18% less server CPU time than C2ME, while client CPU time was 5.64 times as high.
- **Teleport.** ABTO took 2.227 s to the first target and 5.804 s to finish. Vanilla got the first target sooner, at 1.067 s, then finished at 6.856 s. ABTO finished before Vanilla in three of four trials. C2ME finished all 256 in 1.547 s.
- **Reconnect.** ABTO took 5.757 s, compared with 2.172 s for Vanilla and 1.452 s for C2ME. The ABTO recordings contained no cache hits or cache patches. This run provides no evidence of a cache speedup. The [earlier 81-chunk experiment](../v18/README.md#reconnects-on-one-m4) used a different protocol and workload.
- **Total CPU cost.** Over the three windows ABTO used 85.26 server CPU seconds and 81.25 client CPU seconds. Vanilla used 76.49 and 13.66, respectively. ABTO therefore used more CPU time on both machines over the full sequence. CPU seconds accumulate across threads and are distinct from elapsed seconds.
- **Frame timing.** On join, the median of each run’s frame P95 was 20.91 ms with ABTO, 26.06 ms with C2ME and 16.95 ms with Vanilla. ABTO’s median worst frame was longer than C2ME’s. A hidden 60 FPS window and different numbers of visible frames limit this comparison. [Frames, server pauses and tick samples](TABLES.md#frame-times-and-server-events)

## Reliability and limits

The [session counters](sessions.csv) show 6,325 accepted ABTO transfers and 6,423 initial correction events across four complete sessions, including work outside the timed windows. The counters describe different stages and can include different positions. They cannot be subtracted to count mismatches. We observed zero strict mismatches, full recoveries or server lag warnings. This workload did not inject faults or compare every snapshot byte for byte.

The [separate protocol 18 audit and recovery tests](../v18/RELEASE-CHECKS.md) cover 1,024 distinct positions at two stages and an independent fault-injection exercise. These are observations on specific fixtures. Four trials per configuration on one seed cannot establish universal speed, consistency or reliability. The [earlier 1,024-target studies](HISTORY.md) use other settings and remain separate.

## Check the numbers offline

Use Python 3.10 or newer from the repository root. The first command checks the raw counters and rebuilds the derived CSV files in memory. The others check the chart, tables and historical results against their sources.

```sh
python3 -B benchmarks/four-way/verify.py
python3 -B benchmarks/four-way/report.py
python3 -B benchmarks/four-way/archive.py
```

[Phase events](trials.csv) · [CPU samples](cpu.csv) · [Server events](server-events.csv) · [Sessions](sessions.csv) · [Checksums](SHA256SUMS)

[Per-phase results](measured.csv) · [Per-world totals](windows.csv) · [Ranges and medians](summary.csv) · [Percent changes and paired counts](comparisons.csv)

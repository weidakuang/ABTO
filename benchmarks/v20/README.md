# ABTO 0.1.5-dev · Delivery, generation and recovery

**ABTO used the least traffic. C2ME delivered all targets fastest.** This development test used a single M4 Mac, one client and a local dedicated server. ABTO used V5 terrain. Vanilla and C2ME used standard terrain. The three windows were a join and two teleports, each to 256 fresh targets. No native x64 performance or multi-user claim follows from these results.

## What changed

- **Default dual generation.** Total traffic was 1.459 MB, 71.04% below Vanilla and 72.87% below C2ME. Relative to 0.1.4, wait fell 4.63%, total CPU time fell 3.57% and traffic fell 1.66%. These small deltas need repeated trials. The first target at login took 6.473 s versus 6.365 s, and P95 frame time during that window rose from 26.89 to 30.55 ms.
- **Full transfer.** With `-Dabto.preferFullChunks=true` the client used 70.67% less CPU time than 0.1.4. At 4.584 MB this profile used 9.06% less traffic than Vanilla and 14.81% less than C2ME. It used over three times the bytes of dual generation. It missed the 60% savings target.
- **Server only.** Adaptive 0.1.5 consumed 9.83% less CPU time than 0.1.4 but took 8.34% longer. Fixing generation at four workers shortened the 0.1.5 server wait by 24.61% and raised CPU time by 40.50%. Compared with four-worker C2ME, it took 15.45% longer and used 20.48% less server CPU time. Live delivery added substantial client and verification work.
- **Recovery.** With the same captured V5 content, the mean recovery body fell from 10,933.3 to 4,245.5 bytes. All 2,048 recorded samples across two captures of the same 1,024 positions reconstructed exactly. The 61.17% size reduction applies to recovery bodies relative to protocol 19. It is separate from whole-connection savings.

## Recompute

Run `python3 verify.py` in this directory with assertions enabled. It checks the recorded rows, cross-architecture digest agreement and payload totals, then prints the tables below. Replaying the world data itself requires local capture files.

[Setup and limitations](METHOD.md) · [Live delivery](delivery.csv) · [Server only](generation.csv) · [Recovery](recovery.csv) · [Architecture checks](architectures.txt)

## Delivery on one machine with two JVMs

Each row sums three windows of 256 targets. Peak RSS is the highest sample. The final three rows use a separate four-worker configuration.

| Build | Both ways, MB | Sum of waits, s | Server CPU, s | Client CPU, s | Total CPU, s | Server peak, MiB | Client peak, MiB |
|---|---:|---:|---:|---:|---:|---:|---:|
| Vanilla | 5.040 | 33.621 | 107.64 | 25.62 | 133.26 | 1,340 | 1,142 |
| C2ME | 5.380 | 24.118 | 86.17 | 22.67 | 108.84 | 1,343 | 1,130 |
| ABTO 0.1.4 | 1.484 | 38.611 | 121.81 | 129.58 | 251.39 | 1,705 | 1,845 |
| ABTO 0.1.5 dual | 1.459 | 36.823 | 115.37 | 127.05 | 242.42 | 1,503 | 1,836 |
| ABTO 0.1.5 full | 4.584 | 34.394 | 104.33 | 38.01 | 142.34 | 1,806 | 1,202 |
| C2ME · 4 | 5.229 | 19.483 | 110.02 | 26.37 | 136.39 | 1,258 | 1,167 |
| ABTO 0.1.5 dual · 4 | 1.495 | 34.727 | 134.10 | 127.97 | 262.07 | 2,092 | 1,608 |
| ABTO 0.1.5 full · 4 | 4.605 | 29.445 | 130.35 | 38.87 | 169.22 | 1,706 | 1,186 |

### Relative changes

Each percentage is the ratio of the three-window totals minus one. A negative value is a reduction.

| Build | Reference | Traffic | Wait | Server CPU | Client CPU | Total CPU |
|---|---|---:|---:|---:|---:|---:|
| ABTO 0.1.5 dual | Vanilla | -71.04% | +9.52% | +7.18% | +395.90% | +81.92% |
| ABTO 0.1.5 dual | C2ME | -72.87% | +52.68% | +33.89% | +460.43% | +122.73% |
| ABTO 0.1.5 dual | ABTO 0.1.4 | -1.66% | -4.63% | -5.29% | -1.95% | -3.57% |
| ABTO 0.1.5 full | Vanilla | -9.06% | +2.30% | -3.08% | +48.36% | +6.81% |
| ABTO 0.1.5 full | C2ME | -14.81% | +42.61% | +21.07% | +67.67% | +30.78% |
| ABTO 0.1.5 full | ABTO 0.1.4 | +208.87% | -10.92% | -14.35% | -70.67% | -43.38% |
| ABTO 0.1.5 dual · 4 | C2ME · 4 | -71.42% | +78.24% | +21.89% | +385.29% | +92.15% |
| ABTO 0.1.5 dual · 4 | ABTO 0.1.5 dual | +2.41% | -5.69% | +16.23% | +0.72% | +8.11% |
| ABTO 0.1.5 full · 4 | C2ME · 4 | -11.93% | +51.13% | +18.48% | +47.40% | +24.07% |
| ABTO 0.1.5 full · 4 | ABTO 0.1.5 full | +0.47% | -14.39% | +24.94% | +2.26% | +18.88% |

### Individual windows

| Phase | Build | Down, MB | Up, kB | First, s | All 256, s | P95 frame, ms | Chunks resident at finish |
|---|---|---:|---:|---:|---:|---:|---:|
| Join | Vanilla | 1.811 | 1.5 | 3.569 | 13.919 | 20.65 | 283 |
| Join | C2ME | 2.107 | 1.6 | 3.462 | 10.460 | 21.27 | 272 |
| Join | ABTO 0.1.4 | 0.488 | 45.4 | 6.365 | 14.322 | 26.89 | 288 |
| Join | ABTO 0.1.5 dual | 0.488 | 45.2 | 6.473 | 14.236 | 30.55 | 288 |
| Join | ABTO 0.1.5 full | 1.613 | 30.5 | 5.100 | 11.204 | 25.32 | 289 |
| Join | C2ME · 4 | 2.043 | 1.4 | 2.441 | 8.770 | 24.24 | 272 |
| Join | ABTO 0.1.5 dual · 4 | 0.475 | 44.4 | 4.642 | 12.506 | 29.01 | 272 |
| Join | ABTO 0.1.5 full · 4 | 1.592 | 31.2 | 5.065 | 10.612 | 28.53 | 289 |
| Teleport 1 | Vanilla | 1.618 | 1.3 | 1.603 | 10.053 | 19.15 | 419 |
| Teleport 1 | C2ME | 1.595 | 1.3 | 1.703 | 7.449 | 19.77 | 409 |
| Teleport 1 | ABTO 0.1.4 | 0.283 | 43.2 | 5.727 | 14.615 | 19.53 | 420 |
| Teleport 1 | ABTO 0.1.5 dual | 0.277 | 42.3 | 5.029 | 14.074 | 21.81 | 408 |
| Teleport 1 | ABTO 0.1.5 full | 1.498 | 29.5 | 3.336 | 11.697 | 20.12 | 460 |
| Teleport 1 | C2ME · 4 | 1.570 | 1.1 | 1.212 | 5.712 | 19.72 | 414 |
| Teleport 1 | ABTO 0.1.5 dual · 4 | 0.285 | 45.3 | 5.615 | 13.278 | 23.36 | 400 |
| Teleport 1 | ABTO 0.1.5 full · 4 | 1.550 | 30.8 | 3.267 | 9.913 | 22.95 | 459 |
| Teleport 2 | Vanilla | 1.607 | 1.3 | 2.246 | 9.649 | 19.99 | 544 |
| Teleport 2 | C2ME | 1.674 | 1.2 | 1.220 | 6.209 | 19.90 | 537 |
| Teleport 2 | ABTO 0.1.4 | 0.583 | 41.5 | 4.327 | 9.674 | 21.92 | 544 |
| Teleport 2 | ABTO 0.1.5 dual | 0.565 | 41.3 | 3.791 | 8.513 | 25.40 | 531 |
| Teleport 2 | ABTO 0.1.5 full | 1.382 | 30.1 | 5.556 | 11.493 | 20.19 | 603 |
| Teleport 2 | C2ME · 4 | 1.613 | 1.0 | 1.005 | 5.001 | 20.95 | 546 |
| Teleport 2 | ABTO 0.1.5 dual · 4 | 0.604 | 40.7 | 4.322 | 8.943 | 26.34 | 524 |
| Teleport 2 | ABTO 0.1.5 full · 4 | 1.373 | 28.7 | 4.219 | 8.920 | 25.70 | 606 |

## Server-only generation and loading

Each region has 256 targets. Rates count targets per second. The server can also generate neighboring chunks.

| Build | Region 1, s | Region 2, s | Region 3, s | Sum, s | Targets/s | Server CPU, s | Peak MiB |
|---|---:|---:|---:|---:|---:|---:|---:|
| Vanilla | 9.213 | 8.340 | 6.726 | 24.279 | 31.63 | 76.04 | 1,436 |
| C2ME · default (2) | 6.661 | 4.888 | 4.172 | 15.721 | 48.85 | 54.80 | 1,501 |
| ABTO 0.1.4 · adaptive (2) | 7.080 | 7.712 | 4.908 | 19.700 | 38.98 | 51.15 | 1,649 |
| ABTO 0.1.5 · adaptive (2) | 8.465 | 7.901 | 4.976 | 21.342 | 35.99 | 46.12 | 1,680 |
| ABTO 0.1.5 · adaptive (4) | 6.257 | 8.164 | 5.237 | 19.658 | 39.07 | 56.04 | 1,613 |
| ABTO 0.1.5 · fixed 2 | 6.879 | 6.123 | 4.171 | 17.173 | 44.72 | 55.18 | 1,806 |
| ABTO 0.1.5 · fixed 4 | 6.541 | 5.624 | 3.925 | 16.090 | 47.73 | 64.80 | 1,594 |
| C2ME · 4 | 5.952 | 4.247 | 3.738 | 13.937 | 55.11 | 81.49 | 1,364 |

## Full chunk replay

| Full chunk | Mean bytes | Mean encode, µs | Mean decode, µs |
|---|---:|---:|---:|
| Minecraft packet, deflate level 6 | 5,382.3 | — | — |
| Protocol 19 recovery | 10,933.3 | 575.4 | 493.5 |
| Protocol 20 recovery | 4,245.5 | 446.1 | 394.3 |

Mean protocol 20 recovery size was 61.17% lower than protocol 19 recovery.

Mean protocol 20 recovery size was 21.12% lower than the reconstructed Minecraft packet.

The recovery payload was smaller in 2,048 of 2,048 recorded pairs.

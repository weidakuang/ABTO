# Four-way benchmark tables

[Overview](README.md) · [Method](METHOD.md) · [Per-run values](measured.csv) · [Ranges](summary.csv) · [Paired counts](comparisons.csv)

Values are medians across four fresh worlds per stack. Parentheses give the lowest and highest values where shown. The median of a sum can differ from the sum of medians. Each phase targets 256 columns. The observer uses the same Forge client base on every server.

## Sum of the three timed windows

Each row combines a join, a teleport and a reconnect. We add the windows within each world before computing medians. The totals cover 768 visits to 512 distinct target positions, excluding time between the windows. [Per-world sums](windows.csv)

| Server | Time (s) | Down (B) | Up (B) | Total (B) | Server CPU (s) | Client CPU (s) | Sum CPU (s) |
|---|---:|---:|---:|---:|---:|---:|---:|
| Vanilla | 18.130 | 5,708,963.5 | 2,379 | 5,711,315.5 | 76.49 | 13.66 | 89.68 |
| Forge | 19.231 | 5,819,267.5 | 3,684 | 5,822,978.5 | 79.01 | 15.32 | 94.44 |
| C2ME | 8.048 | 6,026,353 | 1,331.5 | 6,027,676 | 70.27 | 10.47 | 80.12 |
| ABTO | 18.861 | 1,094,340 | 115,935 | 1,209,330.5 | 85.26 | 81.25 | 166.50 |

## Installation time

Times in seconds. Player means that the player chunk is present and the loading UI has closed. Teleport starts in an open world. Throughput includes the initial wait.

| Phase · server | First | Player | 7×7 | All (range) | After first | After 7×7 | Targets/s |
|---|---:|---:|---:|---:|---:|---:|---:|
| Join · Vanilla | 4.208 | 4.263 | 4.890 | 9.052 (9.004–9.310) | 4.886 | 4.217 | 28.28 |
| Join · Forge | 4.648 | 4.692 | 5.349 | 9.506 (8.801–9.803) | 4.878 | 4.177 | 26.93 |
| Join · C2ME | 3.577 | 3.624 | 3.799 | 5.043 (4.951–5.153) | 1.488 | 1.255 | 50.77 |
| Join · ABTO | 3.643 | 3.664 | 4.785 | 7.300 (7.056–7.807) | 3.692 | 2.660 | 35.08 |
| Teleport · Vanilla | 1.067 | — | 2.327 | 6.856 (6.836–6.950) | 5.789 | 4.529 | 37.34 |
| Teleport · Forge | 1.107 | — | 2.446 | 7.079 (6.944–7.357) | 6.005 | 4.721 | 36.17 |
| Teleport · C2ME | 0.502 | — | 0.835 | 1.547 (1.538–1.615) | 1.045 | 0.731 | 165.53 |
| Teleport · ABTO | 2.227 | — | 2.783 | 5.804 (5.489–6.982) | 3.576 | 3.051 | 44.14 |
| Reconnect · Vanilla | 0.369 | 0.371 | 0.777 | 2.172 (1.963–2.399) | 1.778 | 1.414 | 117.88 |
| Reconnect · Forge | 0.894 | 0.897 | 1.254 | 2.572 (2.405–2.745) | 1.736 | 1.370 | 99.61 |
| Reconnect · C2ME | 0.344 | 0.362 | 0.535 | 1.452 (1.364–1.552) | 1.117 | 0.916 | 176.48 |
| Reconnect · ABTO | 2.326 | 2.378 | 2.702 | 5.757 (5.642–5.849) | 3.455 | 3.045 | 44.47 |

## Traffic by direction

Both directions in bytes, including game traffic for extra positions. Up share is calculated within each trial. Native full counts incoming standard full chunk packets. ABTO corrections and recovery packets take a separate path.

| Phase · server | Down | Up | Up share (%) | Total (range) | Extra positions | Native full |
|---|---:|---:|---:|---:|---:|---:|
| Join · Vanilla | 1,805,740 | 887 | 0.05 | 1,806,648.5 (1,796,462–1,815,058) | 31 | 287 |
| Join · Forge | 1,838,295.5 | 1,537 | 0.08 | 1,839,844 (1,828,799–1,865,335) | 28 | 284 |
| Join · C2ME | 2,182,444.5 | 535 | 0.02 | 2,182,974.5 (2,159,546–2,217,916) | 50.5 | 327.5 |
| Join · ABTO | 488,387.5 | 39,021 | 7.38 | 526,794.5 (517,671–531,401) | 24.5 | 0 |
| Teleport · Vanilla | 1,686,397.5 | 906 | 0.05 | 1,687,303.5 (1,636,809–1,716,301) | 33 | 304.5 |
| Teleport · Forge | 1,744,131 | 919.5 | 0.05 | 1,745,050.5 (1,711,163–1,767,025) | 33 | 314 |
| Teleport · C2ME | 1,553,434.5 | 343 | 0.02 | 1,553,779 (1,538,167–1,596,798) | 19 | 275 |
| Teleport · ABTO | 279,243 | 38,348.5 | 12.16 | 317,591.5 (305,490–328,058) | 24 | 0 |
| Reconnect · Vanilla | 2,230,249.5 | 581.5 | 0.03 | 2,230,878.5 (2,183,222–2,250,942) | 155.5 | 411.5 |
| Reconnect · Forge | 2,246,088.5 | 1,226 | 0.05 | 2,247,329.5 (2,218,404–2,251,020) | 150 | 406 |
| Reconnect · C2ME | 2,276,822.5 | 452 | 0.02 | 2,277,286 (2,210,395–2,292,623) | 162.5 | 420 |
| Reconnect · ABTO | 330,086.5 | 39,023 | 10.58 | 368,933.5 (368,418–369,647) | 31 | 0 |

## Traffic by milestone

First and 7×7 include both directions through each milestone. The next two columns show remaining traffic. B/installed divides phase bytes by 256 plus the observed extra positions. The ratios include control traffic and give an estimate of cost per position.

| Phase · server | First (B) | 7×7 (B) | After first (B) | After 7×7 (B) | B/target | B/installed |
|---|---:|---:|---:|---:|---:|---:|
| Join · Vanilla | 103,398.5 | 360,159 | 1,694,233.5 | 1,448,554.5 | 7,057.2 | 6,323.3 |
| Join · Forge | 153,201 | 410,731 | 1,686,108.5 | 1,430,116.5 | 7,186.9 | 6,478.3 |
| Join · C2ME | 80,751 | 422,879.5 | 2,103,137.5 | 1,779,421.5 | 8,527.2 | 7,125.0 |
| Join · ABTO | 82,268 | 211,558 | 444,540.5 | 314,730 | 2,057.8 | 1,880.0 |
| Teleport · Vanilla | 117,006 | 346,251 | 1,570,667 | 1,341,305 | 6,591.0 | 5,838.4 |
| Teleport · Forge | 176,079 | 405,608.5 | 1,570,171.5 | 1,340,699 | 6,816.6 | 6,038.2 |
| Teleport · C2ME | 13,622 | 306,010.5 | 1,540,157 | 1,249,118 | 6,069.4 | 5,650.1 |
| Teleport · ABTO | 33,495.5 | 89,238.5 | 282,710 | 228,940.5 | 1,240.6 | 1,122.3 |
| Reconnect · Vanilla | 63,209 | 332,797 | 2,172,185.5 | 1,903,565 | 8,714.4 | 5,415.9 |
| Reconnect · Forge | 115,026.5 | 396,416 | 2,132,299.5 | 1,854,366.5 | 8,778.6 | 5,530.2 |
| Reconnect · C2ME | 63,228.5 | 325,684.5 | 2,214,089.5 | 1,953,302 | 8,895.6 | 5,427.6 |
| Reconnect · ABTO | 92,105.5 | 134,020 | 276,612.5 | 234,613.5 | 1,441.1 | 1,286.9 |

## CPU cost

CPU seconds count time across threads. Shares divide by the endpoint’s available logical CPU time. Per-target values include all work during the window.

| Phase · server | Server (s) | Client (s) | Sum (s) | Server % | Client % | Server ms/target | Client ms/target |
|---|---:|---:|---:|---:|---:|---:|---:|
| Join · Vanilla | 37.06 | 9.40 | 45.95 | 20.29 | 10.22 | 144.75 | 36.72 |
| Join · Forge | 39.63 | 10.27 | 50.04 | 20.53 | 10.79 | 154.79 | 40.13 |
| Join · C2ME | 40.86 | 7.84 | 48.39 | 40.52 | 15.78 | 159.61 | 30.63 |
| Join · ABTO | 35.89 | 44.22 | 80.11 | 24.41 | 59.86 | 140.18 | 172.75 |
| Teleport · Vanilla | 27.19 | 3.08 | 30.27 | 19.71 | 4.46 | 106.22 | 12.03 |
| Teleport · Forge | 28.00 | 3.08 | 31.14 | 19.78 | 4.37 | 109.37 | 12.03 |
| Teleport · C2ME | 23.06 | 1.54 | 24.64 | 74.53 | 9.73 | 90.06 | 6.00 |
| Teleport · ABTO | 30.17 | 21.18 | 51.28 | 25.67 | 36.51 | 117.87 | 82.75 |
| Reconnect · Vanilla | 11.25 | 1.30 | 12.61 | 26.29 | 5.69 | 43.96 | 5.06 |
| Reconnect · Forge | 11.40 | 1.93 | 13.35 | 22.28 | 7.39 | 44.52 | 7.54 |
| Reconnect · C2ME | 6.48 | 0.95 | 7.47 | 21.41 | 6.72 | 25.31 | 3.71 |
| Reconnect · ABTO | 19.76 | 14.70 | 33.39 | 17.20 | 25.42 | 77.17 | 57.42 |

## Frame times and server events

Times in milliseconds. Each run contributes its own frame percentiles and peak. GC reports server pauses within the window. The tick column is the largest sampled rolling mean per run. Short windows can contain very few frames or tick samples.

| Phase · server | Frames | Frame P50 | Frame P95 | Frame max | GC pauses | GC sum | GC max | Tick mean peak |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Join · Vanilla | 281 | 16.67 | 16.95 | 33.89 | 21 | 114.57 | 13.18 | 9.70 |
| Join · Forge | 282.5 | 16.67 | 17.32 | 33.90 | 23.5 | 115.62 | 10.33 | 8.99 |
| Join · C2ME | 77.5 | 16.67 | 26.06 | 45.26 | 15.5 | 112.63 | 13.23 | 28.75 |
| Join · ABTO | 210 | 16.67 | 20.91 | 55.91 | 25.5 | 140.96 | 12.60 | 10.05 |
| Teleport · Vanilla | 407.5 | 16.67 | 16.95 | 27.33 | 17.5 | 163.71 | 23.03 | 8.90 |
| Teleport · Forge | 421 | 16.67 | 16.86 | 28.99 | 19 | 159.31 | 21.99 | 20.41 |
| Teleport · C2ME | 91.5 | 16.67 | 16.93 | 18.97 | 8.5 | 74.67 | 14.05 | 8.76 |
| Teleport · ABTO | 344 | 16.67 | 17.07 | 32.94 | 14.5 | 236.16 | 38.14 | 18.82 |
| Reconnect · Vanilla | 104 | 16.67 | 17.02 | 31.02 | 4.5 | 33.70 | 13.44 | 2.92 |
| Reconnect · Forge | 101.5 | 16.67 | 17.06 | 30.84 | 5 | 37.86 | 12.18 | 3.09 |
| Reconnect · C2ME | 63.5 | 16.67 | 16.94 | 26.87 | 2 | 29.18 | 16.41 | 4.16 |
| Reconnect · ABTO | 203 | 16.67 | 16.95 | 34.42 | 5.5 | 71.02 | 23.92 | 2.62 |

## ABTO relative to each control

Each percentage is 100 × (ABTO median / control median − 1). Negative means less time, traffic or CPU. Counts in parentheses give the number of blocks in which ABTO had a lower value, out of four. A tie adds nothing to that count.

### Delivery

| Phase · reference | First | 7×7 | All | Down | Up | Both |
|---|---:|---:|---:|---:|---:|---:|
| Join · Vanilla | -13.42% (4/4) | -2.15% (4/4) | -19.35% (4/4) | -72.95% (4/4) | +4,299.21% (0/4) | -70.84% (4/4) |
| Join · Forge | -21.61% (4/4) | -10.55% (3/4) | -23.20% (4/4) | -73.43% (4/4) | +2,438.78% (0/4) | -71.37% (4/4) |
| Join · C2ME | +1.85% (1/4) | +25.97% (0/4) | +44.78% (0/4) | -77.62% (4/4) | +7,193.64% (0/4) | -75.87% (4/4) |
| Teleport · Vanilla | +108.79% (0/4) | +19.58% (0/4) | -15.35% (3/4) | -83.44% (4/4) | +4,132.73% (0/4) | -81.18% (4/4) |
| Teleport · Forge | +101.14% (0/4) | +13.78% (0/4) | -18.02% (4/4) | -83.99% (4/4) | +4,070.58% (0/4) | -81.80% (4/4) |
| Teleport · C2ME | +343.73% (0/4) | +233.12% (0/4) | +275.27% (0/4) | -82.02% (4/4) | +11,080.32% (0/4) | -79.56% (4/4) |
| Reconnect · Vanilla | +530.83% (0/4) | +247.71% (0/4) | +165.08% (0/4) | -85.20% (4/4) | +6,610.75% (0/4) | -83.46% (4/4) |
| Reconnect · Forge | +160.11% (0/4) | +115.43% (0/4) | +123.80% (0/4) | -85.30% (4/4) | +3,082.95% (0/4) | -83.58% (4/4) |
| Reconnect · C2ME | +576.06% (0/4) | +405.42% (0/4) | +296.43% (0/4) | -85.50% (4/4) | +8,533.41% (0/4) | -83.80% (4/4) |

### CPU and frame time

| Phase · reference | Server CPU | Client CPU | Combined CPU | Frame P95 | Frame max |
|---|---:|---:|---:|---:|---:|
| Join · Vanilla | -3.16% (3/4) | +370.45% (0/4) | +74.35% (0/4) | +23.36% (0/4) | +64.97% (0/4) |
| Join · Forge | -9.44% (4/4) | +330.53% (0/4) | +60.09% (0/4) | +20.74% (0/4) | +64.94% (0/4) |
| Join · C2ME | -12.18% (4/4) | +463.94% (0/4) | +65.56% (0/4) | -19.78% (4/4) | +23.52% (1/4) |
| Teleport · Vanilla | +10.97% (0/4) | +587.98% (0/4) | +69.41% (0/4) | +0.70% (1/4) | +20.50% (0/4) |
| Teleport · Forge | +7.78% (1/4) | +587.69% (0/4) | +64.70% (0/4) | +1.26% (1/4) | +13.60% (1/4) |
| Teleport · C2ME | +30.88% (0/4) | +1,279.38% (0/4) | +108.10% (0/4) | +0.81% (2/4) | +73.68% (0/4) |
| Reconnect · Vanilla | +75.57% (0/4) | +1,034.80% (0/4) | +164.70% (0/4) | -0.39% (3/4) | +10.94% (1/4) |
| Reconnect · Forge | +73.35% (0/4) | +661.27% (0/4) | +150.03% (0/4) | -0.62% (1/4) | +11.61% (1/4) |
| Reconnect · C2ME | +204.95% (0/4) | +1,447.62% (0/4) | +346.85% (0/4) | +0.08% (3/4) | +28.08% (2/4) |

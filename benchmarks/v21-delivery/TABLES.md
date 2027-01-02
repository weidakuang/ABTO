# All delivery measurements

See the [method](METHOD.md) for build names and timing boundaries. Each block reports medians of per-trial values. Percent changes use unrounded values. Positive rates are faster. Lower waits, CPU time and byte counts are preferable. Extended counters include the extra second after the final marker. A dash means that the reference is zero.

The fixed two-worker group is the candidate at the original ceiling. The higher ceiling in new-plain was removed. Both new-full and new-stress used the original two-worker ceiling. The ship trials used the final rebuild.

## Ordinary dual generation, three trials per group

| Metric | prior-plain | old-plain | new-plain | fixed-plain | Last vs old-plain |
| --- | ---: | ---: | ---: | ---: | ---: |
| First target (ms) | 3,790.0 | 3,704.0 | 3,813.0 | 3,532.0 | -4.64% |
| Initial 256 (ms) | 7,432.0 | 6,934.0 | 7,105.0 | 6,946.0 | +0.17% |
| All 1,024 (ms) | 18,132.0 | 16,933.0 | 17,605.0 | 16,726.0 | -1.22% |
| Flight only (ms) | 10,700.0 | 9,999.0 | 10,500.0 | 9,975.0 | -0.24% |
| New targets/s | 71.78 | 76.81 | 73.14 | 76.99 | +0.24% |
| All flight installs/s | 94.39 | 101.71 | 97.90 | 104.66 | +2.90% |
| All installs to final marker | 1,283.0 | 1,282.0 | 1,295.0 | 1,322.0 | +3.12% |
| Flight installs | 996.0 | 1,003.0 | 1,007.0 | 1,038.0 | +3.49% |
| Slowest leg (ms) | 2,126.0 | 1,899.0 | 1,940.0 | 1,975.0 | +4.00% |
| Target wait P50 (ms) | 448.83 | 350.27 | 385.29 | 350.45 | +0.05% |
| Target wait P95 (ms) | 1,248.64 | 847.61 | 800.04 | 852.41 | +0.57% |
| Target wait P99 (ms) | 1,549.36 | 1,100.05 | 1,110.24 | 1,182.37 | +7.48% |
| Longest target wait (ms) | 1,825.17 | 1,346.99 | 1,350.92 | 1,504.27 | +11.68% |
| Ready on entry (%) | 20.83 | 21.48 | 16.80 | 17.06 | -20.61% |
| Interest to offer P95 (ms) | 4,713.65 | 4,501.11 | 4,735.82 | 4,687.48 | +4.14% |
| Client confirmation P95 (ms) | 1,307.71 | 1,069.61 | 544.31 | 721.24 | -32.57% |
| Final candidate to install P95 (ms) | 119.72 | 100.74 | 102.24 | 87.86 | -12.79% |
| Install gap P95 (ms) | 49.74 | 50.03 | 49.63 | 49.92 | -0.23% |
| Longest gap (ms) | 347.35 | 348.50 | 391.74 | 327.98 | -5.89% |
| Server tick interval P95 (ms) | 59.00 | 59.24 | 59.77 | 60.88 | +2.76% |
| Client frame interval P95 (ms) | 23.75 | 27.43 | 24.90 | 24.72 | -9.88% |
| Server CPU (s) | 62.28 | 58.58 | 66.45 | 60.34 | +3.00% |
| Client CPU (s) | 74.94 | 73.35 | 77.41 | 72.52 | -1.13% |
| Combined CPU (s) | 137.22 | 131.93 | 143.86 | 131.54 | -0.30% |
| Server CPU per install (ms) | 48.02 | 45.69 | 50.53 | 45.54 | -0.34% |
| Client CPU per install (ms) | 59.16 | 57.22 | 58.87 | 54.86 | -4.12% |
| Combined CPU per install (ms) | 105.80 | 102.91 | 109.40 | 99.50 | -3.31% |
| Server RSS, highest sample (MiB) | 1,635.6 | 1,671.8 | 1,560.9 | 1,562.2 | -6.56% |
| Client RSS, highest sample (MiB) | 2,001.8 | 2,046.9 | 2,074.4 | 2,099.0 | +2.54% |
| Downstream (B) | 1,684,182.0 | 1,694,829.0 | 1,703,564.0 | 1,723,047.0 | +1.66% |
| Upstream (B) | 172,952.0 | 168,363.0 | 175,566.0 | 171,838.0 | +2.06% |
| TCP payload (MB) | 1.8576 | 1.8654 | 1.8800 | 1.8959 | +1.63% |
| TCP bytes per install | 1,461.30 | 1,453.35 | 1,451.77 | 1,438.79 | -1.00% |
| Full recoveries sent | 1.0 | 1.0 | 1.0 | 1.0 | +0.00% |
| Strict matches | 1,283.0 | 1,282.0 | 1,295.0 | 1,322.0 | +3.12% |
| Strict mismatches | 0.0 | 0.0 | 0.0 | 0.0 | — |
| Failed candidates | 0.0 | 0.0 | 0.0 | 0.0 | — |
| Movement corrections | 4.0 | 8.0 | 7.0 | 3.0 | -62.50% |
| Follow-up delay (ms) | 1,005.0 | 1,004.0 | 1,001.0 | 1,002.0 | -0.20% |
| Extended server CPU (s) | 65.64 | 61.69 | 70.10 | 64.09 | +3.89% |
| Extended client CPU (s) | 77.67 | 76.63 | 80.63 | 76.29 | -0.44% |
| Extended combined CPU (s) | 143.31 | 138.32 | 150.73 | 139.07 | +0.54% |
| Extended TCP payload (MB) | 2.0006 | 2.0013 | 2.0157 | 2.0519 | +2.53% |

## Complete verified delivery, two trials per group

| Metric | old-full | new-full | Last vs old-full |
| --- | ---: | ---: | ---: |
| First target (ms) | 2,885.5 | 2,917.5 | +1.11% |
| Initial 256 (ms) | 5,408.0 | 5,248.0 | -2.96% |
| All 1,024 (ms) | 13,312.5 | 13,244.0 | -0.51% |
| Flight only (ms) | 7,904.5 | 7,996.0 | +1.16% |
| New targets/s | 97.26 | 96.08 | -1.21% |
| All flight installs/s | 132.22 | 132.09 | -0.09% |
| All installs to final marker | 1,334.5 | 1,349.5 | +1.12% |
| Flight installs | 1,044.0 | 1,056.0 | +1.15% |
| Slowest leg (ms) | 1,654.5 | 1,553.0 | -6.13% |
| Target wait P50 (ms) | 226.19 | 224.81 | -0.61% |
| Target wait P95 (ms) | 723.77 | 629.41 | -13.04% |
| Target wait P99 (ms) | 1,023.65 | 899.68 | -12.11% |
| Longest target wait (ms) | 1,295.76 | 1,179.75 | -8.95% |
| Ready on entry (%) | 25.13 | 26.43 | +5.18% |
| Interest to offer P95 (ms) | 3,803.00 | 3,548.00 | -6.71% |
| Client confirmation P95 (ms) | 215.69 | 193.90 | -10.10% |
| Final candidate to install P95 (ms) | 103.84 | 93.13 | -10.32% |
| Install gap P95 (ms) | 48.84 | 48.59 | -0.53% |
| Longest gap (ms) | 366.21 | 398.02 | +8.69% |
| Server tick interval P95 (ms) | 57.88 | 60.94 | +5.29% |
| Client frame interval P95 (ms) | 26.13 | 23.65 | -9.51% |
| Server CPU (s) | 48.72 | 48.33 | -0.79% |
| Client CPU (s) | 31.77 | 30.79 | -3.10% |
| Combined CPU (s) | 80.48 | 79.12 | -1.70% |
| Server CPU per install (ms) | 36.50 | 35.81 | -1.89% |
| Client CPU per install (ms) | 23.81 | 22.81 | -4.18% |
| Combined CPU per install (ms) | 60.31 | 58.62 | -2.79% |
| Server RSS, highest sample (MiB) | 1,576.5 | 1,637.9 | +3.90% |
| Client RSS, highest sample (MiB) | 1,782.7 | 1,731.3 | -2.88% |
| Downstream (B) | 5,370,186.0 | 5,403,997.5 | +0.63% |
| Upstream (B) | 111,727.0 | 113,512.5 | +1.60% |
| TCP payload (MB) | 5.4819 | 5.5175 | +0.65% |
| TCP bytes per install | 4,107.84 | 4,088.57 | -0.47% |
| Full recoveries sent | 1,342.5 | 1,364.5 | +1.64% |
| Strict matches | 1,334.5 | 1,349.5 | +1.12% |
| Strict mismatches | 0.0 | 0.0 | — |
| Failed candidates | 0.0 | 0.0 | — |
| Movement corrections | 1.0 | 1.0 | +0.00% |
| Follow-up delay (ms) | 1,004.0 | 1,005.0 | +0.10% |
| Extended server CPU (s) | 51.51 | 51.70 | +0.36% |
| Extended client CPU (s) | 33.05 | 32.18 | -2.65% |
| Extended combined CPU (s) | 84.56 | 83.87 | -0.82% |
| Extended TCP payload (MB) | 6.0199 | 6.1129 | +1.54% |

## Shared-worker contention, one run per group

| Metric | old-stress | new-stress | Last vs old-stress |
| --- | ---: | ---: | ---: |
| First target (ms) | 3,441.0 | 3,350.0 | -2.64% |
| Initial 256 (ms) | 6,678.0 | 6,488.0 | -2.85% |
| All 1,024 (ms) | 16,410.0 | 16,085.0 | -1.98% |
| Flight only (ms) | 9,732.0 | 9,597.0 | -1.39% |
| New targets/s | 78.91 | 80.03 | +1.41% |
| All flight installs/s | 100.90 | 107.95 | +6.98% |
| All installs to final marker | 1,265.0 | 1,327.0 | +4.90% |
| Flight installs | 982.0 | 1,036.0 | +5.50% |
| Slowest leg (ms) | 2,083.0 | 1,820.0 | -12.63% |
| Target wait P50 (ms) | 351.54 | 347.55 | -1.14% |
| Target wait P95 (ms) | 1,107.42 | 905.60 | -18.22% |
| Target wait P99 (ms) | 1,408.97 | 1,196.59 | -15.07% |
| Longest target wait (ms) | 1,658.33 | 1,404.65 | -15.30% |
| Ready on entry (%) | 19.27 | 14.58 | -24.32% |
| Interest to offer P95 (ms) | 4,449.12 | 4,385.18 | -1.44% |
| Client confirmation P95 (ms) | 867.96 | 567.52 | -34.61% |
| Final candidate to install P95 (ms) | 109.50 | 96.57 | -11.81% |
| Install gap P95 (ms) | 61.91 | 49.31 | -20.35% |
| Longest gap (ms) | 597.48 | 298.57 | -50.03% |
| Server tick interval P95 (ms) | 59.44 | 58.00 | -2.41% |
| Client frame interval P95 (ms) | 25.93 | 27.64 | +6.59% |
| Server CPU (s) | 59.39 | 58.37 | -1.72% |
| Client CPU (s) | 68.95 | 67.17 | -2.58% |
| Combined CPU (s) | 128.34 | 125.54 | -2.18% |
| Server CPU per install (ms) | 46.95 | 43.99 | -6.31% |
| Client CPU per install (ms) | 54.51 | 50.62 | -7.13% |
| Combined CPU per install (ms) | 101.45 | 94.60 | -6.75% |
| Server RSS, highest sample (MiB) | 1,525.2 | 1,628.9 | +6.80% |
| Client RSS, highest sample (MiB) | 2,063.5 | 2,006.2 | -2.78% |
| Downstream (B) | 1,678,135.0 | 1,738,010.0 | +3.57% |
| Upstream (B) | 164,604.0 | 170,098.0 | +3.34% |
| TCP payload (MB) | 1.8427 | 1.9081 | +3.55% |
| TCP bytes per install | 1,456.71 | 1,437.91 | -1.29% |
| Full recoveries sent | 1.0 | 1.0 | +0.00% |
| Strict matches | 1,265.0 | 1,327.0 | +4.90% |
| Strict mismatches | 0.0 | 0.0 | — |
| Failed candidates | 0.0 | 0.0 | — |
| Movement corrections | 3.0 | 3.0 | +0.00% |
| Follow-up delay (ms) | 1,002.0 | 1,005.0 | +0.30% |
| Extended server CPU (s) | 62.66 | 61.51 | -1.84% |
| Extended client CPU (s) | 72.82 | 71.30 | -2.09% |
| Extended combined CPU (s) | 135.48 | 132.81 | -1.97% |
| Extended TCP payload (MB) | 1.9828 | 2.0821 | +5.01% |

## Final rebuild, two additional trials per group

| Metric | old-plain | ship-plain | Last vs old-plain |
| --- | ---: | ---: | ---: |
| First target (ms) | 2,989.5 | 2,875.5 | -3.81% |
| Initial 256 (ms) | 5,427.0 | 5,393.0 | -0.63% |
| All 1,024 (ms) | 13,902.5 | 13,293.0 | -4.38% |
| Flight only (ms) | 8,475.5 | 7,900.0 | -6.79% |
| New targets/s | 90.79 | 97.47 | +7.35% |
| All flight installs/s | 121.00 | 133.85 | +10.62% |
| All installs to final marker | 1,310.0 | 1,344.5 | +2.63% |
| Flight installs | 1,024.0 | 1,053.5 | +2.88% |
| Slowest leg (ms) | 1,877.5 | 1,816.0 | -3.28% |
| Target wait P50 (ms) | 174.46 | 149.93 | -14.06% |
| Target wait P95 (ms) | 903.68 | 552.09 | -38.91% |
| Target wait P99 (ms) | 1,014.12 | 748.89 | -26.15% |
| Longest target wait (ms) | 1,531.86 | 1,244.81 | -18.74% |
| Ready on entry (%) | 24.15 | 27.86 | +15.36% |
| Interest to offer P95 (ms) | 3,551.68 | 3,709.27 | +4.44% |
| Client confirmation P95 (ms) | 890.70 | 409.15 | -54.06% |
| Final candidate to install P95 (ms) | 85.07 | 85.87 | +0.93% |
| Install gap P95 (ms) | 49.13 | 49.11 | -0.05% |
| Longest gap (ms) | 681.06 | 288.99 | -57.57% |
| Server tick interval P95 (ms) | 59.09 | 58.18 | -1.54% |
| Client frame interval P95 (ms) | 24.57 | 22.67 | -7.73% |
| Server CPU (s) | 42.76 | 44.41 | +3.86% |
| Client CPU (s) | 52.49 | 55.03 | +4.83% |
| Combined CPU (s) | 95.25 | 99.43 | +4.39% |
| Server CPU per install (ms) | 32.64 | 33.06 | +1.27% |
| Client CPU per install (ms) | 40.07 | 40.95 | +2.20% |
| Combined CPU per install (ms) | 72.71 | 74.01 | +1.78% |
| Server RSS, highest sample (MiB) | 1,530.5 | 1,638.1 | +7.03% |
| Client RSS, highest sample (MiB) | 1,981.4 | 1,968.7 | -0.64% |
| Downstream (B) | 1,674,719.0 | 1,714,395.0 | +2.37% |
| Upstream (B) | 159,124.5 | 164,798.0 | +3.57% |
| TCP payload (MB) | 1.8338 | 1.8792 | +2.47% |
| TCP bytes per install | 1,399.85 | 1,397.76 | -0.15% |
| Full recoveries sent | 1.0 | 1.0 | +0.00% |
| Strict matches | 1,310.0 | 1,344.5 | +2.63% |
| Strict mismatches | 0.0 | 0.0 | — |
| Failed candidates | 0.0 | 0.0 | — |
| Movement corrections | 2.5 | 4.0 | +60.00% |
| Follow-up delay (ms) | 1,003.5 | 1,003.5 | +0.00% |
| Extended server CPU (s) | 44.93 | 46.66 | +3.86% |
| Extended client CPU (s) | 54.76 | 57.58 | +5.14% |
| Extended combined CPU (s) | 99.69 | 104.24 | +4.56% |
| Extended TCP payload (MB) | 1.9945 | 2.0441 | +2.48% |

## Changes within each rotation block

Each line compares the two runs within one block. Positive target rates are favorable. For the other columns negative values are favorable. The order alternates for the final two pairs.

| Control | Candidate | Complete | Targets/s | Wait P95 | Confirmation P95 | Server CPU | Client CPU | TCP |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| old-plain-6 | fixed-plain-1 | +1.10% | +1.20% | -7.72% | -40.66% | +1.02% | +0.58% | -1.94% |
| old-plain-7 | fixed-plain-2 | +1.92% | +0.16% | +6.54% | -32.57% | +3.00% | -3.26% | +2.32% |
| old-plain-8 | fixed-plain-3 | -1.22% | +0.24% | -35.11% | -44.24% | +3.06% | +2.47% | +1.27% |
| old-full-3 | new-full-1 | +3.32% | -2.49% | -13.84% | -4.81% | +3.37% | +0.17% | +1.44% |
| old-full-4 | new-full-2 | -4.00% | +0.15% | -12.18% | -15.29% | -4.47% | -6.05% | -0.14% |
| old-plain-9 | ship-plain-1 | -9.07% | +18.05% | -42.50% | -62.32% | +0.16% | +2.00% | +2.56% |
| old-plain-10 | ship-plain-2 | +0.47% | -2.43% | -34.89% | -46.59% | +7.53% | +7.68% | +2.39% |

## Individual trials in run order

| Trial | Complete (s) | Targets/s | Wait P95 (ms) | Server CPU (s) | Client CPU (s) | TCP (MB) | Installs |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| prior-plain-2 | 18.399 | 70.53 | 1268.62 | 66.14 | 79.82 | 1.8576 | 1283 |
| old-plain-6 | 18.976 | 64.89 | 1411.12 | 66.53 | 81.46 | 1.8654 | 1276 |
| new-plain-1 | 18.806 | 68.97 | 747.57 | 69.18 | 83.54 | 1.8800 | 1295 |
| fixed-plain-1 | 19.185 | 65.67 | 1302.15 | 67.21 | 81.93 | 1.8292 | 1241 |
| new-plain-2 | 17.605 | 73.14 | 800.04 | 66.45 | 77.41 | 1.9004 | 1315 |
| prior-plain-3 | 18.132 | 71.78 | 1248.64 | 62.28 | 74.94 | 1.8953 | 1297 |
| fixed-plain-2 | 16.713 | 78.63 | 852.41 | 60.34 | 70.96 | 1.9064 | 1325 |
| old-plain-7 | 16.398 | 78.50 | 800.09 | 58.58 | 73.35 | 1.8632 | 1282 |
| fixed-plain-3 | 16.726 | 76.99 | 550.00 | 59.02 | 72.52 | 1.8959 | 1322 |
| old-plain-8 | 16.933 | 76.81 | 847.61 | 57.27 | 70.77 | 1.8722 | 1298 |
| new-plain-3 | 16.423 | 80.44 | 854.08 | 60.61 | 72.90 | 1.8429 | 1259 |
| prior-plain-4 | 16.404 | 80.40 | 799.32 | 56.82 | 72.83 | 1.8224 | 1231 |
| old-full-3 | 12.676 | 100.37 | 749.68 | 45.71 | 30.13 | 5.4731 | 1334 |
| new-full-1 | 13.097 | 97.87 | 645.96 | 47.25 | 30.18 | 5.5520 | 1349 |
| new-full-2 | 13.391 | 94.29 | 612.87 | 49.41 | 31.39 | 5.4830 | 1350 |
| old-full-4 | 13.949 | 94.15 | 697.86 | 51.72 | 33.41 | 5.4907 | 1335 |
| old-stress-1 | 16.410 | 78.91 | 1107.42 | 59.39 | 68.95 | 1.8427 | 1265 |
| new-stress-1 | 16.085 | 80.03 | 905.60 | 58.37 | 67.17 | 1.9081 | 1327 |

| Trial | Complete (s) | Targets/s | Wait P95 (ms) | Server CPU (s) | Client CPU (s) | TCP (MB) | Installs |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| ship-plain-1 | 12.861 | 102.44 | 548.96 | 42.66 | 53.67 | 1.9033 | 1366 |
| old-plain-9 | 14.144 | 86.78 | 954.66 | 42.59 | 52.62 | 1.8558 | 1323 |
| old-plain-10 | 13.661 | 94.80 | 852.71 | 42.92 | 52.36 | 1.8118 | 1297 |
| ship-plain-2 | 13.725 | 92.50 | 555.22 | 46.15 | 56.38 | 1.8551 | 1323 |

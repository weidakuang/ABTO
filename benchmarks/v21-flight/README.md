# Flight and generation results for 0.2.1-dev

Scenario results are medians of three separate trials. Percentage changes compare unrounded medians. Lower times, byte counts and CPU costs are better. Higher rates are better. [Method and limitations](METHOD.md) · [Check the data](verify.py) · [Build and incident details](../../docs/flight-0.2.1.md)

## Findings

During controlled client worker contention, the median longest installation gap fell from 1,099 to 349 ms. The largest gap in the three new contention runs was 395 ms. Prediction P95 fell by 60.2%, and the verified installation rate increased by 21.4%. No verified full chunk was sent between takeoff and the final marker.

Ordinary flight finished 2.65% sooner. Its prediction P95 improved by 25.0%, but the request-to-confirmation P95 rose by 9.3%, and its median longest installation gap rose from 401 to 446 ms. The 0.15% increase in median ordinary-session traffic is small, but rules out a blanket claim that every session uses less bandwidth.

### Six complete timed sessions per version

These totals cover all three ordinary plus all three contention runs, including initial joins. Each version completed the same 6,144 targets. Extra deliveries and movement warnings vary between runs. The scenario tables below report medians.

| Metric | 0.2.0 | 0.2.1-dev | Change |
|---|---:|---:|---:|
| Download, bytes | 10,373,972 | 10,287,219 | −0.84% |
| Upload, bytes | 1,015,141 | 1,023,496 | +0.82% |
| Bidirectional traffic, bytes | 11,389,113 | 11,310,715 | −0.69% |
| Combined process CPU, s | 821.86 | 800.99 | −2.54% |
| Flight-only traffic, bytes | 8,164,641 | 8,059,147 | −1.29% |
| Flight-only combined CPU, s | 481.12 | 464.43 | −3.47% |

The direction of the byte savings varies by trial. The experiment measured Java game TCP payload through an unshaped local relay. It cannot establish a fixed savings percentage for remote players.

## Dedicated x64 server

An Intel Core i5-14600KF ran signed Forge server builds against fresh V6 worlds. Each run forced three 16 × 16 squares. All six primary trials captured 1,452 pre-simulation snapshots including dependencies. Only 768 target chunks count toward throughput. Force-load commands can block the server thread. These measurements do not predict a player’s FPS.

### [Four workers, Parallel GC](generation.csv)

| Metric | 0.2.0 | 0.2.1-dev | Change |
|---|---:|---:|---:|
| Time for 768 targets, s | 9.290 | 6.994 | -24.71% |
| Target chunks ready/s | 82.67 | 109.81 | +32.83% |
| Server process CPU, s | 31.55 | 30.85 | -2.22% |
| Peak sampled RSS, MiB | 2,688 | 2,753 | +2.42% |
| Observed tick intervals | 203 | 158 | -22.17% |
| Intervals above 100 ms | 4 | 5 | +25.00% |
| Intervals above 250 ms | 3 | 3 | +0.00% |
| P95 tick interval, ms | 55 | 69 | +25.45% |
| Longest tick interval, ms | 3,244 | 2,182 | -32.74% |
| Longest old-region park above threshold, ms | 962.5 | 0.0 | -100.00% |
| Longest GC pause, ms | 46.6 | 53.3 | +14.32% |

### [Default adaptive workers, Parallel GC](generation-adaptive.csv)

| Metric | 0.2.0 | 0.2.1-dev | Change |
|---|---:|---:|---:|
| Time for 768 targets, s | 10.656 | 7.845 | -26.38% |
| Target chunks ready/s | 72.07 | 97.90 | +35.83% |
| Server process CPU, s | 30.26 | 29.05 | -4.00% |
| Peak sampled RSS, MiB | 2,693 | 2,723 | +1.11% |
| Observed tick intervals | 231 | 175 | -24.24% |
| Intervals above 100 ms | 5 | 5 | +0.00% |
| Intervals above 250 ms | 3 | 3 | +0.00% |
| P95 tick interval, ms | 54 | 65 | +20.37% |
| Longest tick interval, ms | 4,035 | 2,474 | -38.69% |
| Longest old-region park above threshold, ms | 1,071.0 | 0.0 | -100.00% |
| Longest GC pause, ms | 45.1 | 38.5 | -14.62% |

### [Four workers, G1](generation-g1.csv)

| Metric | 0.2.0 | 0.2.1-dev | Change |
|---|---:|---:|---:|
| Time for 768 targets, s | 8.358 | 7.163 | -14.30% |
| Target chunks ready/s | 91.89 | 107.22 | +16.68% |
| Server process CPU, s | 32.37 | 30.93 | -4.45% |
| Peak sampled RSS, MiB | 1,449 | 1,860 | +28.36% |
| Observed tick intervals | 184 | 162 | -11.96% |
| Intervals above 100 ms | 4 | 4 | +0.00% |
| Intervals above 250 ms | 3 | 3 | +0.00% |
| P95 tick interval, ms | 63 | 67 | +6.35% |
| Longest tick interval, ms | 2,646 | 2,256 | -14.74% |
| Longest old-region park above threshold, ms | 449.0 | 0.0 | -100.00% |
| Longest GC pause, ms | 31.3 | 30.6 | -2.45% |

Across the three JVM profiles, target completion improved and the worst tick intervals became shorter. Tick-interval P95 rose in all three comparisons. The denominator changed as the new version completed its work sooner. With four fixed workers and Parallel GC the median number of observed intervals fell from 203 to 158. Both versions still had three intervals above 250 ms per run, and the median number above 100 ms rose from four to five. This build does not meet an all-latencies-improved target.

The old-region threshold was 60 ms. The new build recorded no qualifying park in the fresh fixed-worker Parallel GC trials. In a [separate populated-region check](saved-region.csv), the new server took the native path for the one populated header and the empty path for 11 others. This does not cover every legacy storage format.

## High-speed spectator flight

One Apple M4 ran two JVMs on loopback. Each trial used a signed client, an isolated server login fixture, a new V6 world and six 128-block legs. The first 256 targets load before takeoff. Each leg adds 128 targets. Actual throughput includes stops for loading. Rates and latency percentiles cover the flight. Session traffic counts both directions, including all non-target chunks and retries. CPU uses process seconds. [Per-trial data](flight.csv)

### With shared worker contention

| Metric | 0.2.0 | 0.2.1-dev | Change |
|---|---:|---:|---:|
| First target, s | 3.798 | 3.597 | -5.29% |
| Connect through 1,024 targets, s | 18.811 | 16.893 | -10.20% |
| Flight only, s | 11.602 | 10.133 | -12.66% |
| Longest gap between installs, ms | 1,099.5 | 348.7 | -68.28% |
| P95 gap between installs, ms | 49.7 | 49.4 | -0.67% |
| P95 prediction time, ms | 628.4 | 249.8 | -60.24% |
| P95 request to confirmation, ms | 1,238.1 | 1,100.3 | -11.13% |
| P95 final candidate to install, ms | 90.5 | 94.4 | +4.41% |
| P95 server tick interval, ms | 57.7 | 58.8 | +1.85% |
| P95 render interval, ms | 26.1 | 25.3 | -3.06% |
| New targets/s | 66.20 | 75.79 | +14.50% |
| Client predictions/s | 85.48 | 105.60 | +23.54% |
| Client installs/s including extras | 84.52 | 102.63 | +21.43% |
| Pre-simulation captures/s | 130.91 | 127.41 | -2.67% |
| Installed including extras | 1,298 | 1,302 | +0.31% |
| Cancelled candidates | 10 | 19 | +90.00% |
| Movement warnings | 2 | 2 | +0.00% |
| Session download, MB | 1.7481 | 1.7263 | -1.25% |
| Session upload, MB | 0.1669 | 0.1679 | +0.57% |
| Session traffic, MB | 1.9150 | 1.8942 | -1.09% |
| Flight traffic, MB | 1.3741 | 1.3572 | -1.23% |
| Session bytes/install | 1,475.4 | 1,440.6 | -2.35% |
| Session server CPU, s | 63.38 | 60.52 | -4.51% |
| Session client CPU, s | 71.39 | 68.95 | -3.42% |
| Session combined CPU, s | 134.77 | 129.31 | -4.05% |
| Flight combined CPU, s | 78.60 | 75.40 | -4.07% |
| Session CPU, ms/install | 104.59 | 99.32 | -5.04% |

### Without injected contention

| Metric | 0.2.0 | 0.2.1-dev | Change |
|---|---:|---:|---:|
| First target, s | 3.765 | 3.759 | -0.16% |
| Connect through 1,024 targets, s | 17.358 | 16.898 | -2.65% |
| Flight only, s | 10.249 | 9.850 | -3.89% |
| Longest gap between installs, ms | 400.8 | 445.9 | +11.25% |
| P95 gap between installs, ms | 49.8 | 49.8 | +0.02% |
| P95 prediction time, ms | 333.2 | 249.9 | -24.98% |
| P95 request to confirmation, ms | 1,002.6 | 1,096.2 | +9.34% |
| P95 final candidate to install, ms | 102.1 | 122.1 | +19.55% |
| P95 server tick interval, ms | 58.8 | 58.7 | -0.24% |
| P95 render interval, ms | 25.0 | 24.7 | -1.37% |
| New targets/s | 74.93 | 77.97 | +4.05% |
| Client predictions/s | 101.53 | 103.55 | +1.99% |
| Client installs/s including extras | 94.25 | 99.70 | +5.77% |
| Pre-simulation captures/s | 121.67 | 123.45 | +1.46% |
| Installed including extras | 1,265 | 1,310 | +3.56% |
| Cancelled candidates | 38 | 14 | -63.16% |
| Movement warnings | 11 | 3 | -72.73% |
| Session download, MB | 1.7200 | 1.7181 | -0.11% |
| Session upload, MB | 0.1721 | 0.1697 | -1.43% |
| Session traffic, MB | 1.8922 | 1.8950 | +0.15% |
| Flight traffic, MB | 1.3462 | 1.3433 | -0.21% |
| Session bytes/install | 1,495.8 | 1,446.6 | -3.29% |
| Session server CPU, s | 61.95 | 61.40 | -0.89% |
| Session client CPU, s | 76.22 | 72.62 | -4.72% |
| Session combined CPU, s | 138.17 | 134.02 | -3.00% |
| Flight combined CPU, s | 81.70 | 78.45 | -3.98% |
| Session CPU, ms/install | 111.25 | 105.44 | -5.22% |

### Verification and recovery

| Build | Confirmed installs | Server strict matches | Recorded mismatches | Failed candidates | Arrival full sends | In-flight full sends |
|---|---:|---:|---:|---:|---:|---:|
| 0.2.0 | 7,676 | 7,676 | 0 | 0 | 6 | 0 |
| 0.2.1-dev | 7,825 | 7,859 | 0 | 0 | 6 | 0 |

The route timer stops as soon as the target square is complete. The server may already have sent approvals for additional chunks. The client continues running for 30 ticks after that marker. These cumulative counts include the untimed tail and are excluded from all rates and cost summaries.

| Build | Installs through client shutdown | Server matches through shutdown |
|---|---:|---:|
| 0.2.0 | 9,045 | 9,069 |
| 0.2.1-dev | 9,155 | 9,155 |

In the new build the 34 extra approvals at the timed boundary correspond to two runs with 18 and 16 approvals ahead of installation. The aggregate counts converged during the tail. The old build still had a difference of 24 at shutdown. The counts alone cannot establish a per-request correspondence or prove that a difference at shutdown was data loss.

Each new session used one verified full arrival. A cancelled request can occur as the view moves. Recorded failure and mismatch counts are separate from cancellation. The counts above describe these six runs per version. See [checks](checks.txt) for independent digest and recovery tests.

The test observer deliberately parks the shared client worker pool for 1.65 seconds at the start of three legs in the contention scenario. Real rendering pressure varies. The observer leaves native movement checks enabled, so position corrections can affect both timing and the number of extra chunks. This sample cannot establish bounds on future latency, CPU or bandwidth.

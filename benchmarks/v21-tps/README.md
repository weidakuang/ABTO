# ABTO 0.2.1-dev delivery build · server TPS

A single high-speed spectator flight covered 8,192 blocks in 64 eastbound legs and confirmed all 8,448 targets, including the initial 256. Flight time included the wait for all target chunks at each stop. No strict mismatch or candidate failure appeared in the timed recording.

| Measurement | Sustained flight | Whole route including login |
| --- | ---: | ---: |
| Seconds | 68.875 | 74.031 |
| Completed server ticks | 1,378 | 1,481 |
| Tick rate (ticks/s) | 20.007 | 20.005 |
| Slowest sliding 1 s | 14 | 14 |
| Slowest sliding 5 s | 18.80 | 18.80 |
| Slowest sliding 10 s | 19.40 | 19.40 |
| Slowest sliding 60 s | 19.98 | 19.90 |
| P95 time between ticks | 56.402 ms | 56.555 ms |
| Longest interval | 318.198 ms | 318.198 ms |
| Intervals over 100 ms | 2 | 3 |

During flight, a 186.318 ms interval about 5.96 s after takeoff overlapped 132.841 ms of server GC. A 318.198 ms interval about 57.11 s after takeoff overlapped 269.079 ms of server GC. The timing shows a contribution from GC. It does not identify all causes of the delays.

## Scope

This is one new flight using the final signed client and an isolated server login fixture built from the same gameplay sources. Both ran locally on a shared Apple M4, with Java 25.0.3, Minecraft Java 26.2 and Forge 65.1.3. Each JVM saw five logical processors. The dedicated generation ceiling was two with adaptive backoff enabled. Settings included Parallel GC, compact object headers, maximum heaps of 2,800 MiB server and 2,600 MiB client, view distance 12, simulation distance 5, a fresh Relief V6 Overworld with seed 0, and normal dual generation. The observer requested eight blocks per client tick and waited at the end of each 128-block leg. No worker contention was injected. This does not establish a sustained multiplayer, survival-server or native x86-64 performance guarantee.

The [summary CSV](tps.csv) also includes the earlier six-leg confirmation runs for the final build (`ship-plain`) and its previous compact control (`old-plain`). They are kept separate because of the different route lengths.

## Recalculation

Run `python3 stats.py` in this directory. The output matches [tps.csv](tps.csv). No game installation is needed. [Interval boundaries](intervals.csv) and all time series use microseconds relative to the start of each connection. Absolute timestamps and game identifiers are omitted.

A single `abto.ServerTick` event is emitted at each server tick's post hook. The event timestamp counts tick completions. The event's separate MSPT value is Minecraft's rolling mean processing time. Tick-to-tick intervals also include scheduled waits. Divide the number of completions by wall-clock seconds in the phase. The nominal target is 20. Slightly higher measured values reflect phase boundaries and catch-up. Each complete moving window counts events in (start, end], checking the phase start and every tick timestamp that leaves enough time. Blank entries indicate phases too short for a complete window. P95 is nearest-rank over gaps between consecutive completions contained in the phase.

[TickReader.java](TickReader.java) and [Pauses.java](Pauses.java) document extraction from each private server JFR and the connection start marker. GC time uses the overlap between `jdk.GCPhasePause` and the longest tick gap. The two short flights in the final build averaged 19.87 and 19.99 TPS. The 340.955 ms gap in the second short flight did not overlap a recorded server GC pause.

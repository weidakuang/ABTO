# Comparison with upstream C2ME

January 1, 2027 · Minecraft Java 26.2 · Apple M4 · 1,024 new target chunks

ABTO adapts scheduling, priority rules, noise sampling, density compilation and surface work from [RelativityMC C2ME](https://github.com/RelativityMC/C2ME-fabric/tree/276cf8d17fb7801023c23ee0cecdab29fce2877e). [Third-party notices](../../THIRD_PARTY.md) document the ports. The upstream benchmark used the [official C2ME Fabric 0.4.2-alpha.0.79+26.2 release](https://modrinth.com/mod/c2me-fabric/version/AwlLBKzp) with Fabric Loader 0.19.3 and normal worlds. The default had six global workers. A second group changed only `globalExecutorParallelism = 4`. C2ME's native math accelerator was unavailable on this Mac.

ABTO 14 used the 0.1.60-dev implementation of 0.1.0 Beta. ABTO 15 used 0.1.1-dev. Both ran Forge 65.1.3 and V5, capped at four server generation workers with five client workers. C2ME clients used Forge with the same observer. The pools serve different roles, and loaders and decoration differ. Protocol 16 was not part of this series.

## Median of three independent runs

| Metric | C2ME default | C2ME 4 | ABTO 14 | ABTO 15 |
|---|---:|---:|---:|---:|
| Total bytes | 6,890,732 | 6,919,464 | 2,104,575 | 1,709,416 |
| Download bytes | 6,886,457 | 6,914,902 | 1,610,922 | 1,422,959 |
| Upload bytes | 4,295 | 5,040 | 493,653 | 285,331 |
| Server CPU s | 123.85 | 125.50 | 113.90 | 111.04 |
| Client CPU s | 37.68 | 41.70 | 127.08 | 122.06 |
| First chunk, s | 5.66 | 7.36 | 8.75 | 8.66 |
| Nearby 7×7, s | 6.52 | 8.19 | 11.94 | 11.58 |
| All installed, s | 28.31 | 34.65 | 36.21 | 34.55 |
| Server CPU range, s | 122.47–128.03 | 122.76–128.53 | 112.16–119.32 | 110.78–117.51 |
| Extra chunks | 32 | 32 | 48–53 | 48 |

### Against default C2ME

| Build | Total | Down | Upload ratio | Server CPU | Client CPU ratio | First | All |
|---|---:|---:|---:|---:|---:|---:|---:|
| ABTO 14 | -69.46% | -76.61% | 114.94× | -8.03% | 3.37× | +54.51% | +27.93% |
| ABTO 15 | -75.19% | -79.34% | 66.43× | -10.34% | 3.24× | +52.88% | +22.07% |

### Against four-worker C2ME

| Build | Total | Down | Upload ratio | Server CPU | Client CPU ratio | First | All |
|---|---:|---:|---:|---:|---:|---:|---:|
| ABTO 14 | -69.58% | -76.70% | 97.95× | -9.24% | 3.05× | +18.93% | +4.51% |
| ABTO 15 | -75.30% | -79.42% | 56.61× | -11.52% | 2.93× | +17.67% | -0.27% |

Protocol 15 took 6.25 s longer than default C2ME to install all targets. With four C2ME workers, the median difference was only 0.095 s and observed ranges overlapped. First installation still took about 1.30 s longer. Upload and client CPU increased against both configurations.

## Conditions

One AC-powered M4 ran separate Temurin 25.0.3 JVMs on TCP loopback with default compilation thresholds. Maximum heap was 3 GiB each, server initial heap 512 MiB. Restart each process for a new world. Use one spectator, seed 0, view 22, simulation distance 5, 60 FPS cap. Set spawn radius zero and position (1048576, 180, 1048576), then wait two seconds.

Measure from connect until X and Z 65520 to 65551 are installed. Include login and extras in game TCP payload. Exclude headers, retransmits, JVM startup, exit saves and final GPU rendering. Interpolate roughly 250 ms CPU samples at same-host JFR boundaries. Sum upload and download per trial before computing medians. ABTO trials preceded default C2ME and then four-worker C2ME. Background load varied. These data do not cover an online account, multiplayer exploration, native x64 or WAN latency.

Run `python3 benchmarks/c2me/verify.py` from the repository root. [Trials](trials.csv) include JAR hashes and extra counts. [Boundaries](boundaries.csv) contain adjacent CPU observations. [Checksums](SHA256SUMS) cover both files. See the [event definitions](../REPRODUCE.md) for live capture.

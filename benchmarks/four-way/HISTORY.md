# Earlier 1,024-chunk comparisons

[Current four-way test](README.md) · [All experiments](../README.md)

These 25 rows summarize 75 earlier runs. Timings and CPU costs are in seconds. Traffic values count bytes in the game TCP stream, including traffic for extra chunks. Each cell is the median of the per-run values. Combined CPU is summed within each run before taking the median.

Compare machines and configurations only within their original experiment. ABTO used V5 terrain. The controls used standard terrain. The vanilla server from the [new 256-target test](README.md) did not participate in these earlier runs. A dash means the source does not provide a comparable value.

## Intel server and M4 client · final rotations

The last three confirmation blocks used mains power. F is an optional ABTO 0.1.3 configuration with six generation workers per endpoint. The C2ME server used Fabric and standard terrain. [Method](../v18/TRAFFIC.md)

| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [C2ME default](../v18/rotation.csv) | 3 | 3.753 | 3.885 | 8.058 | 6,722,607 | 1,196 | 6,723,803 | 67.612 | 13.759 | 81.371 |
| [ABTO 0.1.2](../v18/rotation.csv) | 3 | 3.558 | 4.407 | 12.450 | 1,306,811 | 201,584 | 1,506,986 | 62.693 | 57.885 | 119.847 |
| [ABTO 0.1.3 F](../v18/rotation.csv) | 3 | 3.599 | 4.453 | 10.497 | 1,301,265 | 121,460 | 1,423,514 | 55.895 | 57.205 | 113.100 |

## Intel server and M4 client · original stock JVM blocks

Early protocol 18 preceded the cache recovery fix. The Mac changed power source during blocks 2 and 3. Blocks 4 and 5 repeated those orders on mains power. The repeats below have only two observations per stack. [Method](../v18/README.md#stock-jvm-on-the-intel-x64-server-and-apple-m4-client)

| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [C2ME default](../v18/native.csv) | 3 | 3.536 | 3.668 | 7.760 | 6,813,679 | 1,193 | 6,814,851 | 68.102 | 14.713 | 82.815 |
| [ABTO 0.1.2](../v18/native.csv) | 3 | 3.550 | 4.417 | 13.363 | 1,302,210 | 204,877 | 1,510,253 | 62.129 | 72.012 | 133.429 |
| [ABTO P18 candidate](../v18/native.csv) | 3 | 4.225 | 5.186 | 16.348 | 1,272,030 | 131,089 | 1,403,118 | 63.756 | 60.897 | 123.849 |

## Intel server and M4 client · stock JVM repeats

Early protocol 18 preceded the cache recovery fix. The Mac changed power source during blocks 2 and 3. Blocks 4 and 5 repeated those orders on mains power. The repeats below have only two observations per stack. [Method](../v18/README.md#stock-jvm-on-the-intel-x64-server-and-apple-m4-client)

| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [C2ME default](../v18/native.csv) | 2 | 3.515 | 3.650 | 7.902 | 6,869,713 | 1,214 | 6,870,928 | 68.874 | 13.742 | 82.616 |
| [ABTO 0.1.2](../v18/native.csv) | 2 | 3.677 | 4.583 | 12.572 | 1,305,210 | 201,882 | 1,507,093 | 61.619 | 59.783 | 121.402 |
| [ABTO P18 candidate](../v18/native.csv) | 2 | 3.759 | 4.710 | 12.781 | 1,275,056 | 130,300 | 1,405,355 | 62.622 | 62.339 | 124.962 |

## Intel server and M4 client · profile selection

Exploratory runs preceded the final rotations. These are the three profiles with repeated observations. Profile E includes all six runs marked E in the source data. [Method](../v18/README.md#earlier-profile-selection-on-the-two-machines)

| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [ABTO P18 E](../v18/tuning.csv) | 6 | 3.879 | 4.735 | 11.037 | 1,297,320 | 122,839 | 1,420,075 | 53.082 | 59.316 | 112.558 |
| [ABTO P18 F](../v18/tuning.csv) | 3 | 3.525 | 4.469 | 10.705 | 1,299,476 | 124,788 | 1,425,445 | 55.539 | 58.965 | 115.172 |
| [ABTO P18 K](../v18/tuning.csv) | 3 | 3.742 | 4.151 | 10.592 | 1,296,985 | 121,115 | 1,418,100 | 55.690 | 61.783 | 118.236 |

## Intel server and M4 client · original Forge comparison

The dedicated control used Forge without ABTO. Its raw mode label is vanilla. Singleplayer ran on the M4 with an integrated server. The singleplayer rows provide timing context only. The separate audit and six-worker experiment are excluded. [Method](../README.md#earlier-x64-server-and-arm64-client-experiment)

| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [Forge multiplayer](../x64-arm64/trials.csv) | 3 | 6.150 | 6.879 | 21.998 | 6,401,367 | 3,073 | 6,404,390 | 83.461 | 24.690 | 111.009 |
| [ABTO 0.1.0 implementation](../x64-arm64/trials.csv) | 3 | 4.748 | 5.775 | 18.291 | 1,561,109 | 466,388 | 2,027,497 | 66.879 | 95.717 | 162.732 |
| [Forge singleplayer](../x64-arm64/trials.csv) | 3 | 7.517 | 8.781 | 35.458 | — | — | — | — | — | — |

## One M4 · C2ME worker settings and ABTO protocols 14 and 15

Both JVMs shared one Mac. Native C2ME math acceleration was unavailable. The four-worker control changes the C2ME executor. Worker counts do not imply identical work. [Method](../c2me/README.md)

| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [C2ME default](../c2me/trials.csv) | 3 | 5.664 | 6.518 | 28.306 | 6,886,457 | 4,295 | 6,890,732 | 123.852 | 37.684 | 160.223 |
| [C2ME four workers](../c2me/trials.csv) | 3 | 7.358 | 8.187 | 34.647 | 6,914,902 | 5,040 | 6,919,464 | 125.499 | 41.704 | 164.463 |
| [ABTO 0.1.0 implementation](../c2me/trials.csv) | 3 | 8.751 | 11.940 | 36.211 | 1,610,922 | 493,653 | 2,104,575 | 113.901 | 127.076 | 239.238 |
| [ABTO 0.1.1-dev](../c2me/trials.csv) | 3 | 8.658 | 11.576 | 34.553 | 1,422,959 | 285,331 | 1,709,416 | 111.041 | 122.058 | 233.099 |

## One M4 · protocol 16 comparison

Interleaved runs 4–6 of each implementation. These protocol 15 runs are separate from the earlier C2ME study. [Method](../v16/README.md)

| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [ABTO 0.1.1-dev](../v16/trials.csv) | 3 | 8.165 | 11.244 | 32.455 | 1,419,195 | 279,151 | 1,694,175 | 100.385 | 113.901 | 213.784 |
| [ABTO 0.1.2](../v16/trials.csv) | 3 | 7.619 | 10.086 | 30.512 | 1,342,553 | 230,142 | 1,572,695 | 96.954 | 110.273 | 207.227 |

## One M4 · early cache experiment

The C2ME control followed the version rotation on the same machine. P17 was a development candidate. The released 0.1.3 uses P18. [Method](../v18/README.md#historical-versions-on-one-m4)

| Configuration | Runs | First | 7×7 | All | Down | Up | Total | Server CPU | Client CPU | Combined |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [C2ME default](../v18/c2me.csv) | 3 | 6.353 | 7.357 | 30.200 | 6,858,763 | 4,370 | 6,863,133 | 122.807 | 41.346 | 164.153 |
| [ABTO 0.1.0 implementation](../v18/fresh.csv) | 3 | 7.107 | 9.613 | 29.154 | 1,598,131 | 483,955 | 2,082,086 | 97.936 | 109.667 | 208.226 |
| [ABTO 0.1.2](../v18/fresh.csv) | 3 | 8.544 | 11.425 | 32.704 | 1,351,617 | 234,020 | 1,579,258 | 96.721 | 110.535 | 206.426 |
| [ABTO P17 candidate](../v18/fresh.csv) | 3 | 7.725 | 10.202 | 30.553 | 1,352,028 | 229,353 | 1,585,036 | 96.205 | 112.455 | 209.047 |

Run `python3 -B benchmarks/four-way/archive.py` from the repository root to check these tables against the original CSV files.

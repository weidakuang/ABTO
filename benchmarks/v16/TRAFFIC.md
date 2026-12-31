# ABTO 0.1.2 Beta · Game traffic report

[Download the PDF](https://github.com/weidakuang/ABTO/releases/download/v0.1.2-beta/ABTO-0.1.2-beta-traffic.pdf) · [12 trials, CSV](traffic.csv) · [Recompute](traffic.py) · [CPU, latency and correctness](README.md)

**1,572,695 bytes for 1,024 target chunks.** The median fell by 121,480 bytes (7.17%) from protocol 15 in the same series of tests. Relative to a separate historical Forge multiplayer baseline, the difference was 4,839,253 bytes (75.47%). Protocol 16 used less traffic in all three paired comparisons. Its three totals ranged from 1.550 to 1.577 MB.

That averages **1.50 KiB per target chunk**, including the handshake and nearby chunks outside the target. Dividing each trial by all installed chunks, including extras, gives a median of 1,464 bytes per chunk. We counted both directions once at the client.

![Median TCP payload in MB for Forge multiplayer and three ABTO protocol versions](traffic.svg)

| Implementation | Both directions | KiB per target | Below historical Forge | Source |
|---|---:|---:|---:|---|
| Forge multiplayer | 6,411,948 B | 6.115 | Reference | [Historical](historical_vanilla.csv) |
| 0.1.0 Beta implementation, protocol 14 | 2,104,575 B | 2.007 | 67.18% | [Historical](../v15/trials.csv) |
| 0.1.1-dev, protocol 15 | 1,694,175 B | 1.616 | 73.58% | [Interleaved](trials.csv) |
| **0.1.2 implementation, protocol 16** | **1,572,695 B** | **1.500** | **75.47%** | [Interleaved](trials.csv) |

Each line reports three independent trials. Only protocols 15 and 16 were tested in alternating order. Forge used normal terrain. ABTO used V5, which has different decoration rules. Historical trials differed in background load, timing and extra chunk counts. Protocol 14 used 0.1.60-dev. The [earlier C2ME comparison](../c2me/README.md) recorded 1,709,416 bytes for protocol 15 in a separate series. Percentages against different baselines cannot be added.

## Where the savings came from

| Three-run medians | 0.1.1-dev | 0.1.2 diagnostic | Change | Lower in |
|---|---:|---:|---:|---:|
| Download, B | 1,419,195 | 1,342,553 | -5.40% | 3/3 |
| Upload, B | 279,151 | 230,142 | -17.56% | 3/3 |
| **Combined, B** | 1,694,175 | 1,572,695 | -7.17% | 3/3 |
| Through first chunk, B | 84,161 | 85,480 | +1.57% | 1/3 |
| After first chunk, B | 1,610,557 | 1,490,881 | -7.43% | 3/3 |
| B per installed chunk including extras | 1,578.91 | 1,464.01 | -7.28% | 3/3 |
| Mean rate, Mbit/s | 0.4222 | 0.4123 | -2.33% | 2/3 |

The client groups consecutive requests while stationary. After both sides verify a baseline, they reuse its digest and coordinates and exchange a fresh challenge and compressed updates. The final digest, HMAC, TLS and server authorization remain in place.

**Most of the savings came after the first chunk.** Median time to the first target fell from 8.16 to 7.62 seconds, while the payload through that event grew by 1,319 bytes. The rest of the load used 7.43% less data. Installation also finished sooner, so average bandwidth fell less than total bytes. Each rate is the median of three individual run averages. It cannot predict peak bandwidth or hourly usage.

**Upload capacity still matters.** Downloads accounted for about 85.37% of the protocol 16 total. The historical Forge medians were 6,407,308 bytes down and 3,561 bytes up. Protocol 16 reduced downloads by 79.05% and required 64.63 times the upload for requests, proofs and other messages. Test separately on constrained uplinks, modified terrain and multiplayer servers.

## All six interleaved runs

All byte counts include the payload through the first installation. Extras are installed chunks outside the 32×32 target. The final column is a subset of the total.

| Order | Protocol | Extras | Download, B | Upload, B | Total, B | Through first, B |
|---:|---:|---:|---:|---:|---:|---:|
| 1 | 15 | 49 | 1,419,195 | 273,884 | 1,693,079 | 82,522 |
| 2 | 16 | 48 | 1,322,046 | 227,569 | 1,549,615 | 85,480 |
| 3 | 16 | 48 | 1,342,553 | 230,142 | 1,572,695 | 81,814 |
| 4 | 15 | 53 | 1,433,519 | 279,151 | 1,712,670 | 88,405 |
| 5 | 15 | 49 | 1,413,602 | 280,573 | 1,694,175 | 84,161 |
| 6 | 16 | 53 | 1,346,361 | 230,377 | 1,576,738 | 85,647 |

We sum upload and download within each trial before taking medians. The individual direction medians can come from different trials. The same treatment applies to time windows. The CSV labels historical rows separately and leaves missing observations blank.

## What would a longer exploration cost?

These estimates scale the measured totals by the number of targets divided by 1,024. Savings use unrounded values. One MB is 1,000,000 bytes, one GB is 1,000 MB and one KiB is 1,024 bytes.

| New targets | Historical Forge | Protocol 16 | Estimated savings |
|---:|---:|---:|---:|
| 10,000 | 62.62 MB | 15.36 MB | 47.26 MB |
| 100,000 | 626.17 MB | 153.58 MB | 472.58 MB |
| 1,000,000 | 6.26 GB | 1.54 GB | 4.73 GB |

We did not run a million-chunk test. Real journeys vary with login frequency, lighting, edits, revisits and player activity. A future target of 80% below the historical Forge baseline would require at most 1,282,389 bytes per 1,024 targets, another 18.46% below this build.

## Test conditions and verification

One 10-core Apple M4 ran two ARM64 JVMs over TCP loopback. Minecraft Java 26.2, Forge 65.1.3, Temurin 25.0.3. The paired runs used battery power with four server generation workers at most and five client workers. Each trial started a fresh world and a stationary spectator. Seed 0, view distance 22, simulation distance 5, center chunk (65536, 65536), target X and Z from 65520 to 65551 inclusive.

We counted game TCP payload from connection start until all target chunks were installed and the player chunk was visible. Counts include the handshake, requests, proofs, lighting, updates and peripheral chunks. Headers and retransmissions are excluded. The average rate equals total bytes times eight divided by elapsed seconds and one million. These measurements do not estimate ISP billing.

The benchmark used 0.1.2-dev diagnostics with the same generation and synchronization sources as 0.1.2 Beta. We checked the signed packages separately. The six timed runs recorded zero strict mismatches and zero full-chunk fallbacks.

From the source or paired ZIP root, use Python 3.10 or newer. The first script reconstructs the traffic CSV from the archived observations. The second verifies the checksums, CPU windows and snapshot comparisons. Capturing new trials requires separate diagnostic instrumentation.

```sh
python3 benchmarks/v16/traffic.py
python3 benchmarks/v16/verify.py
```

# Complete chunk recovery in 0.2.1-dev

On 3,072 saved authority snapshots, compact recovery made every measured payload smaller. Mean size fell **6.22%**, codec thread CPU fell **20.15%** and P95 encoding time fell **25.25%**. The game trials below include world generation, packets in both directions, proof verification, updates and installation. The packet figures cannot predict the whole-game result.

## Same snapshots, same content

| Measure | Original mode 3 | Compact mode 4 | Change |
| --- | ---: | ---: | ---: |
| Mean bytes per complete recovery | 4,090.15 | 3,835.77 | −6.22% |
| P95 bytes | 5,836 | 5,513 | −5.53% |
| Encode P50 | 422.25 µs | 308.50 µs | −26.94% |
| Encode P95 | 545.92 µs | 408.08 µs | −25.25% |
| Decode P50 | 392.79 µs | 342.50 µs | −12.80% |
| Decode P95 | 456.17 µs | 395.04 µs | −13.40% |
| Mean CPU, encode | 424.61 µs | 310.36 µs | −26.91% |
| Mean CPU, decode | 394.89 µs | 343.98 µs | −12.89% |
| Mean CPU, both | 819.50 µs | 654.34 µs | −20.15% |
| Java heap bytes allocated, both | 716,394 | 689,905 | −3.70% |

| Capture | Samples | Original bytes | Compact bytes | Bytes saved | Combined codec CPU change |
| --- | ---: | ---: | ---: | ---: | ---: |
| [V5 A](v5a.csv) | 1,024 | 4,348,393 | 4,067,411 | 6.46% | −19.00% |
| [V5 B](v5b.csv) | 1,024 | 4,346,444 | 4,065,604 | 6.46% | −20.55% |
| [Relief V6](v6.csv) | 1,024 | 3,870,115 | 3,650,481 | 5.68% | −20.95% |

The V5 captures revisit the same coordinates. The savings ranged from 95 to 464 bytes per observation across all sets. Individual results on other terrain can differ, including increases on unusual distributions. The encoder does a single structured pass. It does not compress each chunk twice to pick the smaller result.

For V5 only, the [reconstructed Minecraft packet reference](native.csv) totals 11,022,900 bytes for the same content. Compact recovery totals 8,133,015 bytes, **26.22% smaller**. This compares a zlib-6 chunk-with-light body including its packet ID with a complete ABTO recovery payload including its challenge. No new Vanilla or C2ME game trials are implied.

## What changed

- Where three previously decoded neighbours agree, a distance counts how long that prediction holds. The other decisions use six bit streams. A per-packet table maps the last exceptional block ID following a neighbour to zero. The mapping is reversible even when IDs collide in the table.
- For 37-word heightmaps the codec separates the low bytes from the high bits and differences adjacent maps. Padding, unused slots, other metadata and opaque section tails survive byte for byte. Light uses the earlier lossless codec. Mode 4 reuses the bounded zlib encoder pool.
- The play connection negotiates `abto/1-full4` using the existing TLS 1.3 ALPN mechanism. A peer offering only `abto/1` keeps mode 3. The longer offer adds a small, one-time handshake cost. There is no additional round trip or shared dictionary. No recovery depends on an earlier packet or a generated baseline.
- Raw and generic compressed snapshots retain modes 0 and 1. A compact frame outside the negotiated profile is rejected. The snapshot size cap, challenge, digest, proof, acceptance and update order are unchanged. A malformed stream cannot authorize a chunk.

## Game measurements

Each standalone run installed all 1,024 targets. Extra chunks and movement corrections varied across trials. The server and client shared one M4 Mac. These are exploratory comparisons with the preceding 0.2.1-dev build. The small numbers of runs do not establish a universal latency bound.

### Encoding change alone

| Median | Earlier full | Compact full | Earlier default | Compact default |
| --- | ---: | ---: | ---: | ---: |
| Trials | 4 | 4 | 3 | 3 |
| First target (s) | 2.815 | 2.820 | 3.561 | 3.354 |
| All targets (s) | 11.535 | 12.272 | 15.641 | 16.402 |
| Target chunks/s during flight | 114.25 | 105.44 | 85.50 | 78.34 |
| Total game TCP payload (MB) | 5.794 | 5.515 | 1.870 | 1.883 |
| Combined process CPU (s) | 67.40 | 66.86 | 127.72 | 128.63 |
| Request to confirmation P95 (ms) | 402.55 | 509.53 | 596.60 | 690.57 |
| Final installation P95 (ms) | 94.52 | 96.20 | 101.16 | 96.93 |

Under forced full delivery, traffic fell 4.82% and combined process CPU fell 0.81%, while the median completion time grew 6.39%. The [queue samples](queues.csv) count outstanding offers repeatedly at admission passes. Many offers were waiting for the server snapshot. The confirmation timer starts with the offer and includes that wait. The final installation timer for a full recovery starts when the replacement arrives.

In default play the median was just one complete recovery. Total traffic rose 0.69%, CPU rose 0.71% and completion time grew 4.87% across three trials per build. These observations do not isolate a cause. The single client-worker contention run in each build completed in 16.211 s and 15.902 s respectively. It is a progress check only. All rows, including the slower trials, are in [flight.csv](flight.csv).

### Compact recovery with readiness-aware scheduling

This follow-up used three new paired trials with fresh controls. During a negotiated full-delivery session, the server checks whether a requested chunk is ready before spending transfer credits. It retains a small allowance for speculative offers when authority is pending. The allowance is four outstanding speculative offers at the admission check. The existing transfer limit, admission priority, view checks and client proof are unchanged. Normal dual generation does not enter this branch.

| Median per trial | Earlier build | Compact and scheduled | Change |
| --- | ---: | ---: | ---: |
| First target (s) | 3.190 | 2.960 | -7.21% |
| All 1,024 targets (s) | 14.338 | 14.181 | -1.09% |
| Target chunks/s during flight | 91.10 | 90.91 | -0.21% |
| TCP payload, both ways (MB) | 5.708 | 5.412 | -5.17% |
| TCP bytes / installed chunk | 4,315.6 | 4,131.8 | -4.26% |
| Server CPU (s) | 51.89 | 51.86 | -0.06% |
| Client CPU (s) | 32.79 | 34.46 | +5.09% |
| Combined CPU (s) | 84.68 | 86.32 | +1.94% |
| Interest to offer P95 (ms) | 3,844.3 | 4,048.3 | +5.31% |
| Offer to confirmation P95 (ms) | 1,391.0 | 204.7 | -85.29% |
| Final installation P95 (ms) | 96.2 | 103.2 | +7.26% |
| Server tick interval P95 (ms) | 58.0 | 59.6 | +2.86% |
| Frame interval P95 (ms) | 25.1 | 25.8 | +2.82% |
| Longest installation gap (ms) | 331.9 | 381.3 | +14.87% |

In these [follow-up trials](ready.csv), the [queue samples](ready-queues.csv) show that outstanding offers awaiting authority accounted for 85.83% of observed offers in the control and 34.79% in the candidate. The scheduler spends fewer credits on unfinished work. Some waiting now happens before the server issues an offer. The 85.29% drop in post-offer P95 overstates the improvement visible to a player. The full route improved by 157 ms and the moving portion took 18 ms longer at the median.

The packet-level improvement is repeatable on these captures. **Whole-game non-regression is still unproven.** Combined process CPU rose 1.94%, final installation P95 rose 7.26% and the median longest installation gap grew. Traffic per installed chunk fell 4.26%. The follow-up has a slower control than the earlier codec-only trials. Use paired differences within each series. No claim about network latency or native x64 game speed follows from these loopback runs.

The packaged candidate includes the full-only scheduling change. The codec-only trials, mixed-client checks and ordinary flights used the preceding candidate with the same codec. The scheduling branch is inactive for ordinary dual generation and for a connection with a legacy peer. The previous 0.2.1-dev build and this candidate use the same filenames. Match their hashes against the [validation record](checks.txt).

## Validation and limits

- The [checks](checks.txt) cover direct and obfuscated tests, V5 and V6 recovery fixtures, malformed or truncated input, oversized expansions, padding, long gaps, colliding IDs, concurrent encoders and mixed TLS profiles. The two [mixed build runs](mixed.csv) finished with no recorded strict mismatch or failed candidate.
- [Architecture results](architectures.txt) give the digest of the ordered canonical digests, followed by each mode's byte count and digest of the ordered recovery payloads. The AArch64 and translated x86_64 streams matched byte for byte. A native x64 performance comparison remains open.
- The ordinary dual-generation path only occasionally needs a full packet. The new encoding affects ABTO recovery, including explicitly requested full transfers. It does not rewrite native Minecraft chunk packets when the session uses native delivery. World data, mod combinations, scheduling, cache hit rates and RTT can change the outcome.
- To compare the previous format locally, restart one peer with `-Dabto.legacyFullChunks=true` and reconnect. This also disables the full-only scheduling change. Leave `-Dabto.preferFullChunks=true` unset for normal use.

See [method and limitations](METHOD.md). Run `python3 verify.py` in this folder to recompute the measurements from the supplied records. Raw world captures, private keys and game binaries are excluded.

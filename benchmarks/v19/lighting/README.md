# ABTO lighting traffic check

The V5 initial correction still sends lighting for every sample in the two field captures. Protocol 19 (0.1.4-dev) reduced the estimated contribution from 686.75 to 683.26 bytes per correction, a 0.51% decrease. All encoded light fields matched byte for byte in length and content as checked by SHA-256. The difference appears when the light field shares a compression stream with the revised block edits.

| Initial correction metric | 0.1.3 Beta | 0.1.4-dev |
| --- | ---: | ---: |
| Total compressed correction bytes | 1,657,516 | 1,599,331 |
| Compressed bytes with the light update omitted for measurement | 251,055 | 200,019 |
| Extra bytes attributable to including light | 1,406,461 | 1,399,312 |
| Relative to the full correction | 84.85% | 87.49% |

## Method and limits

* Two historical V5 snapshot sets, K and F, cover the same 1,024 positions in separate runs. There are 2,048 observations and 1,024 distinct positions. Both protocol versions use the same input pairs. This check covers the V5 initial correction path with no cache reuse.
* The replay uses JDK 25 and the corresponding core sources from v0.1.3-beta and the local protocol 19 build. It follows the encoder in AuthorityChanges for the observed inputs, with unchanged biome data. LightPacking and Correction.compress run on each protocol's own classpath. Protocol 19 also uses SectionPatch. Each compressed stream was expanded and checked. All 2,048 protocol 18 full and no-light sizes matched the earlier dictionary experiment row by row.
* The full size includes the 32-byte challenge, 32-byte target digest and the compressed payload. Omitting the light record and recompressing estimates its incremental cost. Omission is only a size experiment. A client cannot reconstruct the target using this truncated correction. Shared compression means component estimates need not add up.
* These percentages apply only to the initial correction. They exclude control messages, transport overhead and later Minecraft updates. The earlier 0.1.3 LAN flight recorded 794 independent light update packets in its own window. The retained 0.1.4-dev performance tables do not provide an equivalent counter for that flight. No independent packet saving is inferred.
* In a separate three-run benchmark, default 0.1.3 versus the throughput profile on 0.1.4-dev reduced median bidirectional gameplay bytes by 1.55% on first connection, 4.17% on distant teleport and 65.34% on same-location reconnect. Changes to cache behavior, worker counts and JVM settings all apply to that comparison.

## Files

The summary and per-sample CSVs use bytes. LightReplay.java accepts a captured field directory and an output CSV path. Compile it against the protocol 19 core. Run the same class twice, placing only the selected version's core on the runtime classpath with its dependencies. The raw world captures are excluded.

## Time spent packing light

The same light fields were used to time `LightPacking.pack` and `LightPacking.unpack` on an Apple M4 with OpenJDK 25.0.3. Both builds produced identical packed output. Their compiled LightPacking, Compression and Correction classes matched byte for byte.

| Median thread CPU per field | 0.1.3 Beta | Protocol 19 |
| --- | ---: | ---: |
| Pack | 4.04 µs | 4.15 µs |
| Unpack | 3.61 µs | 3.58 µs |
| Pack plus unpack | 7.67 µs | 7.75 µs |

Each of four fresh JVMs ran 12 warmup and 20 timed rounds. Loader order was 18 first, 19 first, 19 first and 18 first across the four processes. Protocol execution order alternated within each process. Each round reused all 2,048 inputs. We calculated each combined measurement before taking its median. The change in per-JVM median combined CPU ranged from -0.50% to +3.47%. We found no consistent speedup. This microbenchmark excludes lighting calculation in the world, stream compression, I/O, queues and networking.

## Check the figures

Run `python3 -B verify.py` here. The script checks [correction sizes](samples.csv), [summary](summary.csv), [codec times](codec.csv) and [aggregated game phases](phases.csv) against the [original trials](../trials.csv). See [Measure.java](Measure.java), [Codec.java](Codec.java) and [Runner.java](Runner.java) for the timing loop. The measured fields were loaded into memory before timing. The private captures are excluded.

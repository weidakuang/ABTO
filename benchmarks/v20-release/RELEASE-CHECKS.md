# ABTO 0.2.0 release checks

Minecraft Java 26.2, Forge 65.1.3, JDK 25 and ABTO protocol 20. The performance study used the final hybrid candidate labeled `0.1.5-dev`. These checks cover the renamed release.

## Distribution identity

| Release JAR | Matching Java classes | SHA-256 |
|---|---:|---|
| `ABTO-client-0.2.0.jar` | 356 | `00d3598f916e162357f72d0dc9de3553b58f194426da119a1f6c80141ae2be99` |
| `ABTO-server-0.2.0.jar` | 395 | `faf3624da10aff1a1d22e9ab5b8c5653539f723dd4a8e5403acfbb2370ca5152` |

Both JAR signatures verified against the same self-signed application key used for 0.1.4 Beta. The application key and an individual server's trust identity have separate roles. Compare files with `SHA256SUMS` from the [release](https://github.com/weidakuang/ABTO/releases/tag/v0.2.0).

We compared all uncompressed entries against the [candidate JARs](artifacts.csv). Every class and gameplay resource matched byte for byte. Only `META-INF/mods.toml`, `META-INF/MANIFEST.MF`, `META-INF/ABTO.SF` and `META-INF/ABTO.EC` changed in each JAR. Historical measurements keep the original build labels.

## Verification

| Check | Outcome |
|---|---|
| Fresh Gradle run, build cache disabled | 132 of 132 core tests passed in each of the regular and obfuscated builds. |
| Forge checks on V5 and V6 | Both passed independent reconstruction, demand and queue checks, exact and stale cache tests, verified recovery and ordered updates. |
| Authority checks | All 18 V6 comparisons passed. |
| Terrain samples | The V6 implementation and reference produced the same digest at 768 sampled positions. The V5 sample of 768 matched the previous V5 run. |
| Cross-architecture sampler | The signed server on AArch64 and signed client on translated x86_64 produced the same digest across 327,680 columns. The translated JVM ran on Apple Silicon. |
| Signed dedicated server | A disposable V6 server with online authentication and the allowlist enabled loaded three groups of 256 target positions and shut down cleanly. |
| Signed client | On V5 and V6 the client completed a join and two teleports, 768 targets per world, against an isolated local login fixture. |

The server and client checks above were separate. No live-account session with both final JARs or fresh native x64 timing run was performed for this release. Samples cannot guarantee agreement for every world, mod or player count.

## Recorded digests

- V5 sample `aafea086dd6ef8fc538588dc65a716cedf385997363323b78982d9ca0fa336f4`
- V6 sample and reference `41ed11cf3589e1e719478578e92344ce903fbb744d5b8ab6b3efca33bb4a9bca`
- V6 column sampler `628fad3ec6a240e0b49a5e1e55db94f037e180ae29ed06d62d7c32547e6aa58d`

## Repeat the checks

Run the Gradle tasks from a checkout with JDK 25. The Forge tests require the matching game dependencies. Omit `--offline` if the dependencies still need to be downloaded.

```sh
./gradlew :core:test :core:testObfuscated --rerun-tasks --no-build-cache
python3 -B tools/test-recovery.py --offline --pristine
python3 -B tools/test-recovery.py --offline
python3 -B tools/test-recovery.py --offline --relief --pristine
python3 -B tools/test-recovery.py --offline --relief --pristine --reference
python3 -B tools/test-recovery.py --offline --relief --matrix
python3 -B tools/test-recovery.py --offline --relief
python3 -B benchmarks/v20-release/verify.py
```

See the [trial method](METHOD.md), [sampler](../v20-fusion/ReliefCheck.java) and [server readiness harness](../v20-fusion/generate.py). Use a separate world and normal online login when repeating the client workload.

# ABTO 0.2.1 release checks

Minecraft Java 26.2, Forge 65.1.3, Java 25, protocol 20. Both signed JARs use the same application signing identity as 0.2.0. All compiled Java classes match the [final 0.2.1-dev delivery pair](../v21-delivery/checks.txt) byte for byte. Only the manifest, Forge metadata and two signature entries differ.

| Signed file | Identical classes | SHA-256 |
| --- | ---: | --- |
| `ABTO-client-0.2.1.jar` | 364 | `a5e272c8175084995989ed96e6501e3345426f366685ecb7d943a8f214512d24` |
| `ABTO-server-0.2.1.jar` | 405 | `4a25bf0dc11a2f7f7d45a316a7b83d3c0b107a32125c54c97ec6e5853af348c1` |

The normal and obfuscated core suites each passed 144 tests with no failures, errors or skips. The final signed client completed one [ordinary and one forced full-delivery smoke test](smoke.csv), each with 1,024 targets, on a fresh Relief V6 world using a loopback-only server fixture built from the release sources. Both recorded zero strict mismatches and zero failed candidates. The published server retains account authentication and allowlist checks. The test fixture is excluded.

## Reading the evidence

- [Early 0.2.0 comparison](../v21-flight/README.md) covers dedicated x64 generation and short flights on an earlier build. The native x64 runs predate the final codec and scheduler changes.
- [Paired full-packet replay](../v21-full/README.md) reports 3,072 observations. The final development pair reproduced every frame. The two V5 captures revisit the same coordinates.
- [Short flights](../v21-delivery/README.md) compare successive 0.2.1 development snapshots at the same two-worker ceiling, plus a three-worker experiment that was dropped. The [tables](../v21-delivery/TABLES.md) include CPU and traffic regressions as well as improvements. Comparisons with the compact control are not comparisons with 0.2.0.
- [TPS](../v21-tps/README.md) includes a separate 8,192-block flight. The run measured server tick completions over time. No guarantee of sustained 20 TPS or universal agreement is made.
- [Trial export](trials.csv) contains 18 rotation trials, four confirmation trials and two release smoke checks. The block column identifies the source. Keep these groups separate. Fields with `_ms` and timing percentiles are milliseconds, `down` and `up` are bytes, and `scpu` and `ccpu` are process CPU seconds. `flight_` counters exclude joining. `moving_` counters include only flight events. Installation counts can include extra chunks.

## Recalculate from the repository root

```sh
python3 -B benchmarks/v21-flight/verify.py
python3 -B benchmarks/v21-full/verify.py
python3 -B benchmarks/v21-delivery/verify.py
python3 -B benchmarks/v21-delivery/tables.py
python3 -B benchmarks/v21-tps/stats.py
```

[Flight method](../v21-flight/METHOD.md) · [Codec method](../v21-full/METHOD.md) · [Delivery method](../v21-delivery/METHOD.md)

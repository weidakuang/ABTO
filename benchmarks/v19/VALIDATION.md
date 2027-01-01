# Development build checks before 0.1.4 Beta

These hashes identify the development builds used during testing. For release downloads use the [0.1.4 Beta checks](RELEASE-CHECKS.md).

The source starts at the 0.1.3 Beta tag. The application protocol changed from 18 to 19. Server and client must be replaced together in a test environment. The signed beta was built separately after the compatibility change.

| Check | Outcome |
|---|---|
| Core tests | 120 passed, zero skipped |
| Core tests against the obfuscated server implementation | The same 120 passed, zero skipped |
| Forge recovery fixture | Independent reconstruction, demand bounds, verified selection, cache hit, stale rechallenge, full recovery and ordered native updates passed |
| Development package | Separate client and server, private material excluded, both JAR signatures and integrity checks passed |
| Recorded field replay | 1,024 of 1,024 targets reconstructed and restored with matching contents and digests |

The build used the repository's development packaging tool with the protected profile and an independent self-signed development certificate. There is no trusted timestamp. The development certificate is separate from the per-host identity and the public release signer. The project checks do not establish trust by an external certificate authority.

## Commands

Run on a full JDK 25 with the dependencies available locally. Omit `--offline` for the first dependency resolution.

```sh
./gradlew --offline verify :client:obfuscate :core:testObfuscated
python3 tools/test-recovery.py --offline
python3 tools/development-release.py --offline --protected
python3 benchmarks/v19/verify.py
```

A new development signing identity produces different signed JARs. Keep signing material out of both distributions.

## Recovery fixture output

```text
ABTO_BASELINE_RECONSTRUCTION_PASS independent_proof=true authority_unchanged=true full=0
ABTO_READY_SELECTION_PASS quota=1 blocked_nearest_retained=true verified_farther_sent=true
ABTO_DEMAND_ADMISSION_PASS requested_only=true tracked_only=true stale_ignored=true split_credits=true duplicate_release=true
ABTO_CACHE_PASS exact=true stale_rechallenged=true
ABTO_VERIFIED_RECOVERY_PASS isolated=true correction=true local_failure=true bounded_retry=true
ABTO_STRICT_TRANSFER_PASS full=0 delta=0 hmac=true snapshot_frozen=true native_updates_ordered=true queue_released=true
```

## Development artifacts

| File | Bytes | SHA-256 |
|---|---:|---|
| `ABTO-client-0.1.4-dev.jar` | 575,983 | `69223a105e5455341212ed30e621d1644d553ce310d3b0dc67d33e8117c66fa5` |
| `ABTO-server-0.1.4-dev.jar` | 662,776 | `94a30176f573670480219aca6ae6b9bf90eca3c5c5b343ab6ac4fed62d118a08` |

The protected server JAR started on the x86-64 host with online authentication and allowlisting enabled on an isolated loopback address. It reached the ready prompt and stopped cleanly. No authenticated client joined this check. The network timings use the separate benchmark fixture.

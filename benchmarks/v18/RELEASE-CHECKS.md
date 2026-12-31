# ABTO 0.1.3 Beta release checks

These checks cover two signed, side-specific JARs for Minecraft Java 26.2, Forge 65.1.3 and JDK 25. Both use protocol 18. Keep the client and server at the same version.

## Files and integrity

| File | Bytes | SHA-256 |
|---|---:|---|
| `ABTO-client-0.1.3-beta.jar` | 569,030 | `a3d5c770ac02208702a28aa1f03f0adbc4673700dcf83444f05951f8e30ae65d` |
| `ABTO-server-0.1.3-beta.jar` | 655,327 | `06e926d6b192244bc8958f46da22a8799e97b76c61ff806c9bb15fe56a614382` |

Verify a downloaded file with `shasum -a 256 <filename>` on macOS, `sha256sum <filename>` on Linux, or `Get-FileHash -Algorithm SHA256 <filename>` in PowerShell. Compare the hex value to this table or to the release's `SHA256SUMS` file. A checksum detects a changed file. It does not establish who controls a server.

The build ran Gradle verification and obfuscated tests. Both JAR signatures passed verification against the existing ABTO application signing identity. The side check accepted the correct role and rejected the opposite role. The package check verified the version, notices, file digests, separation of the client and server, and absence of private key files and test-server pins.

## Signed artifact tests

| Test | Observed outcome |
|---|---|
| Signed server in two clean directories | Both reached the ready state, generated distinct TLS and service identities, and shut down normally. |
| Signed server with optional profile F | A clean start and restart retained both public fingerprints. |
| Unmodified signed client, default settings | The client saved the first verified identity. The local fault fixture logged 157 strict matches and two reverified full recoveries on one connection. |
| Unmodified signed client, optional profile F | The local fault fixture logged 157 strict matches and two reverified full recoveries on one connection. |
| Changed TLS identity | Connection refused before terrain adoption, zero strict matches, saved record unchanged. |

The server startup tests used online authentication and an allowlist. The client tests used an isolated local diagnostic server so that failures could be injected. No test used a real online account to join the signed production-mode server. The diagnostic server and the test identities are excluded from the release.

## Separate implementation checks

- All 115 core tests passed in regular and obfuscated runs on ARM64 and Linux x64. The native x64 tests exercised the core implementation. The signed startup and client tests ran on the Mac.
- A separate instrumented reconnect test installed 81 targets on each of two visits. Two injected failures per visit triggered four verified full recoveries in total. This test covered reconnect behavior after a cache fix.
- The [F and K field audits](tuning-audit.csv) each checked 1,024 initial pairs, 1,024 authoritative pairs and 1,024 installed packet field sets over the same 1,024 coordinates. No target was missing or unequal in the recorded sample. These observations do not establish universal chunk consistency.
- The [timing runs](rotation.csv) used instrumented development builds. They do not measure the exact files listed above. They cover one seed, one player and a fixed route. They do not establish WAN behavior, support for other mods, multi-player stability or performance on every x64 processor.

## Operational limits

A valid cached result still needs fresh authorization. A full recovery is bounded to one attempt per initial transfer. Invalid authentication and failed recovery can disconnect the client. There is no automatic standby server. Keep independent world and identity backups. Authorized V5 clients receive the world seed. Treat it as available to those clients.

[Full methods and results](README.md) · [Setup and migration](../../docs/setup.md) · [Security](../../SECURITY.md)

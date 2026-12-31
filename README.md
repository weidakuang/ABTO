# ABTO

ABTO is a Minecraft Forge mod that reduces the network traffic needed to load chunks. The client and dedicated server generate the initial terrain independently. The server compares the result, sends authoritative changes such as lighting and player edits, and decides whether the client can install the chunk.

**[Download 0.1.3 Beta](https://github.com/weidakuang/ABTO/releases/tag/v0.1.3-beta)** · Minecraft Java 26.2 · Forge 65.1.3 · JDK 25 · Protocol 18

[Setup and upgrades](docs/setup.md) · [Release notes](docs/releases/v0.1.3-beta.md) · [Vanilla, Forge, C2ME and ABTO](benchmarks/four-way/README.md) · [Benchmark archive](benchmarks/README.md) · [Security](SECURITY.md) · [License](LICENSE)

## Install 0.1.3 Beta

1. Back up your world and server identity. Remove old ABTO JARs from both ends. Protocol 18 requires a matching client and server.
2. **Players** install [ABTO-client-0.1.3-beta.jar](https://github.com/weidakuang/ABTO/releases/download/v0.1.3-beta/ABTO-client-0.1.3-beta.jar) in the Forge instance's `mods/` folder.
3. **Hosts** install [ABTO-server-0.1.3-beta.jar](https://github.com/weidakuang/ABTO/releases/download/v0.1.3-beta/ABTO-server-0.1.3-beta.jar) in the dedicated server's `mods/` folder. Start a fresh `abto:ordered_v5` world using online authentication and an allowlist. Use a full JDK 25. Follow the [migration steps](docs/setup.md#existing-012-deployments) for a 0.1.2 server.

The same signed pair works on independent servers. Each new host generates its identity on first start. The client remembers the public fingerprints on first authorized contact. If either key changes, it blocks the connection and warns the player. Verify any change with the operator. [Prior approval](docs/setup.md#trust-and-key-changes) is available for sensitive deployments. Players and hosts need no Python, manual key generation or custom builds.

**V5 shares its seed with authorized clients.** Use a backed-up test world. Signatures and obfuscation cannot guarantee seed secrecy or prevent compatible implementations or reverse engineering.

## Vanilla, Forge, C2ME and ABTO at 256 target chunks

**ABTO used the least game traffic. C2ME installed all 256 targets first in every trial.** On a fresh join, ABTO used 70.84% less traffic than the vanilla server and 75.87% less than C2ME. ABTO finished 19.35% sooner than Vanilla and took 44.78% longer than C2ME. Its client used 4.70 times the CPU time of the client on Vanilla.

| Fresh join | First (s) | 7×7 (s) | All 256 (s) | Both ways (MB) | Server CPU (s) | Client CPU (s) |
|---|---:|---:|---:|---:|---:|---:|
| Vanilla | 4.208 | 4.890 | 9.052 | 1.807 | 37.06 | 9.40 |
| Forge | 4.648 | 5.349 | 9.506 | 1.840 | 39.63 | 10.27 |
| C2ME | 3.577 | 3.799 | 5.043 | 2.183 | 40.86 | 7.84 |
| ABTO | 3.643 | 4.785 | 7.300 | 0.527 | 35.89 | 44.22 |

Across the join, teleport and reconnect windows together, ABTO transferred **1.209 MB** versus 5.711 MB for Vanilla, 5.823 MB for Forge and 6.028 MB for C2ME. The three windows totaled 18.861 s with ABTO, 18.130 s with Vanilla, 19.231 s with Forge and 8.048 s with C2ME. ABTO used more total CPU on both hosts over the sequence. No ABTO cache hits were recorded in these runs.

These are medians over four worlds per server, one spectator per world, on an Intel Core i5-14600KF server and an Apple M4 client. Vanilla used the unmodified Mojang server with a process observer. All clients used a Forge observer. ABTO used instrumented 0.1.3 code with default settings and V5 terrain. The other servers used standard terrain. Traffic counts game TCP payload including extra chunks. A separate play session shared the hardware.

[Four-way results and chart](benchmarks/four-way/README.md) · [Timings, traffic, CPU and frame times](benchmarks/four-way/TABLES.md) · [Method](benchmarks/four-way/METHOD.md) · [48 measurements](benchmarks/four-way/measured.csv) · [75 earlier runs](benchmarks/four-way/HISTORY.md)

## Optional profile F at 1,024 target chunks

The optional F profile transferred **1,423,514 bytes** for 1,024 new target chunks. That is 5.54% less traffic than 0.1.2 and 78.83% less than C2ME. Most of the improvement against 0.1.2 came from smaller uploads.

| Median of three fresh worlds | ABTO 0.1.2 | ABTO 0.1.3 F | C2ME |
|---|---:|---:|---:|
| Both directions | 1,506,986 B | 1,423,514 B | 6,723,803 B |
| First chunk | 3.558 s | 3.599 s | 3.753 s |
| Nearby 7×7 | 4.407 s | 4.453 s | 3.885 s |
| All 1,024 installed | 12.450 s | 10.497 s | 8.058 s |
| Server CPU time | 62.693 s | 55.895 s | 67.612 s |
| Client CPU time | 57.885 s | 57.205 s | 13.759 s |
| Combined CPU time | 119.847 s | 113.100 s | 81.371 s |

These were instrumented runs on a Core i5-14600KF server and Apple M4 client. [Profile F](docs/setup.md#optional-two-host-experiments) requests six generation workers on each endpoint and changes JVM settings. The standard installation keeps the defaults. ABTO used Forge and V5 terrain. The comparison used [C2ME Fabric](https://github.com/RelativityMC/C2ME-fabric) with default settings and standard terrain.

F used less server CPU time than both controls. It still took 30.27% longer to install all targets than C2ME and used 4.16× the client CPU time. Client CPU exceeded 0.1.2 in one of three blocks. First-chunk results changed direction between test series. These are measurements for one setup, with no guarantee of similar results on other machines.

[Performance report and release checks (PDF)](https://github.com/weidakuang/ABTO/releases/download/v0.1.3-beta/ABTO-0.1.3-beta-traffic.pdf) · [Trial data](benchmarks/v18/rotation.csv) · [Recompute the comparison](benchmarks/v18/rotation.py) · [What was verified](benchmarks/v18/RELEASE-CHECKS.md)

## Verification and recovery

The normal exchange avoids repeating a digest the server can determine independently. Authentication remains mandatory. If the server needs the digest, it asks for the details. When generation disagrees or a correction fails, the server can send one complete snapshot. The client verifies it and obtains authorization before installation. A second disagreement or a failed identity check can disconnect the player.

The separate profile F audit found no differences at 1,024 initial and 1,024 final snapshot comparisons over the same 1,024 coordinates. A local test injected four failures over a first visit and a reconnect. All four recovered. [Test scope and limitations](benchmarks/v18/RELEASE-CHECKS.md)

## Returning to a chunk

An in-memory cache retains confirmed snapshots. The server issues a fresh challenge, then checks the proof against the current world. If the world has changed and both sides have the same older snapshot, the server sends just the changes. If the server has lost its copy, ordinary independent generation resumes. Cache entries never authorize installation on their own.

In an earlier protocol 17 loopback test of 81 returning chunks, median traffic fell from 259,406 to 181,089 bytes with the cache enabled (−30.19%). First-entry traffic changed by +0.02%. [Conditions, limits and per-run measurements](benchmarks/v18/README.md) cover three trials per setting.

## Historical 0.1.2 Beta traffic for 1,024 new chunks

**1.573 MB total across both directions, or 1.50 KiB per target chunk.** This is **7.17% less** than protocol 15 in the interleaved comparison and **75.47% less** than a separate historical Forge multiplayer baseline. Uploads remain higher than the historical Forge control because clients send requests and proofs.

![Median TCP payload for 1,024 targets. Forge 6.412 MB, ABTO protocols 14, 15 and 16 used 2.105, 1.694 and 1.573 MB.](benchmarks/v16/traffic.svg)

[Traffic report](benchmarks/v16/TRAFFIC.md) · [12 trials in CSV](benchmarks/v16/traffic.csv) · [Full benchmark](benchmarks/v16/README.md) · [Release notes](docs/releases/v0.1.2-beta.md)

The client groups consecutive requests while the player is stationary. Both sides prioritize the player chunk and avoid redundant serialization. After verifying the initial state, they reuse the agreed coordinates and baseline digest. Final verification and server authorization remain in place.

| Medians of three runs per build | 0.1.1-dev | 0.1.2 diagnostic | Change |
|---|---:|---:|---:|
| Download | 1,419,195 B | 1,342,553 B | -5.40% |
| Upload | 279,151 B | 230,142 B | -17.56% |
| Both directions | 1,694,175 B | 1,572,695 B | -7.17% |
| First chunk installed | 8.16 s | 7.62 s | -6.69% |
| Nearby 7×7 | 11.24 s | 10.09 s | -10.30% |
| All 1,024 installed | 32.45 s | 30.51 s | -5.99% |
| Server CPU | 100.38 s | 96.95 s | -3.42% |
| Client CPU | 113.90 s | 110.27 s | -3.19% |
| Combined CPU | 213.78 s | 207.23 s | -3.07% |

Totals are summed per run before taking medians. Traffic through first installation rose 1.57%. Median load-window CPU utilization during loading rose from 66.19% to 67.92%. In a separate audit, 2,048 snapshot pairs matched at two stages across 1,024 distinct coordinates. Independent sessions differed at 85 coordinates after unsynchronized simulation.

These are diagnostic runs of the same generation and synchronization code as 0.1.2 Beta, with one player on one M4, seed 0, V5, view 22 and TCP loopback. Background load varied. Signed builds were smoke-tested separately. This series excluded online account sign-in. Later [two-host trials](benchmarks/four-way/HISTORY.md) used a native x64 server with 0.1.2 as a control.

## How ABTO builds on C2ME

ABTO adapts parts of the scheduler and world generation optimizations from [RelativityMC’s C2ME](https://github.com/RelativityMC/C2ME-fabric/tree/276cf8d17fb7801023c23ee0cecdab29fce2877e) for Forge. These include chunk priorities, noise sampling, density function compilation and surface rules. ABTO adds two-sided generation, difference transfer and server authorization. [Attribution and licenses](THIRD_PARTY.md)

### Compared with the official C2ME server mod

The historical comparison below covers protocols 14 and 15. Its protocol 15 figures come from a separate set of runs. Each row reports medians over three fresh worlds with 1,024 target chunks on a single Apple M4. Changes are relative to the default [C2ME Fabric 0.4.2-alpha.0.79+26.2](https://modrinth.com/mod/c2me-fabric/version/AwlLBKzp) server.

| Build | Total traffic | Server CPU time | Client CPU time | First chunk | All installed |
|---|---:|---:|---:|---:|---:|
| C2ME default | 6.89 MB | 123.85 s | 37.68 s | 5.66 s | 28.31 s |
| Protocol 14 · 0.1.0 beta implementation | 2.10 MB (−69.46%) | 113.90 s (−8.03%) | 127.08 s (3.37×) | 8.75 s | 36.21 s |
| Protocol 15 · 0.1.1-dev | 1.71 MB (−75.19%) | 111.04 s (−10.34%) | 122.06 s (3.24×) | 8.66 s | 34.55 s |

ABTO reduced downloads and server CPU time. Protocol 15 increased upload from 4,295 to 285,331 bytes and took 22.07% longer to install all target chunks. C2ME used six global workers and ABTO capped server generation at four. With C2ME configured for four workers, total install time differed by only 0.27%. C2ME’s native math library was unavailable on this Mac. V5 uses different decoration rules. These single-machine diagnostic runs do not establish x64 results. [Conditions, four-worker runs and verification](benchmarks/c2me/README.md)

## Forge baseline on a dedicated x64 server and an M4 client

The tables below describe the earlier `0.1.60-dev` diagnostic build on two machines. The original control used Forge without ABTO. The [later four-way comparison](benchmarks/four-way/README.md) measures the unmodified Mojang server separately.

With an Intel Core i5-14600KF server and an Apple M4 client, ABTO reduced bidirectional game traffic by **68.34%** and server CPU time by **19.87%** compared with Forge multiplayer. Local generation has a cost. Client CPU time rose to **3.88×** the Forge multiplayer figure.

| Median of three runs | First chunk | Nearby 7×7 | All installed | Game traffic | Server CPU time |
|---|---:|---:|---:|---:|---:|
| Forge multiplayer | 6.15 s | 6.88 s | 22.00 s | 6.40 MB | 83.46 s |
| **ABTO V5** | **4.75 s** | **5.78 s** | **18.29 s** | **2.03 MB** | **66.88 s** |
| M4 Forge singleplayer | 7.52 s | 8.78 s | 35.46 s | — | — |

The test used one player, seed 0, view distance 22 and a new 32×32 target. Timing ends at installation. Traffic counts game TCP payload over an SSH tunnel and excludes tunnel overhead. V5 has its own decoration rules. Heavily edited terrain, public networks and concurrent players need separate tests.

In one session, we compared the same **1,024 distinct chunks** at generation and after authoritative updates. All **2,048 snapshot pairs** matched byte for byte. A separate ARM-only run matched at generation and differed at 139 coordinates after simulation. The sample cannot guarantee agreement in other worlds. [See the trials](benchmarks/x64-arm64/trials.csv) and [reproduction method](benchmarks/REPRODUCE.md).

## Before hosting

- **Authorized clients receive the world seed.** Encryption protects data in transit. Players control the receiving device. Choose a different mode if the seed must stay secret.
- **Clients can be inspected.** Signatures authenticate an identity. Obfuscation cannot prevent manual or AI-assisted analysis, modification or compatible server implementations. The release excludes private keys.
- **Use a new test world.** V5 decoration differs from vanilla. Back up your save before testing. [Security and trust boundaries](SECURITY.md)

## How the work is shared

- **Network traffic.** Both sides compare the generated baseline. The server supplies authoritative changes and never writes client terrain back to the world.
- **Repeated work.** The server reuses frozen snapshots from ordinary generation. Neighboring jobs share completed decoration dependencies. The encoder reuses immutable section data.
- **Scheduling.** Nearby chunks get priority. Independent jobs run in parallel, while the server adjusts concurrency in response to tick time.

## Build from source

The [setup guide](docs/setup.md) covers installation, backups, key changes and builds. Use JDK 25 for the Gradle tasks. The Python scripts check recorded measurements.

```sh
./gradlew verify dist :core:testObfuscated
python3 -B benchmarks/four-way/verify.py
python3 -B benchmarks/four-way/report.py
python3 -B benchmarks/four-way/archive.py
python3 -B benchmarks/v18/native.py
python3 -B benchmarks/v18/tuning.py
python3 -B benchmarks/v18/rotation.py
python3 -B benchmarks/v18/verify.py
python3 benchmarks/v16/verify.py
python3 benchmarks/v16/traffic.py
```

[Share a test result](https://github.com/weidakuang/ABTO/issues) from your own hardware. Reports from built-up worlds and concurrent exploration are particularly useful.

## License and credits

Original ABTO material is source-available under a [custom MITNC-1.0 license with a noncommercial condition](LICENSE). Eligible users may use, modify and redistribute the work for noncommercial purposes subject to the license, including the exclusions in Section 2. Commercial use requires separate written permission. Section 2 excludes Anthropic and the related parties and systems defined there. Independent users may choose their own tools for non-Anthropic purposes, subject to the noncommercial condition.

Thanks to C2ME for work on scheduling and world generation and to Jimfs for its in-memory filesystem. [Third-party licenses](THIRD_PARTY.md) apply separately.

ABTO is an independent community project. It is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.

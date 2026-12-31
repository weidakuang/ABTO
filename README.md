# ABTO

ABTO is a Minecraft Forge mod that reduces network traffic when players explore new terrain. The client and the dedicated server generate each chunk independently. The server checks the result, sends changes such as lighting and player edits, and authorizes installation after verification.

[Build and run](docs/setup.md) · [Benchmark data](benchmarks/README.md) · [Contribute](CONTRIBUTING.md) · [License](LICENSE)

**[0.1.2 Beta](https://github.com/weidakuang/ABTO/releases/tag/v0.1.2-beta)** · Minecraft Java 26.2 · Forge 65.1.3 · JDK 25 · Protocol 16

[Client JAR](https://github.com/weidakuang/ABTO/releases/download/v0.1.2-beta/ABTO-client-0.1.2-beta.jar) · [Server JAR](https://github.com/weidakuang/ABTO/releases/download/v0.1.2-beta/ABTO-server-0.1.2-beta.jar) · [Paired ZIP](https://github.com/weidakuang/ABTO/releases/download/v0.1.2-beta/ABTO-0.1.2-beta.zip) · [Traffic PDF](https://github.com/weidakuang/ABTO/releases/download/v0.1.2-beta/ABTO-0.1.2-beta-traffic.pdf)

The prebuilt client and server are bound to the project test server identity. [Independent hosts must build their own pair.](docs/setup.md)

## Game traffic for 1,024 new chunks

**1.573 MB total across both directions, or 1.50 KiB per target chunk.** This is **7.17% less** than protocol 15 in the interleaved comparison and **75.47% less** than a separate historical Forge multiplayer baseline. Uploads remain higher than vanilla because clients send requests and proofs.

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

These are diagnostic runs of the same generation and synchronization code as 0.1.2 Beta, with one player on one M4, seed 0, V5, view 22 and TCP loopback. Background load varied. Signed builds were smoke-tested separately. No timed online account or native x64 run is available for this beta.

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

The tables below describe the earlier `0.1.60-dev` diagnostic build on two machines. Protocol 16 has yet to be tested on this setup.

With an Intel Core i5-14600KF server and an Apple M4 client, ABTO reduced bidirectional game traffic by **68.34%** and server CPU time by **19.87%** compared with vanilla multiplayer. Local generation has a cost. Client CPU time rose to **3.88×** the vanilla multiplayer figure.

| Median of three runs | First chunk | Nearby 7×7 | All installed | Game traffic | Server CPU time |
|---|---:|---:|---:|---:|---:|
| Vanilla multiplayer | 6.15 s | 6.88 s | 22.00 s | 6.40 MB | 83.46 s |
| **ABTO V5** | **4.75 s** | **5.78 s** | **18.29 s** | **2.03 MB** | **66.88 s** |
| M4 singleplayer | 7.52 s | 8.78 s | 35.46 s | — | — |

The test used one player, seed 0, view distance 22 and a new 32×32 target. Timing ends at installation. Traffic counts game TCP payload over an SSH tunnel and excludes tunnel overhead. V5 has its own decoration rules. Heavily edited terrain, public networks and concurrent players need separate tests.

In one session, we compared the same **1,024 distinct chunks** at generation and after authoritative updates. All **2,048 snapshot pairs** matched byte for byte. A separate ARM-only run matched at generation and differed at 139 coordinates after simulation. The sample cannot guarantee agreement in other worlds. [See the trials](benchmarks/x64-arm64/trials.csv) and [reproduction method](benchmarks/REPRODUCE.md).

## Before hosting

- **Authorized clients receive the world seed.** Encryption protects data in transit. Players control the receiving device. Choose a different mode if the seed must stay secret.
- **Clients can be inspected.** Signatures authenticate an identity. Obfuscation cannot prevent manual or AI-assisted analysis, modification or compatible server implementations. The release excludes private keys.
- **Use a new test world.** V5 decoration differs from vanilla. A failed baseline check can disconnect the client. [Security and trust boundaries](SECURITY.md)

## How the work is shared

- **Network traffic.** Both sides compare the generated baseline. The server supplies authoritative changes and never writes client terrain back to the world.
- **Repeated work.** The server reuses frozen snapshots from ordinary generation. Neighboring jobs share completed decoration dependencies. The encoder reuses immutable section data.
- **Scheduling.** Nearby chunks get priority. Independent jobs run in parallel, while the server adjusts concurrency in response to tick time.

## Try it

Update the client and server to `0.1.2-beta` together. The prebuilt pair requires the project test server identity. Protocol 16 is incompatible with protocol 15 in 0.1.1-dev and protocol 14 in [0.1.0 Beta](https://github.com/weidakuang/ABTO/releases/tag/v0.1.0-beta). Roll back both sides together.

With JDK 25 installed, run the build and the recorded benchmark checks from the repository root.

```sh
./gradlew verify dist
python3 benchmarks/verify.py
python3 benchmarks/v15/verify.py
python3 benchmarks/v16/verify.py
python3 benchmarks/v16/traffic.py
```

For multiplayer, [create your own server identity and paired builds](docs/setup.md). Use `abto:ordered_v5` only in a fresh world. There is no full-chunk fallback.

[Share a test result](https://github.com/weidakuang/ABTO/issues) from your own hardware. Reports from built-up worlds and concurrent exploration are particularly useful.

## License and credits

Original ABTO material is source-available under a [custom MITNC-1.0 license with a noncommercial condition](LICENSE). Eligible users may use, modify and redistribute the work for noncommercial purposes subject to the license, including the exclusions in Section 2. Commercial use requires separate written permission. Section 2 excludes Anthropic and the related parties and systems defined there. Independent users may choose their own tools for non-Anthropic purposes, subject to the noncommercial condition.

Thanks to C2ME for work on scheduling and world generation and to Jimfs for its in-memory filesystem. [Third-party licenses](THIRD_PARTY.md) apply separately.

ABTO is an independent community project. It is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.

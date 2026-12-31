# ABTO

**Send less terrain over the network.** A Forge client and dedicated server generate chunks independently. The server verifies the baseline and sends changes such as lighting and player edits. The client installs a chunk only after verification.

[简体中文](README.md) · [Build and run](docs/setup.md) · [Benchmark data](benchmarks/README.md) · [Contribute](CONTRIBUTING.md) · [License](LICENSE)

**[0.1.0 Beta](https://github.com/weidakuang/ABTO/releases/tag/v0.1.0-beta)** · Minecraft Java 26.2 · Forge 65.1.3 · JDK 25 · Protocol 14 · Required on both sides

## How much data does it take to load 1,024 chunks?

This beta uses the V5 generation and synchronization code from `0.1.60-dev`. The measurements below are from that diagnostic build. The packaged beta has not been benchmarked separately.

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

## What changed?

- **Network traffic.** Both sides compare the generated baseline. The server supplies authoritative changes and never writes client terrain back to the world.
- **Repeated work.** The server reuses frozen snapshots from ordinary generation. Neighboring jobs share completed decoration dependencies. The encoder reuses immutable section data.
- **Scheduling.** Nearby chunks get priority. Independent jobs run in parallel, while the server adjusts concurrency in response to tick time.

## Try it

Players on the paired test server need only the [client JAR](https://github.com/weidakuang/ABTO/releases/download/v0.1.0-beta/ABTO-client-0.1.0-beta.jar). The prebuilt server requires its existing identity. Independent operators should build both sides.

With JDK 25 installed, run the build and the recorded benchmark checks from the repository root.

```sh
./gradlew verify dist
python3 benchmarks/verify.py
```

For multiplayer, [create your own server identity and paired builds](docs/setup.md). Use `abto:ordered_v5` only in a fresh world. There is no full-chunk fallback.

[Share a test result](https://github.com/weidakuang/ABTO/issues) from your own hardware. Reports from built-up worlds and concurrent exploration are particularly useful.

## License and credits

Original ABTO material is source-available under a [custom MITNC-1.0 license with a noncommercial condition](LICENSE). Eligible users may use, modify and redistribute the work for noncommercial purposes subject to the license, including the exclusions in Section 2. Commercial use requires separate written permission. Section 2 excludes Anthropic and the related parties and systems defined there. Independent users may choose their own tools for non-Anthropic purposes, subject to the noncommercial condition.

Thanks to C2ME for work on scheduling and world generation and to Jimfs for its in-memory filesystem. [Third-party licenses](THIRD_PARTY.md) apply separately.

ABTO is an independent community project. It is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.

# ABTO 0.1.4 Beta release checks

The signed client and dedicated server use protocol 19. The 0.1.3 Beta application signing key was reused. Each server has its own identity. Check the exact artifacts against the [release checksums](https://github.com/weidakuang/ABTO/releases/download/v0.1.4-beta/SHA256SUMS).

| File | Bytes | SHA-256 |
| --- | ---: | --- |
| `ABTO-client-0.1.4-beta.jar` | 575,302 | `27d705cd5943a7c0b07fb1c6f65a02275a2881014537e2b5ba0d1d43fe4f74dd` |
| `ABTO-server-0.1.4-beta.jar` | 662,227 | `102b847b49357bbdf8f65d95902f3f5dab449604469433522ada1f635da9a10f` |

## Package and runtime checks

- The build ran on JDK 25 with the protected profile. The 120 core tests passed without skips. The obfuscated core test task, JAR signature checks and side-specific integrity checks passed.
- The Forge fixture passed six checks covering independent reconstruction, selection of ready chunks, demand bounds, cache hits and stale entries, verified recovery and ordered updates.
- The signed dedicated server started in three separate world configurations with online authentication and the allowlist enabled. Each loaded the external test mod, its built-in data pack and a file-based pack. A function from the file pack ran before clean shutdown.
- The signed client joined a separate loopback-only server built from the release source with a test login fixture. The login change and the external test mod are excluded from the release. No live player account was used. Both endpoints ran on the same Mac for these checks.

| World | Delivery | Signed client check |
| --- | --- | --- |
| Ordered V5 | Dual generation | Authenticated prewarm and 49 nearby chunks |
| Standard Minecraft terrain | Native | 49 nearby chunks |
| V5 with an extra dimension using Minecraft noise | Native throughout the session | 49 chunks before teleport and 49 after arrival |

The checks used fresh worlds with seed 0, view distance 6 and simulation distance 5. The client observed a 7 by 7 area for 20 ticks. The test mod registered a block. In all three runs the server placed that block after loading and the client confirmed its registry identity. The mixed run checked the block in the additional dimension. These checks do not establish compatibility with any particular mod pack or compare every block in a world.

## What the performance numbers cover

The [timings](README.md) came from earlier instrumented development builds on separate computers. The signed JARs above include a later change that accepts external mods and data packs and limits ABTO scheduling to its ordered generators. No third-party generator performance claim follows from those timings. The [development artifact hashes](VALIDATION.md) refer only to the earlier build. See [lighting costs](lighting/README.md) for an independent analysis of the initial correction.

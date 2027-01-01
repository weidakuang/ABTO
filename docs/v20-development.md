# ABTO 0.1.5 development build

Minecraft Java 26.2 · Forge 65.1.3 · JDK 25 · Protocol 20

This private test build is intended for a copy of your world. Install the same version on both ends. Keep the old JARs and back up the world and both configuration directories before testing.

## Install

1. Stop the game and dedicated server. Remove older ABTO JARs from both `mods/` directories.
2. Players put `ABTO-client-0.1.5-dev.jar` in the Forge client’s `mods/` directory. Hosts put `ABTO-server-0.1.5-dev.jar` in the Forge dedicated server’s `mods/` directory.
3. Leave online authentication and the player allowlist enabled. Add the intended players to the allowlist. To exercise ABTO generation on a new world, choose an unused level name and set the following properties before first start.

```properties
level-name=abto-v20-test
level-type=abto:ordered_v5
online-mode=true
white-list=true
```

4. Keep the identity stored under `config/abto/`. When testing an existing server, back up its identity directory and marker together. Verify a first connection or a changed identity with the operator over a trusted channel.

An existing world keeps its original generator. A configuration with a non-ordered generator can select native Minecraft delivery for the entire connection. The compact recovery measurements apply to the verified ABTO path. This version retains third-party mod and data pack support subject to actual compatibility.

## Choose a delivery mode

| Client setting | What happens on an uncached request | Trade-off |
|---|---|---|
| Default | Both endpoints generate V5 terrain. The client proves its result, applies corrections and installs the authorized chunk. | Lowest traffic in this test. The client spends CPU time on terrain generation. |
| `-Dabto.preferFullChunks=true` | The client requests a complete verified snapshot. The server skips the per-offer pristine baseline request. The client reconstructs the snapshot and proves its digest before installation. | Less client work. The connection carries more bytes than dual generation. |

Add the optional property to the client JVM arguments and restart the game. Remove it to restore dual generation. Both modes keep the verified cache. A hit can still serve unchanged terrain or establish a known basis for corrections. A stale cache entry requires a new challenge. Only the server can authorize installation. Invalid or repeatedly mismatched data can still end the session.

## In-game monitor

Use **F8** while playing to toggle the top-left monitor. Set `-Dabto.hud=false` in the client JVM arguments to start with it off. The monitor yields to the debug screen, hidden HUD and menus. A missing reading appears as `--`.

| Label | Meaning |
|---|---|
| FPS | Minecraft’s frame rate |
| CPU | Game process CPU time divided by elapsed time and the JVM-visible processor count. A capped JVM may report a different percentage than an OS task manager. |
| GPU | On supported Apple Silicon systems, the game process’s accumulated GPU time divided by elapsed time. Other renderers use Minecraft’s frame timing estimate when available. It does not measure whole-system GPU load. |
| RAM | Game process resident memory in GiB and as a share of memory visible to the OS bean |
| HEAP | Used Java heap divided by the maximum heap |
| DN / UP | Received and sent bytes per second for the game connection, sampled approximately twice a second. Units use decimal prefixes. TCP/IP headers and unrelated downloads are excluded. |

The meter counts bytes without storing packet contents. Render timing, hardware support, overlapping GPU queues and sampling affect individual readings. The Apple Silicon test used the game’s own IOKit client records. No separate monitoring application or administrator access is required.

## Changes and limits

- Adjacent generation tasks can share one in-flight feature dependency while they hold the same chunk ticket. The native order and spatial locks remain in effect.
- A section can reuse the first rock palette index while its layout remains suitable. Biome labels are reused within each snapshot. Copying a pristine chunk still happens on the owner. A detached copy can finish encoding after the generation stage advances, subject to backpressure.
- A full recovery can use uniform section markers, decisions based on neighboring block states, repeated biome data and packed light arrays. The decoder enforces the expansion budget and rejects malformed fields. Nonstandard layouts retain the generic envelope.
- Signed JARs use the project's development identity. These are self-signed artifacts. Keep the manifest and verify hashes. V5 still shares the generator descriptor, including seed information, with authorized clients. No claim of seed secrecy or protection from reverse engineering is made.

The development branch has no stability or speed guarantee. See the accompanying benchmark report for the test design and observed trade-offs.

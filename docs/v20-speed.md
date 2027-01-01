# ABTO 0.1.5-dev speed build

Minecraft Java 26.2 · Forge 65.1.3 · JDK 25 · Protocol 20

This private test build is intended for a copy of your world. Install the same version on both ends. Keep the old JARs and back up the world and both configuration directories before testing.

This build has the same protocol and JAR filenames as the earlier development pair. Replace both JARs together from this archive. Check the file hashes against this archive's `manifest.json`. Earlier clients do not know the Relief generator.

## Choose a world

- **Existing V5 worlds** keep their saved generator. Use a backup and keep the matching client/server pair. Setting a different `level-type` will not convert an existing world.
- **New Relief V6 worlds** opt into a different Overworld algorithm. Surface materials, cave geometry, aquifers, vertical biome transitions, ore placement and the way terrain meets structures can differ from V5 and standard Minecraft with the same seed. The Nether and End retain V5. Try several regions before choosing a long-term world.
- **New V5 worlds** use `level-type=abto:ordered_v5` with an unused level name. Restoring an old build requires restoring a compatible world backup and its server identity. Never open a V6 save with a build that lacks V6.

## Install

1. Stop the game and dedicated server. Remove older ABTO JARs from both `mods/` directories.
2. Players put `ABTO-client-0.1.5-dev.jar` in the Forge client’s `mods/` directory. Hosts put `ABTO-server-0.1.5-dev.jar` in the Forge dedicated server’s `mods/` directory.
3. Leave online authentication and the player allowlist enabled. Add the intended players to the allowlist. To try Relief V6, choose an unused level name and set the following properties before first start.

```properties
level-name=abto-v6-test
level-type=abto:relief_v6
online-mode=true
white-list=true
```

4. Keep the identity stored under `config/abto/`. When testing an existing server, back up its identity directory and marker together. Verify a first connection or a changed identity with the operator over a trusted channel.

An existing world keeps its original generator. A configuration with a non-ordered generator can select native Minecraft delivery for the entire connection. The compact recovery measurements apply to the verified ABTO path. This version retains third-party mod and data pack support subject to actual compatibility.

## Choose a delivery mode

| Client setting | What happens on an uncached request | Trade-off |
|---|---|---|
| Default | Both endpoints generate terrain from the saved preset. The client proves its result, applies corrections and installs the authorized chunk. | Reduces the volume of terrain sent over the connection. The client spends CPU time on terrain generation. |
| `-Dabto.preferFullChunks=true` | The client requests a complete verified snapshot. The server skips the per-offer pristine baseline request. The client reconstructs the snapshot and proves its digest before installation. | Less client work. The connection carries more bytes than dual generation. |

Add the optional property to the client JVM arguments and restart the game. Remove it to restore dual generation. Both modes keep the verified cache. A hit can still serve unchanged terrain or establish a known basis for corrections. A stale cache entry requires a new challenge. Only the server can authorize installation. Invalid or repeatedly mismatched data can still end the session.

## Testing the faster open-link settings

Keep dual generation and adaptive server settings if bandwidth matters. For a fast LAN or a client with limited CPU headroom, try the complete snapshot mode first. It trades bandwidth for lower client CPU use. Add this option to the **client JVM**.

```text
-Dabto.preferFullChunks=true
```

To reproduce the fixed four-worker measurements, add both of these options to the **server JVM**.

```text
-Dabto.server.generationCeiling=4 -Dabto.server.adaptiveGeneration=false
```

These are JVM options. Keep them out of `server.properties`. A fixed ceiling disables automatic reductions during slow server ticks. Test with your normal mods and player count, watch tick time and remove the options if the server falls behind. A fixed setting is optional. The development tests used a single player on an isolated Mac. They do not establish capacity for a busy server.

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

- Relief uses a shared height grid, four biome sampling bands and a single pass for rock, cave intervals, sea water and surface material. Native structure and biome decoration features still run. Custom surface and carver hooks can produce different results or be bypassed by this preset. Custom generators can select native delivery.
- The revised V5 and V6 paths batch eligible ore writes. They retain the native loop for air-exposure tests, random replacement rules and unsupported layouts. The server can refill a half-empty offer window once more per tick when generation work releases credit. Capacity limits, proof checks and server authorization stay in effect.
- To isolate a suspected compatibility issue, set `-Dabto.nativeOre=true` or `-Dabto.diagnosticNativeRockWrites=true` on **both** JVMs. The server-only flag `-Dabto.tickOnlyOffers=true` disables the additional offer pass. Restart after changing flags.

- Adjacent generation tasks can share one in-flight feature dependency while they hold the same chunk ticket. The native order and spatial locks remain in effect.
- A section can reuse the first rock palette index while its layout remains suitable. Biome labels are reused within each snapshot. Copying a pristine chunk still happens on the owner. A detached copy can finish encoding after the generation stage advances, subject to backpressure.
- A full recovery can use uniform section markers, decisions based on neighboring block states, repeated biome data and packed light arrays. The decoder enforces the expansion budget and rejects malformed fields. Nonstandard layouts retain the generic envelope.
- Signed JARs use the project's development identity. These are self-signed artifacts. Keep the manifest and verify hashes. Each ABTO preset shares the generator descriptor, including seed information, with authorized clients. No claim of seed secrecy or protection from reverse engineering is made.

The development branch has no stability or speed guarantee. The measured bandwidth advantage does not imply a shorter first-chunk wait or lower combined CPU use. See the accompanying benchmark report for the test design and observed trade-offs.

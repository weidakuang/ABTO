# ABTO 0.2.1 flight and recovery guide

**Minecraft Java 26.2 · Forge 65.1.3 · Java 25 · Protocol 20**

## Delivery changes

This version uses the compact full-chunk encoding. Sustained Relief V6 movement can now leave transfer slots free for chunks ready on the authority. The ore path skips repeated tests for covered cells and the server saves uniform block sections without expanding all 4,096 entries. Read the [current flight comparison](../benchmarks/v21-delivery/README.md) for the measurements and limitations.

No worker or protocol changes are needed for installation. The automatic generation ceiling and adaptive backoff remain as in the previous build. The three-worker experiment documented in the comparison was dropped.

## Compact full chunks

This revision adds a negotiated, self-contained encoding for verified full chunks. Both sides select it on the play connection. A peer advertising only the original application protocol keeps the existing format. No world conversion or cache reset is required. Add `-Dabto.legacyFullChunks=true` before `-jar` on either side to compare the previous format after a restart. The flag also restores the earlier full-delivery scheduling. The separate flag `-Dabto.preferFullChunks=true` on the client requests full delivery and changes the workload. Leave both unset for normal play.

See the [paired recovery replay and flight checks](../benchmarks/v21-full/README.md). The earlier flight measurements below describe the preceding development build.

## Installation

1. Stop both processes. Back up the world and `config/abto/`, including the existing server identity. Keep the private server files off client machines.
2. Remove the old ABTO JAR on each side. Use `ABTO-server-0.2.1.jar` in the dedicated server's `mods/` and `ABTO-client-0.2.1.jar` in the player's `mods/`. Use the matching pair for comparisons. The observer under `benchmarks/` is for automated tests only.
3. Keep `online-mode=true` and `white-list=true` and add players to the whitelist. New servers generate their own identity. Verify the first fingerprint independently. Investigate any unexpected identity change.
4. Test in an existing Relief V6 world or choose a new level name with `level-type=abto:relief_v6`. Keep the generator of an existing save unchanged. V5 is still supported. A standard or third-party world may use native delivery.
5. For a rollback, stop both processes and restore both previous JARs. Keep the identity and use the backup for any world rollback.

## Why chunks could stop appearing

A 70-second 0.2.0 LAN recording contained 9,287 client installation events. At one point the client went 1,928 ms between installations while frames and server ticks continued. The 16 ordinary generation credits were occupied. Pending interest grew from 345 to 758. Shared client workers were processing section rendering in all 73 CPU samples of that worker group during the gap.

The longest recorded waits on ordered dependencies were 2,166 ms for features and 2,175 ms for initial lighting. The longest feature service in that interval was 18.4 ms. A separate diagnostic run traced private-world reads, blending probes and point-of-interest parsing to work scheduled through Minecraft's shared background executor. The evidence supports worker contention as a stall mechanism. The synthetic contention test deliberately occupies that pool without adding a second CPU workload.

The server exhibited a separate 323 ms gap that overlapped a 312.52 ms Parallel Old collection. A prior log warning of 3,462 ms behind had no concurrent flight recording. Its exact cause is unknown. Independent x64 force-load runs exposed another delay when generation workers waited for old-region queries. Force-loading via commands is synchronous and can exaggerate this effect. These observations describe separate events.

## Changes in this build

- An empty V6 prediction world uses the native empty-chunk constructor on its owner. It never writes terrain files and does not require checks for old terrain. Point-of-interest data still goes through the normal parser on the existing candidate executor. This avoids waiting behind unrelated renderer work.
- The V6 authority checks a region's live file header and pending writes on Minecraft's serialized I/O queue. Only an entirely empty region can answer immediately. A stored chunk, pending write in the region or unreadable header keeps the original blending scan. The normal region cache remains in place.
- The server retains demand in validated order. It fills only the available window, with server-determined urgent positions first. During sustained V6 travel, ordinary work has a 40-transfer ceiling within the existing 64-transfer bound. A short projection defers receding requests. Nearby requests, reversals and aging requests remain eligible. No generation tickets or view-distance settings change.
- Eligible ore veins reuse trigonometric factors and squared Z offsets. The generator keeps the random draw sequence, boundary comparisons, block-write checks and replacement rules.
- Adjacent verified accepts may share a TLS record during one native send pass. The queue flushes before native updates, other control messages and completion of the pass. Each request still carries its own acceptance and expected digest. The change does not increase recovery traffic by policy.

## Safety and diagnosis

The world format and protocol number remain unchanged. Server authority, independent verification, stale-cache checks and bounded verified full recovery remain active. Neither hashes nor finite samples guarantee the absence of future bugs. Customized generation, lighting, storage and rendering integrations need their own compatibility tests.

For a diagnostic comparison, `-Dabto.nativeCandidateLoads=true` on the client restores native candidate reads, blending queries and parsing dispatch. `-Dabto.nativeRegionScan=true` on the server restores the original region scan. Apply JVM flags before launch. Do not disable verification to diagnose a delay.

Read the [measurements](../benchmarks/v21-flight/README.md) and [method](../benchmarks/v21-flight/METHOD.md). The data separates server-only generation, client predictions, verified installations and time to finish the target route.

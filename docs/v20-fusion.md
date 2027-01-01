# Hybrid chunk delivery in ABTO 0.2.0

Minecraft Java 26.2 · Forge 65.1.3 · JDK 25 · Protocol 20

Follow the [setup guide](setup.md) to install the matching client and server, back up your world and verify the server identity. Replace both JARs together, including any earlier protocol 20 test builds. Protocol 19 clients cannot join this version.

## Choose a world

- **Existing V5 worlds** keep their saved generator. Use a backup and keep the matching client/server pair. Setting a different `level-type` will not convert an existing world.
- **New Relief V6 worlds** opt into a different Overworld algorithm. Surface materials, cave geometry, aquifers, vertical biome transitions, ore placement and the way terrain meets structures can differ from V5 and standard Minecraft with the same seed. The Nether and End retain V5. Try several regions before choosing a long-term world.
- **New V5 worlds** use `level-type=abto:ordered_v5` with an unused level name. Restoring an old build requires restoring a compatible world backup and its server identity. Never open a V6 save with a build that lacks V6.

## Choose a delivery mode

Use the default on both sides for hybrid delivery in a Relief V6 Overworld. Keep the server's adaptive worker settings enabled for ordinary play. No JVM options are required.

| Client JVM option | Uncached requests on Relief V6 |
|---|---|
| Default | The first center chunk on entry or after a jump to a disjoint view can use a verified full snapshot. Other chunks use dual generation and verified corrections. |
| `-Dabto.dualOnly=true` | Disable the automatic center request. The usual verified recovery path remains available on failure. |
| `-Dabto.preferFullChunks=true` | Prefer full snapshots for every miss. Use this when client CPU is scarce and the link has spare capacity. This option takes precedence. |

Restart the client after changing options. All three paths consult the verified cache first. An exact hit still requires authorization. An outdated entry can be patched or challenged again. Repeated failures can end the session.

The center request only applies to the tracked V6 Overworld center on a strict connection. Either coordinate must change by more than twice the client radius plus two chunks for another view to qualify. Moving away cancels an unused request. The opportunity expires after three seconds and there is a two-second cooldown. This limit applies to proactive requests. Recovery after a failed prediction is independent.

The server still generates the authoritative world and sends its current lighting and edits. It verifies a fresh proof before acceptance. A center snapshot can reduce the wait to see terrain without removing all of the center's generation work, since neighboring chunks still depend on it. Changing the delivery mode preserves visibility checks, world generation limits and view distance.

## Reproduce the test settings

To reproduce the fixed four-worker measurements, add both of these options to the **server JVM**.

```text
-Dabto.server.generationCeiling=4 -Dabto.server.adaptiveGeneration=false
```

These are JVM options. Keep them out of `server.properties`. A fixed ceiling disables automatic reductions during slow server ticks. Test with your normal mods and player count, watch tick time and remove the options if the server falls behind. A fixed setting is optional. The timing runs used a single player on an isolated Mac. The two-client check only covers completion with overlapping views.

### Optional Compact experiment

The [comparison with 0.1.4 Beta](../benchmarks/v20-release/README.md) used these additional Temurin 25 arguments on **both** the client and dedicated server for the three Compact profiles.

```text
-XX:+UseCompactObjectHeaders -XX:+UseParallelGC
```

With four generation workers, the V6 Compact profile delivered 54.7 target chunks/s across three runs (median). An [earlier experiment](../benchmarks/v20-fusion/README.md) measured 51.8 targets/s for Compact in a separate group. The 2 Mbps tests used the default JVM collector.

Try the flags in disposable launcher profiles and preserve your existing arguments for rollback. Use only one garbage collector selection in the test profile. Remove the experiment if the JVM rejects a flag, frame times worsen or the server starts missing ticks. Normal hybrid delivery requires neither flag. The wider transfer window experiment showed enough variation that it stays out of the default configuration.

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

## Compatibility and diagnostics

- V5 keeps its existing delivery behavior. Unrecognized generators can use native Minecraft delivery. New and old versions of a third-party world generator may produce different terrain. Match mods, registries and data packs on both sides and test on a backup.
- Relief V6 uses its own surface and cave logic. Features that depend on custom surface or carver hooks can behave differently. A successful connection alone cannot establish terrain compatibility.
- On V6 the transient predictor omits native initialization of lighting for the unlit candidate. The server continues to calculate lighting. Predicted decorators can share transitive prerequisites while the private world retains completed decorations. Saved chunks and authoritative decoration keep the native dependency set.
- V6 reuses interpolation samples within each aligned terrain tile. Eligible ore replacements reuse a leased section, with direct palette writes only for inert non-air states without fluid. Random, air-exposure and unsupported placement rules keep their original handling.
- For troubleshooting, set `-Dabto.scalarRelief=true` and `-Dabto.scalarVeinWrites=true` on both sides to disable these two fast paths. To use the original private generation stages add `-Dabto.nativeCandidateLight=true` and `-Dabto.denseCandidateGraph=true`. The broader reference options `-Dabto.nativeOre=true` and `-Dabto.diagnosticNativeRockWrites=true` remain available. Restart after changes.
- The release JARs use a self-signed application certificate. Verify both file hashes against the included manifest. Each authorized client receives generation information including the world seed. Keep server keys private. This design cannot guarantee seed secrecy or prevent reverse engineering.

Measurements apply only to the tested hardware, link and workloads. See the [benchmark report](../benchmarks/v20-release/README.md) for elapsed time, traffic, CPU use, compatibility checks and limitations.

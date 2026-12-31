# Reproducing the original 1,024-chunk Forge comparison

[Findings](README.md#earlier-x64-server-and-arm64-client-experiment) · [Trial rows](x64-arm64/trials.csv) · [Snapshot pairs](x64-arm64/audit/equality.tsv) · [Security](../SECURITY.md) · [New four-way protocol](four-way/METHOD.md)

The December 31, 2026 study used the diagnostics in `0.1.60-dev`. The first beta kept its generation and synchronization code. Test identities and the login path differed from a production installation. The original multiplayer control used Forge without ABTO. The raw files call that configuration `vanilla`. The later [four-way study](four-way/README.md) separates Forge and the Mojang server.

## Check the published measurements

From the repository root, use Python 3.10 or newer. This step works offline without Minecraft.

```sh
python3 -B benchmarks/verify.py
```

The script checks the SHA-256 values of 36 files, coordinate coverage and paired digests. It uses both CPU sample streams, the [client JFR boundaries and clock probes](x64-arm64/windows.json), and per-run traffic to recompute the medians. Expected results are 68.34% less game traffic, 19.87% less server CPU time and 3.88 times the client CPU time relative to Forge multiplayer.

Each audit row pairs snapshots at one stage and position. Digests allow readers to check pairing and consistency of the recorded data. They cannot recreate the underlying chunks. Full saves, raw recordings, sign-in data, test credentials and the local launch environment are excluded.

## Repeat the workload

| Component | Original setting |
|---|---|
| Game | Minecraft Java 26.2, Forge 65.1.3, one player, no additional performance mods |
| Server | Debian 13, Intel Core i5-14600KF, 14 cores and 20 threads, native amd64 Temurin 25.0.5.1, `-Xms512M -Xmx3G` |
| Client and singleplayer | Apple M4, ten cores, ARM64 Temurin 25.0.3, `-Xmx3G`, battery power at both ends of each measurement |
| Display | View distance 22, simulation distance 5, 60 FPS cap, pause on loss of focus disabled, diagnostic observer hiding the window |
| Connection | Both multiplayer groups used LAN with SSH forwarding and loopback-only servers. Public Internet and retail login were outside this test |
| Recording | JFR profile settings, cumulative process CPU time at approximately 250 ms intervals on each machine |
| ABTO | Protocol 14, V5. Generation, codec and I/O threads were 4/1/2 on the server and 5/2/2 on the client. Adaptive server scheduling targeted 35 ms per tick with a four-worker ceiling and a 3,000 ms candidate wait |

1. Use isolated test installations. Follow the [setup guide](../docs/setup.md) for deployment. Keep online authentication and the allowlist enabled on release installations. Account for login time separately. Record operating system, JVM, memory, power, temperatures, background activity and any departures from the table.
2. Create an independent empty world with seed `0` for each run. Use `minecraft:normal` for the Forge controls and `abto:ordered_v5` for ABTO. Set the dedicated server to view distance 22, simulation distance 5, spectator mode and a one-player limit. Enable local generation, parallel generation and the density compiler on both ABTO endpoints. Check actual thread counts in the startup logs.
3. On the ready server, set the spawn in the disposable test world. Wait two seconds.

```text
defaultgamemode spectator
gamerule minecraft:respawn_radius 0
setworldspawn 1048576 180 1048576
```

4. To prepare singleplayer metadata, use a separate Forge server and stop it before copying the save. Verify that the Overworld’s `region/` folder contains none of the four `.mca` files with X and Z indexes in {2047, 2048}. Start over with an empty world if the area has already generated. Time only the singleplayer client process.
5. Start a fresh client JVM for each trial and remain at spawn. The run order was `a1 v1 f1 s1 l1 f2 v2 l2 f3 v3 l3`. The three main groups were Forge multiplayer (`v`), four-worker ABTO (`f`) and Forge singleplayer (`l`). The snapshot audit (`a1`) and six-worker trial (`s1`) were separate. Report every attempt, including failures, disconnects and timeouts.

## Measurement boundaries

Live replication needs an observer for chunk installation, connection bytes and timing events in isolated diagnostic instances. Standard release JARs omit the automation. Manual screen timing uses different boundaries.

- **Coverage.** Count distinct X and Z coordinates from 65520 through 65551 inclusive, centered on (65536, 65536). The observer also counts positions outside the square within 64 chunks of the center on both axes as `extra`.
- **Time.** Record a monotonic timestamp and JFR start event before connecting or opening the singleplayer world. Use installation callbacks for the first target and the complete central 7×7. Player visibility requires an open world, closed loading screen and a readable player chunk. Stop after visibility and installation of all 1,024 targets. Exclude JVM startup and any remaining mesh or GPU work.
- **Traffic.** Count readable Netty buffer bytes at the game connection in each direction through completion. This includes handshake, proofs and extra chunks. Exclude SSH encapsulation, IP and TCP headers and retransmission. Add the two directions within each run before taking medians. Singleplayer uses an in-process connection.
- **CPU.** Take five inter-host clock probes before and after each run. Average the offsets of the fastest round trip in each set. Subtract this offset from server timestamps. Interpolate the samples at the client JFR boundaries. CPU seconds can exceed wall time. Mean share is 100 × CPU seconds / (elapsed seconds × logical processors). Calculate each metric’s median separately. The fraction saved is 1 − ABTO median / control median.
- **Consistency.** In a separate session, pair snapshots by stage and X/Z. Compare `pristine` after initial generation and `authority` after server updates. The original audit compared bytes and checked block states, biomes and native packet fields. Report missing, duplicate and different pairs separately.

## Scope

All 2,048 snapshot pairs matched in the audited session, covering 1,024 distinct positions at two stages. A [separate ARM-only session](x64-arm64/audit/arm-compare.json) agreed at all 1,024 initial positions and differed at 139 after simulation. The simulations did not advance in lockstep. The test cannot establish agreement across arbitrary seeds, mods or times.

The two-host and singleplayer setups have different computing resources. V5 also changes decoration. Keep measurements for other seeds, Windows, concurrent players, public networks and edited regions in separate groups.

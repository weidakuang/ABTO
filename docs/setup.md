# Install and upgrade ABTO 0.1.4 Beta

Download the two signed JARs or the [combined package](https://github.com/weidakuang/ABTO/releases/tag/v0.1.4-beta). If you use the ZIP, extract it first. The folder names indicate which endpoint gets each JAR. Leave the optional JVM profiles out for the initial test. Check the files against the `SHA256SUMS` file from the same release.

Use Minecraft Java 26.2, Forge 65.1.3 and Java 25. The dedicated server needs a full JDK 25 with `keytool` for first start. Both sides must use protocol 19. Back up saves and remove older ABTO JARs before upgrading.

## Upgrading from 0.1.3

Stop both endpoints and replace the two JARs together. Keep the server's `config/abto/` directory, including its identity marker, and the client's existing trust records. Never copy a private server identity into a client instance. Test a copy of the save before upgrading a live world. A restart clears the RAM cache.

## Players

1. Put `ABTO-client-0.1.4-beta.jar` in your Forge instance's `mods/` directory.
2. Start Forge and join the server using the address supplied by its owner.
3. On first connection, ABTO verifies the connection and the signed configuration, then remembers the server's public fingerprints. Future connections to the same address and port must present both keys.

The same client JAR works on independent servers. Players need no Python tools, client secrets or per-server builds.

## Server owners

1. Put `ABTO-server-0.1.4-beta.jar` in the dedicated server's `mods/` directory. Use the same server JAR for each installation. Give each server its own working directory.
2. For a fresh V5 test world, choose an unused `level-name` and set the following properties before generating the world. Keep normal Minecraft account authentication and add players to the allowlist with `whitelist add <player>` in the server console.

```properties
level-type=abto:ordered_v5
online-mode=true
white-list=true
```

3. Start the server with JDK 25. On the first supported startup, ABTO creates `config/abto/identity/`. Back up that directory and `config/abto/identity.created` securely. Restarts reuse the same identity.
4. Share the address and, when players want to verify first contact, only `identity/public.txt` through a trusted channel. Its two lines are the SHA-256 fingerprints of the TLS and service public keys in that order.

Changing `level-type` does not convert an existing save. Test upgrades on a copy. V5 sends the seed to authorized clients. Keep sensitive production seeds out of test worlds.

## Other mods, data packs and generators

The mod and data pack names no longer disqualify a session. ABTO checks generation settings at login. If a dimension uses another generator or the host disables local generation, Minecraft sends full chunks for the whole session. This path still requires matching ABTO JARs. The [compatibility guide](mod-compatibility.md) explains how to identify the active mode.

## Trust and key changes

The default policy remembers both keys on first authorized contact. First contact can reach the wrong server. To require prior approval, add the JVM option `-Dabto.requireKnownServers=true` to the client. An unknown address will be blocked and the client will show the expected file name. Obtain `public.txt` directly from the owner, rename it to that name and put it under `config/abto/trusted-servers/` in the client instance. Retry the connection.

A changed key blocks the connection. Check the entered address, ask the owner to verify both fingerprints independently and check for a server restore or announced rotation. For an approved change, close the game and replace only the affected record with the verified public file. Never clear all trust records to dismiss a warning. An alias or a different port gets a separate record.

If the server reports a missing or partial identity, stop it and restore the backup. A full identity contains `server.p12`, `store.pass`, `authority.pk8`, `verification.der` and `public.txt`. The password and keystore live together. Restrict access to the server account, including on Windows and in backups. Never send the directory to players.

## Existing 0.1.2 deployments

Upgrade both JARs together. To keep an existing TLS and service key, retain `config/abto/server.p12`, `config/abto/authority.pk8` and the existing `ABTO_KEYSTORE_PASSWORD` environment variable. Supply the matching public `verification.der` beside the signing key. It is available from the old build's `.private/authority/verification.der` or as `abto-service.spki` inside the original 0.1.2 JAR. Copy the public file under the name `verification.der`. Custom paths use `-Dabto.keystore=…`, `-Dabto.authorityKey=…` and `-Dabto.verificationKey=…`. Existing key files take precedence over automatic provisioning.

The new client keeps its own address book. The old embedded pins are not imported. For a controlled migration, use prior approval and the two public fingerprints printed by the server. To roll back, restore both older JARs, their matching keys and your pre-upgrade save.

## Cache and recovery

Both processes default to a 64 MiB budget for encoded snapshot data, with at most 4,096 entries each. Large entries use LZ4 when it saves space. `-Dabto.cacheMiB=0` disables retention on that side. Values from 1 to 256 set the budget in MiB. JVM object overhead and active transfers use additional memory. The dedicated server shares one budget across players.

The cache is in memory. A client restart, a server restart, a change of server identity, account, world or generator, or eviction can require fresh generation. Reusing a chunk still requires a new server challenge. A changed chunk can be updated directly from the last mutually verified snapshot. If the old snapshot is unavailable, ABTO asks for ordinary generation again.

An isolated baseline disagreement, a failed correction or a failed per-chunk generation job can trigger one full authoritative snapshot. The client decodes it off-world and proves the result before installation. The server preserves the order of subsequent updates. A failed recovery proof, an invalid identity, a broken protocol, incompatible registries or a timeout can still end the connection.

## Optional two-host experiments

Start with the defaults. To try the protocol 19 settings, pair the [throughput server file](p19-throughput-server.args) with **one** client file. The [latency client file](p19-latency-client.args) leaves garbage collector selection to the JVM. The [throughput client file](p19-throughput-client.args) selects Parallel GC and was used in the main experiment. The latter showed longer first-join frame stalls on the test Mac. Never combine garbage collector selections.

Use the selected options in your launcher or supply the argument file before the Forge arguments, for example `@docs/p19-throughput-server.args` relative to a working directory containing the extracted `docs/` folder. Check for overlapping flags and restart. Remove the extra arguments to revert to defaults. See the [protocol 19 results](../benchmarks/v19/README.md) before choosing a profile.

### Historical 0.1.3 profiles

The [measurement notes](../benchmarks/v18/README.md) describe three optional HotSpot 25 profiles. These change JVM compilation, object layout and generation concurrency. More outstanding snapshots can raise peak memory use. The profile files contain no credentials. They do not change identity checks.

| Profile | Client Java arguments | Dedicated server Java arguments | What changes |
|---|---|---|---|
| E | [Client E](p18-e-client.args) | [Server E](p18-e-server.args) | Four server and five client generation workers, transfer window 48 |
| F | [Client F](p18-f-client.args) | [Server F](p18-f-server.args) | Six workers per side, window 64, asynchronous client snapshot encoding |
| K | [Client K](p18-k-client.args) | [Server K](p18-k-server.args) | F with center-first prewarming of a 7×7 area |

To test a profile, add the matching file contents to the JVM options for each endpoint. In a command-line launch, use a single argument file such as `@docs/p18-e-server.args` before the main class or Forge argument file. Remove duplicate overrides and restart both endpoints. Remove the added options to restore the original settings. The server still adapts its concurrency to tick load.

These trials used an Intel desktop server and an Apple M4 client. Test with a copy of the world and measure CPU seconds, load times, bytes and memory on your own hardware before adopting a profile.

## For contributors

Run `./gradlew verify dist :core:testObfuscated` with JDK 25. The optional `python3 tools/development-release.py --protected` command on macOS or Linux signs both artifacts with an application signing key. It requires Python 3.10 or later. Keep `.private/signing/` on the build host. Building a release no longer requires a game server identity.

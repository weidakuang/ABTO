# Install and upgrade ABTO 0.2.1

Download the two signed JARs or the [combined package](https://github.com/weidakuang/ABTO/releases/tag/v0.2.1). If you use the ZIP, extract it first. The folder names indicate which endpoint gets each JAR. Leave the optional JVM profiles out for the initial test. Check the files against the `SHA256SUMS` file from the same release.

Use Minecraft Java 26.2, Forge 65.1.3 and Java 25. The dedicated server needs a full JDK 25 with `keytool` for first start. Both sides must use protocol 20. Back up saves and remove older ABTO JARs before upgrading.

## Upgrading from 0.2.0

Stop both endpoints, back up the save and `config/abto/`, then replace the two JARs together. Keep the existing world generator, server identity and client trust records. Protocol 20 and the world format are unchanged. Compact recovery is negotiated automatically. See the [flight and rollback guide](flight-0.2.1.md).

## Upgrading from 0.1.4 Beta or an earlier build

Stop both endpoints and replace the two JARs together. Keep the server's `config/abto/` directory, including its identity marker, and the client's existing trust records. Never copy a private server identity into a client instance. Test a copy of the save before upgrading a live world. A restart clears the RAM cache. A 0.1.4 Beta client uses protocol 19 and cannot join a 0.2.1 server. Replace any 0.1.5-dev test JARs as well.

## Players

1. Put `ABTO-client-0.2.1.jar` in your Forge instance's `mods/` directory.
2. Start Forge and join the server using the address supplied by its owner.
3. On first connection, ABTO verifies the connection and the signed configuration, then remembers the server's public fingerprints. Future connections to the same address and port must present both keys.

The same client JAR works on independent servers. Players need no Python tools, client secrets or per-server builds.

## Server owners

1. Put `ABTO-server-0.2.1.jar` in the dedicated server's `mods/` directory. Use the same server JAR for each installation. Give each server its own working directory.
2. For a fresh Relief V6 world with hybrid delivery, choose an unused `level-name` and set the following properties before generating the world. Keep normal Minecraft account authentication and add players to the allowlist with `whitelist add <player>` in the server console.

```properties
level-type=abto:relief_v6
online-mode=true
white-list=true
```

3. Start the server with JDK 25. On the first supported startup, ABTO creates `config/abto/identity/`. Back up that directory and `config/abto/identity.created` securely. Restarts reuse the same identity.
4. Share the address and, when players want to verify first contact, only `identity/public.txt` through a trusted channel. Its two lines are the SHA-256 fingerprints of the TLS and service public keys in that order.

Existing Ordered V5 saves retain their generator. For a fresh V5 world, use `level-type=abto:ordered_v5` instead. Changing `level-type` does not convert a save. Relief V6 changes terrain for the same seed. Never load a V6 save with a version that lacks its generator. To roll back, restore the matching backup, identity and JARs.

Both generators send the seed to authorized clients. Keep sensitive seeds out of test worlds. Review [trust and security](../SECURITY.md) before opening access.

## Hybrid delivery and monitoring

The default V6 client can request a verified center snapshot on arrival. It generates surrounding terrain locally. Use **F8** to toggle the performance monitor. No tuning flags are required. See [delivery modes, optional JVM settings and the monitor](v20-fusion.md).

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

## For contributors

Run `./gradlew verify dist :core:testObfuscated` with JDK 25. The optional `python3 tools/development-release.py --protected` command on macOS or Linux signs both artifacts with an application signing key. It requires Python 3.10 or later. Keep `.private/signing/` on the build host. Building a release no longer requires a game server identity.

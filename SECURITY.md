# Security and trust boundaries

## Independent servers

The signed 0.2.1 client can join multiple servers. Application signing authenticates the distribution. Each server has a separate TLS key and an Ed25519 service key. The dedicated server still requires online accounts and checks its allowlist before disclosing generation settings. A compatible server can create a new identity.

The client associates the address and port entered by the player with two public-key fingerprints. It validates the TLS leaf certificate's lifetime and the service signature over a fresh, phase-specific configuration challenge. The client saves the identity after checking the player and generator configuration. A changed key blocks the connection. A damaged record fails closed. Deleting the record makes that address unknown again.

First use has no independent proof that the endpoint belongs to the intended operator. For sensitive deployments, use [prior approval](docs/setup.md#trust-and-key-changes) and deliver the two fingerprints over a separate trusted channel. This policy follows the distinction between remembering new keys and rejecting changed keys described in [OpenSSH's host-key policies](https://man.openbsd.org/ssh_config#StrictHostKeyChecking).

## Key storage and rotation

The server generates its local TLS certificate with [JDK keytool](https://docs.oracle.com/en/java/javase/25/docs/specs/man/keytool.html). Keep the whole identity directory and backups private. The stored password is next to the keystore. Anyone with read access to the directory can copy the server identity. Restrict access to the server account and protect the client trust store from local modification.

For a compromised server identity, stop the service, isolate the compromised files and provision a replacement in a clean server directory. Transfer the new identity securely. Distribute only the new public fingerprints to players. Keys can change without replacing JARs. Players should verify a rotation with the operator before replacing a trust record.

## World data and clients

Ordered V5 and Relief V6 send the world seed and generation settings to authorized clients. Players can inspect memory, modify clients, analyze protocols or build compatible servers. Neither obfuscation nor signatures prevent manual or AI-assisted reverse engineering. Removing access does not revoke information already learned. Avoid dual generation for worlds whose seed must remain secret from players.

The server owns gameplay state. Cached snapshots are previous public chunk data held in memory. Proofs bind a digest to the session, player, world, generator, position, request, revision and challenge. They do not attest an unmodified client. The server accepts no client terrain as world data.

Relief V6 can proactively request one verified center snapshot on arrival. With ordered generation, an initial chunk can receive one authenticated full snapshot when normal reconciliation fails. Installation still requires current server approval. Authorization failures, malformed messages, invalid proofs, timeouts and failed recovery remain grounds for disconnect. The [protocol 18 consistency audits](benchmarks/v18/RELEASE-CHECKS.md) covered a finite sample. These checks cannot establish universal equivalence. Keep backups and test in disposable worlds.

In protocol 20, an authenticated connection can use native Minecraft chunk delivery when another generator is present. This mode relies on Minecraft for chunk contents and skips ABTO generation proofs. See [delivery modes](docs/mod-compatibility.md) and [release checks](benchmarks/v19/RELEASE-CHECKS.md).

## Reporting

Use GitHub's private vulnerability reporting if available. Otherwise request a private contact through an issue. Exclude credentials, identity files, personal addresses, real seeds, saves and unredacted logs from reports.

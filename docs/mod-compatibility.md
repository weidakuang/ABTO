# ABTO 0.2.0 with other mods and data packs

Minecraft Java 26.2 · Forge 65.1.3 · JDK 25 · Protocol 20

ABTO no longer rejects a server, a connection or a generation job based on the names of installed mods or enabled data packs. Forge still resolves dependencies. Minecraft still validates registries and data packs. Mods may change the same code or produce incompatible terrain.

## Install

1. Back up the world and the server's `config/abto/` directory before changing a mod pack. Try terrain changes on a copy or a fresh world first.
2. Stop the game and server. Replace previous ABTO JARs on both sides, including earlier builds with the same version number. Put `ABTO-client-0.2.0.jar` in the player's `mods/` directory and `ABTO-server-0.2.0.jar` in the dedicated server's `mods/` directory.
3. Install other mods and data packs as their authors specify. ABTO does not copy the server's data pack files to the client's local generator. Keep `online-mode=true` and `white-list=true` and add the players to the server allowlist. Server identity checks still apply.
4. Start the server and reconnect. A change to generator resources during a session can require a reconnect. Changing a preset does not convert existing terrain.

## How world generation affects transfers

| World at login | Chunk delivery |
| --- | --- |
| All configured and loaded dimensions use ABTO ordered generators and local generation is enabled | Both sides generate terrain and verify server corrections. Use `level-type=abto:relief_v6` for new V6 worlds with hybrid delivery or `level-type=abto:ordered_v5` for V5. |
| Any dimension uses another generator, or the server disables local generation | Minecraft sends full chunks for the whole connection. The server logs `ABTO: using native chunk delivery for this connection`. |

Protocol 20 selects one transfer mode at login. A data pack that adds a dimension with another generator can therefore change delivery in the overworld too. ABTO schedules parallel generation only for its ordered generators. Other generators keep their own scheduling.

An add-on can also modify V5 or V6 terrain without replacing the generator. If the two sides compute different results, verified recovery can cost extra traffic. Genuine registry, initialization and verification errors can still interrupt play. Prior performance measurements do not establish savings for custom mod packs.

# Archived announcement draft

## ABTO 0.1.0 Beta · Generate terrain on both ends

ABTO is an experimental two-sided Forge mod for Minecraft Java 26.2. The client generates terrain locally, the server checks it and sends authoritative changes.

This beta keeps the V5 generation and sync code tested in the `0.1.60-dev` diagnostic build. Across three runs of that build loading 1,024 fresh chunks, median game traffic fell **68.34%** and server CPU time fell **19.87%** compared with Forge multiplayer without ABTO. Client CPU time rose to **3.88×** the baseline. A separate audit checked 1,024 coordinates twice. All 2,048 pairs matched within the same session. In separate runs, 139 chunks differed after simulation. These observations cannot guarantee agreement elsewhere.

One seed, one player, view distance 22, i5-14600KF server and Apple M4 client. Game payload excludes SSH overhead. V5 uses its own decoration rules. Authorized clients receive the seed. Reverse engineering and compatible servers remain possible. This project uses a custom MITNC-1.0 license with a noncommercial condition.

[Check the measurements](https://github.com/weidakuang/ABTO/tree/main/benchmarks) or [share your own results](https://github.com/weidakuang/ABTO/issues/new?template=benchmark.yml). Tests on slower clients, edited terrain and multiplayer exploration are especially welcome.

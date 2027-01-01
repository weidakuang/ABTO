# Contributing to ABTO

## Share a benchmark

Use [Issues](https://github.com/weidakuang/ABTO/issues) to share comparisons across processors, view distances, test seeds, building density and player counts. Match the target area to a multiplayer control. Report singleplayer separately.

1. List the Minecraft, loader, Java and ABTO versions, the CPU and worker settings on each endpoint, the JVM options and the link conditions.
2. Give the coordinates, view and simulation distances and the completion rule. Use fresh worlds and a public test seed. Keep active world seeds private.
3. Rotate profiles across at least three rounds where possible. Include each trial, medians and failures. Record the first and last target, upload and download, and any pauses between loading phases.
4. Specify the network layer and measurement window. Separate elapsed time, CPU seconds and average utilization. Time correctness audits separately from performance runs.

## Code changes

Branch from `main`. Run `./gradlew verify dist :core:testObfuscated` and `python3 -B benchmarks/v20-release/verify.py`. Cover boundary cases for generation, transfer and authorization changes. Explain any impact on client or server compatibility and saved worlds. Include benchmarks and failed samples for performance changes.

Only contribute material you may distribute. Keep third-party notices intact. Exclude keys, local configuration, game files, world saves, credentials and unredacted logs. See [Security](SECURITY.md) to report vulnerabilities.

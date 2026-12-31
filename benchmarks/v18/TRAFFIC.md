# ABTO 0.1.3 Beta traffic report

**Protocol 18 · 1,024 target chunks · Three fresh worlds per configuration · One player**

[Full benchmark and method](README.md) · [Nine runs](rotation.csv) · [CPU counters](rotation-cpu.csv) · [Verification script](rotation.py) · [Signed release checks](RELEASE-CHECKS.md)

Profile F used **1,423,514 bytes** of game TCP payload. That is **5.54% less than 0.1.2** and **78.83% less than C2ME**. F is optional. It changes the number of workers, encoding schedule, transfer window and JVM performance settings. Use the two profile files in the [setup guide](../../docs/setup.md#optional-two-host-experiments) to test it.

## Where the bytes went

| Median per run | 0.1.2 | 0.1.3 F | C2ME | F vs 0.1.2 | F vs C2ME |
|---|---:|---:|---:|---:|---:|
| Downstream | 1,306,811 B | 1,301,265 B | 6,722,607 B | −0.42% | −80.64% |
| Upstream | 201,584 B | 121,460 B | 1,196 B | −39.75% | 101.6× |
| **Both directions** | **1,506,986 B** | **1,423,514 B** | **6,723,803 B** | **−5.54%** | **−78.83%** |
| Through first installation | 81,555 B | 85,023 B | 78,822 B | +4.25% | +7.87% |
| After first installation | 1,425,431 B | 1,339,455 B | 6,644,952 B | −6.03% | −79.84% |

For each trial we first summed the two directions, then subtracted the first-installation count from that trial's total. Each column entry is a separate median. The two median directions can differ from the median total when added. The 1.36 KiB per target for F includes joining and extra chunks. The measurement covers game TCP payload at the observer, excluding IP and TCP headers, retransmissions and SSH encapsulation. It is not a measure of a player's monthly data use.

Most savings against 0.1.2 came from the client upload. A matching normal proof sends the full authentication tag while the server recovers the expected digest locally. Corrections can represent sparse changes to equal-length metadata. An exceptional recovery can still send a full snapshot. The confirmation trials required no full recovery.

## Traffic by block

| Execution block | 0.1.2 | 0.1.3 F | C2ME | Extra chunks in the same column order |
|---|---:|---:|---:|---|
| 1 | 1,506,986 B | 1,423,514 B | 6,688,010 B | 66 / 49 / 32 |
| 2 | 1,516,751 B | 1,424,478 B | 6,754,340 B | 66 / 50 / 44 |
| 3 | 1,500,633 B | 1,407,856 B | 6,723,803 B | 63 / 48 / 32 |

The rotation orders were 0.1.2 → F → C2ME, C2ME → 0.1.2 → F, and F → C2ME → 0.1.2. Every run measured the first installation of the same 32×32 square in a fresh world. The number of surrounding chunks delivered by the cutoff varied. We kept their traffic in the totals.

## How much time did the reduction cost?

| Median per run | 0.1.2 | 0.1.3 F | C2ME |
|---|---:|---:|---:|
| First target installation | 3.558 s | 3.599 s | 3.753 s |
| Nearby 7×7 installed | 4.407 s | 4.453 s | 3.885 s |
| All 1,024 installed | 12.450 s | 10.497 s | 8.058 s |
| CPU time on the server | 62.693 s | 55.895 s | 67.612 s |
| CPU time on the client | 57.885 s | 57.205 s | 13.759 s |
| Combined CPU time | 119.847 s | 113.100 s | 81.371 s |

F used 10.84% less server CPU time and 5.63% less combined CPU time than 0.1.2. Its median client CPU time fell by 1.17%, with one regression in three blocks. CPU utilization and generation-worker CPU time rose on both machines. F took 30.27% longer to install all chunks than C2ME and used 4.16× as much client CPU time. The timing window ends at installation, before final rendering.

## Test conditions and limits

The dedicated server ran Debian and Temurin 25.0.5.1 on an Intel Core i5-14600KF with 20 logical processors. The client ran Temurin 25.0.3 on a 10-core Apple M4. We used Minecraft Java 26.2, seed 0, render distance 22, simulation distance 5, separate JVMs and an SSH-forwarded link to a loopback fixture. ABTO used Forge 65.1.3 and V5 terrain. C2ME Fabric 0.4.2-alpha.0.79+26.2 ran with stock terrain on Fabric Loader 0.19.3. F requested six workers on each endpoint. C2ME selected seven workers and detected AVX2.

The measurements are from instrumented builds. This comparison includes differences in loader, terrain, tuning and client work. It does not isolate one code change. The earlier 30.19% return-visit saving used a different protocol and a warm cache on one Mac. It cannot be added to these fresh-world results.

From the extracted package root, run `python3 -B benchmarks/v18/rotation.py` with Python 3.10 or later. The script recomputes CPU time and the measured comparison from the exported data. The optional `--require-improvement` check returns status 1 because the speed goals remain unmet.

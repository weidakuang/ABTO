# 1,024 个新区块的分机对照 · Benchmark notes

[首页](../README.md) · [对比上游 C2ME 默认及 4 线程](c2me/README.md) · [复核脚本与现场复测方法](REPRODUCE.md) · [逐轮数据](x64-arm64/trials.csv) · [计时事件](x64-arm64/metrics.json) · [快照配对摘要](x64-arm64/audit/equality.tsv)

2026-12-31 · ABTO 0.1.60-dev · Minecraft Java 26.2 · Forge 65.1.3

## 读数

| 每组 3 次，逐列取中位数 | 首块 | 玩家所在区块可见 | 周围 7×7 | 全部安装 | 目标区块/秒 |
|---|---:|---:|---:|---:|---:|
| 原版单人 | 7.52 s | 7.55 s | 8.78 s | 35.46 s | 28.88 |
| 原版联机 | 6.15 s | 6.21 s | 6.88 s | 22.00 s | 46.55 |
| ABTO V5 联机 | 4.75 s | 4.77 s | 5.78 s | 18.29 s | 55.98 |

| 三轮中位数 | 原版联机 | ABTO V5 |
|---|---:|---:|
| 下行 | 6,401,367 B | 1,561,109 B |
| 上行 | 3,073 B | 466,388 B |
| 双向游戏 TCP 载荷 | 6,404,390 B | 2,027,497 B |
| 服务端累计 CPU | 83.46 s | 66.88 s |
| 客户端累计 CPU | 24.69 s | 95.72 s |
| 服务端平均 CPU 占用 | 18.97% | 18.50% |
| 客户端平均 CPU 占用 | 12.02% | 52.40% |

双向流量降幅按 `1 − 2,027,497 / 6,404,390` 计算，结果为 **68.34%**。选用 ABTO 流量最大的一轮对比原版最小的一轮，仍少 68.27%。下行减少，上行增加。CPU 时间是各线程实际执行时间之和，平均占用按进程 CPU 时间除以实耗时间和本机逻辑处理器数计算。服务端累计 CPU 时间少了 19.87%，平均占用只差 0.47 个百分点。

## 方法和限制

- 服务端使用 Debian 13、i5-14600KF（14 核 20 线程）、原生 amd64 Temurin 25.0.5.1。客户端和单人组使用 10 核 Apple M4、ARM64 Temurin 25.0.3。Mac 在各次测量起止时均使用电池。
- 每轮创建新世界，种子为 0，中心区块为 (65536, 65536)，视距 22，模拟距离 5。目标为 32×32 个区块。试验计时从客户端发起连接或打开世界开始，到客户端安装完全部目标区块为止，未计 GPU 完整渲染。外围安装数量单列为 `extra`。
- 对照组使用 Forge 和原版生成、传输路径。ABTO V5 有自己的装饰顺序和地形处理规则。单人组使用一台电脑，联机组同时使用两台。测试比较相同目标区域的交付时间，不能推断每个世界或同一 CPU 上的纯生成速度。
- 两组联机都通过 SSH 转发连接只监听回环地址的临时服务器。计数包括游戏握手和上下行消息，不含 SSH 封装、TCP/IP 头和重传。测试采用独立身份和隔离的诊断构建，线上认证流程、Windows 客户端及多人并发均未实测。
- 两端进程以约 250 毫秒间隔采样。每轮前后各测 5 次时钟偏移，取各组最短往返对应的偏移求平均，与客户端 JFR 的计时边界对齐后插值估算 CPU 时间。开服和退出存档不计入。两种 CPU 架构的执行时间无法直接换算为能耗。
- 主要计时组为 `f1–f3`（ABTO 专服 4 条生成线程、客户端 5 条）、`v1–v3`（原版联机）、`l1–l3`（单人）。4 线程组用时 16.10–18.41 秒。另有 6 线程试跑 `s1` 和全量审计 `a1`，两者不参与中位数。单次 6 线程试跑用时 17.46 秒，专服消耗 70.82 CPU 秒。
- 三次 ABTO 计时均观测到全部 4 条专服、5 条客户端生成线程。4,445 个专服生成线程采样中，装饰占 36.5%，地形列填充占 32.0%。生成线程峰值约用到 2.20 个服务端核心。采样占比不能直接换算为可节省的 CPU 时间。

## 一致性与复核

独立审计在同一场次对同一批 1,024 个不同区块各核对两次，合计 2,048 对快照。初始生成与应用权威变更后各有 1,024 对，均逐字节相等。此结果只描述该样本，不能保证其他区块、种子或时刻完全一致。每个阶段检查 100,663,296 个方块状态和 1,572,864 个生物群系采样。另有 1,024 个原生包通过字段检查。

与早先全 ARM 的独立场次对比，1,024 个初始区块全部一致。世界模拟开始后，两次开服的授权快照有 139 个区块不同。18,947 处方块状态差异中，18,590 处只涉及树叶距离。各场次模拟进度没有对齐。[跨场次记录](x64-arm64/audit/arm-compare.json) 与[同场两端记录](x64-arm64/audit/independent-fields.json) 分开保留。

在仓库根目录运行 `python3 benchmarks/verify.py` 可检查数据文件摘要、统计样本、配对记录及主要成绩。脚本复核已保存的观测值。原始存档、密钥、完整游戏运行库和 JFR 文件不随仓库分发。重新采集同样的性能数据仍需单独的游戏实例和观测工具。

## English summary

The nine timed trials cover three new worlds each for vanilla singleplayer, vanilla multiplayer and ABTO V5. The client used an Apple M4 on battery and the dedicated server used an i5-14600KF running Debian. Both multiplayer groups used SSH forwarding. Seed 0, distance 22, simulation distance 5, target 32×32 centered on chunk (65536, 65536). V5 decoration differs from vanilla. Times end when all target chunks are installed.

Bidirectional game payload fell from 6,404,390 to 2,027,497 bytes including login traffic and excluding SSH and network headers. Server CPU time fell 19.87% while client CPU time rose to 3.88× the vanilla multiplayer figure. The single six-worker trial and snapshot audit are excluded from the medians. A separate audit matched all 2,048 same-session snapshot pairs from 1,024 distinct coordinates checked twice. Results are limited to this sample. Across independent runs, all initial chunks matched, while 139 chunks differed after simulation progressed.

Run `python3 benchmarks/verify.py` from the repository root to verify recorded results. This check reads the published measurements and hashes. It does not launch Minecraft or reproduce the live test.

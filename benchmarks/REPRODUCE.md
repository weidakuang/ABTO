# 如何复核与复测 1,024 个新区块

[测试成绩](README.md) · [逐轮记录](x64-arm64/trials.csv) · [双端快照摘要](x64-arm64/audit/equality.tsv) · [风险说明](../SECURITY.md)

2026 年 12 月 31 日的记录来自 `0.1.60-dev` 诊断构建。测试版沿用了它的生成和同步代码。诊断包、测试身份和线上登录流程与预发行版有区别，不能把这些数字视为预发行版实测或性能保证。

## 复核已经记录的结果

在仓库根目录运行以下命令。只需 Python 3.10 或更新版，无需联网或安装游戏。

```sh
python3 benchmarks/verify.py
```

脚本校验 36 份记录的 SHA-256，检查每阶段的坐标覆盖和双方摘要，读取两机 CPU 采样、[客户端 JFR 计时边界和时钟探测](x64-arm64/windows.json)，重新计算各组中位数、流量降幅和 CPU 时间。输出应包含流量少 68.34%、专服 CPU 时间少 19.87%、客户端 CPU 时间为对照组的 3.88 倍。

每一行摘要标记同一阶段和坐标的一对快照。脚本能检查记录完整性、配对与计算，无法用摘要重新生成原始区块。完整存档、原始 JFR、登录信息、测试密钥及本机的自动启动环境未随仓库分发。

## 重新采集一组可比较的数据

### 设备和版本

| 项目 | 原测条件 |
|---|---|
| 游戏 | Minecraft Java 26.2、Forge 65.1.3、单玩家、无其他性能模组 |
| 专用服务器 | Debian 13，Intel Core i5-14600KF，14 核 20 线程，原生 amd64 Temurin 25.0.5.1，`-Xms512M -Xmx3G` |
| 客户端及单人 | Apple M4，10 核，ARM64 Temurin 25.0.3，`-Xmx3G`，测量起止均为电池供电 |
| 客户端设置 | 视距 22，模拟距离 5，帧率上限 60，窗口模式，失焦不暂停。诊断观察器隐藏窗口 |
| 连接 | 局域网，两种联机组都经 SSH 端口转发，诊断服只监听回环地址；没有测量公网或正式账号登录 |
| 观测 | JFR 的 `profile` 设置，两端进程约每 250 ms 记录一次累计 CPU 时间 |
| ABTO | 协议 14，V5，专服实际生成/编解码/I/O 线程为 4/1/2，客户端为 5/2/2。专服自适应开，目标 35 ms/tick，生成上限 4，候选等待 3,000 ms |

1. 准备全新的测试实例。参考[安装步骤](../docs/setup.md)分别部署两端，保留正式包的在线认证和白名单。诊断测试使用独立测试身份，直接用发布包重跑时应单列登录开销。不要为了追平数字而关闭正式服务器的认证。记录操作系统、JVM、内存、供电、温度与其他负载，标明与表中的差别。
2. 每轮使用独立空世界，种子 `0`。Forge 原版单人和原版专服用 `minecraft:normal`，ABTO 专服用 `abto:ordered_v5`。专服视距 22，模拟距离 5，旁观模式，最多 1 人。ABTO 两端打开本地生成、并行生成及密度编译，核对启动日志的实际线程数。
3. 服务器就绪后设置出生点，原测等待 2 秒再进入下一步。仅在一次性测试世界使用这些命令。

```text
defaultgamemode spectator
gamerule minecraft:respawn_radius 0
setworldspawn 1048576 180 1048576
```

4. 单人组用独立的 Forge 原版专服准备出生点元数据，关服后确认主世界 `region/` 下 X 和 Z 各取 2047、2048 组合的四个 `.mca` 文件都不存在，再复制到单人存档。若目标已生成，舍弃该轮，重新建世界。计时期间只运行单人客户端进程。
5. 每轮启动新的客户端进程，站在出生点静止观察。主计时组各 3 轮，另做一次全量快照审计和一次六线程探索。原顺序为 `a1 v1 f1 s1 l1 f2 v2 l2 f3 v3 l3`。其中 `v` 为原版联机、`f` 为四线程 ABTO、`l` 为单人。审计 `a1` 与六线程试跑 `s1` 不进主成绩。报告所有轮次以及失败、掉线和超时，避免只公开最快的一轮。

### 观测口径

重采需要在隔离的诊断实例中接入区块安装、连接字节数和计时事件的观察器。普通安装包不含这套自动采集工具。仅用游戏画面手动计时不能得到同一口径。

- **范围**　中心区块 `(65536,65536)`。目标为 X、Z 各从 65520 到 65551，均含端点。按坐标去重。观察器另记距中心两轴各不超过 64 的已安装区块，超出目标部分记为 `extra`。
- **时间**　客户端在调用连接或打开单人世界前记录单调时钟和 JFR 的 `start`。从客户端安装完成回调记录首个目标区块、中心附近 7×7 全部就绪。玩家进入世界、界面关闭且所在区块可读取时记为可见。全部 1,024 个目标区块安装且玩家区块可见时停止。既不计启动 JVM 的时间，也不等全部网格和 GPU 渲染完成。
- **流量**　在客户端游戏连接的 Netty 字节流层记录读写缓冲区的可读字节数，累计到终点，含握手、上行校验和外围区块。SSH 封装、IP/TCP 头及重传不计。每轮先把上下行相加，再比较各组三轮中位数。单人使用进程内连接，不作网络对照。
- **CPU**　每轮前后各采 5 次两机时钟差，两组各取往返耗时最低的样本，平均得到服务端时钟偏移。将服务端时间减去偏移，用客户端 JFR 的起止边界，在相邻 CPU 采样之间线性插值。累计 CPU 秒可大于墙钟秒。平均占用率等于 CPU 秒除以墙钟秒和逻辑处理器数，再乘以 100%。每项指标独立取中位数，降幅为 `1 − ABTO 中位数 / 对照中位数`。
- **一致性**　在单独的同场审计里，按阶段和 X、Z 对齐客户端和服务器快照。比较初始生成的 `pristine`，再比较应用权威变化后的 `authority`。原审计逐字节比较，另查方块状态、生物群系与原生包字段。缺失、重复或不同均须单报，不能把两个阶段相加当成不同区块数。

### 结果适用范围

同场只有 1,024 个不同坐标，两个阶段各 1,024 对快照全部匹配。另一次与全 ARM 场次的比较，初始 1,024 个区块都相同，模拟推进后的 139 个授权快照有差异。两次模拟进度未对齐，详见[跨场次数据](x64-arm64/audit/arm-compare.json)。这组证据不能证明任意种子、任意模组或任意时刻都一致。

这是单一种子上的区域交付时间。双机与单机使用的总计算资源不同，V5 的装饰规则也与原版有别。请把其他种子、Windows、多玩家、公网以及改建区域作为新的测试组分别报告。

## English

Run `python3 benchmarks/verify.py` for an offline recomputation using the published checksums, coordinates, JFR time boundaries, network totals and CPU samples. The 11 recorded runs include nine timed worlds, a separate two-stage audit and a six-worker trial. The test used diagnostic builds of `0.1.60-dev`. Live measurements require separate instrumented game instances. The production login path was outside the timing experiment.

The target contains 1,024 distinct coordinates, X and Z from 65520 through 65551 inclusive. The audit compared each coordinate twice in one session. All 2,048 pairs matched. Separate sessions differed at 139 coordinates after simulation progressed. These findings do not establish equivalence for other sessions, seeds or configurations.

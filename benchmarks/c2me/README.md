# ABTO 和上游 C2ME 的实测对比

2027 年 1 月 1 日 · Minecraft Java 26.2 · Apple M4 · 1,024 个新区块

**这次 ABTO 节省了带宽和服务端 CPU 时间，C2ME 让玩家更早看到新区块。** 对比 C2ME 默认配置，协议 15 开发版下行少 79.34%，上行增至 66.43 倍，双向合计少 75.19%。专服 CPU 时间少 10.34%，客户端 CPU 时间为 3.24 倍。装完目标区块多等了 6.25 秒。CPU 秒是各线程累计时间，不等于等待时间、CPU 占用率或功耗。

## 代码来源和测试对象

ABTO 的部分调度和世界生成优化基于 [RelativityMC 的 C2ME（Concurrent Chunk Management Engine）](https://github.com/RelativityMC/C2ME-fabric)。移植来源固定为 [`276cf8d17fb7`](https://github.com/RelativityMC/C2ME-fabric/tree/276cf8d17fb7801023c23ee0cecdab29fce2877e)，涉及坐标优先级、噪声采样、密度函数编译、含水层、地表规则和线程安全修复。具体来源见 [THIRD_PARTY.md](../../THIRD_PARTY.md) 和 [该提交的授权范围](https://github.com/RelativityMC/C2ME-fabric/blob/276cf8d17fb7801023c23ee0cecdab29fce2877e/LICENSE.md)。ABTO 没有移植整个区块系统或 OpenCL 模块。双端生成、快照核对、差异同步和服务端授权由 ABTO 实现。

| 组别 | 运行方式 | 线程设置 |
|---|---|---|
| C2ME 默认 | [官方 C2ME Fabric 0.4.2-alpha.0.79+26.2](https://modrinth.com/mod/c2me-fabric/version/AwlLBKzp)，Fabric Loader 0.19.3，普通世界 | 自动选择 6 个全局工作线程 |
| C2ME 设为 4 | 同一份官方 JAR，仅修改 `globalExecutorParallelism = 4` | 4 个全局工作线程 |
| ABTO 14 | `0.1.60-dev` 诊断构建，使用 0.1.0 测试版对应的 V5 实现 | 专服生成上限 4，客户端生成线程 5 |
| ABTO 15 | `0.1.1-dev` 诊断构建，V5 和新版传输协议，未发布 | 同上，默认 JVM 参数 |

对照模组使用官方 26.2 发行文件，和移植所依据的历史提交分开标注。已核对 Modrinth 文件摘要、启动日志及 JFR 工作线程。两个 C2ME 组均在专服加载原始 JAR，客户端是同一个仅带观测器的 Forge 65.1.3 实例。ABTO 两端均用 Forge 65.1.3，客户端另加载 ABTO。C2ME 的全局线程池与 ABTO 的生成线程池承担不同工作。并行度相同也不能视作使用了相同总算力。

**平台限制**　C2ME 日志显示本机缺少 macOS ARM64 数学加速库，已自动停用该模块。没有另装 OpenCL、Lithium 或其他加速模组。V5 的确定性装饰与普通世界不同。加载器、生成规则、传输方式都会影响结果。这是两套配置的端到端对比，不能据此宣称某个生成算法更快，也不能外推原生 x64 上的差距。

## 三次独立运行的中位数

| 指标 | C2ME 默认 | C2ME 设为 4 | ABTO 14 | ABTO 15 |
|---|---:|---:|---:|---:|
| 双向 TCP 载荷（字节） | 6,890,732 | 6,919,464 | 2,104,575 | 1,709,416 |
| 下行（字节） | 6,886,457 | 6,914,902 | 1,610,922 | 1,422,959 |
| 上行（字节） | 4,295 | 5,040 | 493,653 | 285,331 |
| 服务端 CPU 秒 | 123.85 | 125.50 | 113.90 | 111.04 |
| 客户端 CPU 秒 | 37.68 | 41.70 | 127.08 | 122.06 |
| 首块（秒） | 5.66 | 7.36 | 8.75 | 8.66 |
| 周围 7×7（秒） | 6.52 | 8.19 | 11.94 | 11.58 |
| 全部安装（秒） | 28.31 | 34.65 | 36.21 | 34.55 |
| 专服 CPU 秒范围 | 122.47–128.03 | 122.76–128.53 | 112.16–119.32 | 110.78–117.51 |
| 目标外已装区块数 | 32 | 32 | 48–53 | 48 |

每列独立取中位数。双向字节数在每轮中先相加。差值用未舍入的中位数计算。负号表示该项减少，倍数表示 ABTO 除以对照值。

### 对比官方 C2ME 默认设置

| 版本 | 双向 | 下行 | 上行倍数 | 专服 CPU 时间 | 客户端 CPU 倍数 | 首块时间 | 全部安装用时 |
|---|---:|---:|---:|---:|---:|---:|---:|
| ABTO 14 | -69.46% | -76.61% | 114.94× | -8.03% | 3.37× | +54.51% | +27.93% |
| ABTO 15 | -75.19% | -79.34% | 66.43× | -10.34% | 3.24× | +52.88% | +22.07% |

### 对比 C2ME 全局并行度设为 4

| 版本 | 双向 | 下行 | 上行倍数 | 专服 CPU 时间 | 客户端 CPU 倍数 | 首块时间 | 全部安装用时 |
|---|---:|---:|---:|---:|---:|---:|---:|
| ABTO 14 | -69.58% | -76.70% | 97.95× | -9.24% | 3.05× | +18.93% | +4.51% |
| ABTO 15 | -75.30% | -79.42% | 56.61× | -11.52% | 2.93× | +17.67% | -0.27% |

与 C2ME 并行度 4 对比，协议 15 装完目标只差 0.095 秒（0.27%），可视为基本持平。三轮用时范围重叠，无法确认稳定提速。首块仍多等 1.30 秒。

## 测试条件和复核

1. 在同一台接电的 10 核 Apple M4 上使用 Temurin 25.0.3。专服和客户端为两个 JVM，经本机 TCP 回环连接。专服 `-Xms512M -Xmx3G`，客户端 `-Xmx3G`。各组都没有使用额外的编译阈值参数。每轮重启进程并新建世界。
2. 用独立实例和一名旁观玩家，种子 `0`，视距 22，模拟距离 5，帧率上限 60。C2ME 使用 `minecraft:normal`，ABTO 使用 `abto:ordered_v5`。专服就绪后将出生半径设为 0，出生点设为 (1048576, 180, 1048576)，等待 2 秒，再启动客户端。
3. 从客户端发起连接计时，到 X、Z 均为 65520 至 65551 的 32×32 目标区块首次全部安装。记录首块和中心 7×7 的就绪时间。不含专服启动和退出存盘，也不计最后一帧渲染。累计游戏 TCP 载荷含握手、游戏消息与同期外围区块，不含 TCP/IP 头或重传。完整区块包数与安装区块数是两项计数。
4. 两端约每 250 毫秒记录进程累计 CPU 时间，用同一台主机上客户端 JFR 的开始、结束时间插值。[逐轮记录](trials.csv) 包含实际外围数量和服务端模组 SHA-256。[边界采样](boundaries.csv) 保留每个边界相邻的两条计数。[校验和](SHA256SUMS) 仅覆盖两份 CSV。
5. 先采集 ABTO，再采集 C2ME 默认和并行度 4。后台负载有波动，各组仅三轮。没有正式账号验证、长时间运行、多人、跨机、带宽限制或公网延迟测试。诊断构建与签名包分开。现有分机基准里的 Forge 原版组属于另一场测试。
6. 在仓库根目录执行 `python3 benchmarks/c2me/verify.py`，可用 Python 3.10+ 标准库重算各组中位数和差值。脚本用于复核这次记录。重新采集还需自备相同版游戏、模组和客户端计时观测器。详细的事件定义见[采集说明](../REPRODUCE.md)，本次同机测量无需跨机校时。

## English summary

ABTO adapts selected scheduling and world generation work from [C2ME](https://github.com/RelativityMC/C2ME-fabric/tree/276cf8d17fb7801023c23ee0cecdab29fce2877e). Its two-sided generation, snapshot checks, delta transfer and authorization are ABTO features. The comparison uses the [official 26.2 Fabric server mod](https://modrinth.com/mod/c2me-fabric/version/AwlLBKzp) with its default six workers and a separate four-worker run. The native math library was unavailable on this ARM64 Mac. Forge and Fabric use different loaders and the V5 decoration rules differ from normal terrain.

Compared with C2ME defaults, protocol 14 used 69.46% less bidirectional traffic and 8.03% less server CPU time. Protocol 15 used 75.19% less traffic and 10.34% less server CPU time. Its client used 3.24 times the CPU time and its 1,024 chunks took 22.07% longer to install. Each figure is a median of three fresh worlds on one machine. These results do not establish native x64 performance.

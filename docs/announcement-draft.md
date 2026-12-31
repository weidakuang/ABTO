> 私有审阅稿 · Draft only · 未发布

# ABTO 0.1.0 测试版 · 两台电脑一起生成，联机要传多少地形？

玩家第一次进入新世界，客户端能否自己生成大部分地形，让服务器只补齐差异？ABTO 是我们为 Minecraft Java 26.2 和 Forge 65.1.3 做的双端实验。双方独立生成，服务器保留最终决定权。

测试版沿用 `0.1.60-dev` 的 V5 生成与同步代码。我们用该开发版的诊断构建，在 i5-14600KF 专服和 Apple M4 客户端上各测了三轮，目标是装好 1,024 个新区块。下表取中位数。

| 指标 | 原版联机 | ABTO V5 |
|---|---:|---:|
| 双向游戏数据 | 6.40 MB | **2.03 MB** |
| 首块等待 | 6.15 秒 | **4.75 秒** |
| 全部安装 | 22.00 秒 | **18.29 秒** |
| 专服累计 CPU 时间 | 83.46 秒 | **66.88 秒** |

双向游戏载荷减少 **68.34%**，服务端 CPU 时间减少 **19.87%**。代价是客户端 CPU 时间增至原版联机的 **3.88 倍**。同场审计覆盖 1,024 个区块，每个查两次，2,048 对快照全部相同。独立场次间另有 139 个区块在模拟推进后出现差别。不能据此保证所有区块一致。

这组数据来自单一种子、单玩家、视距 22 的局域网测试，流量不含 SSH 封装。V5 的装饰规则与原版有差异。请在新世界试用。授权客户端能取得种子，无法保证阻止逆向分析或兼容服仿制。源码采用 MITNC-1.0 加非商业限制的自定义许可。

[查看项目](https://github.com/weidakuang/ABTO) · [查看逐轮成绩](https://github.com/weidakuang/ABTO/tree/main/benchmarks) · [提交实测](https://github.com/weidakuang/ABTO/issues/new?template=benchmark.yml)

我们尤其想知道，在建筑密集区、多人同时探索或客户端 CPU 较弱时，这个取舍还划不划算。欢迎带上你的对照数据。

---

## ABTO 0.1.0 Beta · Generate terrain on both ends

ABTO is an experimental two-sided Forge mod for Minecraft Java 26.2. The client generates terrain locally, the server checks it and sends authoritative changes.

This beta keeps the V5 generation and sync code tested in the `0.1.60-dev` diagnostic build. Across three runs of that build loading 1,024 fresh chunks, median game traffic fell **68.34%** and server CPU time fell **19.87%** compared with vanilla multiplayer. Client CPU time rose to **3.88×** the baseline. A separate audit checked 1,024 coordinates twice. All 2,048 pairs matched within the same session. In separate runs, 139 chunks differed after simulation. These observations cannot guarantee agreement elsewhere.

One seed, one player, view distance 22, i5-14600KF server and Apple M4 client. Game payload excludes SSH overhead. V5 uses its own decoration rules. Authorized clients receive the seed. Reverse engineering and compatible servers remain possible. This project uses a custom MITNC-1.0 license with a noncommercial condition.

[Check the measurements](https://github.com/weidakuang/ABTO/tree/main/benchmarks) or [share your own results](https://github.com/weidakuang/ABTO/issues/new?template=benchmark.yml). Tests on slower clients, edited terrain and multiplayer exploration are especially welcome.

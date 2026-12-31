# 参与 ABTO · Contributing

## 分享实测

欢迎在 [Issues](https://github.com/weidakuang/ABTO/issues) 提交不同 CPU、视距、种子、建筑密度和多人并发结果。请附上相同目标范围的原版联机对照。若测试单人模式，请单列结果。

1. 记录游戏、Forge、Java 和 ABTO 版本，列出服务端与客户端各自的 CPU、线程配置和网络条件。
2. 每轮使用独立的新世界，明确坐标、视距、模拟距离和终点。使用专门的公开测试种子。不要公开正在运营的世界种子。
3. 尽量交替运行各组至少三次，提交逐轮数据和中位数。分开记录上行、下行、首块、全部安装时间与失败次数。
4. 流量统计注明层级。进程 CPU 秒、平均占用率和墙钟时间分别列出。正确性审计与速度测试分开计时。

## 修改代码

从 `main` 开分支。运行 `./gradlew verify dist` 和 `python3 benchmarks/verify.py`。如果修改了生成、传输或授权逻辑，请补充边界条件测试，说明对两端兼容性和世界预设的影响。性能改动请附基准及失败样本。

仅提交拥有相应授权的内容，保留第三方许可。不要提交密钥、本地配置、游戏文件、完整存档、连接凭据或未脱敏日志。涉及未公开安全问题请参阅[安全说明](SECURITY.md)。

## English

For benchmark reports, include both machines, software versions, worker counts, network conditions, an original multiplayer baseline and results from individual runs. Use a public test seed and fresh worlds. Distinguish game payload from network traffic and CPU time from elapsed time. Report failures as well as successful runs.

For code changes, branch from `main`, run both commands above and include tests for changed behavior. Explain protocol or world compatibility changes. Only contribute material you may distribute and retain all third-party notices. Keep credentials, live seeds, game files and unredacted logs out of submissions.

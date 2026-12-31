# 安全与信任边界

## 种子会到达玩家的设备

V5 双端生成需要相同的世界生成配置。服务端[导出配置](server/src/main/java/com/abto/minecraft/AuthorityDescriptor.java)，授权客户端在[本地生成](minecraft/src/main/java/com/abto/minecraft/generation/MemoryServer.java)时使用种子。加密传输、登录校验和白名单能限制谁可以连接。获得授权后，玩家仍能控制自己的客户端进程。

一次披露就可能使整个世界的种子失去保密性，撤销白名单或更换证书也无法收回已经获得的信息。日志没出现种子不能证明它从未进入内存、交换文件、崩溃转储或其他模组。若运营依赖向玩家保密种子，请勿对该世界开启 V5 双端生成。不要复用生产种子作为公开测试种子。

## 客户端可被分析和修改

签名用于核对发行包和服务身份，混淆可以增加分析成本。无法承诺阻止人工或 AI 辅助逆向、修改本地校验、分析协议、制作兼容客户端或仿制服务器。掌握协议、种子或源码与拥有原服私钥是两件事。兼容服务可以创建独立身份。原版签名客户端仍要求受信任的身份，修改过的客户端可以更改自己的信任判断。

[服务器](server/src/main/java/com/abto/server/ServerRuntime.java)保留世界状态和授权决定。不要信任客户端的自报结果。为每个独立部署隔离 TLS、服务签发与应用签名三种密钥。应用签名私钥仅留在构建机。密钥泄露后停止使用受影响的身份，轮换密钥和信任配置，重新构建并分发配套双端包。

## 一致性只在样本内成立

同场审计对 1,024 个目标区块分别在两个阶段取样。2,048 对快照均匹配。另两次独立运行的模拟进度不同，139 个区块的授权快照出现差异。[测试条件、跨场次差异与复测方法](benchmarks/REPRODUCE.md)限定了这些数字的适用范围。验证失败可能导致断开连接。请备份存档，在新测试世界验证。

## 报告问题

若仓库提供 **Security → Report a vulnerability** 入口，请私下报告。若未开放，可先在 Issues 请求私密联系方式。不要提交账号凭据、私钥、服务器地址、真实世界种子、存档或未经处理的日志。

## English

Authorized V5 clients receive the generation settings and world seed. Players control their devices. Encryption and an allowlist cannot keep this data secret from an authorized endpoint. Once disclosed, the seed cannot be recalled by rotating keys. Use a different mode if players must never learn it.

Signatures verify trusted identities. Neither signing nor obfuscation prevents manual or AI-assisted analysis, client modification or compatible server implementations. A compatible server can use its own identity. The original private keys are separate and never shipped. Keep authorization and world state on the server. Separate TLS, service and application signing keys, and rebuild both sides after a key rotation.

The one-session audit sampled 1,024 coordinates twice. The results provide no universal guarantee. Test in a fresh world with backups. Use private vulnerability reporting if available. Keep private data out of public reports.

[OWASP 授权检查指南](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html) · [OWASP 客户端逆向与防篡改说明](https://mas.owasp.org/MASVS/11-MASVS-RESILIENCE/)

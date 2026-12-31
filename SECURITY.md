# 安全与信任边界 · Security

服务端保留世界状态与最终授权决定。客户端可以读取生成所需的种子和配置。请将客户端视为由玩家控制的程序。签名可以核对构建来源，不能防止他人阅读公开代码或修改本机程序。

请为每个独立部署生成自己的服务身份，妥善保存并隔离 TLS、服务签发和构建签名三种密钥。泄露后请停止使用受影响的身份，更新密钥和信任配置，重新构建并分发配套的双端包。不要在公开问题中粘贴账号凭据、私钥、服务器地址、真实世界种子或未经处理的日志。

如果仓库提供 **Security → Report a vulnerability** 入口，请通过该入口私下报告。若入口未开放，可先在 Issues 请求私密联系方式，不要公开漏洞细节。

The server owns world state and authorization. An authorized client receives the seed and generation configuration. A valid signature establishes provenance only against a trusted identity. It cannot stop someone from modifying a local client.

Use independent TLS, service and application signing keys for each deployment. Keep secrets out of commits, builds and issues. If available, use GitHub private vulnerability reporting. Otherwise request a private contact channel without posting sensitive details.

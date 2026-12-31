# 从源码试用 ABTO · Build and run

[项目首页](../README.md) · [English overview](../README.en.md) · [性能记录](../benchmarks/README.md)

## 已有配套测试服的玩家

从[发行版](https://github.com/weidakuang/ABTO/releases/tag/v0.1.0-beta)下载 `ABTO-client-0.1.0-beta.jar`。关闭游戏，移走旧版 ABTO，把这个 JAR 放到对应 Forge 实例的 `mods/` 目录。专服使用同版的 `ABTO-server-0.1.0-beta.jar`，保留原有服务器身份。不要把两个 JAR 装到同一实例。

没有配套身份的服主请从第 1 步开始，生成自己的身份后同时构建两端，再把新客户端发给玩家。发行版不含服务器私钥。

## 1　构建检查

使用 JDK 25 和 Python 3.10 或更新版，设置 `JAVA_HOME` 并将其 `bin` 目录加入 `PATH`。以下命令在 macOS 或 Linux 的仓库根目录执行。首次构建需要从 Gradle、Forge 和 Maven 仓库获取依赖。

```sh
java -version
./gradlew verify dist
python3 benchmarks/verify.py
```

`verify` 运行核心测试并构建两个模组，`dist` 把开发 JAR 放到 `build/dist/`。全新检出时尚未配置服务器身份，联机请继续下一步。Windows 可用 `gradlew.bat verify dist` 检查编译。身份生成工具要求 POSIX 文件权限，本次验证使用 macOS 构建。

## 2　生成一套独立的测试身份

在自己管理的构建机上执行以下命令。重复构建请保留原身份。更换服务身份或 TLS 密钥后需要重新构建配套的客户端与服务端。

```sh
umask 077
mkdir -p .private
java tools/ProvisionAuthority.java .private/authority
python3 tools/development-release.py --protected
```

构建器会签名、检查模组分包和第三方声明，并对混淆后的核心代码再次运行测试。输出位于 `build/protected-development/`。这些是供开发测试的自签名构建。

| 构建机上的文件 | 用途 |
|---|---|
| `build/protected-development/ABTO-client-0.1.0-beta.jar` | 玩家实例的 `mods/` |
| `build/protected-development/ABTO-server-0.1.0-beta.jar` | 专用服务器的 `mods/` |
| `.private/development.p12` | 以安全方式复制到专服的 `config/abto/server.p12` |
| `.private/authority/authority.pk8` | 以安全方式复制到专服的 `config/abto/authority.pk8` |
| `.private/development-password.txt` | 将其中的值通过服务器的密钥管理功能注入进程变量 `ABTO_KEYSTORE_PASSWORD` |
| `.private/signing/` | 应用签名身份，仅保留在构建机 |

私钥目录设为仅服务账号可访问，密钥文件权限设为 `600`。只向玩家提供客户端 JAR。请勿上传 `.private/` 或将服务器密钥、密码、签名映射表放进模组、仓库或问题报告。

## 3　启动测试世界

双方使用 Minecraft Java 26.2 与 Forge 65.1.3。先用只装 Forge 和 ABTO 的两个独立实例测试。专服使用空白世界目录，备份并隔离已有存档。V5 不会将已有世界转换为新预设。

在专服 `server.properties` 中设置以下选项，将测试账号加入白名单，随后启动专用服务器。

```properties
level-type=abto:ordered_v5
online-mode=true
white-list=true
```

服务端加载模组前须能读取密钥，并已取得 `ABTO_KEYSTORE_PASSWORD`。用配套客户端登录。若出现身份不匹配，请检查两个 JAR 和密钥来自同一套构建。若出现生成不一致，保留脱敏后的版本、种子和区块坐标以便排查。请勿使用正式存档复现。

## 4　复测参数

`config/abto.properties` 中，客户端设置 `generation-threads=5`，专服设置 `generation-threads=4` 与 `server-generation-ceiling=4`。两端都启用 `local-generation`、`parallel-generation` 和 `density-compiler`。重启后从启动日志确认生效值。其他模组可能触发兼容性检查，关闭并行生成。

服务器仍负责存档、游戏模拟和最终授权。已获准的客户端能取得种子。可以按许可独立实现兼容服务。签名与混淆不能保证阻止逆向，原服务器身份绑定仍依赖单独保管的私钥。详见[安全说明](../SECURITY.md)与[复测方法](../benchmarks/REPRODUCE.md)。

## English quick start

The prebuilt beta client is paired with the project test server. Install only the client JAR in your Forge instance. Independent operators need to build their own pair with a new identity.

Use JDK 25 with `JAVA_HOME` set and Python 3.10 or newer. Run the two shell blocks above from the repository root on macOS or Linux. The first builds the code and checks the recorded results. The second creates a private development identity and two signed JARs for your own test network.

Install the matching client and server JARs from `build/protected-development/` on their respective sides. Copy the two server identity files to the paths in the table. Set `ABTO_KEYSTORE_PASSWORD` in the server's environment using the value from `.private/development-password.txt`. Keep the application signing key on the build host. Never publish identity files.

Start a fresh Forge 65.1.3 dedicated server for Minecraft Java 26.2 with the properties above. Allowlist the test player. Check the effective worker counts in startup logs. Authorized clients receive the world seed. Never convert an existing save just to run this test.

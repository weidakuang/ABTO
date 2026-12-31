# Build and run ABTO 0.1.2 Beta

[Overview](../README.md) · [Downloads](https://github.com/weidakuang/ABTO/releases/tag/v0.1.2-beta) · [Traffic and performance](../benchmarks/v16/README.md)

Use Minecraft Java 26.2, Forge 65.1.3 and JDK 25 on both sides. Protocol 16 requires both sides to upgrade or roll back together. Remove older ABTO JARs before installing. Back up existing saves. Use a separate, fresh V5 test world.

## Joining the project test server

Install only [ABTO-client-0.1.2-beta.jar](https://github.com/weidakuang/ABTO/releases/download/v0.1.2-beta/ABTO-client-0.1.2-beta.jar) in the Forge instance's `mods/` directory. The project server uses the [matching dedicated server JAR](https://github.com/weidakuang/ABTO/releases/download/v0.1.2-beta/ABTO-server-0.1.2-beta.jar) and its existing identity. The release does not include server private keys. Independent hosts need their own pair.

## Building an independent pair

Use Python 3.10 or newer and set `JAVA_HOME` to JDK 25 with its `bin` directory on `PATH`. The following commands run from the repository root on macOS or Linux. The first build downloads Gradle, Forge and Maven dependencies. Windows users can run `gradlew.bat verify dist` to check compilation. The identity tools expect POSIX file permissions.

```sh
./gradlew verify dist
python3 benchmarks/v16/traffic.py
python3 benchmarks/v16/verify.py
```

The development JARs in `build/dist/` are for build verification. Create a private test identity on a machine you control, then build both signed JARs. Reuse the identity for subsequent builds. When changing the service identity or TLS certificate, rebuild both sides.

```sh
umask 077
mkdir -p .private
java tools/ProvisionAuthority.java .private/authority
python3 tools/development-release.py --protected
```

The build checks the side separation, included licenses, signatures and obfuscated core tests. The generated certificates are self-signed.

| Build host | Destination |
|---|---|
| `build/protected-development/ABTO-client-0.1.2-beta.jar` | Players' Forge `mods/` directories |
| `build/protected-development/ABTO-server-0.1.2-beta.jar` | Dedicated server `mods/` directory |
| `.private/development.p12` | Securely copy to server `config/abto/server.p12` |
| `.private/authority/authority.pk8` | Securely copy to server `config/abto/authority.pk8` |
| `.private/development-password.txt` | Supply the value through the server secret manager as `ABTO_KEYSTORE_PASSWORD` |
| `.private/signing/` | Keep the application signing identity on the build host |

Restrict server key files to the service account with mode `600`. Give players only the client JAR. Keep private directories, passwords, private keys and obfuscation mappings out of repositories, support reports and release archives.

## Running a fresh V5 world

Start with just Forge and ABTO. Set the following in `server.properties` and allowlist the test player. Check that the server process can read the keys and has the password environment variable before loading the mod.

```properties
level-type=abto:ordered_v5
online-mode=true
white-list=true
```

Use a new world directory. This setting does not convert existing saves. If an identity check fails, check the JARs and server credentials against the original build. If generation differs, keep a sanitized report with versions and coordinates. Reproduce only in a disposable world.

For the benchmark worker limits set `generation-threads=5` in the client `config/abto.properties`. On the server set `generation-threads=4` and `server-generation-ceiling=4`. Enable `local-generation`, `parallel-generation` and `density-compiler` on both sides. Verify the effective worker counts in startup logs. Compatibility checks with other mods can disable parallel generation.

Authorized clients receive the seed. Signatures verify an identity and cannot prevent inspection or compatible implementations. Protect the server private keys. See [trust boundaries](../SECURITY.md) and [benchmark conditions](../benchmarks/v16/README.md).

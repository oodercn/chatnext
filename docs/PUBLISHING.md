# chatnext 发布到 Maven Central 指南

本文说明如何把 `net.ooder:chatnext` 发布到 Maven Central（Sonatype Central Portal）。

## 1. 前置条件

| 项 | 要求 |
|---|---|
| JDK | 25 |
| Maven | 3.9+ |
| 本地仓库 | `D:\maven\.m2`（本机约定） |
| Sonatype 账号 | 已在 Central Portal 验证 `net.ooder` 命名空间 |
| 凭据 | `~/.m2/settings.xml` 中存在 `server id = central`（用户名 + Token） |
| GPG | 本地存在受信任的签名密钥，且能取到口令 |
| 仓库 | 工作区干净，版本号未被占用 |

`pom.xml` 已包含：

- `developers`、`scm`、`licenses`
- `distributionManagement` → `https://central.sonatype.com/api/v1/publisher/deployments/upload/`
- `maven-source-plugin`、`maven-javadoc-plugin`
- `maven-gpg-plugin`（口令读取 `MAVEN_GPG_PASSPHRASE` 环境变量）
- `central-publishing-maven-plugin`（`publishingServerId=central`、`tokenAuth=true`、`autoPublish=false`）

## 2. 准备 GPG 口令

口令只放在当前终端环境变量中，不写入仓库、不写入 `settings.xml`。

PowerShell：

```powershell
$env:MAVEN_GPG_PASSPHRASE = '你的 GPG 口令'
```

Bash：

```bash
export MAVEN_GPG_PASSPHRASE='你的 GPG 口令'
```

确认密钥可用：

```powershell
gpg --list-secret-keys --keyid-format LONG
```

## 3. 执行发布

```powershell
$env:JAVA_HOME = 'E:\jdk-25.0.4.1+1'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
mvn -Dmaven.repo.local=D:\maven\.m2 -DskipTests deploy
```

说明：

- `deploy` 会依次执行 `package → sources → javadoc → gpg sign → central upload`。
- 发布前请停止本机正在运行的 `chatnext-5.0.0.jar`，否则 Windows 会锁定 jar，`spring-boot:repackage` 报 `Unable to rename ... .original`。
- 默认 `autoPublish=false`：上传后进入 Central Portal 的 Deployments，状态为 `VALIDATED`，需要人工点击 **Publish** 才会进入 `repo1.maven.org`。
- 如需自动发布，追加 `-DautoPublish=true`。

## 4. 验证发布结果

构件路径：

```text
https://repo1.maven.org/maven2/net/ooder/chatnext/5.0.0/
```

应能看到：

```text
chatnext-5.0.0.jar
chatnext-5.0.0.jar.asc
chatnext-5.0.0-sources.jar
chatnext-5.0.0-javadoc.jar
chatnext-5.0.0.pom
```

Central Portal：

```text
https://central.sonatype.com/publishing/deployments
```

## 5. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| `Unable to rename ... .original` | 本机进程占用 jar | 停止 `java -jar chatnext-5.0.0.jar` 后重试 |
| `gpg: signing failed: No passphrase given` | 未设置 `MAVEN_GPG_PASSPHRASE` | 设置环境变量后重跑，或改用交互式签名 |
| `401 Unauthorized` | `central` 凭据缺失/过期 | 更新 `settings.xml` 中的 Token |
| `Namespace not registered` | `net.ooder` 未验证 | 在 Central Portal 完成命名空间验证 |
| 构件已存在 | 5.0.0 已发布 | 提升版本号，已发布版本不可覆盖 |

## 6. 版本策略

- 已发布版本不可修改，修复请发布 `5.0.1`。
- 快照版本发布到同一 endpoint 时会被 Central 拒绝，MVP 只发正式版。

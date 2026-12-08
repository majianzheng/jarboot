# Jarboot 开发调试指南（VSCode）

## 前置构建（改代码后需要）

```powershell
# server + 依赖（跳过测试快速打包）
mvn -q -pl jarboot-server -am package -Dmaven.test.skip=true

# CLI 工具（调试 client-cli / daemon 需要）
mvn -q -pl tools -am package -Dmaven.test.skip=true
```

VSCode 的 Java 扩展会自动编译源码；`1. Debug jarboot-server` 用的是 `jarboot-server/target/jarboot-server.jar`
（Spring Boot PropertiesLauncher），所以**改了 server 代码后必须重新 package**，再启动调试。
CLI/daemon 配置直接跑 `target/classes`，由 VSCode 自动构建，无需手动打包。

## 调试配置说明（.vscode/launch.json）

| 配置 | 用途 | 说明 |
|---|---|---|
| 1. Debug jarboot-server | 调试服务端（HTTP 9899、MCP `/mcp`、WebSocket、集群） | 以 `JarBootServerApplication` 启动，`JARBOOT_HOME` 指向 `components-dev-home`（首次需从发布包拷贝 `conf/`、`components/`、`bin/`、`fe/`，或直接解压 `packaging/target/jarboot-bin.zip`） |
| 2/3. Debug client-cli | 调试 CLI 交互模式 / 单命令 | 直接跑 `target/classes`，断点即达；配置 3 用 `--json` 输出便于程序化验证 |
| 4. Debug ServerDaemon | 调试守护进程（拉起 server 的逻辑） | `extractPort/buildServerCommand` 的单测在 `tools/src/test` |

## 调试诊断命令链路（agent 在目标进程内）

命令执行链路：`MCP /mcp` 或前端 → `LocalCommandExecutor`/`WebSocketMainServer`
→ `FuncReceivedEvent` → `AgentManager.sendCommand` → agent WebSocket
→ 目标进程内 `WsClientFactory.onMessage` → `CommandRequestSubscriber`
→ `CommandBuilder.build` → 命令 `run()` → `CoreCommandSession.appendResult/end`
→ `ResultStreamDistributor` → 回传 server。

**调试 agent 侧（jarboot-core）**：目标进程由 jarboot 启动后已内嵌 agent（同一 JVM）。
在 VSCode 中用 `Run and Debug → Java: Attach to Remote Process`，选择目标进程即可在
`jarboot-core` 源码中打断点（例如 `JvmCommand.run`）。

**调试 agent 加载过程**：给被调试的 JVM 加启动参数
`-javaagent:<path>\jarboot-agent.jar=<base64>`，
base64 内容为 `port<CR>serviceName<CR>sid<CR>userDir`（见 `SettingUtils.getAgentArgs`）。
最简单的方式：让 server 启动一个 demo-server，再 attach 上去。

## MCP 调试

服务起来后：

```powershell
# 登录取 JWT
$login = Invoke-RestMethod 'http://127.0.0.1:9899/api/jarboot/auth/login?username=jarboot&password=jarboot' -Method Post
$h = @{ Authorization = "Bearer " + $login.data.accessToken; 'Content-Type' = 'application/json' }

# 列出工具
Invoke-WebRequest http://127.0.0.1:9899/mcp -Method Post -Headers $h -Body '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'
```

MCP 代码入口：`jarboot-server/src/main/java/io/github/majianzheng/jarboot/mcp/`
（`McpController` → `JarbootMcpServer.dispatch` → `JarbootTools` → `LocalCommandExecutor`）。

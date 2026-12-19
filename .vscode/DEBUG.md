# Jarboot 开发调试指南（VSCode）

## 首次准备

```bash
# 1. 前端依赖（首次）
cd jarboot-ui2; npm install

# 2. server 调试所需 JARBOOT_HOME（生成 components-dev-home，含 conf/components/bin/fe）
python .vscode/prepare-dev-home.py

# 3. 按本机路径修改 .vscode\settings.json 里的 JDK（java.jdt.ls.java.home / runtimes）
```

然后等 VSCode Java 插件完成 Maven 导入（右下角 "Importing projects..." 消失）。

## 常见问题：`preLaunchTask "build-dev-agent" 已终止，退出代码为 1`

`build-dev-agent` 把 `DevClasspathAgent` 打成 `tools/target/jarboot-dev-agent.jar`（不依赖 Maven，
直接复用语言服务编译好的 `tools/target/classes`）。退出码 1 的常见原因：

1. **上一个调试会话还在运行**：它以 `-javaagent` 加载着 agent jar，会锁住文件。
   先点停止（或任务栏结束残留的 java 进程）再按 F5。
2. **语言服务还在导入/编译**：右下角 "Importing projects..." 未消失时 `target/classes` 可能缺失或
   含未解析的类。等它完成；必要时 `Ctrl+Shift+P → Java: Clean Java Language Server Workspace`。
3. 第一次运行会回退到 Maven 编译 `tools`（需 `mvn` 在 PATH、`JAVA_HOME` 已设）。

## 常见问题：`The project 'xxx' is not a valid java project`

原因与处理（按顺序排查）：
1. Java 语言服务还没导入完——等右下角进度消失再按 F5。
2. 语言服务 JDK < 17（项目 `maven.compiler.release=17`）——在 `settings.json` 把
   `java.jdt.ls.java.home` 指到 JDK 17+（本仓库已预置，按实际路径改）。
3. 仍失败：`Ctrl+Shift+P → Java: Clean Java Language Server Workspace → Restart and delete`。

## 注意：构建目标与构建 JDK

`pom.xml` 里 `<release>${java.version}</release>` 实际**不会**按 `java.version` 生效——
`java.version` 与 JVM 系统属性同名，Maven 优先取系统属性（如 `25.0.5.1`），不是合法 release 值被忽略，
因此**字节码版本 = 构建 JDK 的版本**。Spring Boot 2.7 的 ASM 读不了 JDK 25 字节码
（报 `Unsupported class file major version 69`），所以**调试 server 请用 JDK 17~21 构建**，
或在 IDE 里把项目 JDK 设为 17/21。

## 调试配置说明（.vscode/launch.json）

| 配置 | 用途 | 说明 |
|---|---|---|
| 1. Debug jarboot-server | 调试服务端（HTTP 9899、MCP `/mcp`、WebSocket、集群） | **直接跑 `target/classes` + Maven 依赖，无需先 package**；`JARBOOT_HOME` 指向 `components-dev-home` |
| 2/3. Debug client-cli | 调试 CLI 交互模式 / 单命令 | 同上，断点即达；配置 3 用 `--json` 输出便于程序化验证 |
| 4. Debug ServerDaemon | 调试守护进程（拉起 server 的逻辑） | 单测在 `tools/src/test` |
| 5. Frontend: vite dev | 启动前端开发服务器（jarboot-ui2） | 等价于在 `jarboot-ui2` 下 `npm run dev` |
| 6. Frontend: Chrome debug | Chrome 调试前端页面 | 打开 `http://localhost:5173/jarboot/`（端口以 vite 输出为准），`.vue/.ts` 断点直达源码 |
| 7. Frontend: Chrome attach | 附加到已运行的 Chrome | 需 Chrome 以 `--remote-debugging-port=9222` 启动 |
| **Full Stack (compound)** | 一键起 server + vite + Chrome | `stopAll: true`，停止时三者一起退出 |

## 前端调试要点

- **HTTP API**：vite 把 `/api`、`/jarboot/plugins`、`/jarboot/preferences` 代理到 `http://localhost:9899`（见 `jarboot-ui2/vite.config.ts`）。
- **WebSocket**：dev 模式直连 `ws://<hostname>:9899/jarboot/main/service/ws`（见 `src/common/WsManager.ts`），不走 vite 代理——所以**前端调试前必须先启动 server**（配置 1 或 compound）。
- **访问路径**：vite `base` 是 `/jarboot/`，本地入口为 `http://localhost:5173/jarboot/`。
- **单测**：`jarboot-ui2` 下 `npm run test:unit`（vitest）。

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

```python
import json
import urllib.request

# 登录取 JWT
login = urllib.request.urlopen(urllib.request.Request(
    "http://127.0.0.1:9899/api/jarboot/auth/login?username=jarboot&password=jarboot", method="POST"))
token = json.load(login)["data"]["accessToken"]

# 列出工具
req = urllib.request.Request(
    "http://127.0.0.1:9899/mcp",
    data=json.dumps({"jsonrpc": "2.0", "id": 1, "method": "tools/list"}).encode(),
    headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
    method="POST",
)
print(urllib.request.urlopen(req).read().decode())
```

MCP 代码入口：`jarboot-server/src/main/java/io/github/majianzheng/jarboot/mcp/`
（`McpController` → `JarbootMcpServer.dispatch` → `JarbootTools` → `LocalCommandExecutor`）。

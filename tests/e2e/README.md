# tests/e2e

端到端回归脚本（真实浏览器输入）。

## mobile/ — 移动端触控回归（iPhone UA + CDP 触摸事件）

针对 **打包后的** JarBoot 服务（默认 `http://localhost:9894`，登录 `jarboot/jarboot`）跑一遍移动端控制台（`/jarboot/m/#/`）的业务流程：
用 headless Edge + iPhone UA（390×844，DPR 3）通过 `Input.dispatchTouchEvent` 做真实点按/长按，`Input.insertText` 输入；API 只用于准备数据和校验结果。

| 脚本 | 流程 |
| --- | --- |
| `01-entry-auth.mjs` | 入口与鉴权：`/jarboot/` → `/jarboot/m/`、未登录跳登录、错误密码、触控登录、退出、刷新保持会话、iPad UA |
| `02-services.mjs` | 服务首页：问候/健康卡、4 个快捷入口、服务/JVM 分段、启动/停止/重启、停止后立刻启动竞态、长按操作面板、编辑配置、导出 zip、新增/非法名/删除、导入 zip |
| `03-console.mjs` | 控制台：启动、日志输出、快捷命令（面板/help/jvm/dashboard）、命令输入与发送、中断、停止 |
| `04-terminal.mjs` | 终端：`echo` 回显、Ctrl+C / 方向键 |
| `05-files.mjs` | 文件：浏览、预览、编辑保存、新建文件夹/文件、上传、重命名、下载、删除、非法名称 |
| `06-monitor.mjs` | 资源监控：实时卡片、历史图表 30m/1h/6h、自动刷新开关与间隔 |
| `07-plugins.mjs` | 插件：列表、ai-chat-plugin 移动版对话/会话/设置协议、mcp-plugin 与 develop-help-plugin 兼容页、重命名、停用/启用 |
| `08-mine.mjs` | 我的 / 设置 / 关于：修改密码（改后改回 `jarboot`）、角色 CRUD、信任主机、版本与检查更新、退出登录 |
| `09-visual.mjs` | 视觉：各页无横向滚动、tabbar 不遮挡发送按钮、暗色模式切换与持久化 |

### 运行

```bash
# 前置：打包服务已启动在 9894（或设置 JB_BASE），Edge 位于默认安装路径
cd D:/develop/jarboot
node tests/e2e/mobile/run-all.mjs            # 全部流程，顺序执行（约 15–25 分钟）
node tests/e2e/mobile/run-all.mjs 02 05      # 只跑某些流程
node tests/e2e/mobile/02-services.mjs        # 单个流程
```

环境变量：`JB_BASE`（服务地址，默认 `http://localhost:9894`）、`JB_OUT`（输出目录，默认 `D:/develop/jarboot-packtest/bizmobile/logs/e2e-mobile`）、`JB_CDP_PORT`（默认 9692，只清理自己端口上的残留 headless Edge）。

每个流程打印 `PASS <flow>/<step>: 证据` / `FAIL <flow>/<step>: 原因`（失败时附当前路由、弹层、页面文本、截图），末尾汇总 `#### <flow>: PASS=n FAIL=m`。
输出目录中有 `<flow>-NN-*.png` 截图、`<flow>.json`（结果、控制台错误、网络 ≥400、WS 帧）与 `downloads/`（导出/下载文件）。

### 注意

- 修改密码流程会把密码改成 `Jarboot#e2e` 再改回 `jarboot`；若中途失败，用 API 或 PC 端把密码改回。
- 02/05/07 会创建并删除 `e2e-m-svc`、`e2e-*` 文件、`ROLE_E2EM`、`10.0.0.123` 等临时数据，重命名/停用会把状态还原。
- 机器负载高时 JVM 启动需要 12–15 s，相关步骤超时设为 40 s。

## pc/ — PC 端回归

针对打包后的 PC 控制台（默认 `http://localhost:9895`，可用 `BASE`/`OUT`/`CDP_PORT` 覆盖），用 headless Edge + CDP 真实鼠标/键盘事件回放业务流程。

```bash
cd D:/develop/jarboot
node tests/e2e/pc/run-all.mjs          # 顺序运行全部已实现流程
node tests/e2e/pc/run-all.mjs 04       # 只跑某些流程
node tests/e2e/pc/04-files.mjs         # 单个流程
```

| 脚本 | 流程 |
| --- | --- |
| `01-auth.mjs` | 登录页、错误密码、Cookie（HttpOnly/SameSite）、刷新保持、退出 |
| `02-services.mjs` | 服务启停/重启/导入导出/新增编辑、命令换行处理、非法服务名 |
| `03-jvm.mjs` | JVM 列表、Attach、控制台 `thread`、jvm/dashboard |
| `04-files.mjs` | 文件浏览、CM6 编辑器打开/编辑/保存、全屏、上传、下载、重命名/删除 |
| `05-terminal.mjs` | 终端创建、`echo` 回显 |
| `06-monitor.mjs` | 监控卡片、历史范围切换、自动刷新 |
| `07-plugins.mjs` | 插件列表/详情/重命名/停用启用/上传校验、各插件页面、AI 真实回复（需配置模型） |
| `08-settings.mjs` | 偏好/系统/角色/用户/权限/OpenAPI/白名单/审计页面渲染与角色/Token/白名单 CRUD |
| `09-upgrade.mjs` | 升级/帮助弹窗、检查更新 API、重新检查、帮助弹窗版本与运行时信息 |

每个流程写 `<flow>.json` 并把结果行追加到 `results.jsonl`，截图在 `OUT` 目录。AI 真实回复需要先用提供的 Key/URL/模型配置自定义 Provider（测试时用脚本写入配置）。


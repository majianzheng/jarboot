# ai-chat-plugin

Jarboot **AI 对话**插件：在控制台新增一个「AI」主菜单，提供可配置接入任意 **OpenAI 兼容**模型的对话界面，内置常用工具，并支持多会话与上下文压缩。

> 前端参照 `hx_soft_platform` 的 AI 对话界面，后端 Agent 参照 `hx-agent` 的 ReAct + 上下文压缩实现。

## 功能

### 界面（参照参考项目）
- **会话侧栏**：新建会话、按今天/昨天/更早分组、会话标题与消息数、删除会话、可折叠侧栏。
- **欢迎页**：渐变 AI 图标 + 欢迎语 + 建议提示词（点击直接发送）。
- **消息流**：用户消息（渐变气泡、右对齐）；助手消息（AI 头像、Markdown 正文、复制/用量/耗时）。
- **思考折叠框**：展示模型思考过程，流式时展开并显示「思考中」，完成后折叠并显示「已思考 N 秒」。
- **工具调用面板**（参照 `ToolCallPanel.vue`）：工具图标 + 中文名 + 参数摘要 + 状态（执行中/成功/失败）+ 可展开的参数与结果。
- **Markdown 渲染**：标题、列表、表格、引用、链接、行内代码、带语言与复制按钮的代码块。
- **模型选择器**：顶部胶囊按钮，按提供方分组快速切换当前模型。

### 模型配置（参照参考项目「模型」页）
- **官方提供方预设**：DeepSeek、智谱 GLM、通义千问、Kimi Moonshot、豆包；只需填写 API Key，模型列表由其 `/models` 接口自动获取，没有手工维护的模型目录。自建网关（内网 vLLM / one-api 等）用「自定义提供方」添加，不内置。
- **自定义提供方**：显示名称 / API 地址 / API Key；**模型由用户自己填写**（提供方不一定有 `/models` 接口），可添加多个，也可点「从 /models 导入」自动补齐。
- **高级设置 → API 协议**：`OpenAI 兼容（Chat Completions）`（默认）、`OpenAI Responses`（`/responses`）、`Anthropic Messages`（`/messages`），按提供方实际支持的接口选择。
- **每个模型单独配置参数**（模型卡片）：模型 ID、显示名、上下文窗口（支持 `300K` / `1M` 写法）、最大输出 token 数、输入类型（文本 / 图片）、推理等级（开关 + 档位 → API 参数值，可增删档位）。
  - 推理等级按协议落到请求里：Chat Completions 为 `reasoning_effort`，Responses 为 `reasoning.effort`，Anthropic 为 `thinking.budget_tokens`；参数值填 JSON 对象时直接合并进请求体（如 GLM 的 `{"thinking":{"type":"disabled"}}`）。
  - 启用了推理等级的模型，在对话输入框的模型胶囊旁多一个「推理 xx」胶囊，按档位切换，下一次回答生效。
- 官方提供方的模型也可展开卡片覆盖参数（上下文窗口 / 最大输出 / 输入类型 / 推理等级），只保存改过的模型。
- **当前选用模型**：跨提供方统一选择（按提供方分组的下拉，与对话输入框左下角的模型胶囊一致）。
- **对话参数**（全局）：最大生成 Token（仍受模型自身输出上限约束）、工具最大轮次、系统提示词。
- **工具开关**：列出全部可用工具（名称 / 说明 / 工具 ID），每个工具独立开关，支持全部开启 / 关闭；关闭的工具不会下发给模型，也无法被调用
- 模型级配置（上下文窗口 / 最大生成 Token / 分词算法 / 视觉 / 单次图片上限）配置在**每个模型**上，不在全局设置里重复配置

### 上下文压缩（参照 `contextWindow.ts` + `runner.ts` 轮末压缩）
- **token 估算**：CJK 约 1 token/字，其它约 4 字符/token。
- **窗口规划**：预算 = 上下文窗口 × 阈值（默认 0.8）；固定开销 = system + 工具 schema + 当前消息；从最新往旧保留，保底 8 条；窗口起点对齐到 user 消息。
- **滚动摘要**：被挤出的早期对话连同旧摘要一起，用 LLM 生成 200~500 字中文摘要，插回 system 的「【此前对话摘要】」，实现压缩后仍记得早期结论；生成失败自动退化为滑动窗口。
- **压缩提示**：前端插入「已压缩 N 条历史消息」分隔条，侧栏会话显示「压缩」标记。
- **工具结果截断**：单条工具输出超过 8000 字符时截断，避免撑爆上下文。
- 上下文压缩**始终启用**，阈值使用内部默认值（窗口的 80%），不对外暴露配置；分词算法默认按 DeepSeek 分词

### 常用工具（模型可调用）
- `get_current_time`：获取当前时间。
- `web_search`：联网搜索（Bing 优先，百度兜底）。
- `list_services` / `get_service`：查询 Jarboot 管理的服务。
- `start_service` / `stop_service` / `restart_service`：启动 / 停止 / 重启服务。

### 多会话
- 会话持久化在 `${JARBOOT_HOME}/data/ai-chat/sessions/<sessionId>.json`（含标题、消息、滚动摘要）。
- 支持会话列表、新建、重命名、删除、历史消息恢复。

## 接入的模型

按提供方选择的 **API 协议**接入三种接口：OpenAI Chat Completions（`/chat/completions`）、OpenAI Responses（`/responses`）、Anthropic Messages（`/messages`），例如：

- 任意自建网关（如 vLLM / one-api / 内网 LLM 网关）：添加「自定义提供方」填入地址与 Key 即可
- `https://api.deepseek.com/v1`、`https://open.bigmodel.cn/api/paas/v4`
- vLLM / Ollama / Qwen / Moonshot / 豆包 等

## 后端接口

| 方法 | 路径 | 说明 |
| ---- | ---- | ---- |
| GET | `/api/jarboot/plugin-ai/config` | 获取模型配置（已合并内置提供方） |
| GET | `/api/jarboot/plugin-ai/tools` | 全部可用工具清单（名称/显示名/说明），供设置页逐个展示开关 |
| PUT | `/api/jarboot/plugin-ai/config` | 保存模型配置 |
| POST | `/api/jarboot/plugin-ai/models` | 从提供方拉取可用模型列表 |
| GET | `/api/jarboot/plugin-ai/sessions` | 会话列表 |
| POST | `/api/jarboot/plugin-ai/sessions` | 新建会话 |
| GET | `/api/jarboot/plugin-ai/sessions/{id}` | 获取会话（含消息与摘要） |
| PUT | `/api/jarboot/plugin-ai/sessions/{id}/title` | 重命名会话 |
| DELETE | `/api/jarboot/plugin-ai/sessions/{id}` | 删除会话 |
| POST | `/api/jarboot/plugin-ai/chat` | 对话（NDJSON 流式返回） |

流式事件：`session` / `message_start` / `reasoning_delta` / `text_delta` / `tool_call` / `tool_result` / `compaction` / `usage` / `message_end` / `error`。

所有接口与 Server 同源，浏览器自动携带 JWT Cookie（`jt_token`）鉴权。

## 前端（随插件发布，运行期加载，不使用 iframe）

对话界面的源码在本插件的 `frontend/` 目录（Vue 3 SFC），**不打进控制台包**：

```
plugins/ai-chat-plugin/
├── frontend/src/                 # 页面源码（ai-chat.vue + components/ + api/ + sdk.ts + index.ts）
└── src/main/resources/page/      # 构建产物（随 jar 发布，已提交）
    ├── index.js                  # IIFE 包：window.JarbootPlugin = { default: 页面组件 }
    ├── index.css                 # 页面样式（含 scoped）
    ├── icon.svg / i18n/*.json    # 菜单图标与菜单名
```

- 构建命令（在 `jarboot-ui2` 下执行）：`npm run build:plugin-ai`（配置见 `jarboot-ui2/vite.ai-plugin.config.ts`）。
  必须用控制台同一套工具链编译：产物把 `vue` 设为 external 并映射到 `window.Jarboot.vue`，
  与控制台共享同一份 Vue / Router / Element Plus / Request 实例（SDK 见 `jarboot-ui2/src/common/plugin-sdk.ts`）。
- 运行方式：控制台点击「AI」菜单时在运行期加载 `fe/ai-chat-plugin/index.js` 并渲染，样式挂 `index.css`；
  卸载插件后 `fe/ai-chat-plugin/` 随之删除，菜单与页面一起消失（`menu.new=AI`、`menu.keepAlive=true` 见 `jarboot-plugin.properties`）。
- 改完前端后需重新执行构建并重新打 jar（`mvn -pl plugins/ai-chat-plugin -DskipTests package`）。

## 构建与部署

```bash
# 1) 前端（frontend/ → src/main/resources/page/index.js|css）
cd jarboot-ui2 && npm run build:plugin-ai
# 2) 后端 + 资源一起打 jar
mvn -pl plugins/ai-chat-plugin -am package -DskipTests
```

产物为 `plugins/ai-chat-plugin/target/ai-chat-plugin.jar`，将其放到 `${JARBOOT_HOME}/plugins/server/` 下，重启 Jarboot Server 即可。生产打包已在 `packaging` 的 `assembly.xml` 中登记。

## 插件页面约定

- 页面入口：插件 jar 内 `page/index.js`（由控制台运行期加载，不使用 iframe）；样式 `page/index.css`。
- 主题：直接用控制台 `--jb-*` 变量；国际化：菜单名取 `page/i18n/<locale>.json` 的 `name` 字段。
- 菜单：`META-INF/jarboot-plugin.properties` 里声明 `menu.new=AI` 创建「AI」主菜单，`menu.keepAlive=true` 让页面被控制台缓存（切走再回来不丢会话/流式状态）。

## 数据路径

- 模型配置：`${JARBOOT_HOME}/data/ai-chat/ai-config.json`
- 会话与摘要：`${JARBOOT_HOME}/data/ai-chat/sessions/<sessionId>.json`

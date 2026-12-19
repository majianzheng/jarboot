# JarBoot 移动端控制台设计（实施版 v2）

> 状态：已实现并完成本地验证（2026-12-16，含文件管理写操作与 iPadOS 桌面模式 UA 兜底）。本文档记录最终落地的架构；早期草案中的 `MobileRedirectFilter`、UnoCSS、`RESERVED_DIRS += "m"`、ECharts 均未采用，已按实际实现修正。

## 1. 目标与范围

- PC 端（`jarboot-ui2`，Element Plus）保持不变；新增**独立**移动端工程 `jarboot-mobile`（Vue 3 + Vant 4 + Vite）。
- 服务端按 `User-Agent` 自动识别手机 / Pad，访问 `/jarboot/` 时 302 到 `/jarboot/m/`；PC 仍进入 `/jarboot/index.html`。iPadOS 13+ Safari 的桌面模式 UA 由 PC 入口页的触屏探测兜底转入移动版。不提供手动切换电脑版/移动版（已按需求移除）。
- 移动端不是把 PC 页面缩小，而是独立入口、独立依赖、独立交互（底部 Tab、触摸友好的按钮/键盘栏/安全区）。
- 插件页：有移动端产物的插件在手机端显示「移动版」入口并加载；没有的标注「仅电脑版」。

## 2. 总体架构

```
浏览器 ──► UiEntryFilter (jarboot-server, 最靠近入口)
             │ GET /jarboot, /jarboot/, /jarboot/index.html
             ├─ 偏好 Cookie jb_ui=m 或（无偏好且 UA 为手机/Pad）──► 302 /jarboot/m/
             └─ 其他 ─────────────────────────────────────────────► PC 静态 /jarboot/index.html
          移动端静态资源：${JARBOOT_HOME}/fe/jarboot/m/**   （jarboot-mobile/dist）
          插件移动页：    ${JARBOOT_HOME}/fe/<plugin>/mobile/index.js （由插件 jar page/mobile/ 解压）
```

**iPadOS 兜底链路**（iPadOS 13+ Safari 默认发送 Macintosh 桌面 UA，服务端无法从 UA 区分）：

```
iPad 访问 /jarboot/ → UiEntryFilter 视为 PC → 302 /jarboot/index.html
  PC 入口内联脚本：Macintosh UA && navigator.maxTouchPoints > 1 && 未显式选择 jb_ui=pc
    → location.replace('ui/switch?to=m')（相对地址，兼容 contextPath）
    → UiEntryFilter 写 jb_ui=m 并 302 到 /jarboot/m/
```

三条构建产物链互相独立：

| 产物 | 源码 | 构建 | 安装位置 |
| ---- | ---- | ---- | -------- |
| PC 控制台 | `jarboot-ui2` | `npm run build`（packaging profile `prod` 自动执行） | `fe/jarboot/` |
| 移动端控制台 | `jarboot-mobile` | `npm run build`（packaging 中 `jarboot-mobile-init` / `compile-jarboot-mobile`） | `fe/jarboot/m/` |
| ai-chat-plugin 前端 | `plugins/ai-chat-plugin/frontend/src` | `jarboot-ui2` 下 `npm run build:plugin-ai` 与 `npm run build:plugin-ai-mobile` | 插件 jar `page/index.js` 与 `page/mobile/index.js` |

## 3. 服务端设计（jarboot-server）

### 3.1 DeviceDetector（`config/DeviceDetector.java`）

`public static String detect(String ua)` → `"pc" | "phone" | "tablet"`；`isMobileDevice(ua)` 为 phone/tablet。

| 环境 | 判定 |
| ---- | ---- |
| `iPad` / `iPod` | tablet / phone |
| `Android` / `HarmonyOS` / `OpenHarmony` / `ArkWeb` 且不含 `Mobile` | tablet（Pad） |
| `Android` + `Mobile`、`iPhone`、`Windows Phone` 等 | phone |
| 其他平板特征 / 含 `Mobile` | tablet / phone |
| 空 UA | pc（保守，不误伤 PC/爬虫） |

iPadOS：服务端仍将桌面模式 UA 视为 PC，改由 `jarboot-ui2/index.html` 内的轻量内联脚本闭环：`/Macintosh/i.test(navigator.userAgent) && navigator.maxTouchPoints > 1` 且 `document.cookie` 中没有 `jb_ui=pc` 时，跳转到相对地址 `ui/switch?to=m`；服务端写 `jb_ui=m` 后 302 到 `/jarboot/m/`。脚本放在 `<head>` 内、在 PC 应用启动前执行，用户不会看到 PC 页面闪现。真实 Mac（无多点触控）保持 PC；在移动端「我的 → 切换到电脑版」写入 `jb_ui=pc` 后 iPad 也不会被再次带回移动版，直到用户主动切回移动版或清除 Cookie。移动端 `common/device.ts` 同样结合 `maxTouchPoints` 识别平板以启用宽屏布局。

### 3.2 UiEntryFilter（`config/UiEntryFilter.java`）

- `OncePerRequestFilter`，`@Order(SecurityProperties.DEFAULT_FILTER_ORDER - 10)`：在安全过滤链之前完成入口分流；只处理 GET 与三个入口路径（去掉 contextPath 后精确匹配），不影响 REST、WS、静态资源。
- `useMobile` 优先级：Cookie `jb_ui` = `m` → 移动；= `pc` → PC；无/非法 → UA 识别。移动分支响应 `Cache-Control: no-store` 并 302 到 `ctx + /jarboot/m/`。
- 手动切换：`GET /jarboot/ui/switch?to=m|mobile|h5` → 移动；其他（含 `pc`）→ PC。写 Cookie `jb_ui`（Path `/`，30 天，非 HttpOnly：PC 入口内联脚本需要读取显式的 `jb_ui=pc` 偏好）后 302 回入口；切换响应 `Cache-Control: no-store`。
- 放在 Filter 而不是 Controller：PC `/jarboot/index.html` 仍由静态资源 Handler 提供，避免 Controller forward 再次命中入口造成循环/额外放行。
- `PluginPageInstaller.RESERVED_DIRS` **不需要**增加 `m`：它是插件目录保留名，而 `m/` 位于内置 `fe/jarboot/` 目录下，不在插件包命名空间内。

### 3.3 插件移动页声明

- `PluginMetaReader` 额外探测 jar 内 `page/mobile/index.js`（常量 `MOBILE_PAGE_ENTRY`），写入 `PluginMeta.hasMobilePage`。
- `PluginInfo` / `PluginDetail` 暴露 `hasMobilePage`，`PluginsServiceImpl` 在列表、详情与安装/升级刷新时维护；`PluginPageInstaller` 将整个 `page/`（含 `mobile/`）解压到 `fe/<plugin>/`。
- 未改 `JarbootAuthConfig`：`/jarboot/m/**` 是静态 html/js/css，本就在放行范围内；业务接口仍走原有 Cookie 鉴权。

## 4. 移动端控制台（jarboot-mobile）

### 4.1 技术选型

| 关注点 | 选型 | 说明 |
| ------ | ---- | ---- |
| 框架 | Vue 3.5 `<script setup>` + TypeScript | 与 PC 版本线一致 |
| 构建 | Vite 8，`base: '/jarboot/m/'` | 开发端口 5174，`/api` 代理 → 9899 |
| 组件库 | Vant 4 + `unplugin-vue-components` + `@vant/auto-import-resolver` | 模板按需自动引入；`main.ts` 全局引入一次 `vant/lib/index.css`，resolver 设置 `importStyle: false`，避免重复样式后加载覆盖 `.van-toast` 等基类外观 |
| 状态 | Pinia（`app`：主题/WS 状态；`user`；`services`） | 移动端自建 store，不复用 PC 的 Element Plus 状态 |
| 路由 | vue-router 5 hash 模式 + 登录守卫 | 守卫先探测 `getCurrentUser`，未登录带 `redirect` 去登录 |
| 终端 | `@xterm/xterm` + `@xterm/addon-fit` | 用于实时控制台与 Web 终端 |
| 国际化 | vue-i18n（zh-CN / en-US） | 可在「我的」切换 |
| 请求 | axios，`withCredentials` 同源 Cookie `jt_token` | 统一解包 `{code, data, msg}`，401 回登录 |
| 实时 | 原生 WebSocket（`common/ws.ts`） | 与 PC 相同协议：`sid\r<event>\r<body>`，请求 JSON `{host,service,sid,body,func,cols,rows}` |

未使用 UnoCSS / ECharts：样式为 `styles/index.css` 中的 CSS 变量主题；监控用 Vant Progress 等轻量可视化，减少移动端包体和首屏开销。

### 4.2 目录结构

```
jarboot-mobile/
  index.html  vite.config.ts  tsconfig.json  package.json
  src/
    main.ts  App.vue  i18n.ts  styles/index.css  types/index.ts
    api/        request.ts  auth.ts  services.ts  files.ts
    common/     ws.ts  status.ts  device.ts  plugin-sdk.ts
    stores/     app.ts  user.ts  services.ts
    router/     index.ts
    locales/    zh-CN.ts  en-US.ts
    components/ AppTabbar.vue  ConsolePanel.vue  ServiceCard.vue  StatusTag.vue
    views/      Login.vue  Services.vue  Console.vue  Terminal.vue  Files.vue
                Monitor.vue  Plugins.vue  PluginPage.vue  Mine.vue
```

### 4.3 页面与交互

| 路由 | 页面 | 能力 |
| ---- | ---- | ---- |
| `/login` | 登录 | 账号密码登录，成功后按 `redirect` 返回 |
| `/services` | 服务（首页 Tab） | 扁平化服务树、状态标签、启动/停止/重启；顶部快捷入口到资源监控、文件、终端；支持批量操作全部服务 |
| `/console/:sid` | 实时控制台 | 进入发 `ACTIVE_WINDOW` 订阅，离开 `CLOSE_WINDOW`；xterm 回放/实时输出，命令输入、快捷状态/仪表盘命令 |
| `/terminal/:sid?` | Web 终端 | xterm + FitAddon，移动端快捷键栏（Esc/Tab/Ctrl+C/方向键），断线重连；连接本机终端 WS |
| `/files` | 文件 | 目录浏览/面包屑/主机切换；文本预览（超 400KB 仅截断展示）与下载；上传（多文件串行、进度浮层）、新建文件夹、新建文本、重命名、删除（二次确认，目录递归）、文本编辑（整文件读取/覆盖保存）。条目「⋯」菜单含打开/预览/编辑/下载/重命名/删除，右上角「+」为上传/新建入口 |
| `/monitor` | 资源监控 | CPU 用户/系统/空闲圆环、物理内存与 JVM 堆进度、各磁盘占用、JVM 运行信息 |
| `/plugins` | 插件（Tab） | 列出插件；`hasMobilePage` 显示「移动版」入口，其余标注「仅电脑版」 |
| `/plugins/page/:dir` | 插件移动页宿主 | 注入 `window.JarbootMobile` SDK 后按需加载 `/<dir>/mobile/index.js`&CSS，从注册表取组件渲染；404/加载失败可重试 |
| `/mine` | 我的（Tab） | 用户信息、当前设备类型、浅色/深色主题、语言、切换到电脑版、退出登录 |

底部 Tab：`服务 / 插件 / 我的`；文件、监控、终端从服务页顶部工具入口进入，二级页带返回与刷新。平板宽屏时局部布局自适应。

移动端文件管理接口（均在 `/api/jarboot/file-manager` 下，除下载/删除外为 `multipart/form-data`）：

- 列表 `POST /list`（`baseDir`、`withRoot=false`）、文本读取 `POST /file/text`、下载 `POST /file/download` 与原 PC 一致。
- 上传 `POST /file`（`path` 必传，根目录可为空字符串 + `file`）；页面不设上传超时，按 `onUploadProgress` 显示进度，服务端落盘成功后才显示 100% 并刷新列表。
- 新建目录 `POST /directory`（`path`）、新建空文本 `POST /text/create`（`path` + `content`）、覆盖保存 `POST /text`（`path` + `content`）。空 `content` 必须显式 append，前端的 `fields()` 会过滤空值，不能复用它处理保存字段。
- 重命名 `POST /file/rename`（`path` + 新名称 `newName`）；仅同目录改名。新增 `FileService.renameFile(String file, String newName)` 与 `FileServiceImpl` 实现：去除名称首尾空白；拒绝空名、`.`/`..`、结尾点号、控制字符及 `< > : " / \ | ? *`；拒绝根目录、工作区外路径、不存在源；目标已存在时拒绝（Windows 仅大小写变化的同一路径除外）；文件或文件夹均可改名，`Files.move` 成功返回新路径。校验错误抛出 `JarbootException`，接口返回 `{code:-9999,msg}`；集群模式经 `ClusterClient.renameFile` 代理到目标节点 inner `/file/rename`。
- 删除 `DELETE /file/delete?path=...`（目录递归，前端统一二次确认）。
- 文件写操作请求带 `silent`，由 `Files.vue` 统一提示/面板内联展示，避免全局错误 Toast 与局部错误重复。

### 4.4 移动端插件 SDK 与加载协议

`common/plugin-sdk.ts` 在控制台启动时安装 `window.JarbootMobile`：

```
{ vue, vant, router:{useRoute,useRouter}, request:{get,post,put,del},
  stores:{useAppStore,useUserStore}, i18n, registerPlugin(dir, component) }
```

- 插件工程用独立 Vite lib 构建（`jarboot-ui2/vite.ai-mobile.config.ts`，`npm run build:plugin-ai-mobile`）：Vue/Vant 设为 external 映射到 `JarbootMobile.vue` / `JarbootMobile.vant`，确保与宿主共享同一个 Vue 实例和 Vant 组件。
- 产物是 IIFE：`window.JarbootMobilePlugin`，写入插件 `src/main/resources/page/mobile/index.js`（及 `index.css`），随插件 jar 分发。
- 入口调用 `sdk.registerPlugin('<插件目录名>', Component)`；宿主 `PluginPage.vue` 读取插件 `hasMobilePage`，动态加载 `/<dir>/mobile/index.js`，由目录名取组件渲染。
- 当前落地插件：`ai-chat-plugin`（`frontend/src/mobile/`：`ai-chat-mobile.vue` 对话界面、`MarkdownView.vue` 轻量 Markdown/代码块、`ToolCallCard.vue` 工具调用展示、`api.ts`、`index.ts`）。

## 5. 开发、构建与验证

```bash
# 移动端独立开发
cd jarboot-mobile
npm install
npm run dev          # http://localhost:5174/jarboot/m/
npm run build        # → dist/ （packaging 放到 fe/jarboot/m）
npm run type-check

# 本地 9899 调试环境同步与无头验证（脚本见 .vscode/）
python .vscode/sync-mobile.py                       # 构建并拷贝 dist → components-dev-home/fe/jarboot/m
node .vscode/mobile-shot.mjs                         # 登录/服务/插件/我的/控制台截图
node .vscode/mobile-pages-shot.mjs                   # 终端/文件/资源监控截图与控制台错误检查
node .vscode/mobile-chat-shot.mjs                    # AI 助手移动端聊天页验证
python .vscode/verify-mobile-entry.py                # UA / Cookie 302 分流检查
node .vscode/mobile-files-e2e.mjs                     # 文件管理写操作全链路（新建/编辑/重命名/上传/删除）
node .vscode/mobile-ipados-entry.mjs                  # iPadOS 桌面 UA + 触屏入口兜底、jb_ui=pc 显式偏好

# 插件前端（PC + 移动）
cd jarboot-ui2
npm run build:plugin-ai
npm run build:plugin-ai-mobile
```

截图输出：`components-dev-home/logs/mobile/` 与 `components-dev-home/logs/mobile-files-e2e/`。

已自动验证：`UiEntryFilterTest`（含 UA 分类、手机 302、PC 放行、Cookie 覆盖、切换入口、contextPath 等 9 项）、`FileServiceImplTest`（文件/文件夹重命名、去空白、非法名称与越界路径、目标冲突 5 项）、`PluginMetaReaderTest`、`JarBootConfigTest`；`npm run type-check` 通过。无头 Edge iPhone 视口下入口 302、登录、服务列表、实时控制台 WS 回放、终端、文件、监控、插件列表、AI 助手对话均渲染正常。文件页 E2E 实际点击完成：新建文件夹 → 新建空文本 → 编辑保存中英文/换行 → 预览回显 → 再次编辑回填 → 重命名为 `renamed.md` → 上传文本与二进制两个文件 → 确认删除；Toast 可读，控制台仅既有 favicon 404。Live API 另验证了重命名非法名称/目标冲突的拒绝；iPadOS 无头 Edge 以 Macintosh UA + `maxTouchPoints=5` 自动落到 `/jarboot/m/#/login` 且响应 `jb_ui=m`，显式 `jb_ui=pc` 时稳定停留 `/jarboot/index.html#/login`。

## 6. 已知限制与后续方向

- iPadOS 入口兜底依赖 PC 入口页内联 JS（服务端看不到触控能力）；禁用脚本或直接命中 `/jarboot/index.html` 缓存副本时不会自动切换。显式选择 `jb_ui=pc` 后始终尊重用户偏好。
- 移动端文本编辑会整文件加载到内存，超大文本建议电脑版或外部工具；二进制文件支持上传/下载/重命名/删除，不做内联编辑；集群写操作需对应节点可代理。
- 插件需自行按移动端 SDK 约定产出 `page/mobile/`；未适配的插件在手机端只展示信息与「仅电脑版」标记。
- 生产环境经 Nginx/网关时，需确认 `/jarboot/m/` 静态文件由后端提供且不缓存 `index.html`；`jb_ui` Cookie 30 天内优先于 UA。

## 进展记录（2026-12-16）

- 第一阶段页面（登录/服务/控制台/终端/文件/监控/插件/我的）已完成并通过真实触控自动化巡检（`.vscode/mobile-touch-audit.mjs`），页面截图巡检用 `.vscode/mobile-tour.mjs <outDir>`。
- 按第二阶段「与 PC 功能对齐」要求补齐：
  - 服务：新增/编辑服务配置（`/service-config`）、导入 zip、导出 zip、删除、长按操作菜单、JVM 在线诊断（`/jvm`，Attach/Detach → 诊断控制台）。
  - 控制台：dashboard 仪表盘面板（概览/线程/运行时/GC，5 秒自动刷新）、jad 源码查看、heapdump 下载、执行中取消、远程进程信任对话框、快捷指令栏。
  - 资源监控：CPU/内存/JVM 历史趋势图（echarts，30 分钟/1 小时/6 小时）+ 自动刷新间隔。
  - 设置（从「我的」进入，不在主页）：偏好配置、系统设置、用户/角色/权限管理、开放 API Token、信任主机、审计日志。
  - 插件：搜索/类型筛选、详情（重命名、启停、卸载）、上传安装；无移动页的插件走兼容层加载 PC 页面（`window.Jarboot` SDK + Element Plus 懒加载）。
  - 关于页：运行信息、在线升级。
- 接口约定备忘：`getUsers/getRoles/open-api-token` 用 `pageNo`(0 起)+`pageSize`，`auditLog` 用 `page`+`limit`；偏好设置在 `/jarboot/preferences/*`（非 `/api`）。

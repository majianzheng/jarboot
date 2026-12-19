# jarboot-mobile

JarBoot 移动端控制台，面向手机 / Pad 等触屏便携设备。服务端通过 `UiEntryFilter` 识别 UA（或 Cookie 偏好 `jb_ui`），
访问 `/jarboot/` 时自动 302 到 `/jarboot/m/`，由本模块提供页面。iPadOS 13+ 的 Macintosh 桌面 UA 由 PC 入口
`jarboot-ui2/index.html` 的触屏探测（`maxTouchPoints > 1`）调用 `/jarboot/ui/switch?to=m` 兜底；已显式选择电脑版（`jb_ui=pc`）则保持 PC。

## 技术栈

| 关注点 | 选型 |
| ------ | ---- |
| 框架 | Vue 3.5（`<script setup>`）+ TypeScript |
| 构建 | Vite 8，`base = /jarboot/m/` |
| UI 组件 | Vant 4（`unplugin-vue-components` + `@vant/auto-import-resolver` 自动引入组件；全局引入一次完整 CSS，resolver 关闭按需样式注入避免重复样式倒序） |
| 状态 | Pinia |
| 路由 | vue-router（hash 模式） |
| 终端 | `@xterm/xterm` + `addon-fit` |
| 国际化 | vue-i18n（zh-CN / en-US） |
| 请求 | axios（同源 Cookie 鉴权） |

## 开发

```bash
npm install            # registry 见根目录说明（npmmirror）
npm run dev            # http://localhost:5174/jarboot/m/  （/api 代理到 localhost:9899）
npm run build          # 产物 dist/，由 packaging 模块复制到 fe/jarboot/m
npm run type-check
```

本地调试后端（VS Code 启动的 `JarBootServerApplication`，端口 9899）时，WebSocket 直连 `ws://<hostname>:9899/jarboot/main/service/ws`。

### 同步到本地调试环境 / 无头验证

```bash
# 构建并拷贝 dist/ → components-dev-home/fe/jarboot/m（纯静态资源，无需重启 9899；页面刷新即生效）
python .vscode/sync-mobile.py                       # 加 --skip-build 跳过 npm run build

# 无头 Edge 走一遍：登录 → 注入 jt_token → iPhone 视口 → 服务/插件/我的/控制台截图 + 入口 302 校验
node .vscode/mobile-shot.mjs                          # 加 --run 会启动 demo-server 验证 WS 输出链路并在结束后停止
python .vscode/verify-mobile-entry.py                 # 只验证服务端 UA/Cookie 分流
node .vscode/mobile-files-e2e.mjs                      # 文件管理写操作全链路（新建/编辑/重命名/上传/删除）
node .vscode/mobile-ipados-entry.mjs                   # iPadOS 桌面 UA + 触屏入口兜底、jb_ui=pc 显式偏好
```

截图输出到 `components-dev-home/logs/mobile/` 与 `components-dev-home/logs/mobile-files-e2e/`。

## 目录

```
src/
  api/        请求封装与接口（request / auth / services / files）
  common/     ws 协议、状态映射、设备识别、移动端插件 SDK
  components/ AppTabbar / StatusTag / ServiceCard / ConsolePanel
  locales/    zh-CN / en-US
  stores/     app（主题、ws 状态）/ user / services
  router/     路由与登录守卫
  styles/     全局样式与主题变量
  views/      Login / Services / Console / Terminal / Files / Monitor / Plugins / PluginPage / Mine
```

## 与服务端的契约

- 登录：`POST /api/jarboot/auth/login`（FormData username/password），服务端 Set-Cookie `jt_token`；
  `GET /api/jarboot/auth/getCurrentUser` 探测登录态；`POST /api/jarboot/auth/logout`。
- 服务：与 PC 端 `ClusterManager` 同源 —— `GET /api/jarboot/cluster/manager/services`（服务树，顶层 nodeType=1 为分组/主机节点）、`POST startServices|stopServices|restartServices`（body 为 `ServiceInstance[]`，按 host+name 去重）。服务端**没有**一键接口，移动端"一键启动/停止/重启"是对全部可操作服务批量调用同一组接口。
- WS：`/jarboot/main/service/ws`，文本帧 `sid\r<event>\r<body>`；请求 JSON `{host, service, sid, body, func, cols, rows}`。
  进入控制台先发 `ACTIVE_WINDOW(7)` 让服务端回放历史，离开发 `CLOSE_WINDOW(8)`。
- 切换 UI：`GET /jarboot/ui/switch?to=pc|m` 写 Cookie `jb_ui`（30 天）后 302 回入口。
- 文件管理：`/api/jarboot/file-manager` 下复用 PC 接口（`list`、`file/text`、`file/download`、`file` 上传、`directory`、`text/create`、`text` 保存、`file/delete`），并新增同目录重命名 `POST /file/rename`（`path` + `newName`，文件/文件夹均可，拒绝非法名称、越界路径、已存在目标）。文本编辑为整文件读写；二进制文件走上传/下载。

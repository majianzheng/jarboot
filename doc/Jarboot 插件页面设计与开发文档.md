# Jarboot 插件页面设计与开发文档

# 2026-12 改造：插件页面随插件发布、运行期加载（取消 iframe，控制台不内置插件代码）

> 本节是当前生效的方案。下文所有"iframe 承载插件页面 / `page/index.html` 入口 / `?theme=` `?locale=` 透传"的描述均为历史设计，已被本节取代；
> 其余内容（插件列表、详情、上传、卸载、菜单注册、`fe/{dir}` 落盘、i18n 与图标约定）仍然有效。

## 结论

插件界面是**随插件 jar 发布的 Vue 页面**，由控制台在运行期直接加载并渲染到内容区：

* **不使用 iframe**：页面与控制台同一文档，共享主题、语言、登录态与 Element Plus；
* **不内置插件代码**：控制台包里没有任何插件页面；安装插件 → `fe/{dir}` 解包出页面 → 菜单出现；卸载插件 → 目录删除 → 菜单与页面一起消失，满足插件独立性；
* **两种写法都支持**：
  1. 无构建（推荐给简单页面）：`page/index.js` 里 `Jarboot.registerPlugin(dir, { template, setup })`，template 字符串由控制台的完整版 Vue 在运行期编译；
  2. 工程化（复杂页面，如 ai-chat-plugin）：Vite lib 模式把 SFC 预编译成 IIFE 包，`vue` external 映射到 `Jarboot.vue`，入口 `export default 组件`。

| 项目 | 旧方案（已废弃）                 | 新方案                                              |
| --- |------------------------------|---------------------------------------------------|
| 页面来源   | jar 内 `page/index.html`        | jar 内 `page/index.js` + `page/index.css`          |
| 承载方式   | `plugin-page.vue` 里用 iframe   | 宿主注入 `<script src=/{dir}/index.js>`，取出组件后 `<component :is>` 直接渲染 |
| 主题      | 地址带 `?theme=`，页面自己处理     | 直接用控制台 `--jb-*` 变量，自动切换                      |
| 语言      | 地址带 `?locale=`，页面自己加载 json | 文案由控制台合并进 vue-i18n，页面用 `Jarboot.usePluginMessages()` 读取 |
| 共享能力   | 无（iframe 隔离）                 | `window.Jarboot` SDK：Vue / Router / Element Plus / Icons / Pinia / Request |
| jar 内 page/ | 必须有 `index.html`            | 必须有 `index.js`；`index.css`、`icon.svg`、`i18n/*.json` 可选       |
| 有无界面判定 | 后端 `hasPage`（有 index.html）  | 后端 `hasPage`（有 index.js）                         |

## 插件 SDK：`window.Jarboot`

由 `jarboot-ui2/src/common/plugin-sdk.ts` 在 `app.mount` 后安装，结构与用法见该文件注释。要点：

* `Jarboot.vue`：控制台同一份 Vue（完整构建，含运行时模板编译器，因此 template 字符串可用）；
* `Jarboot.router.useRoute/useRouter`、`Jarboot.usePluginMessages(name)`：依赖 inject，必须在 `setup()` 内调用；
* `Jarboot.request`：控制台的请求封装（同源、自动带登录态、按 code/msg/data 解包）；
* `Jarboot.elementPlus` / `Jarboot.icons`：ElMessage 等；`el-*` 组件与图标已由控制台全局注册，模板里直接用；
* `Jarboot.registerPlugin(dir, 组件)`：页面脚本注册自己；Vite lib（IIFE，name=`JarbootPlugin`）产物通过 `window.JarbootPlugin` 交接。

无构建示例（develop-help-plugin）：

```js
(function () {
  var Jarboot = window.Jarboot;
  Jarboot.registerPlugin('develop-help-plugin', {
    template: '<div class="jp-np"><h1>{{ t(\'title\') }}</h1><el-input v-model="name" /></div>',
    setup: function () {
      var t = Jarboot.usePluginMessages('develop-help-plugin').t;
      return { t: t, name: Jarboot.vue.ref('') };
    },
  });
})();
```

工程化（ai-chat-plugin）：源码在 `plugins/ai-chat-plugin/frontend/`，`jarboot-ui2` 下执行 `npm run build:plugin-ai`
（配置 `vite.ai-plugin.config.ts`：`external: ['vue']`、`globals: { vue: 'Jarboot.vue' }`、`formats: ['iife']`），
产物 `page/index.js` + `page/index.css` 提交进插件仓库随 jar 发布。

## 宿主：`plugin-page.vue`

* 目录名来源不变：路由参数 `name` / `meta.pluginDir` / 路由名 `plugin:<name>`；只处理属于本实例路由的变化（`ownRouteKey`），
  被 keep-alive 缓存期间不会去加载别的插件的页面。
* 状态：`loading`（注入脚本）→ `ready`（渲染）/ `missing`（jar 内没有 `page/index.js`，提示路径并给出回「插件」页按钮）/
  `error`（脚本加载失败或未调用 `registerPlugin`，可「重新加载」）。
* 样式：`index.css` 以 `<link data-jarboot-plugin-css=dir>` 挂在 `<head>`，同一插件只挂一份、按实例引用计数；
  页面真正卸载时移除，被 keep-alive 缓存的页面保留。宿主自己只提供 `.jp-plugin-page`（滚动容器）与状态占位样式。
* 脚本用普通 `<script>` 注入（非 module）：同源/跨源都能加载，执行完即移除节点；服务端对 `fe/{dir}` 资源设置 `Cache-Control: no-cache`，插件升级后拿到的是新文件。
* 页面内运行时错误由 `onErrorCaptured` 记录，不把整页替换成错误态。

## 菜单与路由

* `hasPage = jar 内存在 `page/index.js``（`PluginMetaReader`）；`pageEntry` 字段废弃（恒为 null）。
* `registerPluginMenus` / `registerPluginRoutes` 只为 `hasPage=true` 且声明了 `menu.parent` / `menu.new` 的插件注册。
* `menu.new` 容器的**第一个**插件页面直接落在容器路径上（如 `/ai`，而不是 `/ai/plugin-ai-chat-plugin`），页面可用 `?query` 管理自己的状态；
  之后加入同容器的插件才用子路径。
* 新增 `menu.keepAlive=true`：页面被控制台 keep-alive 缓存（ai-chat-plugin 用它保证切走再回来不丢会话与流式输出）。
  `menu-container.vue` 内层 router-view 对此再做一层 keep-alive，并在容器被缓存期间继续渲染最后一个子页（不接管其它容器的路由）。

## 页面高度

* 宿主 `.jp-page_detail`：在 `menu-container` 内 `height:100%`（单页面主菜单的内容区无内边距），独立路由下
  `calc(100vh - 顶部导航 - 移动端底部导航)`（`--jb-header-h` / `--jb-bottom-nav-h`）。
* 插件页面根元素用 `height:100%` 铺满宿主，自己内部滚动；整页只有一条滚动条。

## 后端改动

* `PluginMetaReader`：`PAGE_ENTRY = page/index.js`，`hasPage` 以此判定；`menu.keepAlive` 透传到菜单声明 JSON。
* `PluginsServiceImpl`：`pageEntry` 不再写入口地址（置 null，字段保留兼容）；`getPluginPageLocation` 默认资源改为 `index.js`。
* `PluginPageInstaller` / 静态资源处理器不变：仍把 `page/` 解包到 `fe/{dir}` 并对外提供（`Cache-Control: no-cache`）。
* 官方插件：shell / mcp / develop-help（原 demo-server-plugin，已扩展为插件开发文档 + 接口在线调试）改为 `page/index.js` + `index.css`（无构建）；ai-chat-plugin 页面由 `frontend/` 预编译进 `page/`，
  并恢复 `menu.new=AI`（+`menu.keepAlive=true`）；控制台的静态 `/ai` 路由与 `views/ai` 已删除。

## 验收

1. 「工具」下 演示插件 / MCP / Shell 命令 与顶部「AI」菜单都由插件注册，页面原生渲染，`document.querySelectorAll('iframe').length === 0`；
2. 插件管理页 4 个插件都显示「打开界面」；把插件 jar 移走并重启后，对应菜单与 `fe/{dir}` 一起消失，控制台包不变；
3. AI 页：`#/ai` 空白欢迎页、点会话进 `#/ai?session=...`、刷新恢复、新会话清空 query；切到别的菜单再回来，侧栏状态与流式输出都保留；
4. 切换主题、语言，插件页面即时跟随；直接访问没有 `page/index.js` 的插件目录显示"未提供界面"而不是空白。

# 概述

本文把原型文件「完整 jarboot 原型.html」落成一份可执行的实现方案，对象是 jarboot-ui2 前端与 jarboot-server 插件接口。原型是一个 hash 路由的单页 HTML，用原生 JS 写的交互，视觉参照 jarboot-ui2 的深色界面；文档要解决的是它怎么变成 Vue 3 + Element Plus 的真实页面，以及需要后端补什么。

原型预览：[Jarboot 插件页面原型](https://gcnvlbrngk55.doubao.link/app/app_17kdgjr2zyr)；源文件位于项目根目录 **完整 jarboot 原型.html**。

## 目标



* 在主导航提供「插件」入口，覆盖列表、筛选、详情、上传、卸载五类操作，管理员不进服务器目录也能看清装了什么。

* 把插件自带页面做成一等入口：卡片、详情抽屉、页面视图三处都能一键打开，不用手抄 **/jarboot/plugins/page/...** 这类地址。

* 视觉沿用 jarboot-ui2 现有深色基调，浅色主题同样可用，不引入第二套设计语言。

## 不做什么



* 不做插件市场、在线检索与在线安装，jar 仍从本地或内网上传。

* 不做单插件粒度的权限控制，沿用菜单级权限码 **PLUGINS**。

* 不改动插件 jar 的打包结构与 **page/** 目录约定。

# 现状与约束

## 现有插件机制

后端把插件分 server 与 agent 两类，两种都以 jar 形式放在 **\${JARBOOT\_HOME}/plugins** 下的同名子目录。PluginsServiceImpl 扫描目录得到 PluginInfo，PluginsStaticController 按 **/jarboot/plugins/page/{type}/{plugin}/{file}** 从 jar 的 page/ 目录读资源直接写回响应。



| 类型     | 目录               | 能力                                                   | 生效方式         |
| ------ | ---------------- | ---------------------------------------------------- | ------------ |
| server | plugins/server   | 基于 jarboot-api 的 Service 接口扩展 Server 能力，增加后端接口与自定义逻辑 | 重启 Server    |
| agent  | plugins/agent    | 通过 SPI 扩充调试命令，作用于被托管的 Java 进程                        | 重启目标进程       |
| 插件页面   | 任意类型 jar 内 page/ | 插件自绘的静态页面，技术栈不限，由 Server 直接读取 jar 资源返回               | 替换 jar 后刷新即可 |

## 前端基础与缺口

jarboot-ui2 是 Vue 3 + Element Plus + Pinia 的结构，插件相关只做了一半：



* **services/PluginsService.ts** 只有 getAgentPlugins 与 removePlugin，缺上传方法，而后端 POST /api/jarboot/plugins 已经就绪，并挂了「上传插件」的审计日志。

* **router/routes-config.ts** 没有插件路由；locales 里却已经预置 PLUGINS、UPLOAD\_TITLE、FILE、UPLOAD\_BUTTON 等文案，说明入口位置早留好了。

* 没有插件视图，也没有承载插件页面的容器组件，插件页面目前只能手工敲地址访问。

## 设计约束



* 前端只展示插件元信息，不解析 jar；版本号、描述这类内容要么由后端读 MANIFEST 提供，要么先不展示。

* 插件页面与宿主同源，用 iframe 承载，src 直接指向 PluginsStaticController 的路径，不在前端做转发。

* 深色是默认主题，浅色必须同结构可用；颜色、圆角、间距全部走变量，不写死。

# 信息架构

## 导航与入口

顶部主导航第六项是「插件」，左侧图标栏同步一枚 puzzle 图标，两者指向同一路由。激活时顶部下划线用品牌渐变，图标栏出现左侧 2px 高亮条，与现有模块的选中态保持一致。

## 页面与路由



| 路由                        | 视图     | 说明                                    | 权限码     |
| ------------------------- | ------ | ------------------------------------- | ------- |
| /plugins                  | 插件列表   | 默认页，统计、筛选、卡片、详情、上传、卸载都在这里             | PLUGINS |
| /plugins/page/:type/:name | 插件界面预览 | 加载对应插件 jar 内 page/index.html，带面包屑与工具条 | PLUGINS |

原型用 hash 模拟这两条路由（#/plugins、#/plugins/page/agent/shell-plugin），落地时换成 vue-router 的 history 模式，路径保持同构，便于从外部系统直接跳转。

## 页面分区

列表页按五段自上而下排列：页头与主操作、四张统计卡、工具栏、插件区、目录与路径提示。页头承担「这是什么」的解释成本，工具栏承担「怎么找」，插件区只负责呈现和操作。



![Image](https://internal-api-drive-stream.feishu.cn/space/api/box/stream/download/authcode/?code=YzY3YmYxOTVmNzQ4MTUyYWRjYmUyMTkwYjc4ZTZmYjdfYjk3ODU4MDE2YzQ1YWI1NmQ2OGYxOWRlNGIzZDUxMTVfSUQ6NzcxNjAyNTA1NzA2NzYwMDkwOF8xNzk2NTI4MDIxOjE3OTY2MTQ0MjFfVjM)

# 视觉规范

## 色彩

品牌色取 logo 的紫，过渡到青作渐变；类型色只用于标签和图标底色，不做大面积填充，避免整页变成色卡。



| Token             | 深色                | 浅色                | 用途                 |
| ----------------- | ----------------- | ----------------- | ------------------ |
| --bg              | #14161B           | #F3F5F9           | 页面底色，附两层极淡的品牌色径向光晕 |
| --panel           | #1C1F27           | #FFFFFF           | 卡片、工具栏、抽屉          |
| --line            | #2C313C           | #E2E6EF           | 描边、分隔线             |
| --text / --text-2 | #E8EAF0 / #A2A9B8 | #1E2430 / #5B6474 | 正文与次要文字            |
| --brand           | #7C5CFF → #34D3FF | 同左                | 主按钮、激活态、强调数字       |
| --server          | #4A9BFF           | #2B7FFF           | server 类型标签与图标     |
| --agent           | #2BD6A4           | #0AA87C           | agent 类型标签与图标      |
| --danger          | #FF6B81           | #E03A52           | 卸载、删除类操作           |

## 字体与字号



| 用途    | 字号          | 字重  | 备注              |
| ----- | ----------- | --- | --------------- |
| 页面标题  | 22px        | 700 | 带一枚 Plugin 胶囊标签 |
| 卡片标题  | 14.5px      | 650 | 插件名，不换行，超长省略    |
| 正文与描述 | 12.3–12.8px | 400 | 行高 1.75，描述截两行   |
| 元信息   | 11.5–12px   | 400 | 文件名、大小、时间       |
| 统计数字  | 26px        | 700 | 数字后跟小号单位        |

## 间距与形状



* 页面左右内边距 26px，卡片内边距 16px，网格间距 14px，内容最大宽度 1180px。

* 圆角三档：按钮与标签 8px，卡片与工具栏 12px，弹窗与页面框架 16px。

* 抽屉宽 440px，弹窗宽 560px，卸载确认收窄到 420px；阴影只给浮层，列表卡片靠描边和悬停抬升区分层级。

## 图标

统一 1.8px 线性描边，常规 16px，插件标识 20px。不引入彩色插画，避免与 Element Plus 自带图标混出两种风格。

# 组件规格

## 顶部导航

52px 高、sticky 吸顶、毛玻璃背景。左侧是 logo 与版本徽标，中间是五个模块加「插件」，右侧依次为文档链接、主题切换、语言切换、头像。原型里除插件外的模块点击给出「仅演示插件模块」的提示，落地时接回原有路由。

## 统计卡

四宫格：已安装总数、Server 数、Agent 数、带独立界面的数量。数字由列表实时计算，不额外请求接口；筛选时统计保持全局口径，不跟着搜索结果变。

## 工具栏

从左到右是搜索框（按插件名或 jar 文件名过滤）、类型分段控件（全部 / Server / Agent，各带数量）、弹性留白、卡片与列表视图切换。刷新按钮放在页头，不放工具栏，避免和筛选混在一起。

## 插件卡片与列表行



| 区域  | 内容                  | 规则                                |
| --- | ------------------- | --------------------------------- |
| 标识块 | 42px 圆角方块 + 类型图标    | server 蓝、agent 青，浅色底配同色描边         |
| 标题行 | 插件名 + 类型标签          | 名称取 fileName 去掉 .jar 与 -plugin 后缀 |
| 副行  | jar 文件名・大小          | 大小接口暂无时整段隐藏                       |
| 描述  | 两行截断                | 无描述时留空，不用假文案                      |
| 底部  | 更新时间 + 详情、卸载 + 打开界面 | 「打开界面」是主按钮；无 page 时置灰显示「无界面」      |

列表视图把同样的信息压成一行：标识、名称与文件、描述、类型与时间、操作。两种视图共用一份数据，切换不重新请求。

## 详情抽屉

从右侧滑入，Esc 或点遮罩关闭。自上而下是头部标识与版本、描述、基本信息键值表、插件页面预览条、底部操作。预览条用仿浏览器的小窗展示入口 URL，解决「不知道这插件界面长什么样」的问题；没有 page 的插件，这一段替换成一句说明。

## 上传弹窗

居中弹窗，包含拖拽区、已选文件行、类型单选卡（默认 Agent）、落盘路径提示、进度条。类型单选卡不只是单选框，卡片正文写清 agent 与 server 各自扩什么，降低选错概率。上传中确认按钮禁用，完成后关闭弹窗并提示重启生效。

## 卸载确认与提示

卸载用 420px 的二次确认弹窗，正文里带上 jar 文件名，主按钮用危险色。操作结果用右下角 Toast，成功绿色对勾、警告黄色感叹号，2.4 秒自动消失。

## 插件页面容器

插件页面容器现在只有一个 iframe，直接铺满内容区：高度 calc (100dvh - 52px)，宽度 100%，不设内边距。全站 52px 导航栏保留，顶部菜单新增「插件界面」一项，该菜单仅作当前页高亮，点击不跳转。面包屑、工具条、返回按钮、仿浏览器外框全部去掉，容器不向插件页面注入任何样式，插件画成什么样就是什么样。

# 交互与状态

## 关键流程



1. 进入插件页请求列表，后端顺序是 server 在前、agent 在后，前端保持原顺序，不额外排序。

2. 搜索与类型筛选都是前端过滤，不请求接口；关键词同时匹配插件名与 jar 文件名。

3. 点「打开界面」先校验页面是否存在，再跳 **/plugins/page/:type/:name**，iframe 加载入口地址；返回列表时保留筛选条件。

4. 上传依次是选文件（校验 .jar）、选类型、POST multipart（file、type），成功后刷新列表并 Toast 提示重启生效。

5. 卸载走二次确认，DELETE 带 type 与 filename，成功后本地移除卡片，统计同步更新。

## 状态矩阵



| 场景       | 页面表现         | 文案                                   |
| -------- | ------------ | ------------------------------------ |
| 无插件      | 虚线空态卡        | 没有匹配的插件，换个关键词或切换到「全部」                |
| 插件无页面    | 打开界面置灰       | 该插件未提供 page/index.html               |
| 上传非 jar  | 拦截，弹窗不关      | 只支持 .jar 插件包                         |
| 上传成功     | Toast + 新卡片  | 已上传 xxx.jar，重启 Jarboot 后生效           |
| 卸载成功     | Toast + 卡片移除 | 已移除 xxx.jar，重启后生效                    |
| 插件页面读取失败 | 容器内错误提示      | 插件资源读取失败，请确认 jar 内存在 page/index.html |

## 异常与边界



* **同名 jar**：后端 transferTo 会直接覆盖同名文件，前端在上传前比对 fileName，命中时提示「同名插件将被覆盖」。

* **文件过大**：前端限 50MB，超出直接拦截；服务端仍需保留自己的上传限制，不能只靠前端。

* **jar 内无 page**：readPluginStatic 找不到资源时直接返回空响应，iframe 会是白屏，前后端至少要有一侧给出明确失败信号。

* **登录过期与无权限**：沿用全局 401 跳转和菜单权限过滤，插件页不单独处理。

# 数据与接口

## 现有接口



| 方法     | 路径                                           | 入参                   | 用途                   |
| ------ | -------------------------------------------- | -------------------- | -------------------- |
| GET    | /api/jarboot/plugins                         | 无                    | 返回 List\<PluginInfo> |
| POST   | /api/jarboot/plugins                         | multipart: file、type | 上传插件，写审计日志           |
| DELETE | /api/jarboot/plugins                         | type、filename        | 删除插件 jar             |
| GET    | /jarboot/plugins/page/{type}/{plugin}/{file} | 路径参数                 | 读取 jar 内静态资源         |

## 字段映射



| PluginInfo   | 界面位置     | 处理                                                                            |
| ------------ | -------- | ----------------------------------------------------------------------------- |
| id           | 列表 key   | 后端按类型分别编号，同一列表内可能重复，前端改用 type + fileName 作 key                                |
| name         | 标题的回退值   | 取 jar 文件名只去掉 .jar，保留 -plugin 后缀（shell-plugin.jar 对应 shell-plugin），与插件页面路径保持一致 |
| showName（新增） | 标题       | 默认等于 name，用户可改；界面显示一律取它，改完立即生效                                              |
| fileName     | 副行、卸载确认  | 原样展示，删除时作为参数                                                                  |
| type         | 标签、图标、目录 | server /agent 两值                                                              |
| lastModified | 更新时间     | 格式化为 yyyy-MM-dd HH:mm                                                         |

原型里的版本号、大小、作者、描述是为撑满版式写的示例字段，当前接口没有返回。落地时按下文「后端补充字段」与「插件详情后端设计」处理，没补上就显示 —，不用假数据填。

## 前端服务层改造



```
export default class PluginsService {
  public static getAgentPlugins() {
    return Request.get(baseUrl, {});
  }

  public static uploadPlugin(file: File, type: string) {
    const form = new FormData();
    form.append('file', file);
    form.append('type', type);
    return Request.post(baseUrl, form);
  }

  public static removePlugin(type: string, filename: string) {
    const form = new FormData();
    form.append('type', type);
    form.append('filename', filename);
    return Request.delete(baseUrl, form);
  }
}
```

删除已经在用 FormData 走 DELETE，上传沿用同一套封装即可；需要确认 Request.post 对 multipart 的处理，避免被默认的 JSON 头覆盖。

## 后端补充字段

大小、页面、版本、作者、描述这些字段从哪来、走哪个接口、后端怎么取，已在下文「插件详情后端设计」中统一定义，本节不再重复。改造完成前，前端缺值一律显示 —，不用假数据填充。

# 插件详情后端设计

详情抽屉要展示的版本、作者、描述、大小、加载状态和页面入口，后端现在一个都没返回，抽屉里除了文件名、类型、时间全是占位符。这一章定清楚每个字段从哪来、存在哪、接口怎么给，前端只负责展示和降级。

## 字段来源与优先级

|字段|首选来源|备选来源|都没有时|
|---|---|---|---|
|showName|数据库里用户改过的名字|默认取 name，即文件名去掉 .jar|不出现|
|version|jarboot-plugin.properties 的 version|MANIFEST 的 Implementation-Version、Bundle-Version|返回 null|
|author|jarboot-plugin.properties 的 author|MANIFEST 的 Implementation-Vendor、Implementation-Vendor-Id|返回 null|
|description|jarboot-plugin.properties 的 description|MANIFEST 的 Jarboot-Plugin-Description|返回 null|
|size|jar 文件长度，File.length()|无|不出现|
|hasPage|jar 内是否存在 page/index.html|无|false|
|pageEntry|按 type、name 拼出 /jarboot/plugins/page/{type}/{name}/index.html|无|null|

推荐插件在打包时放入 **META-INF/jarboot-plugin.properties**（UTF-8，key=value），作者不用改代码就能被读到；已经在用 MANIFEST 声明的插件同样能取到，两条路并存。

```properties
# META-INF/jarboot-plugin.properties
name=Shell Plugin
version=3.0.0
author=majianzheng
description=为在线诊断扩充 cat / ls / cd / pwd / sh 命令
```

回退粒度是单个字段：properties 里有 version 就用它，没有才读 MANIFEST，两边都没有就返回 null。前端统一渲染成 —，不存在"猜一个默认值"。jar 里的 name 不参与界面显示，界面一律用 showName。

元数据只读不写：上传、安装、启动都不会改写 jar 内容。插件不带任何元数据也能正常装，只是详情页少几行字。

## 元数据持久化

读一次 jar 就够，没必要每次列表都开包；用户改的名字更要独立于 jar 存下来，否则升级一个版本就丢了。所以新增一张表，把元数据快照和 showName 一起落库。

|列|类型|说明|
|---|---|---|
|id|bigint|雪花主键，仅后端使用，不暴露给前端|
|type / fileName|varchar|联合唯一索引，插件的业务主键|
|name|varchar|文件名去掉 .jar，用于回退|
|showName|varchar(64)|显示名，默认与 name 相同，用户可改|
|version / author / description|varchar|从 properties 或 MANIFEST 读到的值|
|size / hasPage / pageFiles / pageEntry|bigint / tinyint / varchar|展示与按钮状态用|
|jarModified|bigint|快照对应的 jar 修改时间，用来判断是否需要重读|
|metaError|varchar|jar 损坏时的原因，正常为 null|
|createTime / updateTime|bigint|继承 AbstractBaseEntity，不用手写|

写入时机只有四个，其它地方都不碰表：

1. Server 启动后扫描 plugins/{type}，按 (type, fileName) 逐个 upsert，首次加载即入库。

2. 上传成功后立刻 upsert 一条，showName 直接取默认值。

3. 卸载成功后按 (type, fileName) 删除记录。

4. 列表或详情请求时，若磁盘上的 lastModified 与 jarModified 不一致，重读 jar 并更新该行；磁盘上已经不存在文件，顺手删掉记录。

原则写死一条：**文件系统决定插件在不在，数据库只存可编辑属性和元数据快照**。库里多了记录不会让界面上多出一个不存在的插件，剪掉 jar 也不会留下幽灵卡片。

集群模式下每个 Server 节点各有一套本地插件目录和本地 Derby，表不跨节点同步，各节点各自维护自己的记录。

## 接口设计

列表接口补全卡片要用的字段，数据直接来自表，不读 jar；详情接口返回抽屉的全部字段；改名单独一个接口。

|接口|方法|变化|说明|
|---|---|---|---|
|/api/jarboot/plugins|GET|PluginInfo 新增 showName、size、hasPage、description|列表、统计、卡片、打开按钮状态|
|/api/jarboot/plugins/detail|GET|新增，query 参数 type、filename|抽屉的全部字段|
|/api/jarboot/plugins/rename|POST|新增，body 里带 type、filename、showName|只改显示名，不动 jar，写审计日志|

详情接口用 query 而不是 path 变量，和现有 DELETE 的 type、filename 保持一致，也避开 jar 名里的中文、空格与点号带来的转义问题。filename 必填且带 .jar 后缀。改名的正文用 JSON，不用表单，前端直接 POST 一个对象。

```json
// GET /api/jarboot/plugins/detail?type=server&filename=shell-plugin.jar
{
  "code": 0,
  "msg": null,
  "data": {
    "type": "server",
    "name": "shell-plugin",
    "showName": "Shell 诊断工具",
    "fileName": "shell-plugin.jar",
    "size": 131072,
    "lastModified": 1764640380000,
    "version": "3.0.0",
    "author": "majianzheng",
    "description": "为在线诊断扩充 cat / ls / cd / pwd / sh 命令",
    "hasPage": true,
    "pageEntry": "/jarboot/plugins/page/server/shell-plugin/index.html",
    "pageFiles": 3,
    "loadState": "PENDING_RESTART",
    "loadStateText": "待重启 Server 生效",
    "metaError": null
  }
}
```

|场景|返回|处理|
|---|---|---|
|type 非 server、agent|参数错误|直接拒绝，不拼路径|
|filename 缺失或非 .jar|参数错误|直接拒绝|
|文件不存在|业务异常|提示插件不存在，前端关抽屉并刷新列表|
|jar 损坏读不出元数据|code 0 + metaError|基本信息照常返回，元数据置 null，不整体失败|
|改名参数空白或超长|参数错误|先去首尾空格，空值、超 32 字直接拒|

## 加载状态判定

Server 没有维护"插件是否加载成功"的注册表，server 端插件是启动时通过 -Dloader.path=components/lib,plugins/server 挂到 classpath 的，agent 端插件由目标进程 attach 时扫描 plugins/agent 扫进去。本期只把 Server 端做准，agent 端如实说"不知道"，不编造。

|loadState|判定规则|界面文案|
|---|---|---|
|LOADED|server 插件，且 jar 的 lastModified 早于 Server 启动时间|已加载（绿色）|
|PENDING_RESTART|server 插件，且 jar 比 Server 启动时间新|待重启 Server 生效（黄色）|
|UNKNOWN|agent 插件，Server 端拿不到目标进程状态|需目标进程重启生效（灰色）|

Server 启动时间取 RuntimeMXBean.getStartTime()，和 jar 的修改时间比较即可，不需要新表也不需要启动钩子。代价说清楚：LOADED 只代表"启动时被扫描到了"，不代表插件初始化一定成功，插件内部异常仍然要去 Server 日志里看。agent 端要拿真实状态，得在 agent 侧加状态命令并升级目标进程里的 agent jar，本期不做。

## 实现要点

1. 新增 PluginMetaReader，入参是 jar 路径，一次 JarFile 打开读完四件事：Manifest、META-INF/jarboot-plugin.properties、page/index.html 是否存在、page/ 下的条目数。

2. 读取顺序固定为 properties、MANIFEST、null，逐字段回退，不用"读不到就整个失败"的写法。

3. 新增 PluginMeta 实体与 PluginMetaDao，按 (type, fileName) 查、改、删；表结构与命名沿用 AbstractBaseEntity、雪花主键这一套。

4. 扫描逻辑保留现在 server 在前的顺序，每扫到一个文件就 upsert 一次，扫描完不删除本类型下未出现的记录要等懒更新那一步统一清理，避免启动时闪删。

5. jar 损坏、非 zip、缺 MANIFEST 一律记 warn，metaError 写进表，不向前端抛异常，也不影响其它插件的展示。

6. showName 只在改名接口里被写，其余任何 upsert 都不能覆盖已有 showName，否则用户改的名字会被一次扫描冲掉。

7. 静态资源控制器的 {file} 目前只匹配单段路径，插件页面里 assets/app.js 这类嵌套资源取不到。改成 {file:.+}，按扩展名补 Content-Type，资源不存在时返回 404 而不是空 200。

## 安全加固

现在上传与删除直接用前端传来的 type、filename 拼路径，没有白名单，拿到 PLUGINS 权限就能用 ../ 跳出 plugins 目录。这一章顺带补上，属于同一个改造范围。

- type 只接受 server、agent 两个值，其它直接拒绝。

- filename 只接受 .jar 结尾、不含路径分隔符的名字，解析后的真实路径必须仍在 plugins/{type} 下。

- 上传落盘前做同样的校验，同名覆盖的现有行为保留。

- 静态资源读取的 plugin、file 两个参数同样校验，file 不允许出现 ..

- 改名接口走 PLUGINS 权限，加审计日志"修改插件名称"，记录原值与新值。

## 前端对接

界面上的插件名字一律取 showName，取不到回退 name，再取不到回退 fileName。搜索同时匹配 showName、name、fileName 三者，改完名字能立刻搜到。

|字段|位置|处理|
|---|---|---|
|showName|卡片标题、列表首列、抽屉标题、卸载确认|卸载确认正文里同时给出 jar 文件名，避免同名不同包认错|
|size、hasPage|列表|卡片副行、打开界面按钮是否可用|
|description|列表|卡片描述，两行截断|
|version、author|详情头部|版本号前置 v，作者与版本用点号分隔|
|loadState|详情基本信息|绿、黄、灰三色，文案取 loadStateText|

改名做两个入口，共用一个接口与一份校验逻辑：抽屉标题右侧放铅笔图标，点开变行内输入框，回车保存、Esc 取消；卡片（含列表模式）底部操作区的铅笔图标，点开同样变行内输入框。两处都只做前端校验（非空、不超 32 字），服务端再校验一次。保存成功后只改本地那条数据，不整页刷新，抽屉与列表同步更新。

PluginsService 增加 getPluginDetail(type, filename) 与 renamePlugin(type, filename, showName)；抽屉里用请求序号丢弃过期响应，快速连续切换插件时不会出现旧数据覆盖新插件。

## 实施步骤

|步骤|内容|交付|
|---|---|---|
|1|PluginMeta 实体、Dao、表，PluginMetaReader|元数据可入库|
|2|启动扫描、上传、卸载三处 upsert 与删除|库与磁盘一致|
|3|PluginInfo 补 showName、size、hasPage、description|列表字段齐全|
|4|detail 接口与 PluginDetail POJO|抽屉字段齐全|
|5|rename 接口与审计日志|名字可改|
|6|loadState 判定与 pageFiles 统计|加载状态可解释|
|7|静态资源嵌套路径、Content-Type、404|带前端资源的插件页面能用|
|8|type 与 filename 白名单校验|路径穿越被拦|

新增一张表，JPA 自动建表即可，不需要手写迁移脚本；老数据第一次启动时由扫描补齐。

## 验收清单

|#|项|通过标准|
|---|---|---|
|1|带 properties 的 jar|版本、作者、描述与文件内容完全一致|
|2|只有 MANIFEST 的 jar|回退生效，对应字段不为空|
|3|无任何元数据的 jar|字段为 null，界面显示 —|
|4|首次启动|库里出现每个 jar 一条记录，showName 等于文件名去 .jar|
|5|改名|列表、抽屉、卸载确认三处同时变，刷新后仍是新名字|
|6|重启 Server 后再扫描|已改的 showName 不被覆盖|
|7|卸载后重装同名 jar|记录被删除，名字回到默认值|
|8|手工删掉 jar|刷新列表后卡片与记录一起消失|
|9|无 page 的 jar|hasPage 为 false，打开界面按钮置灰|
|10|新上传的 server 插件|loadState 为 PENDING_RESTART|
|11|损坏的 jar|列表不报错，该项 metaError 有值|
|12|路径穿越尝试|非 server、agent 的 type 与带 ../ 的 filename 全部被拒|
|13|嵌套静态资源|assets/app.js 正常返回且 Content-Type 正确|

## 已定决策

- 详情接口用 query 参数，不用 path 变量。

- 列表直接带 description、size、hasPage，数据取自表，不每次开 jar。

- 加载状态本期只把 Server 端做准，agent 插件统一显示需目标进程重启生效，不改 agent 端。

- 首次加载与上传时把 PluginInfo 写入数据库，卸载时删除记录。

- PluginInfo 新增 showName，默认等于 name，用户可改。

- 改名入口两处：抽屉标题旁铅笔、卡片悬停菜单。

- jar 被手工删除后直接删除记录，重装同名插件回到默认名字。
# 前端实现

## 目录与组件



```
src/views/plugins/
  plugin-manager.vue        列表页，负责数据与筛选
  plugin-page.vue           插件页面容器
  components/
    plugin-card.vue         卡片与列表行共用
    plugin-drawer.vue       详情抽屉
    plugin-upload.vue       上传弹窗
```

## 路由与权限



```
{
  path: '/plugins',
  name: PAGE_PLUGINS,
  component: () => import('@/views/plugins/plugin-manager.vue'),
  meta: {
    keepAlive: true,
    menu: true,
    module: 'PLUGINS',
    code: 'PLUGINS',
    icon: 'icon-plugin',
  },
}
```

meta.code 与后端权限项对应，jarboot 超级管理员跳过校验，规则和 home.vue 里的 checkPermission 一致。插件页面用子路由 **page/:type/:name** 挂在同一父级，面包屑返回时带 keepAlive 保留筛选。

## 状态与数据流

列表、关键词、类型、视图四个状态留在 plugin-manager.vue 内部，详情与上传用受控显隐的子弹窗组件，不为单页引入 Pinia 全局状态。数据流单向：接口返回 → 列表 → 计算统计 → 渲染，删除后本地过滤，不整页刷新。

## 关键实现要点



* iframe 地址按 **/jarboot/plugins/page/****&#x20;****{encodeURIComponent****&#x20;****}/index.html** 拼接，name 去掉 .jar 后缀，和 PluginsStaticController 的路径参数对齐。

* iframe 加载完成关闭 loading；资源为空时没有 onerror，错误态需要后端补 404 或前端加超时兜底。

* 上传用 el-upload 的 http-request 自定义，关掉默认 action；进度读 onUploadProgress，不伪造动画。

* 时间格式化优先复用 CommonUtils 已有方法，不新增依赖。

* 卸载成功后只更新本地列表，保留滚动位置和筛选条件。

## 样式落地



* 原型里的 CSS 变量映射到 Element Plus 的 --el-\* 变量，深色沿用 styles/element/dark.scss，浅色跟随现有主题切换。

* 卡片网格用 grid-template-columns: repeat$auto\-fill, minmax\(330px, 1fr$)，窄屏自然退化成一列。

* 抽屉与现有 user-manager.vue 的 el-drawer 保持一致，宽 440px，移动端全宽。

* 类型标签、统计卡这类带底色的元素，浅色主题下要单独校一次对比度，不能直接复用深色值。

# 兼容与验收

## 响应式与可访问性



* 断点两档：1000px 以下统计卡两列，780px 以下单列、隐藏顶部文字导航、搜索独占一行。

* Esc 关闭抽屉与弹窗，遮罩点击同样关闭；图标按钮补 aria-label。

* 正文与背景对比度不低于 4.5:1，主按钮上的白字在浅色主题下重新取值。

* 列表与卡片都要能用键盘 Tab 走到操作按钮，焦点态可见。

## 验收清单



| # | 项    | 通过标准                                 |
| - | ---- | ------------------------------------ |
| 1 | 列表   | server 与 agent 全部展示，顺序与接口一致，四项统计数字正确 |
| 2 | 筛选   | 类型与关键词可组合，清空后恢复全部                    |
| 3 | 详情   | 字段与接口一致，无 page 时按钮置灰并给出原因            |
| 4 | 插件页面 | 入口地址可打开，返回列表不丢筛选                     |
| 5 | 上传   | 非 jar 被拦截，类型可选，成功后列表与统计同步            |
| 6 | 卸载   | 二次确认带文件名，删除后列表与统计同步                  |
| 7 | 主题   | 深浅切换后无低对比度文字与错位                      |
| 8 | 窄屏   | 780px 下功能完整可用                        |

# 风险与后续

## 已知风险



* **插件页面无隔离**：任何持有 PLUGINS 权限的用户都能打开任意插件页面，页面内的敏感操作要由插件自己校验。

* **同源 iframe**：插件页面的 JS 能访问宿主 window，存在全局变量与样式冲突，后续可加 sandbox 属性，用 postMessage 做必要通信。

* **字段不足**：详情页信息完整度依赖 PluginInfo 扩展，不补字段就只能展示名称、文件、类型、时间四项。

## 迭代计划



| 阶段 | 内容                       | 状态  |
| -- | ------------------------ | --- |
| P1 | 列表、筛选、详情、上传、卸载，接口字段按现状落地 | 待开发 |
| P2 | 插件页面容器、错误态、新窗口打开         | 待开发 |
| P3 | 插件市场与在线更新                | 未排期 |


# 插件前端资源落盘设计（fe/插件名）

把插件 jar 内 `page/` 目录的前端资源，在加载插件时解包到 `${JARBOOT_HOME}/fe/插件目录/`，由 Spring 静态资源处理器直接对外提供，插件页面地址改为 `/{插件目录}/index.html`。下面是可行性判断与实现设计。

## 需求与打包现状

发行包 `jarboot/` 下已有 `fe/` 作为 Web 根目录：`fe/jarboot` 是控制台单页应用，`fe/api-doc` 是接口文档。prod 配置把静态资源首路径指向 `file:${JARBOOT_HOME}/fe/`，请求 `/jarboot/index.html` 实际读的就是 `fe/jarboot/index.html`。

插件页面目前不走 fe：`PluginsStaticController` 在每次请求时打开 jar，按 `page/` 前缀读条目返回。新方案是把这份读取结果提前落成普通文件。

## 可行性结论

可行，而且不需要改静态资源映射：fe 已经是静态根，新建 `fe/{插件目录}/` 之后 URL 直接可用。定位是"可人工干预的派生副本"：jar 是来源，目录是运行期产物，允许在其上做临时改动。

| 收益 | 代价与前提 |
| --- | --- |
| 静态处理器自带 Last-Modified、ETag，浏览器可缓存，不必每次请求开 JarFile；插件前端可用相对路径引用 assets，页面地址与磁盘路径一一对应；出问题可以直接看文件、手工改样式应急，配合保留策略不会被重启冲掉 | 磁盘多一份副本，page 目录通常几百 KB 到几 MB；需要一套解包、指纹校验、孤儿清理逻辑；upgrade.sh 会整目录删除 fe，升级后必须靠启动扫描重建；允许人工改动后，目录内容不再严格等于 jar，排查时要先确认是否被手工改过 |

## 目录与访问路径

| 项 | 取值 | 说明 |
| --- | --- | --- |
| 落盘目录 | `fe/{dir}/` | dir 默认取插件代号（fileName 去掉 `.jar`），与 showName 无关，改名不移动目录 |
| 同名规则 | server 用 `{name}`，agent 用 `{name}-agent` | 只在两者同名时启用后缀，避免互相覆盖 |
| 页面地址 | `/{dir}/index.html` | 直接走静态根，不再经过插件控制器 |
| 旧地址 | `/jarboot/plugins/page/{type}/{name}/{file}` | 301 跳到 `/{dir}/{file}`，只做迁移，不再读 jar |
| 冲突保留名 | `jarboot`、`api-doc`、`api`、`assets` | 目录名命中时拒绝落盘并告警，避免覆盖控制台与接口 |

> fe 是控制台自己的 Web 根，插件目录只能作为它的兄弟目录存在，不能写成 `fe/jarboot/xxx`，否则会被前端路由与静态资源覆盖。

## 同步时机与判定

| 场景 | 行为 |
| --- | --- |
| 启动扫描 | 遍历 `plugins/server` 与 `plugins/agent` 下的 jar，缺失或指纹变化的按文件覆盖写入；没有对应 jar 的带标记目录清理 |
| 上传插件 | 保存 jar 后立即解包；失败不回退 jar，记 `metaError` 并返回告警，页面 404 |
| 卸载插件 | 删除 jar 的同时删除 `fe/{dir}/`，目录里人工添加的文件一并删除，卸载确认文案要说明这点 |
| 手工删 jar | 下次启动清理孤儿目录；目录内写 `.jarboot-plugin` 标记，只删带标记的目录 |
| 同名 jar 替换 | 指纹变化才写盘；指纹未变整体跳过，人工改动保留 |
| 人工改动目录 | 允许并保留；同步只覆盖 jar 内存在的同名文件，不删除目录里多出来的文件 |

`pageHash` 取 `page/` 下所有条目的路径、大小、CRC 排序拼串后算 SHA-256，只读中央目录、不解压就能判断是否需要重建。`PluginMeta` 同时记录 jar 的 mtime 与 size，两者都没变且 `pageHash` 一致则直接跳过。

## 数据模型

| 字段 | 类型 | 用途 |
| --- | --- | --- |
| `fe_dir` | varchar(128) | 实际落盘目录名，agent 同名冲突时为 `{name}-agent` |
| `page_hash` | varchar(64) | 上次解包的内容指纹 |
| `synced_at` | bigint | 上次解包完成时间 |

解包结果继续回写第 8 章已有的 `page_files` 与 `meta_error`，字段口径不变。

## 实现步骤

1. 新增 `PluginPageInstaller`，提供 `sync(type, fileName, jarFile)`、`removeDirectory(dir)`、`cleanup(Set<String> expected)` 三个方法。
2. `sync` 逐文件写入：先写同目录临时文件再 move 覆盖，只写 jar 内 `page/` 下的条目，不删除目录中的其它文件；目录不存在则创建。
3. `sync` 前计算 dir 与 `pageHash`，写入 `PluginMeta` 的 `fe_dir`、`page_hash`、`synced_at`；`pageHash` 与 jar 的 mtime/size 都未变则整体跳过。
4. `PluginsServiceImpl` 启动扫描结束后统一 sync 全部插件；上传、卸载、孤儿清理三处分别调用，失败只记 `metaError` 并返回告警。
5. `PluginsStaticController` 不再读 jar：页面地址统一改为 `/{dir}/index.html`，旧地址 301 迁移，资源缺失返回 404。
6. 详情接口 `pageEntry` 指向 `/{dir}/index.html`，前端 `pluginPageUrl` 与路由参数同步改地址，只换地址不动页面结构。

## 安全加固

- 条目路径规范化后必须仍在 `page/` 下，拒绝 `..`、绝对路径与盘符。
- 只处理普通文件，跳过目录条目；单文件、总大小、文件数设上限（如 10 MB、100 MB、2000 个）。
- 目录名只允许字母、数字、点、下划线、中划线；命中保留名直接拒绝。
- 因为允许人工改动，不做目录整体清空；删除动作只发生在卸载与带标记的孤儿清理。
- 目录删除只针对带 `.jarboot-plugin` 标记、且不在当前插件列表中的目录。

## 兼容与风险

- fe 不可写或解包失败：不做 jar 回退，插件页面 404，详情页 `metaError` 提示原因，控制台其余功能不受影响。
- 升级：`upgrade.sh` 会删除整个 fe，启动扫描自动重建，不需要额外脚本。
- 集群：各节点解包各自的 `JARBOOT_HOME`，互不干扰。
- URL 变更：前端插件入口、详情入口地址、外部书签到 `/jarboot/plugins/page/...` 需要改，旧地址保留 301 过渡。
- 人工改动与 jar 版本错配：替换 jar 后旧文件会被覆盖，但人工新增的文件仍留着，可能出现新旧资源混用，排查时先清一次目录。

## 验收清单

1. 启动后每个带 page 的插件在 fe 下有对应目录，`index.html` 与 assets 齐全。
2. `/{dir}/index.html` 直接 200，Content-Type 正确，静态处理器返回 Last-Modified。
3. 旧地址 `/jarboot/plugins/page/...` 301 到新地址，不出现 500。
4. 同名 jar 内容未变时重启不写盘，`synced_at` 不变，人工改动保留。
5. 替换 jar 后重启目录内容更新，页面生效，人工新增文件仍在。
6. 卸载插件后目录被删除，控制台页面不受影响。
7. 手工删 jar 后重启，孤儿目录被清理，无标记的用户目录不被误删。
8. fe 设为只读时页面 404，详情页显示 `metaError`，不回退 jar。
9. 特制包含 `../` 或绝对路径条目的 jar 不会写出 fe 目录之外。
10. server 与 agent 同名时分别落在 `{name}` 与 `{name}-agent`，两个页面都能打开。

## 已定决策

| 决策项 | 结论 | 影响 |
| --- | --- | --- |
| 插件页面 URL | 改用 `/{dir}/index.html` | 前端入口、pageEntry、书签要改；旧地址 301 过渡 |
| fe 下人工改动 | 允许并保留 | 同步只覆盖 jar 同名文件，不删多余文件；卸载时整目录删除 |
| server 与 agent 同名 | agent 落为 `{name}-agent` | 目录唯一，URL 同时带后缀 |
| 解包失败 | 不回退 jar，直接报错 | `metaError` 提示，页面 404，避免两套读取路径并存 |

## 实现与验收记录

本节记录第 12 章设计落地后的实现范围与实测结果，供后续维护对照。

落地范围

- 解包器 `PluginPageInstaller`：只取 jar 内 `page/` 前缀条目，逐文件写临时文件后原子替换，目录内写 `.jarboot-plugin` 标记；单文件 10MB、总量 100MB、文件数 2000 三道上限；目录名限 `[A-Za-z0-9._-]{1,128}`；拒绝路径穿越与 `jarboot`、`api-doc`、`api`、`assets`、`public` 等保留目录。
- 插件服务 `PluginsServiceImpl`：启动时扫描 server 与 agent 插件目录，先清掉库中已无对应 jar 的记录，再重算全部插件的页面目录——server 先占目录名，agent 同名落为 `{name}-agent`，最后清理无主目录；上传后同样重算；卸载时删 jar、删记录、删目录再重算。
- 页面地址：列表与详情接口返回 `feDir`，页面入口为 `/{feDir}/index.html`；旧地址 `/jarboot/plugins/page/{type}/{name}/{file}` 一律 301 跳到新地址。
- 前端：`pluginPageDir()` 与 `pluginPageUrl()` 统一取 `feDir`，插件界面 iframe 指向 `/{dir}/index.html`，卸载确认文案带上 `fe/{dir}`。

实测结果（本机 9898 实例）

- 启动后自动生成 `fe/nested-plugin`、`fe/shell-plugin`；`GET /nested-plugin/index.html` 与 `/nested-plugin/assets/app.js` 均返回 200，未登录可访问，沿用既有静态资源放行规则。
- `GET /jarboot/plugins/page/agent/shell-plugin/index.html` 返回 301，Location 为 `/shell-plugin/index.html`。
- 人工改写 `fe/nested-plugin/index.html` 后重启，仍为人工版本；插件包内不存在的 `extra.html` 也保留。
- 替换 jar 内容后重启，同名文件被新版本覆盖，额外文件继续保留。
- 手工删除 jar 后重启，插件记录与 fe 目录一并清理，页面回到 404；该场景此前遗漏，已补启动时的过期记录清理。
- 路径穿越请求返回 400。

运维注意

- fe 目录必须可写；升级脚本会整目录删除 fe，升级后首次启动自动重建，无需人工干预。
- 解包失败不回退 jar：详情页显示 `metaError`、页面 404，修好插件包后重启即可恢复。

开发态说明：Vite 开发服务器以 `/jarboot/` 为 base，而插件页面由后端静态处理器从 `fe/{dir}` 返回，并不在这个 base 之下，直接写 `/{dir}/index.html` 会命中 Vite 自身的 base 提示页。前端用 `VITE_PLUGIN_PAGE_ORIGIN` 指定插件页面源（`.env.development` 中为 `http://localhost:9899`），iframe 直连后端；生产构建该变量为空，页面地址仍是同源的 `/{dir}/index.html`。开发态配置同样要把 `file:${JARBOOT_HOME}/fe/` 加进 `spring.web.resources.static-locations`，否则后端仍会返回 404。

删除插件接口说明：`DELETE /api/jarboot/plugins` 的 `type`、`filename` 必须走 query 参数，DELETE 请求体不参与 Spring 的参数绑定；控制器已显式声明 `@RequestParam`，前端也改为 query 传参，避免出现“非法的插件类型: null”。

## 插件页面主题适配

插件页面是独立文档，默认白底，与控制台深浅色不联动。第 12 章落地时增加了主题透传约定，让插件页面能跟随控制台配色。

约定与实现

- 控制台在 iframe 地址后追加 `?theme=dark` 或 `?theme=light`，取当前控制台主题；页面内切换主题会自动刷新 iframe。
- iframe 容器的底色从白色改为 `--jb-bg`，加载瞬间不再出现白闪。
- 内置 shell-plugin 页面已按控制台配色重写：读取 theme 参数写入 `html[data-theme]`，用 CSS 变量提供深浅两套值，未带参数时回退 `prefers-color-scheme`。
- 插件内引用资源一律用相对路径（如 `js/index.js`），不要写死 `/插件名/` 前缀，避免 agent 同名目录带 `-agent` 后缀时失效。

推荐配色变量

| 变量 | dark | light |
| --- | --- | --- |
| 页面底色 | #14161b | #f3f5f9 |
| 卡片底色 | #1c1f27 | #ffffff |
| 描边 | #2c313c | #e2e6ef |
| 主文字 | #e8eaf0 | #1e2430 |
| 次要文字 | #a2a9b8 | #5b6474 |
| 品牌主色 | #7c5cff | #6a49f5 |
| 品牌辅色 | #34d3ff | #1fa7d8 |

插件不读取 theme 参数时行为不变，仍按自身样式渲染，因此该约定对存量插件无破坏。


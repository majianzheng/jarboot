# 设置页 / 插件管理 — 移动端对等实现说明（PC 端逆向整理）

来源：`jarboot-ui2/src/views/setting/*.vue`、`views/plugins/**`、`services/*.ts`、`components/table-pro.vue`、`components/jarboot-version.vue`，并与 `jarboot-server` 控制器核对。

## 0. 通用约定

| 项 | 说明 |
|---|---|
| 响应包 | `{code:number, msg:string, data:T}`；前端拦截器：`code===0` 或缺省 → 返回 `data.data ?? data`；`code!==0` → toast `msg` 并 reject；HTTP 401 / `code===401` → 跳登录 |
| 鉴权 | 请求头带 token（登录返回）；写接口多数有 `@PrivilegeCheck("<authCode>")`，权限码见 §8 |
| 分页（table-pro） | 请求参数固定为 `page`（**0 基**，state.page-1）、`limit`（默认 10，可选 5/10/20/50/100）；响应读取 `data.rows`、`data.total`；布局 `total, prev, pager, next, sizes, jumper` |
| 表单提交 | 角色接口、用户/Token/白名单接口均用 `multipart/form-data`（FormData），不是 JSON；插件 rename/enable 为 JSON |
| 删除确认 | `ElMessageBox.confirm('<删除> <名称>?', '警告')`；成功后 `tableRef.refresh()` + 成功 toast |

---

## 1. 偏好设置 `setting/preferences-config.vue`（菜单「设置 › 偏好设置」，权限码 `PREFERENCES_CONFIG`）

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 读取系统名称 | GET | `/jarboot/preferences/productName` | `data:string` | 页面挂载时读取，写入 store.productName 与 document.title |
| 系统LOGO（点击上传） | POST | `/jarboot/preferences/image/logo.png`，multipart 字段 `file`（image/png，limit 1） | 成功后清空文件列表，预览刷新为 `LOGO_URL` | 非自动上传，点「保存」时才 submit |
| 系统ICON（点击上传） | POST | `/jarboot/preferences/image/favicon.ico`，multipart `file`（image/x-icon 或 image/png） | 同上 | 同上 |
| 登录背景（点击上传） | POST | `/jarboot/preferences/image/bg.png`，multipart `file`（image/png） | 同上 | 同上；`el-image @load` 置 `hasBg=true` |
| 预览 | GET | `/jarboot/preferences/image/{logo.png\|favicon.ico\|bg.png}` | 二进制图片；文件不存在返回 JSON `ResponseSimple("文件不存在")` | 预览地址带 `?t=Date.now()` 破缓存；每项旁有「下载」链接（`<a download>`） |
| 删除登录背景 | DELETE | `/jarboot/preferences/image/bg.png` | 成功 toast「删除成功」，`hasBg=false` | 仅当 `hasBg && bgUrl.endsWith('.png')` 显示按钮；无确认弹窗 |
| 系统名称 | PUT | `/jarboot/preferences/productName?productName=<string>`（query） | 更新 document.title / store | 校验：空 → warn「产品名称不可为空」 |
| 保存 | — | 点击「保存」：校验名称 → 分别 submit 有待传文件的 el-upload（logo/icon/bg）→ 若名称变化则 PUT | 全部上传完成后 toast「保存成功」并刷新图片/icon；名称未变且无文件 → 「产品名未变动，无需保存」 | 轮询 200ms 检查三路上传成功标记 |

字段表单：系统LOGO / 系统LOGO预览 / 系统ICON / 系统ICON预览 / 登录背景 / 登录背景预览 / 系统名称（el-input，默认 `Jarboot`）。

---

## 2. 系统设置 `setting/common-setting.vue`（「设置 › 系统设置」，无权限码校验，审计「修改系统设置」）

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 读取 | GET | `/api/jarboot/setting/globalSetting` | `data:GlobalSetting`（见下） | 挂载时 + 「刷新」按钮 |
| 提交 | POST | `/api/jarboot/setting/globalSetting`，JSON body = 整个表单（含未显示的 `workspace` 原样回传） | 成功 toast「成功！」 | 「提交」按钮 |

GlobalSetting（后端 `SystemSetting`）：`workspace:string`（不在本页编辑）、`defaultVmOptions:string`（默认的VM参数，placeholder `-Xms512m -Xmx512m`）、`jdkPath:string`（label 固定 "JDK"）、`servicesAutoStart:boolean`（jarboot启动后自动启动服务，switch，默认 false）、`maxStartTime:int`（服务启动最长等待时间（毫秒），min 1000，默认 120000）、`maxExitTime:int`（服务优雅退出最长等待时间（毫秒），min 1000，默认 30000）、`afterServerOfflineExec:string`（服务异常退出后执行的脚本，placeholder `sh xxx.sh`）、`fileChangeShakeTime:int`（服务文件变更监控抖动时间（秒），3–600，默认 5）。无字段级校验规则（`rules = {}`）。

---

## 3. 角色管理 `setting/role-manager.vue`（「设置 › 角色管理」）

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 列表（分页） | GET | `/api/jarboot/role/getRoles?role=&name=&page=&limit=` | `PagedList<RoleInfo>`：`{rows:[{id,role,name}], total}` | 搜索项：角色(role, input)、名字(name, input)；列：角色 / 名字 / 操作 |
| 新增 | PUT | `/api/jarboot/role`，multipart `role`、`name` | 成功 toast，刷新列表 | 抽屉标题「新增角色」 |
| 编辑 | PUT | `/api/jarboot/role/name`，multipart `role`、`name` | 同上 | 抽屉标题「编辑角色」；`role` 输入框禁用 |
| 删除 | DELETE | `/api/jarboot/role?role=<role>` | confirm「删除<role>?」 | 删除按钮对 `ROLE_ADMIN`、`ROLE_SYS` 禁用 |

表单：角色 `role`（input；必填「请输入角色」；新增时可编辑，编辑时禁用）、名字 `name`（input；必填「请输入名字」；长度 1–26）。页脚「取消 / 保存」。
> ⚠ 后端 `getRoles` 形参名为 `pageNo`/`pageSize`，PC 实际发送 `page`/`limit`（见 §9）。

---

## 4. 权限管理 `setting/privilege-manager.vue`（「设置 › 权限管理」）

左右双栏：左「角色」表（分页，layout `prev, pager, next`，高亮当前行，row-key=role，含「刷新」按钮）；右「权限配置 (<角色名>)」树表。

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 左侧角色列表 | GET | `/api/jarboot/role/getRoles?role=&name=&page=&limit=` | 同 §3 | 选中行变化 → 加载右侧 |
| 读取角色权限 | GET | `/api/jarboot/privilege/getPrivilegeByRole?role=<role>` | `data:[{role,authCode,permission:boolean}]` | 合并默认权限 `DEFAULT_PRIVILEGE`（SERVICES_MGR/ONLINE_DEBUG/TOOLS/MONITOR/FILE_MGR=true），再按路由树 `meta.code` 生成节点 |
| 切换访问权限 | PUT | `/api/jarboot/privilege`，multipart `role`、`authCode`、`permission`("true"/"false") | 成功：若当前登录用户拥有该角色则重新拉取自身权限；失败：回滚开关 | 后端 `@PrivilegeCheck("PRIVILEGE_MGR")` |
| 判断是否有权限（service 中存在，页面未用） | GET | `/api/jarboot/privilege?role=&authCode=` | `data:boolean` | — |

权限树：`{authCode, permission, role, children[]}`，列：名字（`$t(authCode)`）/ 访问权限（switch）。`ROLE_SYS` 角色所有开关禁用且恒为 true。权限码集合来自 `router/routes-config.ts` 的 `meta.code`（见 §8）。

---

## 5. 用户管理 `setting/user-manager.vue`（「设置 › 用户列表」，权限码 `USER_LIST`）

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 列表（分页） | GET | `/api/jarboot/user/getUsers?username=&role=&page=&limit=` | `PagedList<User>`：`rows:[{id(string,雪花),username,fullName,roles:"a,b",userDir,createTime,updateTime}], total` | 搜索项：用户(username)、角色(role，单选，选项=角色列表)。列：用户 / 角色(显示角色名,逗号拼接) / 用户目录 / 操作 |
| 角色下拉数据 | GET | `/api/jarboot/role/getRoleList` | `data:[{id,role,name}]` | 过滤掉 `ROLE_SYS`；挂载及打开抽屉时拉取 |
| 用户目录联想 | GET | `/api/jarboot/user/userDirs` | `data:string[]`（工作空间下一级非隐藏目录） | 输入时按 `includes(query)` 过滤 |
| 头像 | GET | `/api/jarboot/user/avatar?username=` | `data:string`（url/base64） | 编辑时预填 |
| 新增 | POST | `/api/jarboot/user`，multipart `username`、`fullName`、`password`、`roles`（逗号拼接）、`userDir`、`avatar`(可选) | 成功 toast，刷新；若为当前用户同步 store | 审计「创建用户」(不记录参数) |
| 编辑 | POST | `/api/jarboot/user/update`，multipart `username`、`fullName`、`roles`、`userDir`、`avatar`(可选) | 同上 | 不含密码 |
| 删除 | DELETE | `/api/jarboot/user`，form `id` | confirm「删除 <username>?」 | 按钮对 `username==='jarboot'` 禁用 |
| 修改密码 | PUT | `/api/jarboot/user`，multipart `username`、`password`、`oldPassword`（非 jarboot 用户必填） | 成功关闭对话框 | 复用 `components/modify-user-dialog.vue`（`reset-password=true`）：字段 旧密码 / 密码 / 确认密码，均必填，确认密码需与密码一致（「两次输入密码不一致!」）；后端仅允许 jarboot 用户或本人修改 |

表单（抽屉，标题「创建用户 / 修改用户」）：头像 avatar（点击「点击修改」→ avatar-cutter 裁剪，返回 url）；用户 username（必填「请输入用户名」，1–26，编辑时禁用）；姓名 fullName（非必填）；角色 roles（多选，必填「请输入角色」，`jarboot` 用户禁用）；用户目录 userDir（autocomplete，非必填）；密码 password / 确认密码 rePassword（仅新增显示，必填，需一致）。页脚「取消 / 保存」。

---

## 6. OpenAPI Token `setting/open-api.vue`（「设置 › OpenAPI」）

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 列表（分页） | GET | `/api/jarboot/user/open-api-token?username=&page=&limit=` | `PagedList<OpenApiToken>`：`rows:[{id,username,token,expireTime(long毫秒|null),createTime}], total` | 搜索项：用户(username)。列：用户 / 授权到期时间 / TOKEN / 创建时间 / 操作 |
| 新建 | POST | `/api/jarboot/user/open-api-token`，multipart `username`、`password`、`expireTimestamp`(可选，毫秒) | `data:string`（token） | 后端先用 username/password 认证，失败抛错；审计「创建OpenApi访问Token」 |
| 删除（吊销） | DELETE | `/api/jarboot/user/open-api-token/{id}` | confirm「删除?」 | — |
| 复制 | — | 剪贴板 `row.token` | toast「已复制」 | — |

到期时间展示：`expireTime` 为空 → 「无限期」；已过期 → 「{time} 已过期」；否则「{time} 剩余： {n天n小时n分n秒}」（每秒刷新）。
表单（抽屉「新增 Open API Token」）：用户 username（必填「请输入用户名」，回车提交）；密码 password（必填「请输入密码」，show-password）；授权到期时间 expireTimestamp（datetime 选择器，禁用今天 0 点之前，`value-format="x"` 毫秒；非必填）。页脚「取消 / 保存」。

---

## 7. 白名单 `setting/trusted-hosts.vue`（「设置 › 白名单」，权限码 `TRUSTED_HOSTS`）

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 列表（不分页） | GET | `/api/jarboot/setting/trustedHost` | `data:string[]`（host/IP） | 前端加 `index` 列（1 起）；列：序号 / IP / 操作 |
| 新增 | POST | `/api/jarboot/setting/trustedHost`，multipart `host` | `ElMessageBox.prompt('IP','新增')` → 成功 toast 并重拉 | 空值忽略 |
| 删除 | DELETE | `/api/jarboot/setting/trustedHost?host=<host>`（query；body 也带 form `host`） | confirm「删除 <host>?」→ 重拉 → toast | 审计「删除白名单」 |

---

## 8. 日志记录 `setting/audit-log.vue`（「设置 › 日志记录」，权限码 `AUDIT_LOG`）

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 列表（分页） | GET | `/api/jarboot/auditLog?username=&operation=&page=&limit=` | `PagedList<AuditLog>`：`rows:[{id,username,operation,method,argument,remoteIp,createTime,updateTime}], total` | 后端按 `createTime DESC`；username/operation 模糊包含匹配。列（中文硬编码）：用户名 / 操作 / 方法 / 参数 / IP地址 / 时间 |

搜索项：用户(username)、操作(operation)，均 input。无写操作。

---

## 9. 插件管理 `plugins/plugin-manager.vue`（菜单「插件」，权限码 `PLUGINS`）

页面：标题「插件」+ 说明；顶部按钮「刷新」「上传插件」；4 个统计卡（已安装插件 / Server 插件 / Agent 插件 / 带界面 `n / total`）；工具栏：搜索框（客户端过滤 showName/name/fileName，忽略大小写）、类型分段「全部 / Server / Agent」（带数量）、卡片/列表视图切换（`localStorage['jarboot-plugin-view']`）；卡片或行：名称、类型标签、`fileName · 大小`、描述、更新时间、启用开关、「重命名」「插件详情」「卸载」图标按钮、「打开界面」/「界面」（hasPage && enabled）/「无界面」（禁用）。`?mock=1` 走演示数据。

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 插件列表 | GET | `/api/jarboot/plugins` | `data:PluginInfo[]`：`{id?,name,showName?,fileName,type:'server'\|'agent',lastModified?(ms),size?(字节),version?,author?,description?,hasPage?:bool,enabled?:bool,feDir?,menu?:string\|null}` | 前端 `normalizePlugin`：缺省字段补 `—`，`enabled!==false` 视为启用，`hasPage!==false` 视为有界面；列表 key = `type:fileName` |
| 插件详情 | GET | `/api/jarboot/plugins/detail?type=&filename=` | `data:PluginDetail`：列表字段 + `pageFiles?:number`、`enabled?`、`loadState?:'LOADED'\|'PENDING_RESTART'\|'DISABLED'\|'UNKNOWN'`、`loadStateText?`、`metaError?:string\|null`、`pageEntry?` | 抽屉打开时按需请求，失败回落列表字段 |
| 重命名 | POST | `/api/jarboot/plugins/rename`，JSON `{type, filename, showName}` | 成功 toast「已重命名为 {name}」并本地更新 showName | 校验：非空「插件名称不能为空」；≤32 字符（按字符计）「插件名称不能超过 32 个的字符」；与原名相同不发请求。卡片内联输入 maxlength=32，Enter 提交 / Esc 或失焦取消 |
| 启用/禁用 | POST | `/api/jarboot/plugins/enable`，JSON `{type, filename, enabled:boolean}` | 成功 toast「已禁用/已启用 {name}，重启 Jarboot 后生效」；重新注册插件菜单与路由 | **禁用需 confirm**「禁用插件」(确认禁用/取消)；启用无确认；`enabled` 后端不可为空 |
| 上传插件 | POST | `/api/jarboot/plugins`，multipart `file`（jar）、`type`（`agent`\|`server`） | 带上传进度；成功 toast「已上传 {name}，重启 Jarboot 后生效」并重拉列表 | 对话框「上传插件」：点击/拖拽选文件（仅 `.jar`，≤50MB，否则 warn）；类型单选 Agent(命令)/Server(服务)，默认 agent；提示「文件会写入 ${JARBOOT_HOME}/plugins/{type}/，重启 Jarboot 后生效。」；按钮「取消 / 上传并安装」（上传中禁用关闭） |
| 卸载插件 | DELETE | `/api/jarboot/plugins?type=&filename=`（**参数走 query**，DELETE body 不参与绑定） | 成功后本地移除并关闭详情，toast「已卸载 {name}」 | 对话框「卸载插件」：「确认删除 <名称>？」+ `PLUGIN_REMOVE_TIP(dir)`；按钮「取消 / 确认卸载」 |
| 打开插件界面 | — | 路由跳转：有菜单声明→插件动态路由；否则 `/plugins/{type}/{feDir|name}` | 已禁用 → warn「插件已禁用，启用后才能打开界面」 | 移动端若无插件页面能力，可只保留管理功能 |

详情抽屉（`plugin-drawer.vue`）：标题「插件详情」、名称可重命名、类型标签、`v{version}`、作者、描述、`metaError`；「基本信息」行：文件 / 插件类型（Server 插件（扩展服务端能力）/ Agent 插件（扩充调试命令））/ 文件大小 / 更新时间 / 加载状态 / 权限要求（需重启 Server 生效 / 需目标进程重启生效）/ 静态资源 `{count} 个文件`（仅有界面且 pageFiles>0）；「插件页面」区：有界面→「页面： fe/{dir}/index.js」，无界面→说明文案。底部按钮：「禁用/启用」「卸载」「关闭」「打开插件界面」(hasPage && enabled)。Esc 关闭。

---

## 10. 升级 / 帮助 `components/jarboot-version.vue`（顶栏「升级」「帮助」，不在 setting 目录但在范围内）

| 功能 | HTTP | 请求 | 响应/处理 | 备注 |
|---|---|---|---|---|
| 帮助对话框 | GET | `/api/jarboot/public/serverRuntime`（store.init） | `ServerRuntimeInfo{version,uuid,host,workspace,masterHost,inDocker,dev,os,jdk,machineCode}` | 显示：系统版本（`v{version} - 单机/集群模式 (Docker)(Dev)`）、机器码、使用手册链接、API 文档 `/api-doc/index.html`（dev 为 `:9899/index.html`）、命令行工具下载 `client-tools.zip`、操作系统、JAVA、DEV、Git 链接 |
| 命令行工具下载 | GET | `/api/jarboot/public/serverRuntime/client-tools.zip` | zip 文件流 | 外链 `<a>` 直接下载 |
| 检查更新 | GET | `/api/jarboot/upgrade/check?force=true\|false` | `data:ReleaseInfo{currentVersion,latestVersion\|null,hasNewVersion,source:'gitee'\|'github'\|null,sources:[{source,ok,error,tagName,version,releaseName,publishedAt,releaseNotesUrl,releaseNotes,assetName,assetSize,downloadUrl}],checkedAt}` | 后端缓存 5 分钟；挂载时静默检查一次（docker/dev 不查），有新版「升级」按钮显示红点；对话框内「重新检查」= force |
| 在线升级 | POST | `/api/jarboot/upgrade/online`，`application/x-www-form-urlencoded`：`source`(auto\|gitee\|github)、`version`(可空=最新)；后端还支持 `dryRun` | 成功后进度走 WebSocket；失败恢复按钮 | 需先有检查结果，否则 warn「检查更新」并触发检查 |
| 从外部链接下载 | POST | `/api/jarboot/upgrade/url`，multipart `url` | 同上 | 空值 warn「请输入升级包URL」 |
| 从本地上传 | POST | `/api/jarboot/upgrade/upload`，multipart `file`（.zip，≤500MB 提示） | 同上 | 未选文件 warn「请选择升级包」 |
| 升级进度（WS） | WS | 消息 `MsgData{event:UPGRADE_PROGRESS, body:JSON "{host,action,msg}"}` | `action` 0 初始化安装包 / 1 文件检验 / 2 开始升级 / -1 升级失败；逐条追加 `[host] 文案: msg` | 重连成功后判定完成：`store.init()`，弹出「升级/重装成功！将会在 ss 秒后刷新」（10s 倒计时） |

升级对话框「升级/重装」：安装包单选 0 在线升级（自动下载安装）/ 1 从外部链接下载 / 2 从本地上传；在线模式显示 当前版本、最新版本（含「发现新版本/已是最新版本」标签、发布说明链接、各来源状态行）、下载源（自动（Gitee 优先）/Gitee/GitHub）、提示「将下载 {name} 并自动安装。升级过程会重启 Jarboot，请先停止所有服务。」；底部「最新版下载」GitHub/Gitee releases 链接；页脚「关闭 / 提交」。`inDocker` → 只显示 docker 镜像构建脚本说明，无提交按钮；`dev` → 警告「开发 / 调试模式不支持升级」。

---

## 11. 权限码 / 菜单对照（`router/routes-config.ts` `meta.code`）

| 菜单 | 路由名 | code | 页面 |
|---|---|---|---|
| 设置 | PAGE_SETTING | `SETTING` | 容器 |
| 偏好设置 | PAGE_PREFERENCES | `PREFERENCES_CONFIG` | §1 |
| 系统设置 | PAGE_COMMON | `SYSTEM_SETTING` | §2 |
| 角色管理 | PAGE_ROLE | `ROLE_MGR` | §3 |
| 用户列表 | PAGE_USER | `USER_LIST` | §5 |
| 权限管理 | PAGE_PRIVILEGE | `PRIVILEGE_MGR` | §4 |
| OpenAPI | PAGE_OPEN_API | `OPEN_API` | §6 |
| 白名单 | PAGE_TRUST_HOSTS | `TRUSTED_HOSTS` | §7 |
| 日志记录 | `audit` | `AUDIT_LOG` | §8 |
| 插件 | PAGE_PLUGINS / PLUGIN_PAGE | `PLUGINS` | §9 |

其他 code：`SERVICES_MGR`、`ONLINE_DEBUG`、`TOOLS`、`MONITOR`、`FILE_MGR`、`TERMINAL`（默认权限 `DEFAULT_PRIVILEGE` 不含 TERMINAL）。后端 `@PrivilegeCheck` 使用的码：`USER_LIST`（创建/删除用户）、`SERVICES_MGR`（服务配置/vmoptions）、`TRUSTED_HOSTS`、`PRIVILEGE_MGR`、`PREFERENCES_CONFIG`、`AUDIT_LOG`（整控制器）。特殊角色：`ROLE_ADMIN`（不可删）、`ROLE_SYS`（不可删、权限恒开）；特殊用户 `jarboot`（不可删、角色不可改）。

## 12. 未解决 / 需核对

1. **分页参数名不一致**：`/user/getUsers`、`/role/getRoles`、`/user/open-api-token` 后端形参为 `pageNo`/`pageSize`(Integer/int)，而 PC 实际发送 `page`/`limit`（0/0 或 null）。PC 当前行为未实测（可能返回空或后端兜底）；移动端建议按后端签名发送 `pageNo`(0 基?)+`pageSize`，并实测确认页码基数。`/auditLog` 后端明确为 `page`/`limit`，与 PC 一致。
2. 响应包 `ResponseSimple`（无 data 的接口）字段定义未逐一核对，前端拦截器以 `code` 判定，缺省视为成功。
3. 插件「打开界面」依赖 PC 动态路由加载 `fe/{dir}/index.js`，移动端是否支持待定。
4. `avatar` 字段为裁剪后的图片 url/base64 字符串（avatar-cutter `return-type="url"`），后端存储方式未深究。

# 移动端对齐文档：服务管理 / 在线诊断 / 工具（监控、文件、终端）

来源：`jarboot-ui2/src`（Vue3 + Element Plus）。行号为 2026-12 快照，仅供定位。

## 0. 通用约定

| 项 | 说明 |
|---|---|
| HTTP 封装 | `src/common/Request.ts`：axios，timeout 30000。响应统一 `ResponseVo{success,msg,data,errorCode,errStack,extraData}`，但前端实际按 **`code`**（0 成功 / 401 未登录）判定：`code!=0` → toast `msg` 并 reject；成功返回 `data ?? data`（data 为空则返回整个 body）。字符串响应原样返回（会尝试 JSON.parse 以 `{`/`[` 开头的字符串）。401 → 跳登录。 |
| 鉴权 | token 存 localStorage `token`（`Bearer ` 前缀）；当前集群主机 localStorage `Access-Cluster-Host`。请求拦截器当前未改写 header（由 cookie/网关处理）。 |
| 集群主机参数 | 几乎所有接口都带可选 `clusterHost`（query / FormData 字段），为空 = 主机本机。在线主机列表：`GET /api/jarboot/cluster/manager/onlineClusterHosts` → `{host:string,name:string}[]`。 |
| 运行时信息 | `GET /api/jarboot/public/serverRuntime` → `ServerRuntimeInfo{version,uuid,host,workspace,masterHost,inDocker,dev,os,jdk,machineCode}`；`GET /api/jarboot/preferences/productName` → string。 |
| 页面路由 | `/services`(`service-mgr`, 服务管理, 权限码 `SERVICES_MGR`)；`/jvm-diagnose`(`jvm-diagnose`, 在线诊断, `ONLINE_DEBUG`) —— 两页共用 `views/services/service-manager.vue`，以 `route.name==='service-mgr'` 区分；`/tools` 下 `/monitor`(`monitor`,资源监控 `MONITOR`)、`/tools/file-manager`(`file-mgr`,文件管理 `FILE_MGR`)、`/tools/terminal`(`terminal`,终端 `TERMINAL`)。 |
| 主 WebSocket | `ws(s)://<host>/jarboot/main/service/ws`（dev 用 `hostname:9899`）。收发均为文本帧。服务端帧格式：**`{sid}\r{event}\r{body}`**（`sid` 可为空串）。客户端心跳：首次 300s 后每 50s 发 `ping`；断线每 15s 重连。 |
| 主 WS 请求体 | JSON ≤ 2048 字符：`{host, service?, sid?, body, func, cols, rows}`；`callFunc(func,sid,host,body)` 只带 `service:''`。 |
| FuncCode | `CMD_FUNC=0`（执行命令，body=命令全文，cols/rows=终端尺寸）、`CANCEL_FUNC=1`、`TRUST_ONCE_FUNC=2`、`CHECK_TRUSTED_FUNC=3`、`DETACH_FUNC=4`、`TRUST_ALWAYS_FUNC=5`、`SESSION_CLOSED_FUNC=6`、`ACTIVE_WINDOW=7`（重放该 sid 控制台历史）、`CLOSE_WINDOW=8`。 |
| MSG_EVENT | `NOTICE=0`、`STD_PRINT=1`、`SERVER_STATUS=2`、`WORKSPACE_CHANGE=3`、`JVM_PROCESS_CHANGE=4`、`GLOBAL_LOADING=5`、`UPGRADE_PROGRESS=6`。 |
| NOTICE 解析 | body 首字符 `0`=成功 / `1`=失败，其后 `{type},{msg}`；type NotifyType：`0 INFO`(toast success) `1 WARN` `2 ERROR` `3 CONSOLE`(追加到控制台行) `4 COMMAND_END`(命令结束，msg 失败时红字) `5 JSON_RESULT`(见下)。 |
| JSON_RESULT | msg 首字符为 `{` 则 `JSON.parse` 后按 **`name`** 字段路由视图：`dashboard`→仪表盘、`jad`→只读源码(`data.source`)、`heapdump`→堆转储视图；否则当普通文本行输出。 |
| STD_PRINT | 直接写入控制台（运行中进程 stdout）。 |
| 状态事件 | `SERVER_STATUS` / `JVM_PROCESS_CHANGE` → body 为状态字符串，sid 定位服务。状态集合：`STARTING`、`RUNNING`(=STATUS_STARTED)、`STOPPING`、`STOPPED`、`SCHEDULING`、`SCHEDULE_TASK_RUNNING`、`ATTACHING`、`ATTACHED`、`NOT_ATTACHED`、`EXITED`、`TRUSTED`、`NOT_TRUSTED`；主机状态 `ONLINE/OFFLINE/AUTH_FAILED`。 |
| 状态→UI | STARTING/STOPPING→面板 loading；STOPPED/SCHEDULING/SCHEDULE_TASK_RUNNING→结束 loading；RUNNING→结束 loading + 聚焦输入框（仅非 pid 服务）；ATTACHING→attaching；ATTACHED→attached；EXITED→NOT_ATTACHED 并刷新 JVM 列表；TRUSTED/NOT_TRUSTED→attached + 状态 ATTACHED，NOT_TRUSTED 触发信任弹窗。 |
| 文件上传 WS | `ws(s)://<host>/jarboot/upload/ws?params=<base64url(JSON)>`，JSON：`{filename,totalSize,dstPath,uploadMode:'home'|'service'|'workspace'|'',baseDir,clusterHost,sendCountOnce,relativePath}`。服务端每帧回 JSON `UploadFileInfo{uploadSize,totalSize,event?,errorMsg?,...}`，`event==='send'` 时客户端继续发二进制块（块 4000 字节，一次发 `sendCountOnce` 块，默认 10MB/s → 2622 块）；`uploadSize>=totalSize` 完成；`errorMsg` 非空 → 暂停并提示「文件传输异常：」。支持暂停/续传（同一 ws）。 |

---

## 1. 服务管理（`/services`）与 在线诊断（`/jvm-diagnose`）

页面：`views/services/service-manager.vue` + `components/service-toolbar.vue`、`instance-tree-item.vue`、`service-config.vue`、`env-dialog.vue`。左树（380px）右控制台面板（每个打开的 sid 一个面板，切换显示）。`SERVICE` 页用 `GET /services` 树；`JVM` 页用 `GET /jvmGroups`。

### 1.1 树与导航

| 功能 | HTTP/WS | 请求 | 响应/处理 | 启用条件/备注 |
|---|---|---|---|---|
| 服务树加载/刷新 | GET `/api/jarboot/cluster/manager/services` | 无参 | `ServiceInstance[]`（嵌套树）：`{host,hostName,name,status,nodeType:1主机/2分组/其它=服务实例,group?,path?,pid:string,remote,trusted,attaching,attached,sid,children?[]}` | 树默认全展开；根为各集群主机节点（`nodeType=1`，标题 `hostName||'localhost'`，状态 OFFLINE/AUTH_FAILED 时加后缀并置灰），下挂分组节点(`nodeType=2`，空名显示「默认组」)，再挂服务叶子。 |
| 搜索过滤 | 无（前端） | — | 按 `name.includes(search)` 过滤树节点 | 搜索框 placeholder「输入调试命令执行」实际仅过滤。 |
| 选中/多选 | 无 | — | 单击叶子 → 加入 `activatedList`（按 sid 去重）并激活其控制台；Ctrl/Cmd+点击 → 累加到 `currentNode` 多选集合；复选框切换同理 | 仅服务页有复选框。 |
| 双击 | — | 服务页：双击名字 = 启动该服务；JVM 页：双击 = Attach | — |
| 状态图标 | — | — | 服务页：STOPPED 实心对勾(灰)/RUNNING 播放(绿)/STOPPING 旋转(红)/SCHEDULING 定时器闪烁(黄)/SCHEDULE_TASK_RUNNING 定时器闪烁(绿)/STARTING 旋转(蓝)。JVM 页：attaching→旋转；ATTACHED→远程用 icon-remote 否则 icon-debug(运行色)；其余 icon-debug(停止色) | tooltip = 状态文案。 |
| WS 重连/工作空间变化 | WS 订阅 `RECONNECTED`、`WORKSPACE_CHANGE(3)` | — | 重新拉树（`reload()`/`reloadJvmList()`）；重连成功后对每个激活面板发 `ACTIVE_WINDOW(7)` | 每次 ping 也会对激活面板发 `ACTIVE_WINDOW`。 |

### 1.2 工具栏按钮（`service-toolbar.vue`）

| 功能 | HTTP/WS | 请求 | 响应/处理 | 启用条件/备注 |
|---|---|---|---|---|
| 启动 | POST `/api/jarboot/cluster/manager/startServices` | body `ServiceInstance[]`（多选时展开分组 children，按 `host-name` 去重，仅叶子） | 成功 toast；状态由 WS `SERVER_STATUS` 推送 | **无确认、无状态校验**（服务端裁决）；仅服务页。 |
| 停止 | POST `.../stopServices` | 同上 | 同上 | 仅服务页。 |
| 重启 | POST `.../restartServices` | 同上 | 同上 | 仅服务页。 |
| 刷新 | GET `/services`（JVM 页 `/jvmGroups`） | — | 重载树 | 两页皆有。 |
| 新增 | — | 打开配置抽屉（见 1.4） | — | 仅服务页。 |
| 仪表盘 | WS `CMD_FUNC(0)` | body=`dashboard`, cols=1,rows=1 | JSON_RESULT → `dashboard` 视图（见 1.3） | 两页皆有；`activated.sid` 为空时禁用。 |
| 导入 | WS 上传 | file(仅 `.zip`) → `upload(file,'service','','.cache/temp/<name去.zip>',clusterHost=lastClickedNode.host||'')` | info「开始上传文件{name}...」；上传完成仅 console | 仅服务页；`importing` 期间防重入。导入后的解压/注册由服务端完成。`POST /importService`(multipart file+clusterHost) 存在于 `ClusterManager.ts:105` 但当前 UI **未使用**。 |
| 导出 | GET `/api/jarboot/cluster/manager/exportService/{name}.zip?clusterHost=` | 路径参数 name，query clusterHost | 浏览器直接下载 `name.zip` | 仅服务页；需选中一个服务叶子（`lastClickedNode.sid` 且 nodeType∉{1,2}）。 |
| 删除 | POST `.../deleteService` | body `ServiceInstance[]`（选中叶子） | 成功 toast | 无选中禁用；任一选中 `status!=='STOPPED'` → warn「删除的服务{name}正在运行中，请先终止！」并中止；确认框「该操作将会彻底删除服务的相关信息，是否继续？」。 |

### 1.3 控制台面板（`components/super-panel/*`）

| 功能 | HTTP/WS | 请求 | 响应/处理 | 启用条件/备注 |
|---|---|---|---|---|
| 执行诊断命令 | WS `CMD_FUNC` | `{host,service:name,sid,body:<命令全文含参数>,func:0,cols=floor(w/8),rows=floor(h/16)-1}` | 输出经 `STD_PRINT`/`NOTICE` 流式写入；`COMMAND_END` 结束；`JSON_RESULT` 渲染视图 | 执行中忽略输入；面板标题 `{hostName} / {name}`；提示符 `$ `；启动横幅含文档链接，提示「try running `help`」。 |
| 取消命令 | WS `CANCEL_FUNC(1)` | `{host,sid,func:1,service:'',body:''}` | 停止执行，回到提示符 | 执行中显示「取消」按钮；Ctrl+C 同时复制选区并发取消。状态变为 STOPPED/STOPPING/EXITED 时自动取消。 |
| 关闭面板 | WS `CLOSE_WINDOW(8)` | 同上 func=8 | 关闭前若在执行则先 `CANCEL` | — |
| 激活面板 | WS `ACTIVE_WINDOW(7)` | func=7 | 服务端重放该 sid 的历史输出 | 面板 `onReady`、重连、ping 时发送。 |
| 清空/滚动/自动滚动 | 内部 pubsub | — | CLEAR_CONSOLE / SCROLL_TO_TOP / SCROLL_TO_END 开关 | 工具栏按钮：清空、滚动到顶部、自动滚动到底部。 |
| 历史记录 | 本地 | — | 每面板最多 100 条，连续重复不入库；↑/↓ 切换 | — |
| 搜索 | 本地 xterm search | — | Ctrl/Cmd+F；Alt+C 大小写、Alt+W 全词、Alt+R 正则；Enter 下一个、Shift+Enter 上一个、Esc 关闭 | — |
| 快捷命令 | pubsub `QUICK_EXEC_CMD` | — | 若正在执行则 info「正在执行命令："{command}"，请先停止命令再执行」 | — |
| Attach（JVM 页） | POST `/api/jarboot/cluster/manager/attach` | FormData `host`, `pid`(string) | 成功后状态经 WS `JVM_PROCESS_CHANGE` 推送 ATTACHING→ATTACHED | 行内「Attach」按钮（icon Connection）；双击进程名亦可；需 `status!==ATTACHED && !attached`。 |
| Detach（JVM 页） | WS `DETACH_FUNC(4)` | `{host,sid,func:4,service:'',body:''}` | 断开附加 | 行内「Detach」按钮，仅 `status===ATTACHED || attached`；无 sid 直接返回；**远程主机时先确认**「Detach将断开远程连接，断开后将从列表中移除，是否继续？」 |
| 信任远程主机 | WS `TRUST_ONCE_FUNC(2)` / `TRUST_ALWAYS_FUNC(5)` | `{host,service,sid,body:<remote host>,func}` | 成功 → `TRUSTED`（追加「获取授权成功！」）；否则再次 `NOT_TRUSTED` | 收到 `NOT_TRUSTED` 事件且 `service.remote` 非空时弹「警告」：正文「未知的远程主机{remote}，是否信任？」，按钮 取消 / 信任一次 / 始终信任。 |
| 堆转储下载 | GET `/api/jarboot/cluster/manager/download?file={encrypted}&clusterHost=` | query `file`=JSON 结果中的 `encrypted`（encodeURIComponent） | 下载 blob，保存名 `dumpFile || 'heapdump.hprof'` | `heapdump` 命令返回 `{name:'heapdump',dumpFile,encrypted}`；远程（remote 非 localhost/127.0.0.1）时仅提示「Dump file is stored in remote server …」不提供下载。 |
| jad 查看 | — | `jad` 命令 | 结果 `{name:'jad',source}` 以只读代码编辑器展示 | — |

**`dashboard` 命令返回 JSON（顶层键）**：

| 键 | 结构 | 用途 |
|---|---|---|
| `name` | `"dashboard"` | 视图路由 |
| `threads` | `[{id,name,group,priority,state,cpu,deltaTime,time,interrupted,daemon}]` | 线程表：state 颜色 NEW 青/RUNNABLE 绿/BLOCKED 红/WAITING 黄/TIMED_WAITING 紫/TERMINATED 蓝；cpu ≤5 绿、≤15 紫、否则红 |
| `memoryInfo` | `{heap:[{name,total,used,max}], nonheap:[{name,total,used,max}]}`（字节，展示 Mb=/1024/1024 保留 2 位） | 内存分代柱状图（堆/非堆切换、按池名筛选），折线图 已提交=total / 已用=used |
| `runtimeInfo` | `{timestamp,osName,osVersion,javaVersion,javaHome,systemLoadAverage,processors,uptime}` | 「运行时信息」tab；`timestamp` 作所有折线图 X 轴 |
| `gcInfos` | `[{name,collectionCount,collectionTime}]` | GC 统计 |

仪表盘每 5s 刷新一次（历史最多 500 点，缺省按 +5000ms 补点）；tab：概览 / 线程 / 运行时信息。概览含：活动线程（RUNNABLE 数 + 总数，副标题 峰值）、堆内存折线、CPU 占用（Σ threads[].cpu）、内存分代柱图。

### 1.4 服务配置抽屉（`service-config.vue`，标题「新增」/「编辑」）

| 功能 | HTTP/WS | 请求 | 响应/处理 | 启用条件/备注 |
|---|---|---|---|---|
| 读取配置 | POST `.../serviceSetting` | body `ServiceInstance`（叶子上「编辑」按钮） | `ServerSetting` → 填充表单 | — |
| 保存 | POST `.../saveServiceSetting` | body `ServerSetting`：`{host,name,group,applicationType:'java'|'shell'|'executable',command,vm,vmContent,args,jdkPath,workDirectory,envs:string[],autoStart:true|false|null,priority:1-9999,scheduleType:'once'|'long-times'|'cron'|'restart-cron',cron,daemon,fileUpdateWatch,sid,workspace,serviceDir,lastModified}` | 成功 → 关闭 + toast「成功！」 | 校验：`name` 必填 1–32 字符；`applicationType` 必填。`host` 为空取当前集群主机；`autoStart===-1`(跟随系统配置) 保存为 `null`。 |
| VM 参数文件读取 | POST `.../getVmOptions` | body `ServerSetting` | string（vmoptions 文件内容） | 仅 java；输入 `vm` 文件名防抖 500ms 后拉取；「编辑」按钮切换显示/隐藏内容编辑器（mode text/x-properties，高 200）。默认文件 `boot.vmoptions`（服务目录下）。 |
| 服务目录文件管理 | 见 §3 | `baseDir = <userDir>/<name>`，`withRoot=true`，`clusterHost=form.host` | 行工具：下载/编辑/删除/上传/新增文件/新增文件夹 | 新增时显示「保存配置以便启用文件管理」+ 保存按钮（`saveAndInit`：保存后置 `isNew=false` 并用 `serviceSetting` 重新加载）。 |
| 环境变量 | 无 | 弹窗 `env-dialog` | 见下 | 只读输入框显示 `envs.join(',')`，placeholder「support .env file, eg: ENV1=val1,ENV2=val2」，「编辑」打开弹窗。运行时服务端会合并工作目录下 `.env`。 |

表单字段（zh-CN 标签）：名字、组（「输入分组名，便于管理」）、应用类型(java/shell)、启动命令（java 示例：「示例： 1) -jar xx.jar 2) MainClassName 3) -cp xx.jar *.*.MainClass mainMethod 4) -classpath **.jar *.*.ClassName」；shell：「eg: 1) sh xxx.sh 2) ./app.exe 3) echo Hello!」）、VM参数、程序传入参数、JDK（「JDK home path, need JDK17+」）、工作目录（提示「为空时默认为服务目录…」）、环境变量、自启动（-1 跟随系统配置「☛ SETTING > SYSTEM_SETTING > AUTO_START_AFTER_INIT」 / false 不自动启动 / true 自动启动）、启动优先级（1–9999，提示按优先级从大到小启动、停止相反）、运行计划（单次执行/长期运行/定时任务/定时重启；cron 类显示 cron 输入组件；长期运行/定时重启显示「进程守护」「文件路径监控」开关）、服务目录。

### 1.5 环境变量弹窗（`env-dialog.vue`）

- 入参 `envs: string[]`（形如 `K=V`，按首个 `=` 切分，值含 `=` 时保留剩余部分，两端 trim）。
- 表格列：「变量」「值」；按钮 新增 / 编辑（未选行禁用） / 删除（确认「删除?」）；行内亦有编辑/删除图标。
- 子弹窗「新增环境变量」/「编辑环境变量」：两个输入框 key/value；key 为空则忽略。
- 底部 取消 / 确认 → 回传 `${key}=${value}`[]。

---

## 2. 资源监控（`/tools/monitor`，`views/tools/monitor.vue`）

| 功能 | HTTP/WS | 请求 | 响应/处理 | 启用条件/备注 |
|---|---|---|---|---|
| 集群主机列表 | GET `/api/jarboot/cluster/manager/onlineClusterHosts` | — | `{host,name}[]`；下拉「集群主机」，切换即 reload | 默认 `basic.host`。 |
| 实时指标 | GET `/api/jarboot/monitor/server` | query `clusterNode=<host>`（可空） | `data`: `cpu{used,total,sys,free,cpuNum}`；`mem{total,used,free}`(字节)；`jvm{total,free,name,version,startTime(ms),runTime(ms),home}`；`sysFiles[{typeName,dirName,usage(%),sysTypeName,total,used,free}]`(字符串)；`sys{computerName,osName,osArch}` | 见下方卡片计算。 |
| 历史趋势 | GET `/api/jarboot/monitor/history` | query `clusterNode?`, `start=now-range*60000`, `end=now` | `[{sampleTime(ms),cpuUsed,cpuSys,cpuFree,memUsed,memTotal,jvmUsed,jvmTotal}]`：cpu* 为百分比数值，mem/jvm 为字节 | 折线图：CPU 历史趋势(user/sys/idle %)、内存历史趋势(memUsed/memTotal %)、JVM 历史趋势(jvmUsed/jvmTotal %)，X 轴 HH:mm，Y 0–100%。历史范围选项：最近30分钟 / 1小时 / 6小时。 |
| 自动刷新 | — | 定时器 `setTimeout(reload, interval*1000)` | 每轮同时重拉 server + history | 开关「自动刷新」默认开；间隔输入 3–60 秒，默认 5；手动「刷新」按钮。 |

卡片取值：CPU — 核心数=`cpuNum`，用户使用率=`used/total*100`，系统使用率=`sys/total*100`，当前空闲率=`free/total*100`（进度条）。内存 — 总内存/已用内存/剩余内存 两列(物理 mem / JVM jvm，formatBytes)；使用率 mem=`used/total%`、jvm=`(total-free)/total%`。服务器信息：服务器名称=`sys.computerName`、操作系统=`osName`、系统架构=`osArch`。JVM 信息：运行时名称=`jvm.name`、版本、启动时间=`startTime`、运行时长=`runTime`(格式化 d h m s)、安装路径=`jvm.home`。

---

## 3. 文件管理（`/tools/file-manager`，`views/tools/file-browse.vue` + `components/file-manager/*`）

所有接口 `urlBase=/api/jarboot/file-manager`，**均为 multipart FormData**（`src/services/FileService.ts`）。节点 `FileNode{name,parent?,key,directory,progress,size?,modifyTime(ms),leaf,children?[]}`。路径解析 `parseFilePath(node, baseDir)`：沿父链用 `/` 拼 name，前缀 baseDir；无 parent 则为 baseDir。

| 功能 | HTTP/WS | 请求 | 响应/处理 | 启用条件/备注 |
|---|---|---|---|---|
| 列目录 | POST `/list` | FormData `baseDir`, `withRoot`('true'/'false'), `clusterHost?` | `FileNode[]` | 根：`baseDir=userStore.userDir`, `withRoot=true`（根节点名显示集群主机名，离线时加「 (OFFLINE)」）；展开目录时 `baseDir=parseFilePath(node)`, `withRoot=false`；返回空数组 → 标记叶子。每台在线集群主机一棵树；无集群则单棵。 |
| 读文本 | POST `/file/text` | FormData `path` | string 文件内容 | 仅 `!directory && canEdit(name)`（CodeMirror 能识别扩展名，或 .cmd/.bat/.ps1/.csv/.tsv/.dat）；编辑时若不可编辑先确认「文件不是文本类型，是否继续编辑？」 |
| 保存 | POST `/text` | `path`, `content` | string key | 文件页：右侧 el-tabs 多标签（按 key 去重），修改后标签带保存图标；点保存或 Ctrl+S；关闭已修改标签确认「文件已修改，是否保存！」后保存。 |
| 新建文件 | POST `/text/create` | `path`, `content` | string key | 先 prompt 文件名（「新增文件」），空内容打开编辑器，保存时调用。 |
| 新建文件夹 | POST `/directory` | `path=<dir>/<name>` | string key | prompt「新增文件夹」；空名 warn「Name is empty!」；成功刷新树 + toast。 |
| 上传 | WS 上传 `/jarboot/upload/ws` | `uploadMode='workspace'`, `baseDir=''`, `path=目标目录`, `clusterHost` | 进度条弹层；完成后刷新树并选中上传文件；toast「上传 {filename} 成功！」 | 目标为目录（右键文件时用其父目录）；`accept=*/*`。 |
| 下载 | POST `/file/download` | FormData `path`（XHR，responseType blob） | 保存为节点 name | 仅文件；失败提示「下载失败，状态码：N」。 |
| 删除 | DELETE `/file/delete` | query `path`, `clusterHost` | string | 确认「删除{path}?」→ 移除节点、选中父目录、toast。 |
| 刷新 | POST `/list` | 同列目录 | — | 根行工具显示。 |
| 提示信息 | — | — | tooltip：名称；目录「数量: n」；文件「大小: size」；「修改时间」 | — |

操作入口：行内工具按钮（download/edit/delete/upload/addFile/addFolder 由 `rowTools` 控制）+ 右键菜单（上传、新增文件、新增文件夹、下载(仅文件)、删除）。**PC 端没有重命名/复制/移动/压缩/解压功能**。

---

## 4. 终端（`/tools/terminal`，`views/tools/web-terminal.vue` + `components/terminal.vue`）

| 功能 | HTTP/WS | 请求 | 响应/处理 | 启用条件/备注 |
|---|---|---|---|---|
| 新建终端 | — | 按钮「新建终端」→ 若 `onlineClusterHosts` 非空弹主机选择框（「连接」按钮）否则直接连本机 | 以 Tab 方式多开，标签「Terminal」 | 每个终端 `onDisconnected` → error「Terminal disconnected!」。 |
| 连接 | WS `ws(s)://<host>/jarboot/main/terminal/ws?col=&row=&userDir=&clusterHost=` | `col=floor(width/8)`, `row=floor(height/16)-1`, `userDir=userStore.userDir`, `clusterHost` 可选 | 使用 xterm `AttachAddon`：收到的文本/二进制直接写终端，键盘输入直接 send；`onopen` 置 loading=false，`onerror/onclose` 写「连接出现错误！」/「连接断开！」 | 初始 loading 蒙层。 |
| 尺寸变化 | 同一 WS | 客户端发 JSON `{col,row}`（Blob text/plain） | 服务端调整 pty | 尺寸变化防抖 1s（maxWait 3s）。 |
| 搜索 | 本地 xterm search | — | Ctrl/Cmd+F 打开搜索条；Alt+C/W/R 切换；Enter/Shift+Enter 上一个下一个；Esc 关闭；显示「第{index}项，共{cnt}项」/「无结果」 | — |
| 复制/粘贴 | — | Ctrl+C 有选区时复制并 toast「已复制」；Ctrl+V 交给浏览器粘贴 | — | 无选区 Ctrl+C 透传为中断。 |
| 关闭 | 组件卸载关闭 WS、销毁终端 | — | — | — |

终端无命令历史/补全逻辑（完全由远端 shell 提供）。

---

## 5. 未解析 / 注意事项

- `jad`、`heapdump` 等命令的完整命令清单由服务端 agent 提供（`help` 命令输出），前端仅硬编码三个视图路由（dashboard/jad/heapdump）；其它命令结果只作文本/JSON 行显示。
- `ClusterManager.importService`（`POST /importService` multipart）未被 UI 调用；导入走 WS 上传 `uploadMode='service'` 到 `.cache/temp/<name>`。
- `ServiceManager.ts`（`/api/jarboot/services/*`：groups/startService/stopService/restartService/oneClick*/attach?pid/base64Encoder）为旧接口，当前页面未使用。
- `serverRuntime` 中的 `machineCode/inDocker/dev` 等字段本页面组未直接使用（由 `basicStore` 全局持有）。

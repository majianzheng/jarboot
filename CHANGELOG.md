## 3.5.4（12，2026）
热修复版本：解决 agent 包混入 jackson 导致宿主应用接口报错、demo-server 在无桌面服务器上无法启动的问题，并让服务启动失败时在控制台直接看到报错原因。
### bug修复
- 修复 jarboot-agent.jar 打入了 jackson-databind / slf4j-api 的问题：agent 通过 -javaagent 挂在宿主应用 system classpath 上，重复的 jackson 会导致宿主应用接口报 `IncompatibleClassChangeError: AnnotationCollector$OneAnnotation does not implement Annotations`（此前的临时方案为重新打包 agent），现 agent 包仅保留自身与 jarboot-api 的类（2.0M → 约 50K）
- jarboot-agent 的普通 jar 也写入 Premain-Class / Agent-Class 等 manifest 属性，避免误用不带这些属性的 jar 时报 `Failed to find Premain-Class manifest attribute`
- demo-server 自动检测桌面环境：无 DISPLAY / 无图形库 / 设置了 java.awt.headless 时与 Docker 模式一致，仅运行控制台逻辑，不再抛 `HeadlessException`
- Linux 下服务进程的 stderr 不再直接丢弃，而是写入 `$JARBOOT_HOME/logs/<服务sid>.startup.log`；等待连接超时时控制台回显该日志与 jarboot-agent.log 的末尾内容，不再只提示 `connect timeout!`。同时也避免了后台进程 stderr 写入无人读取的管道、输出过多时被阻塞的问题
### 安全加固
- 服务启动日志路径中的服务 sid 改为白名单校验（与启动脚本一致），拒绝 `../`、分隔符、控制字符等非法值

## 3.5.3（12，2026）
全新的移动端控制台与 AI 助手：手机、Pad 访问时自动切换到专属移动界面，功能与 PC 端对齐；内置 AI 助手插件，支持接入任意 OpenAI 兼容/Anthropic 模型；MCP 服务改为独立插件；新增在线升级、资源监控历史图表与控制台输出回放；启用全新 Logo。
### 新特性
- 新增移动端控制台（Vue 3 + Vant 4，独立模块 jarboot-mobile）：服务端按 User-Agent 自动识别手机/Pad 并切换到移动版，打包进发行包 fe/jarboot/m，支持暗色主题与中英文
- 移动端功能与 PC 对齐：服务启停/重启/批量操作/导入导出/新增与配置、JVM 在线诊断（Attach/Detach）、控制台（实时日志、dashboard 面板、jad、heapdump 下载、取消执行、信任远程主机）、终端、文件管理、资源监控历史图表、插件管理、全部设置页（偏好/系统/用户/角色/权限/OpenAPI Token/白名单/审计）、关于与在线升级
- 移动端可直接打开 PC 插件页面（兼容模式），非移动原生的插件在手机上同样可用
- 新增 AI 助手插件 plugins/ai-chat-plugin：内置 PC 与移动端对话界面，支持任意 OpenAI 兼容/Anthropic 服务商、多服务商与多模型管理、显示名称、上下文窗口、推理等级档位、多会话、上下文压缩、附件、工具调用（服务查询与启停、在线诊断命令、脚本、联网搜索）
- MCP over HTTP 改为独立 server 插件 plugins/mcp-plugin（JSON-RPC 2.0），jarboot 主服务不再内嵌 MCP 服务，页面提供接入说明
- 新增插件开发帮助插件 plugins/develop-help-plugin（开发文档、示例接口与在线调试，同时作为 server 类型插件模板），移除 demo-server-plugin
- 插件页面改为由控制台运行期直接加载渲染（不再使用 iframe），提供 window.Jarboot SDK（vue/router/elementPlus/request/stores/多语言/注册页面）
- 插件在 jarboot-plugin.properties 中自行声明菜单位置（顶级菜单或挂到已有菜单下）
- 支持启用/禁用插件：禁用的 server 插件不注册 Spring Bean，禁用的 agent 插件不追加到目标进程类路径，可随时再启用
- shell-plugin 为在线诊断扩充 cat/ls/cd/pwd/sh 等命令
- 新增在线升级：检查 Gitee/GitHub 最新版本、在线升级或上传安装包升级，进度实时推送；移动端"关于"页同样可用
- 资源监控新增历史指标落库与趋势图（30 分钟/1 小时/6 小时），支持自动刷新间隔配置与集群节点切换
- 服务控制台历史输出在服务端缓存，刷新页面或重新打开控制台时自动回放
- 文件管理支持上传与重命名
- client-cli 重做终端与帮助系统（移除 JLine 依赖），支持 token 登录与 --json 输出
- 服务端与 Agent 的通信协议改为 JSON，移除 Java 序列化
- 全新 Logo 与图标，登录页支持自定义背景
- 新增 GitHub Actions 发布流程，发布包文件名带版本号（jarboot-bin-v3.5.2.zip），tag 与 pom 版本不一致时构建失败
- 发布流程可同时构建并推送 Docker 镜像到 Docker Hub、GitHub Container Registry 与阿里云 ACR（可选）
- 新增 CI（后端单测 + 前端构建）与 Dependabot 依赖更新配置（Maven 与 GitHub Actions）
- PC 与移动端前端依赖升级到最新稳定版
- 新增插件管理页面，支持卡片/列表视图、关键字搜索、Server/Agent 类型筛选和插件数量统计
- 新增插件上传（支持拖拽、进度显示），插件详情展示版本、作者、描述、文件大小、更新时间、加载状态、页面资源数量和入口地址
- 支持在线重命名插件显示名称并持久化保存，卸载插件时同步删除 jar 与 fe 下的插件页面目录
- 支持插件 jar 内置页面：page/ 自动解包到 fe/{插件名}/，通过 /{插件名}/index.html 访问
- 插件旧地址 /jarboot/plugins/page/... 自动 301 跳转到新的静态资源地址
- 插件页面支持跟随控制台亮/暗主题，支持 ?theme=dark|light 参数与父窗口主题消息
- 新增 server 类型插件模板 plugins/demo-server-plugin，包含后端接口、独立页面、元数据和开发文档
- 发行包默认打入 server 插件模板，jar 放入 plugins/server 即可加载
- 插件页面静态资源放行字体、wasm、json 等文件类型，接口仍保持登录鉴权
- 审计日志支持 show_param=false，创建用户、修改密码等操作不再记录密码等敏感参数
### bug修复
- 修复插件被禁用后仍随 classpath 加载的问题
- 修复前端刷新后控制台历史输出丢失的问题
- 修复移动端启动服务时因服务无 host 信息被误拦截的问题
- 修复 AI 助手会话接口的路径穿越问题：请求中的 sessionId 不再直接作为文件名，改为白名单校验并仅在会话目录内精确匹配
- 修复 PathGuard 在 Linux 上不把反斜杠视为路径分隔符的问题，`..\\` 形式的越界路径在所有平台上都会被拒绝
- 文件管理返回的子节点按名称排序，不再依赖文件系统顺序
- AI 脚本工具生成的临时 PowerShell 脚本改存于 Jarboot 数据目录下的私有随机目录
- 发布流程：阿里云 ACR 推送镜像时关闭 provenance 证明清单（ACR 不支持）；重新发布同一版本时自动跳过 Maven Central 部署
- GitHub Actions 升级 actions/checkout@v7、actions/setup-java@v6、actions/setup-node@v7，消除 Node 20 弃用警告
- Dockerfile 清理构建警告（ENV 改为 key=value、WORKDIR 使用绝对路径）
- 修复删除插件时 type/filename 参数无法绑定导致删除失败的问题
- 修复开发环境插件页面 404，补充 VITE_PLUGIN_PAGE_ORIGIN 与静态资源目录配置
- 修复帮助弹窗缺少“操作系统”国际化文案的问题
### 安全加固
- 全面收敛路径操作：文件管理、服务配置、VM 选项、用户目录、插件与偏好资源、PID 文件、解压等所有涉及用户输入的路径统一经 PathGuard 校验，禁止越出工作空间/日志目录（含软链接逃逸与 zip slip）
- 下载任意文件仅限日志目录内的堆转储文件；服务名、用户目录、文件名在保存时即校验
- 启动命令、VM 参数、程序参数与环境变量禁止换行等控制字符，防止注入额外脚本行；在线升级不再拼接 shell 命令
- HTTP 工具类校验 URL（仅 http/https、拒绝控制字符与 userinfo），所有出站请求统一走校验入口
- 登录 Cookie 增加 HttpOnly、SameSite=Lax，HTTPS 下自动带 Secure
- 新增同源校验过滤器：携带 Origin 的写请求必须同源，拦截跨站请求（CLI / MCP 等不带 Origin 的客户端不受影响）
- AES 加密由 ECB 升级为 GCM（随机 IV），兼容解密历史 ECB 数据
- 修复响应头拆分与插件页面 XSS 隐患

## 3.3.0（8，2025）
修复已知的bug，修复已知的bug，推出docker compose部署策略，文件上传websocket服务（/jarboot/upload/ws）传入参数格式修改（json字符串base64 url编码）
### 新特性
- 启动时支持通过环境变量初始化账号（JARBOOT_USER）和密码（JARBOOT_DEFAULT_PWD）
- 服务配置新增是否自动启动配置项，配置自启动时在jarboot启动后会自动启动该服务
- 可通过-Dstart.wait.time=30000指定最大的启动等待时间
- client-cli支持通过token登录，可通过环境变量或-token参数传入
- 新增docker compose集群及单节点的配置文件示例
- 新增软件升级脚本，可通过脚本一键升级jarboot，执行`bin/upgrade.sh`或`bin/windows/upgrade.bat`
- 新增软件升级功能，可在界面上点击升级，选择安装包或安装包下载连接，可一键升级
- 新增定时重启服务配置，可使用CRON表达式配置重启计划
- .env文件支持，可通过工作目录下的.env文件配置环境变量
- 服务配置界面增加提示信息，鼠标移到提示信息图标上可查看更多帮助信息
### bug修复
- 打印日志太多时异常掉线问题，The remote endpoint was in state \[BINARY_FULL_WRITING\] which is an invalid state for called method
- 集群模式下文件上传到另一节点时，服务名为中文时上传文件失败问题
- 修复使用docker compose集群模式下节点认证失败问题
- 断开重连时新增cookie校验功能，校验失败则退出登录

## 3.2.0（5，2025）
鉴于部分功能的需要，运行环境升级，需JDK17或更高版本的JDK
### 新特性
- Shell类型服务功能升级，修复脚本中启动的程序无法关闭的问题，关闭进程时会关闭其关联的所有子进程
- 新增OpenAPI界面，可创建token以便为第三方应用接入，支持自定义授权时间
- 终端界面支持搜索，点击右上角搜索按钮或Ctrl+F开启搜索界面
- 终端界面光标支持左右移动，输入、退格、删除键支持
- 终端界面支持鼠标选择字符串复制、粘贴功能
- 终端界面支持中文宽字符输入及光标左右移动
- 登录界面，支持自定义背景图，在【设置】>【偏好设置】中可配置登录背景
### bug修复
- 终端界面在Windows环境下无法使用鼠标选中字符的问题
- 修复服务配置点取消无响应bug
- maven-jar-plugin插件打包的springboot打包的项目用java应用类型启动报错，No auto configuration classes found
- 用户头像更新报错bug
- 集群模式下定时任务区分节点


## 3.1.5（3，2025）
spring-boot做web服务时会在临时目录产生缓存，长期使用时会产生大量缓存文件这是springboot做web的通病，本次更新将所有jarboot管理的web服务的缓存垃圾统一管理，并定时清理。
### 新特性
- 服务器资源监控
- 使用spring-boot做web的服务所产生的缓存垃圾由jarboot统一管理
- 定时清理垃圾缓存，防止服务产生的垃圾过多导致的问题
- Cookie过期重新登录默认返回登出前的页面
- 服务异常退出时增加审计日志
### bug修复
- /tmp目录中产生大量临时文件问题
- 集群模式下websocket鉴权bug
- springboot自定义打包下启动报No auto configuration classes found...的问题
- chrome下服务导出bug，以及部分国际化问题
- 修复服务配置点取消无响应bug

## 3.1.4（11，2024）
### 新特性
- client-cli service命令新增status选型，支持查看指定服务的状态
- 敏感操作记录日志文件
### bug修复
- /tmp目录中产生大量临时文件问题
- 集群模式下websocket鉴权bug


## 3.1.3（11，2024）
client-cli新增deploy命令，支持操作系统内置命令；新增操作日志
### 新特性
- client-cli新增deploy命令
- client-cli支持操作系统内置命令
- 升级spring-boot版本修复部分安全告警
- 新增操作日志，启停服务、修改配置均会记录到操作日志
- API接口权限校验增强
- token存放到cookie
### bug修复
- 偏好设置，系统名称设置中文后重启后乱码
- 集群模式时client-cli部分功能异常问题

## 3.1.2（8，2024）
紧急bug修复
### 新特性
- 终端支持复制粘贴快捷键
### bug修复
- heapdump无法下载问题
- 长时间未唤醒时状态不一致及消息不及时问题
- 修复安装路径中存在中文时启动失败问题
- 修复安装路径中存在空格时无法正常启动的问题

## 3.1.1（8，2024）
新增命令行工具修复新发现得bug，以及前端界面优化
### 新特性
- 新增命令行工具脚本client-cli.sh
- 完善命令行工具脚本client-cli.sh，新增help、info等命令，支持传入命令执行
- 新增偏好设置，可自定义系统的LOGO，ICON和标题
- 将原先的版本显示和文档合并为帮助，帮助对话框cd显示系统信息、使用手册、API等，并提供命令行工具下载
- 文件上传进度条更加精确
### bug修复
- 集群模式文件无法上传的bug
- 文件管理无法删除文件的bug
- 启动shell类型的服务时，不能有效的关闭进程的问题

## 3.1.0（5，2024）
新增命令行工具修复新发现得bug，以及前端界面优化
### 新特性
- 新增命令行工具脚本client-cli.sh
### bug修复
- 修复jdk中含空格时启动失败问题
- 文件上传进度显示修正

## 3.0.0（12，2023）
3.0.0跨越式升级，新增暗黑主题，支持主题跟随系统变化，集群模式支持，多个jarboot服务可集群管理，并且，不再局限与仅支持Java程序，可支持Shell脚本、二进制可执行文件等其他编程语言编写的程序。
### 新特性
- 白色主题和暗黑主题可按日起日落自动切换
- 不再局限于只支持Java程序，支持启动Shell脚本、二进制等程序
- 新增工具菜单：文件浏览器、终端(需要JDK11或以上版本)、文本及代码编辑
- dashboard界面使用图表展示，可记录历史趋势
- 用户域隔离，每个账号可配置使用独立的目录
- 默认使用启动jarboot的JDK启动服务进程
- 进程启动优化，jarboot关闭时其启动的子进程不再跟随关闭，环境变量继承系统
- 服务目录变更监控优化，不再只支持jar文件的监控，可通过配置文件配置需要排除监控的文件
- 启动配置文件boot.properties更改为boot.json，使用JSON格式配置
- 安全性增强，首次启动生成token随机盐，避免了用户未改默认jarboot.token.secret.key配置导致的安全性问题
- 增加jarboot进程守护，jarboot异常退出后会由守护进程重启启动
- 增加status.sh/status.cmd脚本可查看守护进程和jarboot服务进程状态
- 系统配置，原工作空间设置功能废弃，仅支持通过【jarboot.properties】配置文件进行配置并且配置后需要重启jarboot
- 服务配置，执行计划：单次执行、长期运行、周期执行（支持cron表达式）
- Jarboot进程单实例限制，一个jarboot安装目录下只能运行一个jarboot进程
- 默认JDK路径可配置
### 遗留bug修复
- 遗留bug修复：修复jarboot重启后，重连已启动的服务一直断开重连刷屏的问题
- 遗留bug修复：服务太多打印日志太频繁导致的消息延迟、浏览器卡顿问题

## 3.0.0-beta3（9，2023）
- 新特性：集群模式
- 支持定时任务类型
- 修复目录中文连接超时bug
- 服务重启和删除功能
- 上下键历史命令功能


## 3.0.0-beta2 (8, 2023)

- 选择父节点点击启动或停止，将按照服务的优先级配置启动或停止所有子节点服务
- 安全性增强，首次启动生成token随机盐，避免了用户未改默认jarboot.token.secret.key配置导致的安全性问题
- 原2.x.x版本进程守护功能实现
- 原2.x.x版本文件路径监控功能实现
- 系统配置开放：最大启动等待时间、最大停止等待时间、服务异常离线后置脚本执行、文件路径监控变更的抖动时间配置
- 原2.x.x版本信任服务器配置实现
- 增加jarboot进程守护，jarboot异常退出后会由守护进程重启启动
- 增加status.sh/status.cmd脚本可查看守护进程和jarboot服务进程状态
- 系统配置，原工作空间设置功能废弃，仅支持通过【jarboot.properties】配置文件进行配置并且配置后需要重启jarboot
- 服务配置，执行计划：单次执行、长期运行、周期执行（暂未实现，支持cron表达式）
- 遗留bug修复：修复jarboot重启后，重连已启动的服务一直断开重连刷屏的问题
- 遗留bug修复：服务太多打印日志太频繁导致的消息延迟、浏览器卡顿问题
- Jarboot进程单实例限制，一个jarboot安装目录下只能运行一个jarboot进程

## 3.0.0-beta (6, 2023)

- 前端使用Vue3重构，支持暗黑主题，支持主题跟随系统变化
- 不再局限于只支持Java程序，支持启动Shell脚本、二进制等程序
- 用户域隔离，每个账号可使用独立的目录
- 新增工具菜单：文件浏览器、终端(需要JDK11或以上版本)、文本及代码编辑
- dashboard界面使用图表，可记录历史趋势


## 2.3.1 (2, 2022)
### 接口改动较大，旧框架代码移至【2.2.x】分支
- 命令执行通讯协议改为二进制传输
- 使用新开发的事件框架重构后端消息流
- sonar lint和pmd修改
#### FEATURES:
- 增加针对开发者的API的client模块实现
- 增加std输出重定向到文件的支持，使用VM参数jarboot.stdout.file和jarboot.stdout.file.always指定文件
- Linux或macOS中使用nohup启动服务

## 2.2.4 (1, 2022)

- 修复spring.bean命令构建错误问题
- 修复偶尔出现的重复启动的问题
- 修复detach远程进程时仍然弹出是否信任的问题
- 修复在线诊断，引入spring-boot-starter-jarboot后无法执行spring扩展命令的问题
- 修复服务管理搜索名字显示异常的问题
- 修复偶尔会出现的线程池忙碌问题
- 远程进程detach时增加确认提示
#### FEATURES:
- 设置界面增加子菜单，信任服务器增删和查看界面
- Console支持是否自动换行、是否自动滚动到底部
- 移除列表显示模式

## 2.2.3 (12.28, 2021)

- spring-boot全家桶升级2.6.2版本（logback v1.2.9）
- 安全性增强，部分开放接口增加token认证
- 远程进程诊断时，增加安全认证，点击受信任后才可以诊断
- 日志收集系统，分布式统一集中记录
- 修复使用反向代理时每隔一段时间重连一次的问题
- 修复断开重连时有时未实时推送服务状态更新的问题
  
## 2.2.2 (12.20, 2021)

- fix: #29 jarboot用nginx发布后，首页加载js和css错误无法打开页面。
  注意：Nginx除了普通HTTP外，还需要配置Websocket代理
- 安装目录全路径中存在空白字符时报错并退出
- 服务管理排除含有空白字符的名称
- 后端代码性能优化，可读性优化，增加注释
#### FEATURES:
- 增加jt.sh、jt.cmd脚本，可以快捷的Attach和启动Java进程
- 终端ANSI标准支持——炫彩终端
- 新增隐藏命令shutdown/close，可用与断开诊断进程并重置增强类以及清理资源
- 服务管理双击行时启动服务
- 在线调试更名为在线诊断
- 在线诊断界面改版，不同服务器的进程分组显示
- 在线诊断本地进程双击行时Attach对应的进程

## 2.2.1 (12.07, 2021)

- 修复工作空间变更后工作空间文件监控功能还是旧目录的问题
- 大幅度优化std的IO性能，重构缓存刷新机制，实现空闲期 0 CPU占用
- dashboard、jad、heapdump命令的渲染界面优化，交互设计改进
- 内存优化，占用更少的内存空间
- 修复Attach本地进程时未初始化而不显示控制台输出的问题
- 优化工作空间文件监控逻辑，原file-record.temp文件废弃，可删除
- 修复derby日志文件在根目录的问题，移到logs目录，原derby.log文件可删除
- 优化后端线程的调度管理
- 修复删除服务时，文件太多无响应的问题，增加全局loading提示
- 修复导入服务时，压缩文件内容过多时无响应的问题，增加全局loading提示
- 代码优化，可读性优化，完善代码注释
- 远程进程连接网络断开时，增加心跳及尝试重连机制，每隔一段时间探测一次
- 优化命令执行的通讯协议
- 修复notice接口指定sessionId时仍通知所以客户端的问题，优化notice的前后端交互机制
- 优化前端布局，权限控制、设置、帮助使用左侧固定右侧自适应布局方式

## 2.2.0 (11.30, 2021)

- 修复cat命令读取xml、html文件时没有显示真实内容的问题
- 服务管理，树显示时默认显示第一个节点的第一个孩子
#### FEATURES:
- 服务管理，增加导入、导出功能
- 上传服务文件开始前，提示是否备份，若备份则导出当前的服务文件夹快照
- 恢复thread命令显示内部线程信息的功能

## 2.1.0 (11.25, 2021)

- 修复在Docker下启动多个容器时，将logs目录挂载后出现的状态不对的问题
- 修复Safari浏览器滚动条下部有一个小白点的问题
- 隐藏火狐浏览器滚动条
- 前端样式代码优化统一
- 在线调试增加正在Attach的图标过渡
#### FEATURES:
- 图标更新美化
- 支持以客户端的模式与k8s、Docker集成使用，集中管理、诊断

## 2.0.0 (11.22, 2021)

- 服务状态通知机制优化
- 服务配置界面增加服务状态显示
- 修复服务数量过多时服务配置界面显示异常问题
#### FEATURES:
- 界面大改版，菜单结构大调整
- 主题色修改，紧凑版布局
- 服务配置新增名字和组的配置，可以重命名和配置所属组
- 服务管理增加底部工具栏，一键启动等按钮、树显示VS列表显示、控制台VS服务配置
- 服务管理新增组显示，可与列表显示相互切换
- 服务管理侧栏固定式布局
- 部分图标更新、美化
- 服务配置由菜单移至服务管理，服务管理右侧界面可以在控制台和服务配置之间相互切换
- 插件管理移到设置中
- 统一滚动条样式

## 1.1.3 (11.17, 2021)

- 关于界面调整，菜单名改为帮助，关于为其子菜单
- 设置界面调整，显示美化
- 上传服务文件的上传控件标题错误的问题修改
- 内部代码优化

## 1.1.2 (11.12, 2021)

- 修复VM options编辑界面偶尔出现的显示异常问题
- 修复JDK 11及以上版本，在线调试无法Attach自己的问题
- 修复当服务列表为空或者未选中服务时，点击上传按钮界面崩掉的问题
- 修复提交服务配置时，400错误的问题

## 1.1.1 (11.7, 2021)

- 修复清空Console终端时会显示loading的动态的问题
- <code>关于</code>界面简化更新
#### FEATURES:
- 在线调试功能，可显示并Attach调试当前服务器上除自己以外的所有运行的Java进程
- 按钮使能，可直观的展示按钮当前是否可以使用
- 新增服务上传界面优化更新
- 服务管理增加删除工具按钮

## 1.1.0 (11.3, 2021)

* 服务配置："是否可执行jar"、"启动的jar文件"和"自定义的命令"这3项配置合为一个"启动命令"的配置项，
  若为空且仅有一个jar文件则默认使用-jar选项启动，旧版本配置内容将失效
* 使用重新设计的进程识别机制，解决无法启动<code>seata</code>这种带传入参数的Java程序
* 修复启动服务时Console终端未清理bug
* shell和debug插件优化修改
* thread命令不再显示内部线程信息，兼容jdk11及以上的环境编译
* 重连成功和工作空间变化时自动刷新服务列表
#### FEATURES:
* 前端界面框架升级优化
* 服务管理界面增加按名称、状态搜索过滤的功能
* 服务配置界面增加搜索过滤功能

## 1.0.10 (10.24, 2021)

* 配置文件修改jarboot.services.root-dir -> jarboot.services.workspace
* 目录结构变更，jar文件放入bin文件夹中，增加插件目录plugins
#### FEATURES:
* Console控制台支持print和退格
* 支持数据库驱动放入plugins/server下以支持更多数据库
* 支持插件式开发扩展，agent类型插件可扩充命令，server类型插件可增强服务端功能
* 命令输入框支持历史记录上下翻页，快速输入历史命令
* docker支持，识别是否在docker中运行，在docker中运行时示例程序没有界面
* 增加自定义启动参数配置，不局限于可执行的jar文件，可以自定义执行字节码文件（***.class），可以使用classpath和-cp指定执行类
* 示例程序增加2个SPI自定义命令pow和fib，在docker中可以通过开启两个浏览器界面同时测试多个调试命令

## 1.0.9 (8.14, 2021)

* refactor bytes command (重构查看字节码命令)
* fix upload file and download file 401 error
* task filter by workspace
* fix request error when token expire
* fix command cli parse not use default when not require
#### FEATURES:
* add dump command

## 1.0.8 (8.7, 2021)

* refactor command protocol (重构命令执行协议)
* stdout default on, and change from session to broadcast (stdout命令默认开启，改为广播级，将广播到所有客户端)
* 启动完成判定时间改为由VM参数传入，原配置文件中的该项配置废弃
* 重构消息交互机制，优化性能
#### FEATURES:
* Agent api and command SPI （增加api主动通知启动完成接口，自定义命令SPI扩展，支持用户自己开发命令）
* When import <code>spring-boot-starter-jarboot</code>, spring.env and spring.bean command added
* add help command
* add ognl command
* add sm command
* add sysenv command
* add tt command
* add stack command
* add pwd command

## 1.0.7 (7.25, 2021)

* [#13] Command line parse error when space in quotation
* Rename module name from jarboot-service to jarboot-server
* Show the current version when start
* Fix priority sorted error
* Refactor modify some url api, service boot properties
* fastjson -> jackson
* code format add p3c, sonar, dependency and findbugs plugins
* Global config move in jarboot.properties
#### FEATURES:
* Support jar file, working directory and jdk path using absolute path or relative path.
* jarboot.properties add jarboot.services.enable-auto-start-after-start config.
* Server vm option from a file, and can edit in ui.
* Server start main arguments edit ui.
* Architecture optimization to support more concurrent terminal messages.
* Add startup.sh startup.cmd shutdown.sh shutdown.cmd file to start or shutdown jarboot server.
* Services sorted by name.
* Remove swagger-ui

## 1.0.6 (7.11, 2021)

#### FEATURES:

* User manager and permission control.

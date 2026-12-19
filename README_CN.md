# Jarboot ❤️

![logo](doc/jarboot.png)

[![CodeQL](https://github.com/majianzheng/jarboot/actions/workflows/codeql-analysis.yml/badge.svg)](https://github.com/majianzheng/jarboot/actions/workflows/codeql-analysis.yml)
![Maven Central](https://img.shields.io/maven-central/v/io.github.majianzheng/jarboot-all)
[![CI](https://github.com/majianzheng/jarboot/actions/workflows/ci.yml/badge.svg)](https://github.com/majianzheng/jarboot/actions/workflows/ci.yml)
[![codecov](https://codecov.io/gh/majianzheng/jarboot/branch/master/graph/badge.svg?token=FP7EPSFH4E)](https://codecov.io/gh/majianzheng/jarboot)
![GitHub](https://img.shields.io/github/license/majianzheng/jarboot)
[![Average time to resolve an issue](http://isitmaintained.com/badge/resolution/majianzheng/jarboot.svg)](http://isitmaintained.com/project/majianzheng/jarboot "Average time to resolve an issue")
[![Percentage of issues still open](http://isitmaintained.com/badge/open/majianzheng/jarboot.svg)](http://isitmaintained.com/project/majianzheng/jarboot "Percentage of issues still open")
[![语雀](https://img.shields.io/badge/%E8%AF%AD%E9%9B%80-%E6%96%87%E6%A1%A3%E7%A4%BE%E5%8C%BA-brightgreen.svg)](https://www.yuque.com/jarboot/usage/quick-start)
![Docker Pulls](https://img.shields.io/docker/pulls/mazheng0908/jarboot)

<code>Jarboot</code> 是一个 Java 进程管理平台：集中启停、守护、监控本地和远程的 Java 进程，并通过浏览器、手机或 AI 客户端对目标进程做在线诊断。

在测试环境、每日构建的集成环境中，把编译产出的 jar 包放入约定目录，<code>Jarboot</code> 即可通过 Web 界面和 <code>HTTP</code> 接口统一管理它们的启动、停止与状态监控，并执行命令对目标进程进行调试。

English version goes [here](README.md).

📚 文档：https://www.yuque.com/jarboot

🍏 最佳实践 🔥 : [Jarboot with Spring Cloud Alibaba Example](https://github.com/majianzheng/jarboot-with-spring-cloud-alibaba-example) ⭐️

🐳 可扩展: 同时支持<code>JDK SPI</code>和<code>Spring SPI</code>，支持插件式开发。

📦 安装包下载: [https://gitee.com/majz0908/jarboot/releases](https://gitee.com/majz0908/jarboot/releases)

📺 视频演示： [哔哩哔哩视频](https://www.bilibili.com/video/BV1KG411e7ip/?share_source=copy_web&vd_source=b901b6d8d17d4922a1229758fa74e46c)

![overview](doc/overview.png)

## 技术背景及目标
<code>Jarboot</code> 使用<code>Java Agent</code>和<code>ASM</code>技术往目标Java进程注入代码，无业务侵入性，注入的代码仅用于和
<code>Jarboot</code> 的服务实现命令交互，部分命令会修改类的字节码用于类增强，加入了与<code>Arthas</code>类似的命令系统，如获取JVM信息、
监控线程状态、获取线程栈信息等。

- 🌈   浏览器界面管理，一键启、停服务进程，不必挨个手动执行
- 🔥   支持启动、停止优先级配置<sup id="a2">[[1]](#f1)</sup>，默认并行启动
- ⭐️   支持进程守护，开启后若服务异常退出则自动启动并通知
- ☀️   支持文件更新监控，开启后若jar文件更新则自动重启<sup id="a3">[[2]](#f2)</sup>
- 🚀   调试命令执行，同时远程调试多个Java进程，界面更友好
- 💎   支持通过<code>SPI</code>自定义调试命令实现，支持开发插件

## 功能特性
- **服务管理**：分组、启动优先级、进程守护、定时重启、文件更新自动重启、Shell 类型服务、集群多节点、导入/导出服务配置。
- **在线诊断**：Attach 到任意 JVM（不限于 Jarboot 启动的进程），执行 <code>jvm</code>、<code>thread</code>、<code>dashboard</code>、<code>jad</code>、<code>trace</code>、<code>watch</code>、<code>ognl</code> 等命令，可视化面板展示结果；控制台历史输出在服务端缓存，刷新或重新打开页面自动回放。
- **工具**：文件管理（上传、重命名、在线编辑）、终端、服务器资源监控（CPU/内存/磁盘，30 分钟/1 小时/6 小时历史趋势图）。
- **插件体系**：server / agent 两类插件，可上传、启用/禁用、重命名；插件页面由控制台运行期直接加载，并通过 <code>window.Jarboot</code> SDK 注册页面与菜单。
- **AI 助手**：内置对话插件，可接入任意 OpenAI 兼容 / Anthropic 模型，支持工具调用、多会话、上下文压缩；MCP over HTTP 以独立插件提供；<code>client-cli</code> 支持 token 登录与 <code>--json</code> 输出。
- **移动端**：手机 / Pad 访问自动切换到移动版控制台，功能与 PC 对齐。
- **在线升级**：界面内检查 Gitee/GitHub 最新版本，在线升级或上传安装包升级。
- **安全与审计**：用户 / 角色 / 权限管理、OpenAPI Token、可信远程主机白名单、审计日志。

## 在线诊断
在服务控制台中输入命令即可对目标进程执行诊断，输出以 JSON 回传后在界面中渲染为面板（仪表盘、反编译源码、堆转储等）；服务端与 Agent 之间使用 JSON 协议通信。命令列表见[下文](#命令列表)。

![online diagnose](doc/online-diagnose.png)

## AI 助手
<code>plugins/ai-chat-plugin</code> 随发行包提供，PC 端与移动端均内置对话界面：

- 可接入任意 OpenAI 兼容服务商（OpenAI Chat Completions / OpenAI Responses）或 Anthropic Messages 协议，内置 DeepSeek、智谱 GLM、通义千问、Kimi、豆包 预设，也可自定义；
- 多服务商、多模型管理，可设置显示名称、上下文窗口与推理等级档位；
- 多会话，上下文接近窗口上限时自动压缩；
- 附件、工具调用：查询/启停服务、执行在线诊断命令、读取工作空间文件、运行脚本、联网搜索与抓取网页。

![ai assistant](doc/ai-assistant.png)

## AI 接入（MCP 与 CLI）
进程管理与在线诊断能力直接复用服务端自身实现，不经过任何中间进程。两种接入方式：MCP 插件与 CLI。

### 1. MCP over HTTP（server 插件 <code>plugins/mcp-plugin</code>）

MCP 服务以独立 server 插件形式提供（[Model Context Protocol](https://modelcontextprotocol.io)），运行在 jarboot 主服务的 HTTP 端口上，**不另开端口、不需要独立进程**。

- 端点：<code>POST /mcp</code>，JSON-RPC 2.0（单条请求/应答，通知消息返回 202），<code>initialize</code> 应答通过 <code>Mcp-Session-Id</code> 头返回会话标识；支持的方法：<code>initialize</code> / <code>tools/list</code> / <code>tools/call</code> / <code>ping</code>。
- 鉴权：复用主服务 JWT，可通过 <code>Authorization: Bearer &lt;jwt&gt;</code> 请求头、Cookie <code>jt_token</code> 或 <code>accessToken</code> 查询参数传入；未携带 token 返回 401。
- Token：短期 token 由 <code>POST /api/jarboot/auth/login</code> 获取；长期 token 可在【设置】→【OpenAPI Token】中创建。
- 插件管理页（菜单【工具】→【Model Context Protocol】）提供同样的接入说明。

**暴露的工具：**

| 工具 | 说明 |
| --- | --- |
| `list_services` | 列出所有被管理的服务及状态 |
| `get_service` | 获取指定服务详情 |
| `start_service` / `stop_service` / `restart_service` | 批量启停/重启服务 |
| `start_single_service` | 按自定义配置启动单个服务 |
| `list_jvm_processes` | 列出未被管理的 JVM 进程 |
| `attach_process` | attach 到指定 PID 进程 |
| `execute_command` | 向目标进程执行在线诊断命令（jvm/thread/heapdump/jad/sc/trace/watch...）并返回输出 |
| `list_commands` / `command_help` | 列出目标进程可用的诊断命令、查看命令用法 |
| `get_server_status` | 获取服务器 CPU、内存、JVM、磁盘状态 |
| `get_monitor_history` | 获取资源监控历史指标（最多保留 6 小时） |

推荐流程：`list_services` / `list_jvm_processes` 获取目标 → `list_commands` / `command_help` 确认用法 → `execute_command` 执行（未 attach 的进程先 `attach_process`）。

**客户端配置示例：**

```json
{
  "mcpServers": {
    "jarboot": {
      "url": "http://127.0.0.1:9899/mcp",
      "headers": { "Authorization": "Bearer <jwt>" }
    }
  }
}
```

诊断命令默认超时可通过 `jarboot.mcp.command-timeout-ms` 配置（默认 60000 毫秒）。

### 2. CLI（client-cli）

发布包内置 `bin/client-cli.sh`（Windows：`bin/windows/client-cli.cmd`），无交互终端依赖，适合脚本与 AI Agent 调用。

| 命令 | 说明 |
| --- | --- |
| `list` | 列出服务的名称、分组、状态、主机 |
| `info` | 查看服务端版本、集群模式、机器码与节点 |
| `service <start\|stop\|restart\|status> [name,...] [-a]` | 启停/重启/查看服务，`-a` 表示全部；集群模式用 `demo@10.0.0.1:9899` 指定节点 |
| `deploy -s <service> [-a] [-d subdir] <path>` | 上传文件到服务目录，`-a` 为停止 → 上传 → 重启 |
| `help [command]` | 查看帮助，`help --json` 输出机器可读的命令定义 |

```bash
# 用户名密码登录
client-cli -h 127.0.0.1:9899 -u jarboot -p jarboot list
# OpenAPI token 登录（也可通过环境变量 JARBOOT_TOKEN）
client-cli -token <token> "list ; service status demo"
# JSON 输出
client-cli list --json
```

主机、账号、token 也可通过环境变量 `JARBOOT_HOST`、`JARBOOT_USER`、`JARBOOT_PWD`、`JARBOOT_TOKEN` 传入。退出码：0 成功 / 1 执行失败 / 2 用法错误 / 3 登录失败。详见 `client-cli help`。

## 移动端
手机或 Pad 访问时，服务端按 User-Agent 自动识别并切换到独立的移动端界面（Vue 3 + Vant 4，随发行包 <code>fe/jarboot/m</code> 一起发布）。功能与 PC 对齐：服务启停/重启/导入导出/配置、JVM 在线诊断（Attach/Detach）、控制台（实时日志、dashboard 面板、jad、heapdump 下载、取消执行、信任远程主机）、终端、文件管理、资源监控历史图表、插件（含 PC 插件兼容模式）、AI 助手、全部设置页、关于与在线升级；支持暗色主题与中英文。

| 服务 | 控制台 | 文件 | AI 助手 |
| --- | --- | --- | --- |
| ![mobile services](doc/mobile-services.png) | ![mobile console](doc/mobile-console.png) | ![mobile files](doc/mobile-files.png) | ![mobile assistant](doc/mobile-assistant.png) |

## 插件体系
插件分为 **server 插件**（随 jarboot 服务端加载，可提供 HTTP 接口与页面，放入 <code>plugins/server</code>）和 **agent 插件**（追加到目标进程类路径，用于扩充诊断命令，放入 <code>plugins/agent</code>）。在【插件】页面可上传、启用/禁用、重命名插件：禁用的 server 插件不注册 Spring Bean，禁用的 agent 插件不追加到目标进程类路径。

插件页面由控制台在运行期直接加载渲染（不再使用 iframe），插件前端通过 <code>window.Jarboot</code> SDK（<code>vue</code> / <code>router</code> / <code>elementPlus</code> / <code>request</code> / <code>stores</code> / <code>usePluginMessages</code> / <code>registerPlugin</code>）注册页面与菜单；菜单位置由插件在 <code>META-INF/jarboot-plugin.properties</code> 中自行声明，例如 <code>{"new":"AI"}</code> 新增顶级菜单，<code>{"parent":"TOOLS"}</code> 挂到已有菜单下。

随发行包提供的插件：

| 插件 | 类型 | 说明 |
| --- | --- | --- |
| `ai-chat-plugin` | server | AI 助手，见[上文](#ai-助手) |
| `mcp-plugin` | server | MCP over HTTP，见[上文](#ai-接入mcp-与-cli) |
| `shell-plugin` | agent | 为在线诊断扩充 `cat` / `ls` / `cd` / `pwd` / `sh` 命令 |
| `develop-help-plugin` | server | 插件开发帮助文档与接口调试模板，同时作为 server 插件开发示例 |

![plugins](doc/plugins.png)

### 架构简介 
详细架构设计[查看](jarboot-server/README.md)

前端界面采用<code>Vue3</code>技术。 后端服务主要由<code>SpringBoot</code>实现，提供http接口和静态资源代理。通过<code>WebSocket</code>向前端界面实时推送进程信息，同时与启动的Java进程维持一个长连接，以监控其状态。

Chrome >=87
Firefox >=78
Safari >=14
Edge >=88

## 安装或编译构建
### 下载压缩包文件的方式安装，或者使用<code>Docker</code>
#### 1. 安装包下载：<a href="https://github.com/majianzheng/jarboot/releases" target="_blank">从 GitHub 下载</a> 或 <a href="https://gitee.com/majz0908/jarboot/releases" target="_blank">从 Gitee 下载</a>

#### 2. 使用<code>Docker</code>

**方式一：直接使用官方镜像**（无需本地构建，每次发布 Release 自动更新）：
```bash
# 三个镜像源任选其一拉取（Docker Hub / GitHub Container Registry / 阿里云 ACR）
sudo docker pull mazheng0908/jarboot:latest
sudo docker pull ghcr.io/majianzheng/jarboot:latest
sudo docker pull crpi-48utpk54hx0ugwlb.cn-hangzhou.personal.cr.aliyuncs.com/majianzheng/jarboot:latest

# 启动容器（上面任意一个镜像都可以）
sudo docker run -itd --name jarboot -p 9899:9899 mazheng0908/jarboot:latest
```

**方式二：本地构建镜像**：
```bash
# Docker镜像构建，需要 JDK 17+、Maven 3.6+、Node.js 22
mvn clean install -P prod
# 构建docker镜像
sh docker/docker_image_build.sh

# 启动容器
sudo docker run -itd --name jarboot -p 9899:9899 mazheng0908/jarboot
```
发布 Release 时会自动构建并推送官方镜像（与 Release 附件里的压缩包内容完全一致）：

| 仓库 | 镜像地址 | 标签 |
| --- | --- | --- |
| Docker Hub | `docker.io/mazheng0908/jarboot` | `3.5.3`、`v3.5.3`、`latest` |
| GitHub Container Registry | `ghcr.io/majianzheng/jarboot` | `3.5.3`、`v3.5.3`、`latest` |
| 阿里云 ACR（国内拉取快） | `crpi-48utpk54hx0ugwlb.cn-hangzhou.personal.cr.aliyuncs.com/majianzheng/jarboot` | `3.5.3`、`latest` |

国内拉取 Docker Hub 较慢时改用 GHCR 或阿里云 ACR，例如：`sudo docker run -itd --name jarboot -p 9899:9899 ghcr.io/majianzheng/jarboot:3.5.3`。镜像当前为 `linux/amd64`，端口 `9899`，数据目录见下方 `docker compose` 说明。

#### 3. 使用`docker compose`配置：
```shell
# 构建jarboot包，需要 JDK 17+、Maven 3.6+、Node.js 22
mvn clean install -P prod
# 构建docker镜像
cd docker
# 若在运行中，先关闭
docker compose down

sh docker_image_build.sh

# 启动 docker compose
bash init_docker_dir.sh
docker compose -f docker-compose.yml up -d
```
- 集群模式：[docker-compose.yml](docker/docker-compose.yml)
- 单机模式：[docker-compose-standalone.yml](docker/docker-compose-standalone.yml)


### 编译源码的步骤
使用压缩包安装或者<code>Docker</code>的时候忽略此步骤

编译Jarboot源代码
```bash
# 首先需要准备 JDK 17+、Maven 3.6+、Node.js 22（Vite 8 要求 Node >= 20.19 / 22.12），然后执行：
$ mvn clean install -P prod
```
构建产物为 <code>packaging/target/jarboot-bin-v3.5.3.zip</code>（含 <code>bin/</code>、<code>fe/</code>、<code>plugins/</code> 等）。

### 启动<code>Jarboot</code>服务
如果是使用的<code>Docker</code>忽略此步骤。
```bash
#执行 startup.sh 启动, 在Windows系统上使用startup.cmd。
$ sh startup.sh
```

### 浏览器访问<http://127.0.0.1:9899>
进入登录界面，初始的用户名：<code>jarboot</code>，默认密码：<code>jarboot</code>

### 在线升级
在界面【关于 / 升级】中可检查 Gitee / GitHub 上的最新版本，选择在线升级或上传安装包升级，进度实时推送；移动端"关于"页同样可用。也可使用脚本 <code>bin/upgrade.sh</code>（Windows：<code>bin/windows/upgrade.bat</code>）。

## SPI扩展，支持JDK和Spring的SPI
使用扩展可以自己实现命令，自己定义一个命令如何执行。并且，可以让应用启动完成后快速通知Jarboot服务，不需要等待没有控制台输出的时间。
### SpringBoot应用
1. 引入<code>spring-boot-starter-jarboot</code>依赖
```xml
<dependency>
    <groupId>io.github.majianzheng</groupId>
    <artifactId>spring-boot-starter-jarboot</artifactId>
    <version>${jarboot.version}</version>
</dependency>
```
2. 实现<code>CommandProcessor</code>SPI接口

同样的, 你也可以在方法上使用 <code>@Bean</code> 注解来定义命令处理器。<br>
如果没有使用<code>@Name</code>注解的话，将会默认使用Bean的名称作为命令的名称。
```java
@Name("spring.command.name")
@Summary("The command summary")
@Description("The command usage detail")
@Component
public class DemoServiceImpl implements DemoService, CommandProcessor {
  @Override
  public String process(CommandSession session, String[] args) {
    return "Spring boot Demo user-defined command using Spring SPI";
  }
  //implement other method...
}
```
当引入了<code>spring-boot-starter-jarboot</code>依赖后，将会增加2个Spring调试命令，<code>spring.bean</code>和<code>spring.env</code>
```shell
#spring.bean 用法：
$ spring.bean [-b <name>] [-d]
#示例：
# 获取所有的bean name
$ spring.bean
# 获取bean的信息
$ spring.bean -b beanName
# 获取bean的详细信息
$ spring.bean -b beanName -d

#sping.env 用法：
$ spring.env <name>
#示例：
$ spring.env spring.application.name
```

### 非SpringBoot应用
演示普通的非SpringBoot的应用如何使用。
#### 如何创建一个用户自定义的命令
1. 引入jarboot api的依赖
```xml
<dependency>
    <groupId>io.github.majianzheng</groupId>
    <artifactId>jarboot-api</artifactId>
    <scope>provided</scope>
    <version>${jarboot.version}</version>
</dependency>
```
2. 实现spi接口
```java
/**
 * 使用Name注解来定义一个命令的名字
 */
@Name("demo")
@Summary("The command summary")
@Description("The command usage detail")
public class DemoCommandProcessor implements CommandProcessor {
    @Override
    public String process(CommandSession session, String[] args) {
        return "demo SPI command result.";
    }
}
```
3. 创建JDK的spi定义文件

在目录<code>resources</code>/<code>META-INF</code>/<code>services</code>中创建名为
  <code>spi.cmd.io.github.majianzheng.jarboot.api.CommandProcessor</code>的文件，内容为类的全名。

#### 启动成功主动通知Jarboot服务
```java
public class DemoApplication {
    public static void main(String[] args) {
        // do something
        try {
            //Notify completion
            JarbootFactory.createAgentService().setStarted();
        } catch (Exception e) {
            log(e.getMessage());
        }
    }
}
```

## 工具
### 文件浏览器
支持浏览服务目录、上传、新建、重命名、在线编辑与删除文件。

![file_browse](doc/file-browse.png)

### 终端
![terminal](doc/terminal.png)

### 资源监控
服务器 CPU、内存、磁盘与 JVM 指标实时展示，历史指标落库并提供 30 分钟 / 1 小时 / 6 小时趋势图，支持自动刷新间隔配置与集群节点切换。

![monitor](doc/monitor.png)

## 命令列表
以下命令在服务控制台中对已 Attach 的进程执行，输入 <code>help</code> 或 <code>help &lt;命令&gt;</code> 查看用法。
### help
查看命令帮助
```bash
jarboot$ help
jarboot$ help sc
```

### bytes
查看类的字节码，用法：
```bash
jarboot$ bytes io.github.majianzheng.jarboot.demo.DemoServerApplication
ClassLoader: org.springframework.boot.loader.LaunchedURLClassLoader@31221be2
------
getUser
L0
LINENUMBER 27 L0

...

ILOAD 1
ILOAD 2
IADD
IRETURN
L8
```

### dump
导出类的字节码文件，用法：
```bash
#导出到当前目录
jarboot$ dump java.lang.String
#指定输出目录
jarboot$ dump -d /tmp/output java.lang.String
```

### stdout
开启或关闭标准输出流的实时显示（默认开启），将会在Web的前端ui界面上实时显示，输出流包括代码中的<code>System.out.println</code>、<code>System.err.println</code>
以及日志打印信息如<code>logger.info("hello")</code>。

注：该功能的实现机制经过精心设计，建议一直开启，对性能没有影响还可加速启动。
```bash
#开启标准输出流实时显示
jarboot$ stdout on

#关闭标准输出流实时显示
jarboot$ stdout off

#获取当前的状态，启动或关闭
jarboot$ stdout
```
  
### dashboard
当前系统的实时数据面板，点击按钮取消

![dashboard](doc/dashboard.png)
  
### jad 
反编译

```bash
jarboot$ jad [-c] java.lang.String
````
![jad](doc/jad.png)

### jvm
查看进程JVM属性信息

```bash
jarboot$ jvm
````

### sc
查找JVM中已经加载的类

```bash
$ sc -d org.springframework.web.context.support.XmlWebApplicationContext
 class-info        org.springframework.web.context.support.XmlWebApplicationContext
 code-source       /Users/xxx/work/test/WEB-INF/lib/spring-web-3.2.11.RELEASE.jar
 name              org.springframework.web.context.support.XmlWebApplicationContext
 isInterface       false
 isAnnotation      false
 isEnum            false
 isAnonymousClass  false
 isArray           false
 isLocalClass      false
 isMemberClass     false
 isPrimitive       false
 isSynthetic       false
 simple-name       XmlWebApplicationContext
 modifier          public
 annotation
 interfaces
 super-class       +-org.springframework.web.context.support.AbstractRefreshableWebApplicationContext
                     +-org.springframework.context.support.AbstractRefreshableConfigApplicationContext
                       +-org.springframework.context.support.AbstractRefreshableApplicationContext
                         +-org.springframework.context.support.AbstractApplicationContext
                           +-org.springframework.core.io.DefaultResourceLoader
                             +-java.lang.Object
 class-loader      +-org.apache.catalina.loader.ParallelWebappClassLoader
                     +-java.net.URLClassLoader@6108b2d7
                       +-sun.misc.Launcher$AppClassLoader@18b4aac2
                         +-sun.misc.Launcher$ExtClassLoader@1ddf84b8
 classLoaderHash   25131501

````
  
### classloader
查看 JVM 的 ClassLoader 继承树、URL、类统计信息，或用指定 ClassLoader 查找资源、加载类

```bash
classloader            # 默认查看所有 ClassLoader 的继承树
classloader -t         # 查看 ClassLoader 继承树
classloader -l         # 按实例统计每个 ClassLoader 加载的类数量
classloader -c 327a647b                # 查看指定 hashcode 的 ClassLoader 信息
classloader -c 327a647b -r META-INF/MANIFEST.MF   # 用指定 ClassLoader 查找资源
classloader -a         # 查看ClassLoader加载的所有类
classloader -c 327a647b --load java.lang.String   # 用指定 ClassLoader 加载类
```

### sm
查找JVM中已加载类的方法

```bash
jarboot$ sm java.lang.String
jarboot$ sm -d org.apache.commons.lang.StringUtils
````

### trace
方法执行监控 
```bash
jarboot$ trace io.github.majianzheng.jarboot.demo.DemoServerApplication add 
Affect(class count: 2 , method count: 1) cost in 63 ms, listenerId: 2
`---ts=2021-06-15 23:34:20;thread_name=http-nio-9900-exec-3;id=13;is_daemon=true;priority=5;TCCL=org.springframework.boot.web.embedded.tomcat.TomcatEmbeddedWebappClassLoader@4690b489
    `---[0.053485ms] io.github.majianzheng.jarboot.demo.DemoServerApplication:add()
```
  
### watch
方法执行数据监测
    
观察方法 `io.github.majianzheng.jarboot.demo.DemoServerApplicatio#add` 执行的入参，仅当方法抛出异常时才输出。

```bash
jarboot$ watch io.github.majianzheng.jarboot.demo.DemoServerApplicatio add {params[0], throwExp} -e
Press Ctrl+C to abort.
Affect(class-cnt:1 , method-cnt:1) cost in 65 ms.
ts=2018-09-18 10:26:28;result=@ArrayList[
    @RequestFacade[org.apache.catalina.connector.RequestFacade@79f922b2],
    @NullPointerException[java.lang.NullPointerException],
]
```
  
### stack
输出指定方法被调用的调用路径

```bash
jarboot$ stack org.apache.commons.lang.StringUtils isBlank
jarboot$ stack *StringUtils isBlank
````

### tt
Time Tunnel，记录方法调用现场，支持按条件过滤后回放

```bash
jarboot$ tt -t *StringUtils isEmpty
jarboot$ tt -t *StringUtils isEmpty params[0].length==1
````

### ognl
执行 ognl 表达式

```bash
jarboot$ ognl '@java.lang.System@out.println("hello")'
jarboot$ ognl -x 2 '@Singleton@getInstance()'
````

### thread
查看当前线程信息，查看线程的堆栈

```bash
jarboot$ thread -n 3
"nioEventLoopGroup-2-1" Id=31 cpuUsage=0.37% deltaTime=0ms time=880ms RUNNABLE
    at sun.management.ThreadImpl.dumpThreads0(Native Method)
    at sun.management.ThreadImpl.getThreadInfo(ThreadImpl.java:448)
    at impl.cmd.io.github.majianzheng.jarboot.core.ThreadCommand.processTopBusyThreads(ThreadCommand.java:209)
    at impl.cmd.io.github.majianzheng.jarboot.core.ThreadCommand.run(ThreadCommand.java:120)
    at basic.io.github.majianzheng.jarboot.core.EnvironmentContext.runCommand(EnvironmentContext.java:162)
    at cmd.io.github.majianzheng.jarboot.core.CommandRequestSubscriber.execute(CommandDispatcher.java:35)
    at server.io.github.majianzheng.jarboot.core.JarbootBootstrap$1.onText(JarbootBootstrap.java:94)
    at io.github.majianzheng.jarboot.core.ws.WebSocketClientHandler.channelRead0(WebSocketClientHandler.java:83)
    at io.netty.channel.SimpleInboundHandler.channelRead(SimpleInboundHandler.java:99)

"C2 CompilerThread1" [Internal] cpuUsage=3.14% deltaTime=6ms time=4599ms


"C2 CompilerThread0" [Internal] cpuUsage=2.28% deltaTime=4ms time=4692ms
```

#### Classloader

查看classloader的继承树，urls，类加载信息

```bash
jarboot$ classloader
name	                                                numberOfInstances	loadedCountTotal
org.springframework.boot.loader.LaunchedURLClassLoader	1	                3929
BootstrapClassLoader	                                1                	2623
io.github.majianzheng.jarboot.agent.JarbootClassLoader             	1                1780
sun.misc.Launcher$AppClassLoader                    	1                59
sun.reflect.DelegatingClassLoader                  58                	58
sun.misc.Launcher$ExtClassLoader                     	1                18
Affect(row-cnt:6) cost in 35 ms.
```

### heapdump
dump java heap, 类似jmap命令的heap dump功能。

```bash
jarboot$ heapdump
````
![heap dump](doc/heapdump.png)

### sysprop
查看进程系统属性信息

```bash
#获取全部
jarboot$ sysprop
#获取指定的属性
jarboot$ sysprop user.home
```

### sysenv
查看进程环境变量

```bash
#获取全部
jarboot$ sysenv
#获取指定的环境变量
jarboot$ sysenv USER
```

### shell 命令（由 <code>shell-plugin</code> 提供）
启用 agent 插件 <code>shell-plugin</code> 后，在目标进程工作目录下执行：

```bash
#查看当前目录
jarboot$ pwd
#列出目录文件
jarboot$ ls
#切换工作目录
jarboot$ cd ../../
#查看文件内容，-n 显示行号，-h/-t 显示头/尾 n 行，-l 显示指定行范围
jarboot$ cat -n -t 10 fileName
#执行 shell 脚本或系统命令
jarboot$ sh xxx.sh
jarboot$ sh ls -a
```

---
## Credit
### Projects

* [bytekit](https://github.com/alibaba/bytekit) Java Bytecode Kit.
* [Arthas](https://github.com/alibaba/arthas) 部分命令在<code>Arthas</code>源码的基础上二次开发。

## 联系
- 邮箱: 282295811@qq.com
- QQ群: 663881845
- QQ群已满，微信群二维码会过期，大家关注下抖音吧，关注后加入抖音的粉丝群
- 抖音号：1077242754

![抖音](doc/douyin.png)
![投喂](doc/touwei.png)

## 仓库镜像

* [码云Jarboot](https://gitee.com/majz0908/jarboot)

---
<span id="f1">1[](#a1)</span>: 可以配置优先级级别，从整数值1开始，越大约先启动，停止的顺序则相反。<br>
<span id="f2">2[](#a2)</span>: 开发中可以由<code>gitlab runner</code>、<code>Jenkins</code>等工具自动构建后通过脚本拷贝到Jarboot指定的目录下，Jarboot监控到文件的更新会自动重启服务，目录监控实现了<code>防抖设计</code>（在一定时间内的多次更新只会触发一次重启）。

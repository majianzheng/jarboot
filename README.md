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

<code>Jarboot</code> is a platform for Java process management: it starts, stops, guards and monitors local and remote Java processes from one place, and lets you diagnose a target process online from the browser, a phone or an AI client.

In the test environment and the daily-built integration environment, put the compiled jar files into the agreed directory. <code>Jarboot</code> then manages their start, stop and status through a web UI and an <code>HTTP</code> API, and executes commands to debug the target processes.

[中文说明/Chinese Documentation](README_CN.md)

📚 Document: https://www.yuque.com/jarboot

🍏 Best practices 🔥 : [Jarboot with Spring Cloud Alibaba Example](https://github.com/majianzheng/jarboot-with-spring-cloud-alibaba-example) ⭐️

🐳 Extensible: Support both <code>JDK SPI</code> and <code>Spring SPI</code>, support plugin development.

📦 Installation package download: [https://gitee.com/majz0908/jarboot/releases](https://gitee.com/majz0908/jarboot/releases)

📺 Video demo: [Bilibili](https://www.bilibili.com/video/BV1KG411e7ip/?share_source=copy_web&vd_source=b901b6d8d17d4922a1229758fa74e46c)

![overview](doc/overview.png)

## Background and objectives
<code>Jarboot</code> uses <code>Java Agent</code> and <code>ASM</code> technology to inject code into the target Java process. The injection is non-invasive: the injected code only handles command interaction with the Jarboot server. Some commands modify class bytecode for class enhancement. A command system similar to <code>Arthas</code> is included, such as acquiring JVM information, monitoring thread status and acquiring thread stack information.

- 🌈   Manage processes from the browser; start and stop them with one click instead of one by one.
- 🔥   Start/stop priority configuration<sup id="a2">[[1]](#f1)</sup>; parallel start by default.
- ⭐️   Process daemon: when enabled, a service that exits abnormally is restarted automatically and a notification is sent.
- ☀️   File update monitoring: when enabled, a service is restarted automatically after its jar file is updated.<sup id="a3">[[2]](#f2)</sup>
- 🚀   Execute debug commands against several Java processes remotely at the same time, with a friendly UI.
- 💎   Implement your own commands through <code>SPI</code> and develop plugins.

## Features
- **Service management**: groups, start priority, process daemon, scheduled restart, restart on file update, shell-type services, multi-node cluster, service import/export.
- **Online diagnosis**: attach to any JVM (not only processes started by Jarboot) and run commands such as <code>jvm</code>, <code>thread</code>, <code>dashboard</code>, <code>jad</code>, <code>trace</code>, <code>watch</code> and <code>ognl</code>; results are rendered as panels. Console output is cached on the server and replayed automatically after a page refresh or when the console is reopened.
- **Tools**: file manager (upload, rename, online editing), terminal, server resource monitor (CPU/memory/disk with 30-minute / 1-hour / 6-hour history charts).
- **Plugin system**: server and agent plugins can be uploaded, enabled/disabled and renamed; plugin pages are loaded directly by the console at runtime and register pages and menus through the <code>window.Jarboot</code> SDK.
- **AI assistant**: a built-in chat plugin that connects to any OpenAI-compatible / Anthropic model with tool calling, multiple sessions and context compaction; MCP over HTTP is provided as a separate plugin; <code>client-cli</code> supports token login and <code>--json</code> output.
- **Mobile console**: phones and tablets are automatically switched to the mobile UI, with feature parity to the desktop console.
- **Online upgrade**: check the latest release on Gitee/GitHub from the UI and upgrade online or by uploading the package.
- **Security and audit**: users / roles / privileges, OpenAPI tokens, trusted remote hosts, audit log.

## Online diagnosis
Type a command in the service console to run it against the target process. The output is sent back as JSON and rendered as a panel (dashboard, decompiled source, heap dump, etc.). The server and the agent communicate over a JSON protocol. See the [command list](#command-list) below.

![online diagnose](doc/online-diagnose.png)

## AI assistant
<code>plugins/ai-chat-plugin</code> ships with the release package and provides a chat UI on both desktop and mobile:

- Connects to any OpenAI-compatible provider (OpenAI Chat Completions / OpenAI Responses) or the Anthropic Messages protocol; DeepSeek, Zhipu GLM, Tongyi Qianwen, Kimi and Doubao are preset, and custom providers are supported.
- Multiple providers and models with display name, context window and reasoning effort level.
- Multiple sessions; the context is compacted automatically when it approaches the window limit.
- Attachments and tool calling: query/start/stop services, run diagnostic commands, read workspace files, run scripts, search the web and fetch pages.

![ai assistant](doc/ai-assistant.png)

## AI integration (MCP and CLI)
Process management and online diagnosis call Jarboot's own server-side implementations directly — no intermediate process. There are two ways in: the MCP plugin and the CLI.

### 1. MCP over HTTP (server plugin <code>plugins/mcp-plugin</code>)

The MCP service is provided as a separate server plugin ([Model Context Protocol](https://modelcontextprotocol.io)). It runs on the HTTP port of the Jarboot server: **no extra port, no separate process**.

- Endpoint: <code>POST /mcp</code>, JSON-RPC 2.0 (single request/response; notifications return 202). The <code>initialize</code> response returns a session id in the <code>Mcp-Session-Id</code> header. Supported methods: <code>initialize</code> / <code>tools/list</code> / <code>tools/call</code> / <code>ping</code>.
- Authentication: reuses the server JWT, passed as <code>Authorization: Bearer &lt;jwt&gt;</code>, the <code>jt_token</code> cookie or the <code>accessToken</code> query parameter; requests without a token get 401.
- Tokens: a short-lived token comes from <code>POST /api/jarboot/auth/login</code>; long-lived tokens are created in Settings → OpenAPI Token.
- The plugin page (menu Tools → Model Context Protocol) shows the same instructions.

**Exposed tools:**

| Tool | Description |
| --- | --- |
| `list_services` | List all managed services and their status |
| `get_service` | Details of one service |
| `start_service` / `stop_service` / `restart_service` | Start/stop/restart services in batch |
| `start_single_service` | Start a single service with a custom configuration |
| `list_jvm_processes` | List JVM processes that are not managed |
| `attach_process` | Attach to a process by PID |
| `execute_command` | Run an online diagnosis command (jvm/thread/heapdump/jad/sc/trace/watch...) on the target process and return the output |
| `list_commands` / `command_help` | List the diagnostic commands available on the target process and show the usage of one |
| `get_server_status` | CPU, memory, JVM and disk status of the server |
| `get_monitor_history` | Historical resource metrics (kept for up to 6 hours) |

Recommended flow: `list_services` / `list_jvm_processes` to find the target → `list_commands` / `command_help` to confirm the usage → `execute_command` to run it (`attach_process` first for a process that is not attached yet).

**Client configuration example:**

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

The default timeout of diagnostic commands is configured by `jarboot.mcp.command-timeout-ms` (default 60000 ms).

### 2. CLI (client-cli)

The release package ships `bin/client-cli.sh` (Windows: `bin/windows/client-cli.cmd`). It has no interactive terminal dependency and is suited to scripts and AI agents.

| Command | Description |
| --- | --- |
| `list` | List services with name, group, status and host |
| `info` | Server version, cluster mode, machine code and nodes |
| `service <start\|stop\|restart\|status> [name,...] [-a]` | Start/stop/restart/query services; `-a` means all. In cluster mode use `demo@10.0.0.1:9899` to target a node |
| `deploy -s <service> [-a] [-d subdir] <path>` | Upload files to the service directory; `-a` stops → uploads → restarts |
| `help [command]` | Show help; `help --json` prints machine-readable command definitions |

```bash
# Login with username and password
client-cli -h 127.0.0.1:9899 -u jarboot -p jarboot list
# Login with an OpenAPI token (or via the JARBOOT_TOKEN environment variable)
client-cli -token <token> "list ; service status demo"
# JSON output
client-cli list --json
```

Host, credentials and token can also be passed through the environment variables `JARBOOT_HOST`, `JARBOOT_USER`, `JARBOOT_PWD` and `JARBOOT_TOKEN`. Exit codes: 0 success / 1 execution failed / 2 usage error / 3 login failed. See `client-cli help`.

## Mobile console
When a phone or tablet visits Jarboot, the server detects the User-Agent and switches to a dedicated mobile UI (Vue 3 + Vant 4, shipped in the release package under <code>fe/jarboot/m</code>). It has feature parity with the desktop console: service start/stop/restart/import/export/configuration, JVM online diagnosis (attach/detach), console (live logs, dashboard panel, jad, heapdump download, cancel, trusted remote hosts), terminal, file manager, resource monitor with history charts, plugins (including a compatibility mode for desktop plugins), AI assistant, all settings pages, about and online upgrade; dark theme and Chinese/English are supported.

| Services | Console | Files | AI assistant |
| --- | --- | --- | --- |
| ![mobile services](doc/mobile-services.png) | ![mobile console](doc/mobile-console.png) | ![mobile files](doc/mobile-files.png) | ![mobile assistant](doc/mobile-assistant.png) |

## Plugin system
Plugins are either **server plugins** (loaded by the Jarboot server; they may provide HTTP endpoints and pages; put them in <code>plugins/server</code>) or **agent plugins** (appended to the class path of the target process to extend diagnostic commands; put them in <code>plugins/agent</code>). The Plugins page lets you upload, enable/disable and rename plugins: a disabled server plugin does not register its Spring beans, and a disabled agent plugin is not appended to the target process class path.

Plugin pages are loaded and rendered directly by the console at runtime (no iframe). The plugin frontend registers its pages and menus through the <code>window.Jarboot</code> SDK (<code>vue</code> / <code>router</code> / <code>elementPlus</code> / <code>request</code> / <code>stores</code> / <code>usePluginMessages</code> / <code>registerPlugin</code>); the menu location is declared by the plugin itself in <code>META-INF/jarboot-plugin.properties</code>, e.g. <code>{"new":"AI"}</code> adds a top-level menu and <code>{"parent":"TOOLS"}</code> attaches it to an existing menu.

Plugins shipped with the release package:

| Plugin | Type | Description |
| --- | --- | --- |
| `ai-chat-plugin` | server | AI assistant, see [above](#ai-assistant) |
| `mcp-plugin` | server | MCP over HTTP, see [above](#ai-integration-mcp-and-cli) |
| `shell-plugin` | agent | Adds the `cat` / `ls` / `cd` / `pwd` / `sh` commands to online diagnosis |
| `develop-help-plugin` | server | Plugin development help and an API debugging template; also serves as the server plugin example |

![plugins](doc/plugins.png)

### Architecture
Detailed architecture design: [jarboot-server/README.md](jarboot-server/README.md)

The frontend is built with <code>Vue3</code>. The backend is implemented with <code>SpringBoot</code> and provides HTTP APIs and static resource proxying. Process information is pushed to the frontend over <code>WebSocket</code>, and a long connection is maintained with each started Java process to monitor its status.

Chrome >=87
Firefox >=78
Safari >=14
Edge >=88

## Install or build
### Download the zip package to install, or use <code>Docker</code>
#### 1. Download: <a href="https://github.com/majianzheng/jarboot/releases" target="_blank">GitHub Releases</a> or <a href="https://gitee.com/majz0908/jarboot/releases" target="_blank">Gitee Releases</a>

#### 2. Use <code>Docker</code>

**Option A: use the prebuilt official image** (no local build required; published with every GitHub Release):
```bash
# Pull from one of the three registries (Docker Hub / GitHub Container Registry / Aliyun ACR)
sudo docker pull mazheng0908/jarboot:latest
sudo docker pull ghcr.io/majianzheng/jarboot:latest
sudo docker pull crpi-48utpk54hx0ugwlb.cn-hangzhou.personal.cr.aliyuncs.com/majianzheng/jarboot:latest

# Start the container (any of the three images above works)
sudo docker run -itd --name jarboot -p 9899:9899 mazheng0908/jarboot:latest
```

**Option B: build the image from source**:
```bash
# Build the Jarboot package: JDK 17+, Maven 3.6+, Node.js 22
mvn clean install -P prod
# Build the docker image
sh docker/docker_image_build.sh

# Start the container
sudo docker run -itd --name jarboot -p 9899:9899 mazheng0908/jarboot
```
Publishing a GitHub Release automatically builds and pushes the official images (identical to the zip attached to the Release):

| Registry | Image | Tags |
| --- | --- | --- |
| Docker Hub | `docker.io/mazheng0908/jarboot` | `3.5.3`, `v3.5.3`, `latest` |
| GitHub Container Registry | `ghcr.io/majianzheng/jarboot` | `3.5.3`, `v3.5.3`, `latest` |
| Aliyun ACR (faster in mainland China) | `crpi-48utpk54hx0ugwlb.cn-hangzhou.personal.cr.aliyuncs.com/majianzheng/jarboot` | `3.5.3`, `latest` |

If Docker Hub is slow in your region, pull from GHCR or Aliyun ACR instead, e.g. `sudo docker run -itd --name jarboot -p 9899:9899 ghcr.io/majianzheng/jarboot:3.5.3`. Images are `linux/amd64`, port `9899`; see the `docker compose` section below for volumes.

#### 3. Use `docker compose`:
```shell
# Build the Jarboot package: JDK 17+, Maven 3.6+, Node.js 22
mvn clean install -P prod
# Build the docker image
cd docker
# Stop it first if it is running
docker compose down

sh docker_image_build.sh

# Start docker compose
bash init_docker_dir.sh
docker compose -f docker-compose.yml up -d
```
- Cluster mode: [docker-compose.yml](docker/docker-compose.yml)
- Standalone mode: [docker-compose-standalone.yml](docker/docker-compose-standalone.yml)


### Build from source
Skip this step if you install from the zip package or use <code>Docker</code>.

```bash
# Requires JDK 17+, Maven 3.6+ and Node.js 22 (Vite 8 requires Node >= 20.19 / 22.12), then run:
$ mvn clean install -P prod
```
The build produces <code>packaging/target/jarboot-bin-v3.5.3.zip</code> (containing <code>bin/</code>, <code>fe/</code>, <code>plugins/</code>, etc.).

### Start the <code>Jarboot</code> server
Skip this step if you use <code>Docker</code>.
```bash
# Run startup.sh; on Windows use startup.cmd.
$ sh startup.sh
```

### Open <http://127.0.0.1:9899> in the browser
On the login page, the initial username is <code>jarboot</code> and the default password is <code>jarboot</code>.

### Online upgrade
In the UI (About / Upgrade) you can check the latest release on Gitee / GitHub and upgrade online or by uploading the package, with progress pushed in real time; the same is available on the mobile About page. The script <code>bin/upgrade.sh</code> (Windows: <code>bin/windows/upgrade.bat</code>) also works.

## SPI extension: JDK SPI and Spring SPI
With an extension you can implement your own command and define how it runs. You can also notify the Jarboot server as soon as your application has started, instead of waiting for a period without console output.
### SpringBoot application
1. Add the <code>spring-boot-starter-jarboot</code> dependency
```xml
<dependency>
    <groupId>io.github.majianzheng</groupId>
    <artifactId>spring-boot-starter-jarboot</artifactId>
    <version>${jarboot.version}</version>
</dependency>
```
2. Implement the <code>CommandProcessor</code> SPI interface

You can also define a command processor with the <code>@Bean</code> annotation on a method.<br>
Without the <code>@Name</code> annotation, the bean name is used as the command name.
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
With the <code>spring-boot-starter-jarboot</code> dependency, two Spring debug commands are added: <code>spring.bean</code> and <code>spring.env</code>
```shell
#spring.bean usage:
$ spring.bean [-b <name>] [-d]
#Examples:
# All bean names
$ spring.bean
# Bean information
$ spring.bean -b beanName
# Bean detail
$ spring.bean -b beanName -d

#spring.env usage:
$ spring.env <name>
#Example:
$ spring.env spring.application.name
```

### Non-SpringBoot application
How to use it in a plain non-SpringBoot application.
#### How to create a user-defined command
1. Add the jarboot api dependency
```xml
<dependency>
    <groupId>io.github.majianzheng</groupId>
    <artifactId>jarboot-api</artifactId>
    <scope>provided</scope>
    <version>${jarboot.version}</version>
</dependency>
```
2. Implement the SPI interface
```java
/**
 * The Name annotation defines the command name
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
3. Create the JDK SPI definition file

Create a file named <code>spi.cmd.io.github.majianzheng.jarboot.api.CommandProcessor</code> in <code>resources</code>/<code>META-INF</code>/<code>services</code>, containing the fully qualified class name.

#### Notify the Jarboot server when the application has started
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

## Tools
### File manager
Browse the service directory; upload, create, rename, edit and delete files.

![file_browse](doc/file-browse.png)

### Terminal
![terminal](doc/terminal.png)

### Resource monitor
Real-time CPU, memory, disk and JVM metrics of the server. Historical metrics are stored and shown as 30-minute / 1-hour / 6-hour trend charts, with a configurable auto-refresh interval and cluster node switching.

![monitor](doc/monitor.png)

## Command list
The commands below run in the service console against an attached process. Type <code>help</code> or <code>help &lt;command&gt;</code> for usage.
### help
Show command help
```bash
jarboot$ help
jarboot$ help sc
```

### bytes
View the class bytes. Usage:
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
Dump the class byte array to a .class file. Usage:
```bash
#Dump to the current directory
jarboot$ dump java.lang.String
#Specify the output directory
jarboot$ dump -d /tmp/output java.lang.String
```

### stdout
Enable or disable real-time display of the standard output stream (enabled by default). The stream is shown live in the web UI and includes <code>System.out.println</code>, <code>System.err.println</code> and log output such as <code>logger.info("hello")</code>.

Note: the implementation is carefully designed; keeping it on is recommended — it does not affect performance and even speeds up startup.
```bash
#Enable real-time display
jarboot$ stdout on

#Disable real-time display
jarboot$ stdout off

#Get the current status
jarboot$ stdout
```
  
### dashboard
Real-time system metrics panel; click the button to cancel

![dashboard](doc/dashboard.png)
  
### jad 
Decompile

```bash
jarboot$ jad [-c] java.lang.String
````
![jad](doc/jad.png)

### jvm
Examine the JVM properties of the process

```bash
jarboot$ jvm
````

### sc
Search for classes loaded by the JVM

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
Show the ClassLoader inheritance tree, URLs and per-instance class statistics, or locate resources / load classes with a specific ClassLoader

```bash
classloader            # ClassLoader inheritance tree of all class loaders by default
classloader -t         # Display the ClassLoader tree
classloader -l         # Display statistics info by classloader instance
classloader -c 327a647b                # Info of the ClassLoader with the given hash code
classloader -c 327a647b -r META-INF/MANIFEST.MF   # Find a resource with the given ClassLoader
classloader -a         # Display all classes loaded by the ClassLoader
classloader -c 327a647b --load java.lang.String   # Load a class with the given ClassLoader
```

### sm
Search the methods of classes loaded by the JVM

```bash
jarboot$ sm java.lang.String
jarboot$ sm -d org.apache.commons.lang.StringUtils
````

### trace
Method execution tracing
```bash
jarboot$ trace io.github.majianzheng.jarboot.demo.DemoServerApplication add 
Affect(class count: 2 , method count: 1) cost in 63 ms, listenerId: 2
`---ts=2021-06-15 23:34:20;thread_name=http-nio-9900-exec-3;id=13;is_daemon=true;priority=5;TCCL=org.springframework.boot.web.embedded.tomcat.TomcatEmbeddedWebappClassLoader@4690b489
    `---[0.053485ms] io.github.majianzheng.jarboot.demo.DemoServerApplication:add()
```
  
### watch
Monitor method execution data
    
Observe the input parameters of `io.github.majianzheng.jarboot.demo.DemoServerApplicatio#add`; output only when the method throws an exception.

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
Display the call path of the specified class and method

```bash
jarboot$ stack org.apache.commons.lang.StringUtils isBlank
jarboot$ stack *StringUtils isBlank
````

### tt
Time Tunnel: record method invocations and replay them, with condition filtering

```bash
jarboot$ tt -t *StringUtils isEmpty
jarboot$ tt -t *StringUtils isEmpty params[0].length==1
````

### ognl
Execute an ognl expression

```bash
jarboot$ ognl '@java.lang.System@out.println("hello")'
jarboot$ ognl -x 2 '@Singleton@getInstance()'
````

### thread
Display thread info and thread stacks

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

View the class loader inheritance tree, urls and class loading info.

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
Dump the java heap in hprof binary format, like jmap.

```bash
jarboot$ heapdump
````
![heap dump](doc/heapdump.png)

### sysprop
Examine the system properties of the process

```bash
#All properties
jarboot$ sysprop
#A specific property
jarboot$ sysprop user.home
```

### sysenv
Examine the environment variables of the process

```bash
#All variables
jarboot$ sysenv
#A specific variable
jarboot$ sysenv USER
```

### Shell commands (provided by <code>shell-plugin</code>)
With the <code>shell-plugin</code> agent plugin enabled, run in the working directory of the target process:

```bash
#Show the current directory
jarboot$ pwd
#List directory files
jarboot$ ls
#Change the working directory
jarboot$ cd ../../
#View a file; -n shows line numbers, -h/-t the first/last n lines, -l a line range
jarboot$ cat -n -t 10 fileName
#Run a shell script or a system command
jarboot$ sh xxx.sh
jarboot$ sh ls -a
```

---
## Credit
### Projects

* [bytekit](https://github.com/alibaba/bytekit) Java Bytecode Kit.
* [Arthas](https://github.com/alibaba/arthas) Some commands are developed on the source of <code>Arthas</code>.

## Contact
- Mail: 282295811@qq.com
- QQ group: 663881845
- The QQ group is full and the WeChat group QR code expires, so please follow the Douyin account below and join the fan group there.
- Douyin ID: 1077242754

![抖音](doc/douyin.png)
![投喂](doc/touwei.png)

## Mirrors

* [Gitee Jarboot](https://gitee.com/majz0908/jarboot)

---
<span id="f1">1[](#a1)</span>: You can configure the priority level, starting from the integer value of 1. The larger the value, the earlier the service starts; the stop order is the reverse.<br>
<span id="f2">2[](#a2)</span>: In development, tools such as GitLab Runner or Jenkins build automatically and copy the jar into the directory specified by Jarboot. Jarboot detects the update and restarts the service automatically. Directory monitoring implements a debounce design (multiple updates within a certain period trigger only one restart).

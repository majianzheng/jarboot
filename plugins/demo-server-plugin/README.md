# Demo Server 插件模板

这是一个可直接运行的 **server 类型** Jarboot 插件，同时作为后续插件开发的骨架：

- 后端：Spring `@RestController` + `@Service`，随 Jarboot Server 的 Spring 容器启动；
- 前端：`page/index.html` + 原生 CSS/JS，由 Jarboot 解包到 `fe/{插件名}/` 后直接访问；
- 主题：跟随控制台亮/暗色，复用控制台的 `--jb-*` 设计变量；
- 打包：普通 jar，放入 `plugins/server/` 即被 Server 加载。

---

## 1. 目录结构

```
plugins/demo-server-plugin/
├── pom.xml                          # 插件构建：provided 依赖、资源过滤、jar 名
├── README.md                        # 本文档
└── src/main/
    ├── java/io/github/majianzheng/jarboot/plugin/demo/
    │   ├── DemoServerPlugin.java     # 入口：生命周期、加载方式说明
    │   ├── server/
    │   │   └── DemoPluginService.java    # Server 侧业务：读元数据、调用 jarboot-api
    │   ├── controller/
    │   │   └── DemoPluginController.java # REST 接口层
    │   └── model/                    # 请求/响应对象（record）
    │       ├── DemoPluginInfo.java
    │       ├── HelloRequest.java
    │       └── HelloResponse.java
    └── resources/
        ├── META-INF/jarboot-plugin.properties  # 插件名称/版本/作者/描述
        └── page/                     # 插件前端，入口必须是 page/index.html
            ├── index.html
            └── assets/
                ├── theme.css         # 亮/暗主题变量与页面样式
                └── app.js            # 调接口、刷新信息、主题监听
```

命名约定：**jar 文件名（去掉 `.jar`）就是插件目录名**。本模板打出的包是
`demo-server-plugin.jar`，页面入口就是 `/{JARBOOT_HOME}/fe/demo-server-plugin/index.html`。

---

## 2. 快速开始

### 2.1 编译

在仓库根目录执行：

```bash
mvn -pl plugins/demo-server-plugin -am -DskipTests package
```

产物：`plugins/demo-server-plugin/target/demo-server-plugin.jar`。

### 2.2 部署

```bash
cp plugins/demo-server-plugin/target/demo-server-plugin.jar \
   "$JARBOOT_HOME/plugins/server/"
```

Windows 下把 jar 复制到 `{JARBOOT_HOME}\plugins\server\` 即可。

然后 **重启 Jarboot Server**。启动脚本里有：

```
-Dloader.path=components/lib,plugins/server
```

Spring Boot 的 PropertiesLauncher 会把 `plugins/server` 下的 jar 加入主 classpath，
插件里的 `@Component` / `@RestController` 才会被创建。运行中直接扔 jar 进去不会生效。

发行包已经通过 `packaging/src/main/assembly/assembly.xml` 把这个 jar 打到
`plugins/server/demo-server-plugin.jar`，所以用发行包启动时会自动加载本模板。

### 2.3 验证

1. 打开控制台「插件」页，应看到 `demo-server-plugin`，类型为 `server`；
2. 进入插件页面，地址形如 `http://localhost:9899/demo-server-plugin/index.html?theme=dark`；
3. 页面上「插件信息」能加载，「发送请求」返回问候语即成功；
4. 也可以直接调接口（先登录拿 Cookie）：

```bash
curl -c cookie.txt -d "username=jarboot&password=jarboot" \
     http://localhost:9899/api/jarboot/auth/login

curl -b cookie.txt -H "Content-Type: application/json" \
     -d '{"name":"Jarboot"}' \
     http://localhost:9899/api/jarboot/plugin-demo/hello
```

---

## 3. 开发调试

### 方式一：按发行包方式运行（推荐，最接近生产）

1. 打整个服务端发行包，或直接使用已有的 `packaging/target/jarboot-bin/jarboot`；
2. 把插件 jar 放进其 `plugins/server/`；
3. 用 `bin/startup.cmd`（Windows）或 `bin/startup.sh` 启动。

这种方式能同时验证 `loader.path`、插件列表、页面解包、静态资源访问的完整链路。

### 方式二：IDEA 里调试

IDEA 直接运行 `JarBootServerApplication` 时不会读取 `loader.path`，需要把插件模块加进运行 classpath：

`Project Structure → Modules → jarboot-server → Dependencies → + → Module Dependency`，
选择 `demo-server-plugin`，Scope 设为 `Provided`。

改完 Java 代码后重启 Server；插件类不支持热加载。页面资源（`page/`）可以改
`{JARBOOT_HOME}/fe/demo-server-plugin/` 下的文件直接刷新验证，但重新打 jar 后同名文件会被覆盖。

---

## 4. 二次开发清单

复制本目录为 `plugins/你的插件名`，然后按顺序改：

1. **pom.xml**
   - `artifactId`、`<finalName>` 改成你的插件名（二者建议一致）；
   - 依赖保持 `provided`，不要打 fat jar，也不要把 Spring/Jarboot 的类打进插件；
   - 不要配置 `spring-boot-maven-plugin` 的 repackage，插件必须是普通 jar，嵌套 jar 无法被 `loader.path` 扫描。
2. **包名**
   - 保留 `io.github.majianzheng.jarboot.` 前缀，例如
     `io.github.majianzheng.jarboot.plugin.mytool`；
   - 主启动类的 `scanBasePackages` 只扫描这个前缀，改成其它顶级包名不会被加载。
3. **元数据**
   - 修改 `META-INF/jarboot-plugin.properties` 的 name/author/description；
   - `version=@revision@` 由 Maven 资源过滤替换（父 POM 使用 `@...@` 作为分隔符），不需要手写版本号。
4. **后端**
   - 业务写在 Service，Controller 只做参数校验与响应封装；
   - 接口路径用 `/api/jarboot/plugin-{插件名}` 前缀，避免与主工程冲突；
   - 统一返回 `HttpResponseUtils.success(data)`，错误抛 `JarbootException`；
   - 需要复用 Server 能力时，直接注入 `jarboot-api` 里的接口（示例注入了 `SettingService`）。
5. **前端**
   - 入口必须叫 `page/index.html`，其余资源放 `page/` 下任意子目录；
   - 页面里引用资源用相对路径（`assets/app.js`），不要写 `/assets/...`；
   - 调接口用同源相对路径（`/api/jarboot/...`），浏览器会自动带登录 Cookie；
   - 改标题、文案、`--jb-*` 配色，保持和控制台一致。
6. **注册模块**
   - 在根 `pom.xml` 的 `dev` / `prod` profile 里加一行
     `<module>plugins/你的插件名</module>`，否则根目录构建不会编译它。
7. **（可选）随发行包分发**
   - 本模板已经写进 `packaging/src/main/assembly/assembly.xml`，发行包自带
     `plugins/server/demo-server-plugin.jar`；
   - 开发自己的插件后，在 assembly 里按同样格式增加一条 `<file>`，指向你的
     `target/你的插件名.jar`，或者直接把模板那条替换掉。

---

## 5. 后端约定

| 项目 | 约定 |
| --- | --- |
| Java / Spring | Java 17，Spring Boot 2.7（`javax.*`，不是 `jakarta.*`） |
| 包名 | 必须在 `io.github.majianzheng.jarboot` 下 |
| 依赖 scope | `jarboot-api`、`jarboot-common`、Spring 全部 `provided` |
| 接口前缀 | `/api/jarboot/plugin-{插件名}` |
| 认证 | `/api/**` 需要登录（JWT Cookie）；匿名接口放 `/public/` |
| 响应 | `ResponseVo{code,msg,success,data}`，成功 code=0 |
| 异常 | 抛 `JarbootException`，由全局异常处理器统一包装 |
| 审计 | 需要记录操作日志时加 `@EnableAuditLog("动作名")` |

读取插件自己的元数据时，不要用 `ClassLoader.getResourceAsStream("META-INF/jarboot-plugin.properties")`：
所有插件都在同一个 classpath 上，同名资源可能读到别的插件。`DemoPluginService` 演示了
从本类 `CodeSource` 定位自身 jar（IDE 下是 `target/classes`）再读取的做法。

插件和 Server 在同一个 JVM、同一个 Spring 容器里，**没有独立类加载器**：

- 插件之间、插件与主程序之间的类完全共享，注意包名和 Bean 名不要冲突；
- 插件里的静态变量、线程池会随 Server 一直存活，退出时记得释放；
- 不要关闭 Server 的公共线程池，也不要在插件里调用 `System.exit`。

---

## 6. 前端约定与主题

### 6.1 页面加载流程

1. Server 启动时扫描 `plugins/server/*.jar`，读取 `META-INF/jarboot-plugin.properties`；
2. 如果 jar 内有 `page/index.html`，把整个 `page/` 解包到 `${JARBOOT_HOME}/fe/{jar名}/`
   （server 与 agent 有同名插件时，agent 的目录会加 `-agent` 后缀）；
3. 控制台插件页用 iframe 打开 `/{jar名}/index.html?theme=dark|light`；
4. 静态资源由 Spring 的 `static-locations`（包含 `file:${JARBOOT_HOME}/fe/`）直接提供。

### 6.2 主题

控制台切主题时会重建 iframe 地址并带上新的 `?theme=`，页面按下面顺序决定主题：

1. URL 上的 `?theme=dark|light`（控制台传入，优先级最高）；
2. 没有参数时跟随系统 `prefers-color-scheme`；
3. 页面也监听父窗口 `postMessage({type:'jarboot:theme', theme:'dark'})`，便于以后扩展。

配色直接复用控制台变量（见 `page/assets/theme.css`）：

| 变量 | 用途 |
| --- | --- |
| `--jb-bg` / `--jb-bg-glow` | 页面底色与双色晕染 |
| `--jb-panel` / `--jb-panel-2` | 卡片、面板背景 |
| `--jb-line` / `--jb-line-soft` | 边框、分割线 |
| `--jb-text` / `--jb-text-2` / `--jb-text-3` | 主/次/弱文字 |
| `--jb-brand-1` / `--jb-brand-2` / `--jb-gradient` | 品牌色与渐变 |
| `--jb-server` / `--jb-server-bg` | server 类型标识色 |

不要在页面里写死 `#fff` / `#000`，否则切到另一套主题会瞎。

### 6.3 静态资源限制

- 入口必须是 `page/index.html`，否则插件列表会显示“无页面”；
- 单文件 ≤ 10MB、总大小 ≤ 100MB、文件数 ≤ 2000；
- 不允许占用 `jarboot`、`api-doc`、`api`、`assets`、`public` 这些保留目录名；
- 允许人工修改 `fe/{插件名}/` 下的文件，重新同步时只覆盖 jar 内存在的同名文件。

---

## 7. 常见问题

**插件列表里没有**
- jar 没放到 `plugins/server/`，或文件名不是 `.jar`；
- 放进去后没重启 Server；
- jar 损坏：详情里会显示读取元数据失败的原因。

**列表里有，但打开页面 404**
- jar 里没有 `page/index.html`；
- 看 `${JARBOOT_HOME}/fe/{插件名}/` 是否生成；
- 端口/上下文是否正确，页面地址是 `/{插件名}/index.html`，不是 `/plugins/...`。

**页面能打开，但接口 404**
- 插件类没进 classpath：IDEA 运行没加模块依赖，或没通过 `loader.path` 启动；
- Controller 包名不在 `io.github.majianzheng.jarboot` 下，没被扫描；
- 改了接口路径但页面里的 `API_BASE` 没同步。

**接口 401**
- 登录已过期，回控制台重新登录；
- 跨端口/跨域访问时 Cookie 不会自动带上，插件页面请通过控制台 iframe 打开。

**改完没生效**
- Java 代码需要重启 Server；
- 页面改的是 jar 还是 `fe/` 目录要分清：重新打 jar 会覆盖同名文件；
- 浏览器缓存：强制刷新（Ctrl+F5）。

**中文乱码**
- 源码与资源统一 UTF-8；`pom.xml` 已继承父工程的 `project.build.sourceEncoding`。

---

## 8. 这个模板刻意没做的事

- 没有引入前端框架和构建链：插件页面默认是原生 HTML/CSS/JS，复制即用；
  需要 Vue/React 时自行加构建，把产物输出到 `page/` 即可。
- 没有做插件自己的配置持久化：需要配置时注入 `SettingService`，或自行读写
  `${JARBOOT_HOME}/conf/` 下的文件。
- 没有做“默认禁用”：模板已随发行包发布到 `plugins/server/demo-server-plugin.jar`，
  发行后默认会被加载；不需要时从 assembly 里移除，或启动前删掉该 jar。
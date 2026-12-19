/**
 * develop-help-plugin 页面：Jarboot 插件开发帮助（随插件 jar 发布：page/index.js + page/index.css）。
 *
 * 内容：站在「外部插件开发者」的视角——一个与 Jarboot 源码无关的独立工程，如何开发 server / agent 两类插件
 *       （独立 pom、后端接入、前端 Vue 3 接入、打包分发），以及「接口在线调试」（可直接调用本插件与 Jarboot 现有接口）。
 *
 * 运行方式：控制台点击「工具 → 插件开发」菜单时在运行期加载本脚本，渲染 Jarboot.registerPlugin 注册的 Vue 组件。
 *   - 不使用 iframe，也不打进控制台包：卸载插件后 fe/develop-help-plugin/ 随之删除，菜单与页面一起消失
 *   - Jarboot.vue 是控制台同一份 Vue（完整构建，支持 template 字符串）；el-* 组件与 Element Plus 图标已全局注册
 *   - Jarboot.request 是控制台的请求封装；接口调试器为了展示原始响应，直接用浏览器 fetch（同源自动带 Cookie）
 *   - 文案：Jarboot.usePluginMessages('develop-help-plugin') 读取 page/i18n/<locale>.json（文档正文为中文）
 */
(function () {
  'use strict';

  var Jarboot = window.Jarboot;
  var PLUGIN_ID = 'develop-help-plugin';
  /** 与后端 DevelopHelpPlugin.API_BASE 保持一致 */
  var API_BASE = '/api/jarboot/plugin-dev-help';

  // =====================================================================================
  // 接口目录（「接口在线调试」下拉框 + 下方接口说明表共用）
  // =====================================================================================
  var ENDPOINTS = [
    {
      group: '本插件（示例）',
      method: 'GET',
      path: API_BASE + '/info',
      desc: '插件信息：读取 jar 内元数据、Java 版本、工作空间等（演示注入 SettingService 复用 Server 能力）',
    },
    {
      group: '本插件（示例）',
      method: 'POST',
      path: API_BASE + '/hello',
      desc: '示例业务接口：返回问候语并累计调用次数；name 为空时演示统一错误响应（JarbootException）',
      body: { name: 'Jarboot' },
    },
    {
      group: '本插件（示例）',
      method: 'POST',
      path: API_BASE + '/echo',
      desc: '回显接口：把任意 JSON 请求体原样返回，用于演示请求/响应收发',
      body: { any: 'json', list: [1, 2, 3], nested: { ok: true } },
    },
    {
      group: 'Jarboot 现有接口',
      method: 'GET',
      path: '/api/jarboot/public/serverRuntime',
      desc: '公开接口（无需登录）：Server 运行时信息，演示 /public/ 路径的匿名访问规则',
    },
    {
      group: 'Jarboot 现有接口',
      method: 'GET',
      path: '/api/jarboot/plugins',
      desc: '插件列表：hasPage / feDir / menu 等字段决定控制台是否注册菜单、页面从哪里加载',
    },
    {
      group: 'Jarboot 现有接口',
      method: 'GET',
      path: '/api/jarboot/plugins/detail?type=server&filename=develop-help-plugin.jar',
      desc: '插件详情：版本、作者、页面资源数、加载状态、菜单声明',
    },
    {
      group: 'Jarboot 现有接口',
      method: 'GET',
      path: '/api/jarboot/plugin-ai/tools',
      desc: 'AI 插件：当前可用工具列表（分类、说明），演示其它 server 插件暴露的接口',
    },
    {
      group: 'Jarboot 现有接口',
      method: 'GET',
      path: '/api/jarboot/plugin-ai/sessions',
      desc: 'AI 插件：会话列表',
    },
    {
      group: 'Jarboot 现有接口',
      method: 'POST',
      path: '/mcp',
      desc: 'MCP over HTTP（JSON-RPC 2.0）：列出宿主暴露的 MCP 工具',
      body: { jsonrpc: '2.0', id: 1, method: 'tools/list' },
    },
    {
      group: 'Jarboot 现有接口（危险）',
      method: 'DELETE',
      path: '/api/jarboot/plugins?type=server&filename=develop-help-plugin.jar',
      desc: '卸载插件：删除 jar 与 fe/{dir}（本插件自己！运行中的 jar 在 Windows 下会被占用，需停服后删除），演示前请确认',
      danger: true,
    },
  ];

  // =====================================================================================
  // 文档内容：sections[].blocks 支持的类型
  //   { h3 }, { h4 }, { p }, { ul: [] }, { ol: [] }, { note, kind: 'warn'|'tip'|'danger' },
  //   { code: 'lang', title, text }, { table: { head: [], rows: [[]] } }, { steps: [] }, { cmp: [{title, ul}] }
  // 段落/列表项里允许少量内联 HTML（<code> <b> <a>）。
  // =====================================================================================
  var S = [];
  // ---------------------------------------------------------------- 0. 总览
  S.push({
    id: 'overview',
    title: '总览：插件是什么、怎么跑起来',
    blocks: [
      { p: 'Jarboot 是一个<b>独立发布的产品</b>（解压即用的发行包），插件则是<b>你自己工程产出的一个普通 jar</b>：放到 Jarboot 的插件目录、重启，就能给控制台加上新的接口、菜单和页面。<b>开发插件不需要 Jarboot 的源码</b>，也不需要改它的代码——你的工程是一个独立的 Maven 项目（自己的仓库、自己的 pom、自己的版本号），唯一和 Jarboot 有关的是对 <code>jarboot-api</code> / <code>jarboot-common</code> 两个构件的 <code>provided</code> 依赖（已发布到 Maven Central）。' },
      {
        cmp: [
          { title: 'server 类型', tag: 'server', ul: [
            '运行在 <b>Jarboot Server 进程</b>里，和主程序共用同一个 Spring 容器（没有独立类加载器）',
            '能做的事：新增 HTTP 接口、复用 Jarboot 的服务管理/配置能力、提供自己的前端页面',
            '放置目录：<code>${JARBOOT_HOME}/plugins/server/</code>',
            '生效方式：重启 Server（启动脚本带 <code>-Dloader.path=components/lib,plugins/server</code>）',
            '依赖：<code>jarboot-api</code> + <code>jarboot-common</code> + Spring Boot（全部 provided）',
          ] },
          { title: 'agent 类型', tag: 'agent', ul: [
            '由 Jarboot agent <b>注入到被托管的 Java 进程</b>里运行，给「在线诊断」终端扩展命令',
            '能做的事：实现 <code>CommandProcessor</code> SPI 新增诊断命令、读取目标进程信息',
            '放置目录：<code>${JARBOOT_HOME}/plugins/agent/</code>',
            '生效方式：目标进程重启后被 attach 时加载（已运行的进程不会热加载）',
            '依赖：只有 <code>jarboot-api</code>（provided），不能依赖 Spring',
          ] },
        ],
      },
      { p: '两种类型都可以带一个<b>随 jar 发布的前端页面</b>：jar 内 <code>page/index.js</code> + <code>page/index.css</code>，Server 启动时解包到 <code>fe/{插件名}/</code>，控制台点击菜单时在运行期直接加载并渲染（<b>不使用 iframe</b>，也不打进控制台包）。页面用 Vue 3 写，和宿主共享同一份 Vue / Router / Element Plus / 登录态。' },
      { h3: 'Jarboot 发行包长什么样' },
      {
        code: 'text',
        title: '${JARBOOT_HOME}（Jarboot 安装目录，下文所有相对路径都以它为根）',
        text: [
          'jarboot/',
          '├── bin/                      启停脚本：startup.sh / shutdown.sh（Windows 在 bin/windows/ 下）',
          '├── components/lib/          Server 主程序',
          '├── plugins/',
          '│   ├── server/              ← 你的 server 插件 jar 放这里',
          '│   └── agent/               ← 你的 agent 插件 jar 放这里',
          '├── fe/                      控制台与插件前端资源（由 jar 解包而来，可删，重启会重建）',
          '│   ├── jarboot/             控制台单页应用',
          '│   └── {插件名}/            你的 page/ 解包结果：index.js、index.css、icon.svg、i18n/',
          '├── conf/                    Server 配置（jarboot.properties 等）',
          '├── data/                    数据目录（插件自己的数据放 data/{插件名}/）',
          '├── logs/                    日志（jarboot.log 里能看到插件加载与报错）',
          '└── workspace/               被托管服务的工作空间',
        ].join('\n'),
      },
      { h3: 'Jarboot 是怎么加载你的 jar 的' },
      {
        ol: [
          '<b>Server 启动</b>：启动脚本带 <code>-Dloader.path=components/lib,plugins/server</code>，<code>plugins/server/*.jar</code> 进入主 classpath；Server 扫描每个 jar 的 <code>META-INF/jarboot-plugin.properties</code>，并把 <code>io.github.majianzheng.jarboot</code> 包前缀下的 Spring Bean 注册进容器。',
          '<b>解包页面</b>：jar 内存在 <code>page/index.js</code> 时视为「有界面」，把整个 <code>page/</code> 解包到 <code>fe/{插件名}/</code>（server 与 agent 同名时 agent 目录加 <code>-agent</code> 后缀），由静态资源处理器直接提供（<code>Cache-Control: no-cache</code>，升级后刷新即生效）。',
          '<b>控制台加载</b>：登录后拉取插件列表，为 <code>hasPage=true</code> 且声明了 <code>menu.parent</code> / <code>menu.new</code> 的插件注册菜单；把 <code>page/i18n/*.json</code> 合并进 vue-i18n，<code>page/icon.svg</code> 作为菜单图标。',
          '<b>点击菜单</b>：宿主注入 <code>&lt;script src="/{插件名}/index.js"&gt;</code>，脚本通过 <code>Jarboot.registerPlugin</code> 注册 Vue 组件，宿主直接渲染并挂上 <code>index.css</code>。',
          '<b>卸载</b>：删除 jar 与 <code>fe/{插件名}</code>，菜单与页面一起消失——控制台包里从来没有插件代码。',
        ],
      },
      { note: '同一个 jar 名（去掉 .jar）同时是：插件名、<code>fe/</code> 目录名、<code>Jarboot.registerPlugin</code> 的注册名、接口前缀建议值。四者保持一致，控制台才能把菜单、图标、文案和页面串起来。', kind: 'tip' },
      { h3: '一个独立的插件工程长什么样' },
      {
        code: 'text',
        title: 'my-plugin/  ← 这就是你的项目根目录（自己的 Git 仓库），与 Jarboot 源码无关',
        text: [
          'my-plugin/',
          '├── pom.xml                       # 独立 pom：无 <parent>，依赖 jarboot-api / jarboot-common（provided）',
          '├── README.md',
          '└── src/main/',
          '    ├── java/com/example/myplugin/  # 包名必须在 io.github.majianzheng.jarboot 之下（见下文）',
          '    └── resources/',
          '        ├── META-INF/jarboot-plugin.properties',
          '        └── page/                   # 可选：随 jar 发布的 Vue 3 页面',
          '            ├── index.js',
          '            ├── index.css',
          '            ├── icon.svg',
          '            └── i18n/zh-CN.json',
          '',
          'mvn package  →  target/my-plugin.jar  →  控制台「插件 → 上传」或拷贝到 plugins/server/  →  重启',
        ].join('\n'),
      },
      { h3: '版本与兼容性' },
      {
        table: {
          head: ['项目', '要求 / 说明'],
          rows: [
            ['编译依赖版本', '<code>jarboot-api</code> / <code>jarboot-common</code> 用<b>与目标 Jarboot Server 相同</b>的版本（Server 版本：<code>GET /api/jarboot/public/serverRuntime</code> 的 <code>version</code>，或控制台页脚）。版本不一致可能出现 <code>NoSuchMethodError</code>'],
            ['Maven Central', '<code>io.github.majianzheng:jarboot-api</code>、<code>jarboot-common</code> 已发布（当前最新 3.3.0）。本页所属的 3.4.0 尚未发布时，可从源码 <code>mvn -pl jarboot-api,jarboot-common -am install -DskipTests</code> 安装到本地仓库，或上传到公司内部 Nexus'],
            ['随 jar 发布的页面', '需要 Jarboot <b>3.4.0 及以上</b>（3.3.x 及更早版本的控制台不会加载插件 jar 内的页面）。只有后端没有页面的插件不受此限制'],
            ['Java', 'server 插件用 <b>JDK 17</b> 编译（<code>&lt;release&gt;17&lt;/release&gt;</code>），运行在 Server 的 JVM 里'],
            ['Spring', '宿主是 <b>Spring Boot 2.7.x（javax.*）</b>，编译依赖用同一大版本；不要带 jakarta 版本的库'],
          ],
        },
      },
      { h3: '参考实现（Jarboot 仓库，只读参考，不是模板依赖）' },
      {
        table: {
          head: ['内容', 'GitHub 路径（github.com/majianzheng/jarboot）'],
          rows: [
            ['server 插件 + 本文档页面', '<a href="https://github.com/majianzheng/jarboot/tree/master/plugins/develop-help-plugin" target="_blank" rel="noopener">plugins/develop-help-plugin/</a>'],
            ['agent 插件示例（命令扩展）', '<a href="https://github.com/majianzheng/jarboot/tree/master/plugins/shell-plugin" target="_blank" rel="noopener">plugins/shell-plugin/</a>'],
            ['MCP over HTTP 插件（SPI 协作示例）', '<a href="https://github.com/majianzheng/jarboot/tree/master/plugins/mcp-plugin" target="_blank" rel="noopener">plugins/mcp-plugin/</a>'],
            ['工程化前端插件（独立 Vite 工程 + SFC）', '<a href="https://github.com/majianzheng/jarboot/tree/master/plugins/ai-chat-plugin" target="_blank" rel="noopener">plugins/ai-chat-plugin/</a>'],
            ['插件可用的 API 源码', '<code>jarboot-api/src/main/java/io/github/majianzheng/jarboot/api/</code>'],
            ['ResponseVo / JarbootException / @EnableAuditLog 等公共类', '<code>jarboot-common/</code>'],
            ['插件 SDK（window.Jarboot）实现', '<code>jarboot-ui2/src/common/plugin-sdk.ts</code>'],
            ['插件页面宿主（运行期加载与渲染）', '<code>jarboot-ui2/src/views/plugins/plugin-page.vue</code>'],
          ],
        },
      },
    ],
  });

  // ---------------------------------------------------------------- 1. 快速上手
  S.push({
    id: 'quick-start',
    title: '5 分钟上手：从零创建一个独立插件工程',
    blocks: [
      { p: '下面在一个<b>空目录</b>里手工搭出最小可用的 server 插件（接口 + 页面 + 菜单），不依赖任何脚手架。前提：JDK 17+、Maven 3.8+、一个能访问的 Jarboot 3.4.0+ 实例（本文其余章节都在这个结构上展开）。' },
      {
        steps: [
          { t: '建工程', d: '空目录 + 一个没有 <parent> 的 pom.xml，依赖 jarboot-api / jarboot-common（provided）' },
          { t: '写元数据', d: 'META-INF/jarboot-plugin.properties：名称、版本、描述、挂到哪个菜单' },
          { t: '写后端', d: 'Service 放业务，Controller 放接口，路径用 /api/jarboot/plugin-{插件名}' },
          { t: '写页面', d: 'page/index.js 调用 Jarboot.registerPlugin 注册 Vue 组件（可选）' },
          { t: '打包', d: 'mvn package → target/{插件名}.jar' },
          { t: '部署验证', d: '控制台「插件 → 上传」或拷贝到 plugins/server/，重启 Server，打开菜单' },
        ],
      },
      { h3: '工程结构' },
      {
        code: 'text',
        title: 'my-plugin/（项目根目录）',
        text: [
          '├── pom.xml',
          '└── src/main/',
          '    ├── java/io/github/majianzheng/jarboot/plugin/myplugin/',
          '    │   ├── MyPlugin.java                   # 入口：生命周期示例、常量',
          '    │   ├── controller/MyController.java    # REST 接口层',
          '    │   ├── server/MyService.java           # 业务逻辑',
          '    │   └── model/                          # 请求/响应对象（record）',
          '    └── resources/',
          '        ├── META-INF/jarboot-plugin.properties   # 名称/版本/作者/描述/菜单位置',
          '        └── page/                            # 随 jar 发布的前端（可选）',
          '            ├── index.js                     # Jarboot.registerPlugin(\'my-plugin\', 组件)',
          '            ├── index.css                    # 样式（只用 --jb-* 变量）',
          '            ├── icon.svg                     # 菜单图标',
          '            └── i18n/zh-CN.json | zh-TW.json | en-US.json',
        ].join('\n'),
      },
      {
        note: '包名前缀必须是 <code>io.github.majianzheng.jarboot</code>（例如 <code>io.github.majianzheng.jarboot.plugin.myplugin</code>）：宿主只扫描这个前缀下的 Spring Bean。后面的子包随意；Maven 的 <code>groupId</code> 不受此限制，仍然是你自己的 <code>com.example</code>。', kind: 'warn',
      },
      { h3: 'pom.xml（独立工程，无 parent）' },
      {
        code: 'xml',
        title: 'my-plugin/pom.xml',
        text: [
          '<?xml version="1.0" encoding="UTF-8"?>',
          '<project xmlns="http://maven.apache.org/POM/4.0.0"',
          '         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"',
          '         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">',
          '    <modelVersion>4.0.0</modelVersion>',
          '',
          '    <!-- 独立工程：没有 <parent>，不需要 Jarboot 源码 -->',
          '    <groupId>com.example</groupId>',
          '    <artifactId>my-plugin</artifactId>',
          '    <version>1.0.0</version>',
          '',
          '    <properties>',
          '        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>',
          '        <maven.compiler.release>17</maven.compiler.release>',
          '        <!-- 与目标 Jarboot Server 相同的版本（3.4.0 未发布到 Central 时见「版本与兼容性」） -->',
          '        <jarboot.version>3.4.0</jarboot.version>',
          '        <!-- 与宿主同大版本的 Spring Boot BOM，仅用于给 starter 拿版本号 -->',
          '        <spring-boot.version>2.7.18</spring-boot.version>',
          '    </properties>',
          '',
          '    <dependencyManagement>',
          '        <dependencies>',
          '            <dependency>',
          '                <groupId>org.springframework.boot</groupId>',
          '                <artifactId>spring-boot-dependencies</artifactId>',
          '                <version>${spring-boot.version}</version>',
          '                <type>pom</type>',
          '                <scope>import</scope>',
          '            </dependency>',
          '        </dependencies>',
          '    </dependencyManagement>',
          '',
          '    <dependencies>',
          '        <!-- 全部 provided：宿主进程里已经有这些类，打进去会类冲突 -->',
          '        <dependency>',
          '            <groupId>io.github.majianzheng</groupId>',
          '            <artifactId>jarboot-api</artifactId>',
          '            <version>${jarboot.version}</version>',
          '            <scope>provided</scope>',
          '        </dependency>',
          '        <dependency>',
          '            <groupId>io.github.majianzheng</groupId>',
          '            <artifactId>jarboot-common</artifactId>',
          '            <version>${jarboot.version}</version>',
          '            <scope>provided</scope>',
          '        </dependency>',
          '        <dependency>',
          '            <groupId>org.springframework.boot</groupId>',
          '            <artifactId>spring-boot-starter-web</artifactId>',
          '            <scope>provided</scope>',
          '        </dependency>',
          '        <!-- 自己要用的第三方库用默认 compile，会打进 jar；与宿主同名/同包的库见「兼容性约束」 -->',
          '    </dependencies>',
          '',
          '    <build>',
          '        <!-- jar 名 = 插件目录名 = 页面注册名，三者一致 -->',
          '        <finalName>my-plugin</finalName>',
          '        <plugins>',
          '            <plugin>',
          '                <groupId>org.apache.maven.plugins</groupId>',
          '                <artifactId>maven-compiler-plugin</artifactId>',
          '                <version>3.11.0</version>',
          '            </plugin>',
          '            <!-- 不要加 spring-boot-maven-plugin 的 repackage：插件必须是普通 jar -->',
          '        </plugins>',
          '        <resources>',
          '            <!-- 元数据做变量替换（version=${project.version}） -->',
          '            <resource>',
          '                <directory>src/main/resources</directory>',
          '                <filtering>true</filtering>',
          '                <includes><include>META-INF/jarboot-plugin.properties</include></includes>',
          '            </resource>',
          '            <!-- 页面 / i18n / SPI 文件原样拷贝，禁止 filtering（JS 里的 ${} 会被 Maven 吃掉） -->',
          '            <resource>',
          '                <directory>src/main/resources</directory>',
          '                <filtering>false</filtering>',
          '                <excludes><exclude>META-INF/jarboot-plugin.properties</exclude></excludes>',
          '            </resource>',
          '        </resources>',
          '    </build>',
          '</project>',
        ].join('\n'),
      },
      { h3: '插件描述文件' },
      {
        code: 'properties',
        title: 'src/main/resources/META-INF/jarboot-plugin.properties',
        text: [
          'name=My Plugin',
          'version=${project.version}',
          'author=yourname',
          'description=一句话描述：插件列表与详情抽屉里显示',
          '',
          '# 注册为「工具」主菜单的子菜单（可选值见下一节）；不写则只在「插件」管理页可见',
          'menu.parent=TOOLS',
          '# 页面被控制台 keep-alive 缓存：切到别的菜单再回来不丢状态（可选）',
          'menu.keepAlive=true',
        ].join('\n'),
      },
      {
        note: '<code>version=${project.version}</code> 由 Maven 资源过滤在打包时替换成 pom 里的版本——插件版本完全由你自己的 pom 决定，和 Jarboot 的版本无关。', kind: 'tip',
      },
      { h3: '后端：入口类 + 接口 + 业务' },
      {
        code: 'java',
        title: 'MyPlugin.java / MyController.java / MyService.java',
        text: [
          'package io.github.majianzheng.jarboot.plugin.myplugin;',
          '',
          '@Component',
          'public class MyPlugin {',
          '    public static final String PLUGIN_ID = "my-plugin";',
          '    public static final String API_BASE = "/api/jarboot/plugin-my-plugin";',
          '',
          '    /** Server 完全启动后触发，适合做依赖其它 Bean 的初始化 */',
          '    @EventListener(ApplicationReadyEvent.class)',
          '    public void onApplicationReady() {',
          '        log.info("[{}] 插件加载完成", PLUGIN_ID);',
          '    }',
          '}',
          '',
          '// -----------------------------------------------------------------',
          '@RestController',
          '@RequestMapping(MyPlugin.API_BASE)',
          'public class MyController {',
          '    private final MyService myService;',
          '    public MyController(MyService myService) { this.myService = myService; }',
          '',
          '    /** GET /api/jarboot/plugin-my-plugin/hello?name=Jarboot */',
          '    @GetMapping("/hello")',
          '    public ResponseVo<String> hello(@RequestParam String name) {',
          '        if (!StringUtils.hasText(name)) {',
          '            throw new JarbootException("name 不能为空");   // 全局异常处理器统一包装成 {code, msg}',
          '        }',
          '        return HttpResponseUtils.success(myService.hello(name));',
          '    }',
          '}',
          '',
          '// -----------------------------------------------------------------',
          '@Service',
          'public class MyService {',
          '    /** 直接注入 jarboot-api 的接口，复用 Server 的能力 */',
          '    private final ServiceManager serviceManager;',
          '    public MyService(ServiceManager serviceManager) { this.serviceManager = serviceManager; }',
          '',
          '    public String hello(String name) {',
          '        int count = serviceManager.getServiceList().size();',
          '        return "Hello, " + name + "! 当前管理着 " + count + " 个服务";',
          '    }',
          '}',
        ].join('\n'),
      },
      { h3: '前端：page/index.js 最小页面（无需前端构建）' },
      {
        code: 'javascript',
        title: 'src/main/resources/page/index.js',
        text: [
          '(function () {',
          '  var Jarboot = window.Jarboot;',
          '  Jarboot.registerPlugin(\'my-plugin\', {',
          '    template: [',
          '      \'<div class="my-page">\',',
          '      \'  <h1>{{ t(\'title\') }}</h1>\',',
          '      \'  <el-input v-model="name" placeholder="输入名字" @keyup.enter="hello" />\',',
          '      \'  <el-button type="primary" :loading="loading" @click="hello">打招呼</el-button>\',',
          '      \'  <pre class="my-result">{{ result }}</pre>\',',
          '      \'</div>\',',
          '    ].join(\'\\n\'),',
          '    setup: function () {',
          '      var vue = Jarboot.vue;',
          '      var Request = Jarboot.request;',
          '      var messages = Jarboot.usePluginMessages(\'my-plugin\');',
          '      var name = vue.ref(\'Jarboot\');',
          '      var result = vue.ref(\'\');',
          '      var loading = vue.ref(false);',
          '      function hello() {',
          '        loading.value = true;',
          '        Request.get(\'/api/jarboot/plugin-my-plugin/hello\', { name: name.value })',
          '          .then(function (data) { result.value = data; })',
          '          .catch(function (e) { Jarboot.elementPlus.ElMessage.error((e && e.msg) || \'请求失败\'); })',
          '          .finally(function () { loading.value = false; });',
          '      }',
          '      return { t: messages.t, name: name, result: result, loading: loading, hello: hello };',
          '    },',
          '  });',
          '})();',
        ].join('\n'),
      },
      {
        note: '页面脚本里不要用反引号模板字符串包 <code>${...}</code>：Maven 资源过滤虽然对 page/ 关闭了，但养成习惯更稳。Vue 的插值是 <code>{{ }}</code>，不受影响。', kind: 'warn',
      },
      { h3: '菜单名与图标' },
      {
        code: 'json',
        title: 'page/i18n/zh-CN.json（zh-TW / en-US 同结构；缺某个语言就只提供其它的）',
        text: [
          '{',
          '  "name": "我的插件",          // 菜单显示名（必须有）',
          '  "title": "我的插件",          // 页面里自己用的文案，key 随意',
          '}',
        ].join('\n'),
      },
      { p: '图标约定为 <code>page/icon.svg</code>（16~24px 清晰，<code>currentColor</code> 可继承主题色）；也可以在 properties 里用 <code>menu.icon</code> 指定 iconfont / Element Plus 图标名或 SVG 地址。' },
      { h3: '打包' },
      {
        code: 'bash',
        title: '在项目根目录（不需要 Jarboot 源码，不需要 -am）',
        text: [
          'mvn -DskipTests package',
          '# 产物：target/my-plugin.jar（普通 jar，不包含 Spring / jarboot 的类）',
          '',
          '# 自检：jar 里应有 META-INF/jarboot-plugin.properties 与 page/index.js，不应有 org/springframework',
          'unzip -l target/my-plugin.jar | grep -E "jarboot-plugin.properties|page/index.js|org/springframework"',
        ].join('\n'),
      },
      { h3: '部署到 Jarboot（两种方式任选）' },
      {
        table: {
          head: ['方式', '操作', '说明'],
          rows: [
            ['控制台上传（推荐）', '「插件」页 → 上传 → 类型选 <b>server</b> → 选 jar', '写入 <code>plugins/server/</code>，页面提示需重启；Windows 下同名 jar 已在运行时会被占用，先停服再覆盖'],
            ['直接拷贝', '把 jar 放到 <code>${JARBOOT_HOME}/plugins/server/</code>', '适合脚本化部署；运行中扔进去不会生效'],
          ],
        },
      },
      {
        code: 'bash',
        title: '重启 Server',
        text: [
          '# Linux / macOS',
          'bin/shutdown.sh && bin/startup.sh',
          '# Windows（bin/windows/）',
          'shutdown.cmd && startup.cmd',
          '',
          '# 启动了守护进程（startup 会一并拉起 ServerDaemon）时：直接结束 Server 进程，守护进程会在约 30 秒内自动拉起',
          '# 启动是否完成：',
          'curl http://localhost:9899/api/jarboot/public/serverRuntime',
        ].join('\n'),
      },
      { h3: '验证' },
      {
        code: 'bash',
        text: [
          '# 登录拿 Cookie 后直接调接口（默认账号 jarboot / jarboot）',
          'curl -c cookie.txt -d "username=jarboot&password=jarboot" http://localhost:9899/api/jarboot/auth/login',
          'curl -b cookie.txt "http://localhost:9899/api/jarboot/plugin-my-plugin/hello?name=Jarboot"',
          '',
          '# 插件列表里应出现 my-plugin，hasPage=true，menu.parent=TOOLS',
          'curl -b cookie.txt http://localhost:9899/api/jarboot/plugins',
        ].join('\n'),
      },
      {
        table: {
          head: ['检查点', '预期'],
          rows: [
            ['「插件」管理页', '出现 my-plugin，类型 server，状态「已加载」，有「打开界面」按钮'],
            ['顶部「工具」菜单', '出现子菜单「我的插件」（名称来自 i18n 的 name，图标来自 icon.svg）'],
            ['点击菜单', '页面原生渲染（不是 iframe），主题/语言跟随控制台'],
            ['接口', '<code>{code:0, msg:..., success:true, data:...}</code>；name 为空时 <code>code≠0</code> 且 msg 为提示文案'],
            ['卸载', '删除 jar 与 <code>fe/my-plugin/</code>，重启后菜单与页面消失'],
          ],
        },
      },
    ],
  });

  // ---------------------------------------------------------------- 2. properties 详解
  S.push({
    id: 'properties',
    title: '插件描述文件 jarboot-plugin.properties 详解',
    blocks: [
      { p: '位于你的 jar 内 <code>META-INF/jarboot-plugin.properties</code>，Jarboot 启动时读取并持久化；插件列表、详情抽屉、菜单注册都来自它。这个文件是你和 Jarboot 之间的「契约」，字段如下：' },
      {
        table: {
          head: ['字段', '必填', '说明'],
          rows: [
            ['<code>name</code>', '是', '插件显示名（列表/抽屉），可被用户「重命名」覆盖；菜单名不取它，取 i18n 的 <code>name</code>'],
            ['<code>version</code>', '否', '版本号；建议写 <code>${project.version}</code> 由 Maven 资源过滤替换（最长 64）'],
            ['<code>author</code>', '否', '作者（最长 128）'],
            ['<code>description</code>', '否', '描述（最长 1024）'],
            ['<code>menu.parent</code>', '二选一', '注册为某主菜单的子菜单，值为主菜单 module：<code>SERVICES_MGR</code> / <code>ONLINE_DEBUG</code> / <code>TOOLS</code> / <code>PLUGINS</code> / <code>SETTING</code>'],
            ['<code>menu.new</code>', '二选一', '新建一个主菜单（与「工具」「设置」同级），值为大写字母/数字/下划线的 module 名；与 parent 同时写时以 parent 为准'],
            ['<code>menu.title</code>', '否', '新建主菜单时的显示名；不写用 i18n 的 <code>name</code>，再用插件展示名'],
            ['<code>menu.icon</code>', '否', '菜单图标：iconfont / Element Plus 图标名（如 <code>HomeFilled</code>）或 SVG 地址；不写用 <code>page/icon.svg</code>'],
            ['<code>menu.order</code>', '否', '同级排序，越小越靠前；仅新建主菜单时生效'],
            ['<code>menu.keepAlive</code>', '否', '<code>true</code> 时页面被控制台 keep-alive 缓存：切到别的菜单再回来不重建（AI 对话页用它保留流式状态）'],
          ],
        },
      },
      { note: '菜单名 / 模块名只允许 <code>^[A-Z][A-Z0-9_]{0,31}$</code>；图标名 <code>^[A-Za-z][A-Za-z0-9_-]{0,31}$</code>。不合法的值会被忽略并打一条 warn，不会进菜单。properties 文件请用 UTF-8 保存（中文描述才不会乱码）。', kind: 'warn' },
      { h3: '示例 A：挂到「工具」下' },
      {
        code: 'properties',
        text: [
          'name=My Plugin',
          'version=${project.version}',
          'author=yourname',
          'description=一句话描述',
          'menu.parent=TOOLS',
          'menu.keepAlive=true',
        ].join('\n'),
      },
      { h3: '示例 B：新建一个主菜单（ai-chat-plugin 的写法）' },
      {
        code: 'properties',
        text: [
          'name=AI',
          'version=${project.version}',
          'menu.new=AI',
          'menu.keepAlive=true',
          '# 菜单名取 page/i18n/<locale>.json 的 name（zh-CN: "AI"），图标取 page/icon.svg',
        ].join('\n'),
      },
      { p: '单页面主菜单的地址就是容器路径（如 <code>/ai</code>，而不是 <code>/ai/plugin-ai-chat-plugin</code>），页面可用 <code>?query</code> 管理自己的状态；同容器之后再加入的插件才用子路径。子菜单的地址规则是 <code>/{父菜单路径}/plugin-{插件名}</code>。' },
    ],
  });
  // ---------------------------------------------------------------- 3. 后端开发（server 类型）
  S.push({
    id: 'backend',
    title: '后端开发：server 类型插件',
    blocks: [
      { h3: '加载原理（决定了你必须遵守的几条规则）' },
      {
        ul: [
          '启动脚本带 <code>-Dloader.path=components/lib,plugins/server</code>：Spring Boot 的 PropertiesLauncher 把 <code>plugins/server/*.jar</code> 加入主 classpath，因此插件 jar <b>必须是普通 jar</b>（不能是嵌套 jar 的 fat jar）。',
          '主启动类是 <code>@SpringBootApplication(scanBasePackages = "io.github.majianzheng.jarboot")</code>：插件里的 <code>@Component</code> / <code>@RestController</code> / <code>@Service</code> 必须放在这个包前缀下；子包名可以改，顶级包名不能改。',
          '插件与主程序<b>共用同一个 Spring 容器、同一个 JVM、没有独立类加载器</b>：类全局共享，注意包名与 Bean 名不要冲突；静态变量、线程池随 Server 存活，退出时记得释放。',
          '运行中往目录里扔 jar 不会生效，必须重启 Server；插件详情里的「待重启 Server 生效」就是据此判断（jar 的修改时间晚于 Server 启动时间）。',
          '调试：你的工程里没有 Server 源码，所以用<b>远程调试</b>——让 Server 以 jdwp 启动，IDEA 里「Attach to Process / Remote JVM」，断点打在你自己工程的类上（见「日志与调试」）。',
        ],
      },
      { h3: '兼容性约束与依赖冲突' },
      {
        table: {
          head: ['约束', '做法'],
          rows: [
            ['Java 17 字节码', '<code>&lt;release&gt;17&lt;/release&gt;</code>；不要用更新 JDK 才有的 API 编译'],
            ['Spring Boot 2.7.x / <code>javax.*</code>', '宿主是 2.7.x：编译用 2.7.18 BOM；不要引入 jakarta 版本的库（如 <code>jakarta.servlet-*</code>、Spring 6 / Spring Boot 3）'],
            ['宿主已有的类不能打进去', '<code>jarboot-api</code>、<code>jarboot-common</code>、Spring、Jackson、commons-io、httpclient 都是 <code>provided</code>；不要加 <code>spring-boot-maven-plugin</code> 的 repackage'],
            ['自己引入的第三方库', '默认 <code>compile</code>，会打进 jar。先确认宿主没有同名不同版本的库（Spring、Jackson、slf4j、logback、commons-*、guava 等常见冲突源）；有冲突时用 <code>maven-shade-plugin</code> 把自己的副本 <b>relocate</b> 到独立包名（如 <code>com.example.myplugin.shaded.guava</code>）'],
            ['日志门面', '直接用 slf4j（宿主已绑定 logback），不要再带 log4j / logback-classic 进来'],
            ['不要 <code>provided</code> 了自己的代码', 'shade/relocate 只针对第三方库；自己的类保持原包名，否则 Spring 扫描不到'],
          ],
        },
      },
      {
        code: 'xml',
        title: '示例：用 shade 把一个与宿主冲突的库 relocate（仅在你确实需要时）',
        text: [
          '<plugin>',
          '    <groupId>org.apache.maven.plugins</groupId>',
          '    <artifactId>maven-shade-plugin</artifactId>',
          '    <version>3.5.1</version>',
          '    <executions>',
          '        <execution>',
          '            <phase>package</phase>',
          '            <goals><goal>shade</goal></goals>',
          '            <configuration>',
          '                <createDependencyReducedPom>false</createDependencyReducedPom>',
          '                <artifactSet><excludes><exclude>io.github.majianzheng:*</exclude><exclude>org.springframework*:*</exclude></excludes></artifactSet>',
          '                <relocations>',
          '                    <relocation>',
          '                        <pattern>com.google.common</pattern>',
          '                        <shadedPattern>com.example.myplugin.shaded.guava</shadedPattern>',
          '                    </relocation>',
          '                </relocations>',
          '            </configuration>',
          '        </execution>',
          '    </executions>',
          '</plugin>',
        ].join('\n'),
      },
      { h3: '接口规范' },
      {
        table: {
          head: ['项目', '约定'],
          rows: [
            ['路径前缀', '<code>/api/jarboot/plugin-{插件名}</code>，避免与主程序及其它插件冲突'],
            ['鉴权', '<code>/api/**</code> 需要登录（JWT Cookie <code>jt_token</code>）；插件页面与 Server 同源，浏览器自动带 Cookie；匿名接口放 <code>/api/jarboot/public/</code>'],
            ['响应', '统一 <code>ResponseVo{code, msg, success, data}</code>（jarboot-common），成功 <code>code=0</code>；用 <code>HttpResponseUtils.success(data)</code> 包装'],
            ['异常', '抛 <code>JarbootException</code>，由宿主的全局异常处理器统一包装成错误响应，Controller 不用 try/catch 包一层'],
            ['审计', '需要记录操作日志时在方法上加 <code>@EnableAuditLog("动作名")</code>'],
            ['线程', '耗时逻辑放到自己的线程池（记得 <code>@PreDestroy</code> 关闭），不要阻塞 Tomcat 工作线程做长轮询'],
          ],
        },
      },
      {
        code: 'java',
        title: '一个规范的 Controller：参数校验 → 业务 → 统一响应',
        text: [
          '@RestController',
          '@RequestMapping("/api/jarboot/plugin-my-plugin")',
          'public class MyController {',
          '    private final MyService myService;',
          '    public MyController(MyService myService) { this.myService = myService; }',
          '',
          '    /** GET /api/jarboot/plugin-my-plugin/items?keyword=xxx */',
          '    @GetMapping("/items")',
          '    public ResponseVo<List<Item>> items(@RequestParam(required = false) String keyword) {',
          '        return HttpResponseUtils.success(myService.items(keyword));',
          '    }',
          '',
          '    /** POST /api/jarboot/plugin-my-plugin/items，请求体是 JSON */',
          '    @PostMapping("/items")',
          '    @EnableAuditLog("创建事项")                 // 写入审计日志',
          '    public ResponseVo<Item> create(@RequestBody CreateRequest req) {',
          '        if (!StringUtils.hasText(req.name())) {',
          '            throw new JarbootException("name 不能为空");  // → {code:500, msg:"name 不能为空", success:false}',
          '        }',
          '        return HttpResponseUtils.success(myService.create(req));',
          '    }',
          '',
          '    /** 需要匿名访问时放到 /public/ 下 */',
          '    @GetMapping("/public/ping")',
          '    public ResponseVo<String> ping() { return HttpResponseUtils.success("pong"); }',
          '}',
        ].join('\n'),
      },
      { note: '全局异常处理返回的错误响应 <code>code≠0</code>，控制台的 <code>Jarboot.request</code> 会自动弹出 <code>msg</code> 并 reject，页面只需处理成功分支（或用 <code>.catch</code> 兜底）。', kind: 'tip' },
      { h3: '调用 Jarboot 的能力：jarboot-api' },
      { p: '你的插件能复用的 Server 能力都在 <code>jarboot-api</code> 里（编译期看接口，实现由宿主在运行期提供），以 Spring Bean 形式直接注入即可。' },
      {
        table: {
          head: ['接口', '常用方法', '用途'],
          rows: [
            ['<code>ServiceManager</code>', '<code>getServiceList()</code> / <code>getService(name)</code> / <code>getJvmProcesses()</code> / <code>attach(pid)</code>', '查询服务与 JVM 进程'],
            ['', '<code>startService</code> / <code>stopService</code> / <code>restartService(names)</code> / <code>startSingleService(setting)</code> / <code>deleteService(name)</code>', '服务生命周期'],
            ['', '<code>registerSubscriber(host, service, Subscriber)</code> / <code>deregisterSubscriber(...)</code>', '订阅服务的状态/输出事件'],
            ['<code>SettingService</code>', '<code>getSystemSetting()</code> / <code>saveSetting(...)</code>', '全局配置：工作空间、JDK 路径、自动启动等'],
            ['', '<code>getServiceSetting(name)</code> / <code>submitServiceSetting(...)</code>', '服务配置：启动命令、VM 参数、环境变量、优先级、守护、cron'],
            ['', '<code>getVmOptions(name, file)</code> / <code>saveVmOptions(...)</code>', 'VM 参数文件（默认 <code>boot.vmoptions</code>）'],
            ['<code>AgentService</code>', '<code>setStarted()</code> / <code>noticeInfo|Warn|Error()</code> / <code>getServiceName()</code>', '给<b>被托管应用</b>用的（通过 <code>JarbootFactory.createAgentService()</code> 创建），server 插件一般用不到'],
            ['<code>McpToolProvider</code> / <code>McpTool</code> / <code>McpDiagnoseExecutor</code>', '<code>buildTools()</code> / <code>new McpTool(name, desc, schema, handler)</code> / <code>execute(sid, cmd, timeout)</code>', 'MCP SPI：宿主暴露工具、mcp-plugin 分发协议（见下文）'],
            ['事件', '<code>Subscriber&lt;T extends JarbootEvent&gt;</code>、<code>TaskLifecycleEvent</code>（含 <code>ServiceSetting</code> 与 <code>TaskLifecycle</code>）', '服务启动/停止/退出等生命周期事件'],
          ],
        },
      },
      {
        code: 'java',
        title: '示例：查询服务 + 订阅服务生命周期事件',
        text: [
          '@Service',
          'public class MyService {',
          '    private final ServiceManager serviceManager;',
          '    private final SettingService settingService;',
          '',
          '    public MyService(ServiceManager serviceManager, SettingService settingService) {',
          '        this.serviceManager = serviceManager;',
          '        this.settingService = settingService;',
          '    }',
          '',
          '    public List<Map<String, Object>> summary() {',
          '        List<Map<String, Object>> out = new ArrayList<>();',
          '        for (ServiceInstance s : serviceManager.getServiceList()) {',
          '            out.add(Map.of("name", s.getName(), "sid", s.getSid(), "status", s.getStatus()));',
          '        }',
          '        return out;',
          '    }',
          '',
          '    public String workspace() {',
          '        String ws = settingService.getSystemSetting().getWorkspace();',
          '        return ws == null ? "-" : ws;',
          '    }',
          '',
          '    /** 订阅某服务的生命周期事件（启动中/运行中/停止/退出…），按需处理 */',
          '    @EventListener(ApplicationReadyEvent.class)',
          '    public void subscribe() {',
          '        serviceManager.registerSubscriber("master", "demo-server", new Subscriber<TaskLifecycleEvent>() {',
          '            @Override',
          '            public void onEvent(TaskLifecycleEvent event) {',
          '                log.info("[my-plugin] {} -> {}", event.getSetting().getName(), event.getLifecycle());',
          '            }',
          '        });',
          '    }',
          '}',
        ].join('\n'),
      },
      { h3: '数据与配置放哪里' },
      {
        ul: [
          '安装目录：宿主启动时把 <code>JARBOOT_HOME</code> 写成了系统属性，插件里 <code>System.getProperty("JARBOOT_HOME")</code>（或 <code>@Value("${JARBOOT_HOME}")</code>）即可拿到；也可以直接用 <code>CommonConst.JARBOOT_HOME</code> 常量。',
          '插件自己的数据放 <code>${JARBOOT_HOME}/data/{插件名}/</code>（例如 <code>data/ai-chat/</code>），启动时目录不存在就自己创建；不要写到 jar 旁边或工作目录。',
          '面向用户的配置优先走页面 + 自己的接口持久化到 data 目录；需要参与 Jarboot 全局配置（工作空间、JDK 路径等）时才用 <code>SettingService</code>。',
          '不要修改 <code>conf/</code> 下的宿主配置文件。',
        ],
      },
      {
        code: 'java',
        title: '示例：定位数据目录',
        text: [
          'File dataDir() {',
          '    String home = System.getProperty(CommonConst.JARBOOT_HOME);   // 或 @Value("${JARBOOT_HOME}") String home;',
          '    if (home == null || home.isBlank()) {',
          '        throw new JarbootException("JARBOOT_HOME 未设置");',
          '    }',
          '    File dir = new File(home, "data/" + MyPlugin.PLUGIN_ID);',
          '    if (!dir.isDirectory() && !dir.mkdirs()) {',
          '        throw new JarbootException("无法创建数据目录: " + dir);',
          '    }',
          '    return dir;',
          '}',
        ].join('\n'),
      },
      { h3: '生命周期与资源释放' },
      {
        ul: [
          '初始化：优先监听 Spring 事件（<code>ApplicationReadyEvent</code>：所有 Bean 就绪；<code>ContextRefreshedEvent</code>），不要在构造函数里做耗时/依赖其它 Bean 的事。',
          '释放：实现 <code>DisposableBean</code> 或在方法上加 <code>@PreDestroy</code>；关闭自己创建的线程池、定时任务、文件监听。',
          '不要关闭 Server 的公共线程池，不要调用 <code>System.exit</code>。',
          '有状态插件（计数器、缓存）要注意并发与持久化。',
        ],
      },
      {
        code: 'java',
        title: '示例：启动时初始化、关闭时释放',
        text: [
          '@Component',
          'public class MyPlugin implements DisposableBean {',
          '    private ScheduledExecutorService scheduler;',
          '',
          '    @EventListener(ApplicationReadyEvent.class)',
          '    public void onReady() {',
          '        scheduler = Executors.newSingleThreadScheduledExecutor();',
          '        scheduler.scheduleAtFixedRate(this::tick, 0, 1, TimeUnit.MINUTES);',
          '    }',
          '',
          '    @Override',
          '    public void destroy() {                 // Server 关闭时调用',
          '        if (scheduler != null) {',
          '            scheduler.shutdownNow();',
          '        }',
          '    }',
          '',
          '    /** 读取 jar 内自己的元数据：不能直接用 ClassLoader.getResourceAsStream（所有插件同名文件会串） */',
          '    private Properties loadMetadata() throws Exception {',
          '        File self = new File(MyPlugin.class.getProtectionDomain().getCodeSource().getLocation().toURI());',
          '        Properties p = new Properties();',
          '        if (self.isFile()) {',
          '            try (JarFile jar = new JarFile(self); Reader r = new InputStreamReader(',
          '                    jar.getInputStream(jar.getJarEntry("META-INF/jarboot-plugin.properties")), StandardCharsets.UTF_8)) {',
          '                p.load(r);',
          '            }',
          '        } else {',
          '            try (Reader r = Files.newBufferedReader(new File(self, "META-INF/jarboot-plugin.properties").toPath(), StandardCharsets.UTF_8)) {',
          '                p.load(r);',
          '            }',
          '        }',
          '        return p;',
          '    }',
          '}',
        ].join('\n'),
      },
      { h3: '与 MCP 插件的关系（给 AI 客户端暴露工具）' },
      {
        ul: [
          'Jarboot Server 自身实现 <code>McpToolProvider</code> Bean（把服务管理、诊断等能力暴露成 MCP 工具），<code>mcp-plugin</code> 只做协议分发：<code>POST /mcp</code> 把 JSON-RPC 请求转给它注入的那<b>一个</b> <code>McpToolProvider</code>。',
          '<code>mcp-plugin</code> 不会聚合多个 Provider（它按类型注入唯一的一个）：你的插件里<b>不要再定义</b> <code>McpToolProvider</code> Bean，否则容器里出现两个同类型 Bean，mcp-plugin 启动时会因无法确定注入对象而失败。',
          '想让你的能力被 AI 调用，推荐做法：在你的插件里暴露普通 HTTP 接口，由调用方（AI 工具 / 脚本）直接请求；或在你的插件里实现 <code>McpDiagnoseExecutor</code> 之类的 SPI 时先确认与宿主实现的关系。',
        ],
      },
      { h3: '日志与调试' },
      {
        ul: [
          '日志用 slf4j（<code>LoggerFactory.getLogger</code>），输出到 <code>${JARBOOT_HOME}/logs/jarboot.log</code>；建议在日志里带插件名前缀，便于排查。启动日志里也能看到插件解包结果（<code>fe/{插件名}</code>）。',
          '接口调试：登录后用 curl，或直接用本页的「接口在线调试」；401 说明未登录/登录过期。',
          '远程调试：让 Server 以 jdwp 启动，IDEA 里 <code>Run → Attach to Process</code> 选 Server 进程（或新建 Remote JVM 配置连 <code>localhost:5005</code>），断点打在你工程里的类上即可——因为 plugins/server 里跑的就是你编译出来的那份 class。',
        ],
      },
      {
        code: 'bash',
        title: '以调试模式启动 Server（先 bin/shutdown.sh 停掉，再在 JARBOOT_HOME 下执行；Windows 用 java.exe 同样参数）',
        text: [
          '# 方式一：临时手动启动（不改脚本）',
          'export JARBOOT_HOME=$(pwd)',
          'java -agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005 \\',
          '     -Djdk.attach.allowAttachSelf=true -Dloader.path=components/lib,plugins/server -Dfile.encoding=UTF-8 \\',
          '     -jar components/jarboot-server.jar jarboot.jarboot',
          '',
          '# 方式二：在 bin/startup.sh 的 JAVA_OPT 行里追加同样的 -agentlib:jdwp=... 参数后正常启停',
          '# 调试完记得去掉：jdwp 会挂起等待调试器（suspend=y 时）或占用 5005 端口',
        ].join('\n'),
      },
      {
        note: '调试时你的工程与 Server 之间靠 class 版本对应：改了 Java 代码要重新 <code>mvn package</code> 并替换 <code>plugins/server/</code> 里的 jar 再重启，IDEA 的热替换（HotSwap）只对方法体修改有效。', kind: 'tip',
      },
      { h3: '常见错误' },
      {
        table: {
          head: ['现象', '原因 / 处理'],
          rows: [
            ['插件列表里没有', 'jar 没放到 <code>plugins/server/</code>、文件名不是 .jar、放进去后没重启 Server、jar 损坏（详情里显示读取元数据失败的原因）'],
            ['接口 404', 'Controller 包名不在 <code>io.github.majianzheng.jarboot</code> 下没被扫描；路径与前缀不一致；jar 没进 loader.path（比如放到了 plugins/agent）'],
            ['接口 401', '登录过期；或跨站调用没带 Cookie'],
            ['Bean 冲突 / NoSuchMethodError / NoClassDefFoundError', '把宿主已有的类打进了插件 jar（依赖没用 provided）；<code>jarboot-api</code> 版本与 Server 不一致；与其它插件 Bean 同名'],
            ['Server 启动直接失败', '看 <code>logs/jarboot.log</code>：通常是插件里的 Bean 构造/初始化抛异常，或插件带入的库与宿主冲突（先移除 jar 恢复，再用 shade relocate）'],
            ['改完没生效', 'Java 代码必须重启 Server；页面改的是 jar 还是 fe/ 目录要分清（重新打 jar 会覆盖同名文件）'],
            ['菜单里没有入口 / 显示「无界面」', 'jar 内没有 <code>page/index.js</code>；没声明 <code>menu.parent</code>/<code>menu.new</code>；菜单名不合法'],
          ],
        },
      },
    ],
  });

  // ---------------------------------------------------------------- 4. Agent 插件开发
  S.push({
    id: 'agent',
    title: 'Agent 插件开发：扩充在线诊断命令',
    blocks: [
      { p: 'agent 类型插件运行在<b>被 Jarboot 托管的 Java 进程</b>里，通过 JDK SPI（<code>CommandProcessor</code>）给「在线诊断」终端新增命令。它和 server 插件是完全独立的两种工程：不依赖 Spring、不注册 Controller，只实现 SPI 并放进 <code>plugins/agent/</code>。' },
      { h3: '加载原理' },
      {
        ol: [
          'jar 放在 <code>${JARBOOT_HOME}/plugins/agent/</code>。Jarboot agent 在<b>目标进程</b>里启动时（<code>JarbootAgent.initAgentPlugins</code>）把该目录下所有 jar <code>appendToSystemClassLoaderSearch</code>，追加到目标进程的系统类加载器搜索路径。',
          '目标进程收到诊断命令时，<code>CommandBuilder</code> 先查内置命令，没有再用 <code>ServiceLoader&lt;CommandProcessor&gt;</code> 加载的扩展命令（<code>@Name</code> 为命令名）；<b>内置命令同名时内置优先</b>，自定义的会被忽略并打 warn。',
          '每次执行：非单例时 <code>newInstance()</code> 创建新实例 → <code>CommandCliParser</code> 按注解解析参数 → <code>postConstruct(Instrumentation, 服务名)</code> → <code>process(session, args)</code> → <code>afterProcess(result, e)</code>；参数解析失败会自动打印该命令的帮助。',
          '已运行的进程不会热加载：替换 jar 后需要<b>重启目标服务</b>（重新 attach 时才会加载），插件详情显示「需目标进程重启生效」。',
        ],
      },
      {
        note: '因为 jar 被追加到<b>目标应用的系统类加载器</b>：你的类和目标应用互相可见；你需要的第三方库目标进程里不一定有，<b>必须 shade 进自己的 jar</b>（并 relocate 避免和目标应用的版本冲突）；<code>jarboot-api</code> 由 agent 侧提供，保持 <code>provided</code>，并且只使用 <code>cmd.*</code> / <code>constant.*</code> / <code>exception.*</code> 包——<code>mcp.*</code>、<code>pojo.*</code> 依赖 Jackson，被托管进程里不一定有。', kind: 'warn',
      },
      { h3: '工程结构（独立工程）' },
      {
        code: 'text',
        title: 'my-agent-plugin/（项目根目录）',
        text: [
          '├── pom.xml                                     # 只依赖 jarboot-api（provided）',
          '└── src/main/',
          '    ├── java/io/github/majianzheng/jarboot/myagent/',
          '    │   ├── SysinfoCommandProcessor.java        # 一个命令一个类，实现 CommandProcessor',
          '    │   └── ...',
          '    └── resources/',
          '        ├── META-INF/services/io.github.majianzheng.jarboot.api.cmd.spi.CommandProcessor   # SPI 注册（每行一个实现类全名）',
          '        ├── META-INF/jarboot-plugin.properties  # name/description（可选 menu.parent=TOOLS 带说明页）',
          '        └── page/                                # 可选：说明页面（index.js / index.css / i18n / icon.svg）',
        ].join('\n'),
      },
      {
        code: 'xml',
        title: 'my-agent-plugin/pom.xml（节选：与 server 插件的差别）',
        text: [
          '<properties>',
          '    <maven.compiler.release>17</maven.compiler.release>   <!-- jarboot-api 是 Java 17 字节码，目标进程需 JDK 17+ -->',
          '    <jarboot.version>3.4.0</jarboot.version>',
          '</properties>',
          '<dependencies>',
          '    <dependency>',
          '        <groupId>io.github.majianzheng</groupId>',
          '        <artifactId>jarboot-api</artifactId>',
          '        <version>${jarboot.version}</version>',
          '        <scope>provided</scope>',
          '    </dependency>',
          '    <!-- 不要依赖 Spring / jarboot-common；第三方库用 shade 打进来并 relocate -->',
          '</dependencies>',
          '<build>',
          '    <finalName>my-agent-plugin</finalName>',
          '    <resources>',
          '        <!-- SPI 文件与 page/** 必须在 jar 里；page/ 与 services 文件都不能 filtering -->',
          '        <resource>',
          '            <directory>src/main/resources</directory>',
          '            <filtering>false</filtering>',
          '        </resource>',
          '    </resources>',
          '</build>',
        ].join('\n'),
      },
      {
        code: 'properties',
        title: 'META-INF/services/io.github.majianzheng.jarboot.api.cmd.spi.CommandProcessor',
        text: [
          '# 每行一个实现类全名；命令名以类上的 @Name 为准',
          'io.github.majianzheng.jarboot.myagent.SysinfoCommandProcessor',
          'io.github.majianzheng.jarboot.myagent.EnvCommandProcessor',
        ].join('\n'),
      },
      { note: 'SPI 文件名必须<b>完整</b>：接口全名 <code>io.github.majianzheng.jarboot.api.cmd.spi.CommandProcessor</code>；文件里是实现类全名。少了这个文件，命令就不会出现（最常见的问题）。', kind: 'warn' },
      { h3: '注解与接口' },
      {
        table: {
          head: ['注解 / 方法', '作用', '说明'],
          rows: [
            ['<code>@Name("cmd")</code>', '类', '命令名（必填）；Spring 环境下没有它时用 Bean 名'],
            ['<code>@Summary("...")</code>', '类', '一句话摘要（<code>help</code> 列表里显示）'],
            ['<code>@Description("...")</code>', '类 / 方法', '详细说明/用法示例（<code>cmd -help</code> 时显示）'],
            ['<code>@Argument(argName, index, required)</code>', 'setter 方法', '位置参数，<code>index</code> 从 0 开始'],
            ['<code>@Option(shortName, longName, flag, acceptValue, choices, help)</code>', 'setter 方法', '选项：<code>-n</code>/<code>--number</code>；<code>flag=true</code> 为开关；<code>help=true</code> 的选项触发帮助'],
            ['<code>@DefaultValue("...")</code>', 'setter 方法', '默认值'],
            ['<code>process(session, args)</code>', '接口方法', '命令逻辑；返回值作为执行结果文本'],
            ['<code>postConstruct(inst, serviceName)</code>', '回调', '实例构建后、执行前（可拿到 <code>Instrumentation</code> 与服务名）'],
            ['<code>afterProcess(result, e)</code>', '回调', '执行后（单例模式下在这里重置参数）'],
            ['<code>onCancel()</code>', '回调', '用户取消时（长时间任务要检查并退出）'],
            ['<code>isSingleton()</code>', '回调', '默认 false：每次执行新建实例，天然线程安全；true 则复用实例，需自己保证线程安全与参数重置'],
          ],
        },
      },
      { h3: 'CommandSession' },
      {
        table: {
          head: ['方法', '说明'],
          rows: [
            ['<code>console(text)</code>', '向诊断终端输出一行'],
            ['<code>end()</code> / <code>end(success)</code> / <code>end(success, message)</code>', '结束本次执行；失败时带消息（终端会提示）'],
            ['<code>cancel()</code>', '请求取消'],
            ['<code>getSessionId()</code> / <code>getJobId()</code>', '会话 id / 本次执行 id'],
            ['<code>getRow()</code> / <code>getCol()</code>', '终端行数 / 列数（按宽度格式化输出）'],
          ],
        },
      },
      { h3: '完整示例：sysinfo 命令' },
      {
        code: 'java',
        title: 'SysinfoCommandProcessor.java',
        text: [
          'package io.github.majianzheng.jarboot.myagent;',
          '',
          'import io.github.majianzheng.jarboot.api.cmd.annotation.*;',
          'import io.github.majianzheng.jarboot.api.cmd.session.CommandSession;',
          'import io.github.majianzheng.jarboot.api.cmd.spi.CommandProcessor;',
          'import java.lang.management.ManagementFactory;',
          'import java.util.LinkedHashMap;',
          'import java.util.Map;',
          '',
          '/**',
          ' * sysinfo：打印目标进程的运行时信息',
          ' *',
          ' * 用法：',
          ' *   sysinfo              显示全部',
          ' *   sysinfo -m           只看内存',
          ' *   sysinfo -t           只看线程',
          ' */',
          '@Name("sysinfo")',
          '@Summary("Show runtime info of the target process")',
          '@Description("Usage:\\n sysinfo        show all\\n sysinfo -m     memory only\\n sysinfo -t     threads only")',
          'public class SysinfoCommandProcessor implements CommandProcessor {',
          '',
          '    private boolean memoryOnly;',
          '    private boolean threadsOnly;',
          '',
          '    @Option(shortName = "m", longName = "memory", flag = true)',
          '    @Description("Memory only")',
          '    public void setMemory(boolean m) { this.memoryOnly = m; }',
          '',
          '    @Option(shortName = "t", longName = "threads", flag = true)',
          '    @Description("Threads only")',
          '    public void setThreads(boolean t) { this.threadsOnly = t; }',
          '',
          '    @Override',
          '    public String process(CommandSession session, String[] args) {',
          '        Runtime rt = Runtime.getRuntime();',
          '        Map<String, Object> info = new LinkedHashMap<>();',
          '        if (!threadsOnly) {',
          '            info.put("heap used/mb", (rt.totalMemory() - rt.freeMemory()) / 1024 / 1024);',
          '            info.put("heap max/mb", rt.maxMemory() / 1024 / 1024);',
          '        }',
          '        if (!memoryOnly) {',
          '            info.put("threads", ManagementFactory.getThreadMXBean().getThreadCount());',
          '            info.put("processors", rt.availableProcessors());',
          '        }',
          '        info.put("java", System.getProperty("java.version"));',
          '        info.put("pid", ProcessHandle.current().pid());',
          '        info.forEach((k, v) -> session.console(String.format("%-14s %s", k, v)));',
          '        session.end(true);                 // 显式结束；不调用时框架会在 process 返回后自动结束',
          '        return "";                          // 返回值作为执行结果，一般留空、用 console 逐行输出',
          '    }',
          '',
          '    @Override',
          '    public void afterProcess(String result, Throwable e) {',
          '        // 多实例模式：每次执行都是新对象，不需要重置；单例模式要在这里把 memoryOnly/threadsOnly 复位',
          '    }',
          '}',
        ].join('\n'),
      },
      { h3: '打包、部署、验证' },
      {
        code: 'bash',
        text: [
          'mvn -DskipTests package',
          '# 部署：控制台「插件 → 上传 → 类型 agent」，或拷贝到 plugins/agent/',
          'cp target/my-agent-plugin.jar "$JARBOOT_HOME/plugins/agent/"',
          '# 重启目标服务（已运行的进程不会热加载），然后在该服务的「在线诊断」终端里：',
          '#   help                 → 列表里出现 sysinfo 及摘要',
          '#   sysinfo -help        → 显示 @Description 与参数说明',
          '#   sysinfo -m           → 执行',
        ].join('\n'),
      },
      {
        table: {
          head: ['现象', '原因 / 处理'],
          rows: [
            ['终端里提示命令不存在', 'SPI 文件没打进 jar（文件名或内容写错）；实现类没有公开无参构造；jar 放进了 plugins/server 而不是 plugins/agent；目标服务没重启'],
            ['与内置命令重名', '内置优先，自定义被忽略：换个 <code>@Name</code>'],
            ['参数不生效', '注解要放在 setter 上且参数类型匹配（基本类型/String）；<code>flag=true</code> 的选项用 boolean setter'],
            ['执行报 NoClassDefFoundError', '依赖了没 shade 进 jar 的第三方库，或用了 <code>jarboot-api</code> 里依赖 Jackson 的类'],
            ['UnsupportedClassVersionError', '目标进程的 JDK 低于 17（jarboot-api 是 Java 17 字节码）'],
            ['输出很长被截断', '框架对单次输出有上限，分批 <code>console</code>，并实现 <code>onCancel()</code> 支持中断'],
          ],
        },
      },
      { note: 'agent 插件也可以带说明页面（<code>page/index.js</code> + <code>menu.parent=TOOLS</code>），写法与 server 插件完全相同；区别只是 jar 放在 <code>plugins/agent/</code>，页面里的接口仍由 server 插件或 Jarboot 自身提供。', kind: 'tip' },
    ],
  });

  // ---------------------------------------------------------------- 5. 前端开发（Vue 3）
  S.push({
    id: 'frontend',
    title: '前端开发：Vue 3 页面随插件发布',
    blocks: [
      { h3: '运行原理' },
      {
        ul: [
          '页面随插件 jar 发布：<code>page/index.js</code>（入口脚本）+ <code>page/index.css</code>（样式），Jarboot 启动时解包到 <code>fe/{插件名}/</code>。',
          '控制台点击菜单时，宿主注入普通 <code>&lt;script src="/{插件名}/index.js"&gt;</code>；脚本调用 <code>Jarboot.registerPlugin(\'{插件名}\', 组件)</code> 注册 Vue 组件，宿主取出后 <code>&lt;component :is&gt;</code> 直接渲染，再挂上 <code>index.css</code>。',
          '页面与控制台<b>同一文档</b>：主题（<code>--jb-*</code> 变量）、语言（vue-i18n）、登录态（Cookie）、Element Plus 组件与图标全部共享；<code>inject</code>/<code>useRoute</code> 等正常工作，因为用的是控制台<b>同一份 Vue</b>。',
          '你的前端工程里<b>不需要</b>安装 element-plus / vue-router / pinia / axios：这些由宿主通过 <code>window.Jarboot</code> 提供，你的构建产物只包含页面自己的代码。',
          '两种写法：<b>无构建</b>（简单页面，template 字符串 + <code>setup()</code>，一个 JS 文件）与<b>独立 Vite 工程</b>（SFC / TypeScript，预编译成 IIFE）。',
        ],
      },
      { h3: 'SDK 参考：window.Jarboot' },
      {
        table: {
          head: ['成员', '内容', '说明'],
          rows: [
            ['<code>Jarboot.vue</code>', '控制台同一份 Vue（完整构建）', '<code>ref / reactive / computed / watch / onMounted / onActivated / nextTick / defineComponent</code> …；含运行时模板编译器，所以 <code>template</code> 字符串可用'],
            ['<code>Jarboot.router</code>', '<code>useRoute()</code> / <code>useRouter()</code>', '必须在 <code>setup()</code> 内调用；<code>route.query</code> 可用来保存页面状态（刷新不丢）'],
            ['<code>Jarboot.elementPlus</code>', '<code>ElMessage / ElMessageBox / ElNotification / ElLoading</code> …', '<code>el-*</code> 组件已由控制台全局注册，模板里直接写即可'],
            ['<code>Jarboot.icons</code>', 'Element Plus 图标集', '已全局注册为组件：<code>&lt;el-icon&gt;&lt;Edit /&gt;&lt;/el-icon&gt;</code>'],
            ['<code>Jarboot.request</code>', '控制台的请求封装（axios）', '同源自动带登录态；按 <code>code/msg/data</code> 解包，<code>code≠0</code> 自动提示并 reject（<code>e.msg</code>）'],
            ['<code>Jarboot.stores</code>', '<code>useBasicStore()</code> / <code>useUserStore()</code> …', '控制台 Pinia store，如 <code>basic.mobileDevice</code>、当前用户'],
            ['<code>Jarboot.usePluginMessages(name)</code>', '<code>{ t, locale, dict }</code>', '读取 <code>page/i18n/&lt;locale&gt;.json</code>（已合并进 vue-i18n 的 <code>plugin.{name}.*</code>）；必须在 setup 内调用；<code>t(key, fallback)</code> 支持嵌套与带点的扁平 key'],
            ['<code>Jarboot.registerPlugin(name, 组件)</code>', '—', '页面脚本注册自己；<code>name</code> 必须与 jar 名（目录名）一致'],
          ],
        },
      },
      { h3: '写法一：无构建（一个 JS 文件）' },
      {
        code: 'javascript',
        title: 'src/main/resources/page/index.js：完整可运行的页面（表格 + 表单 + 请求 + 国际化）',
        text: [
          '(function () {',
          '  \'use strict\';',
          '  var Jarboot = window.Jarboot;',
          '  var API = \'/api/jarboot/plugin-my-plugin\';',
          '',
          '  Jarboot.registerPlugin(\'my-plugin\', {',
          '    template: [',
          '      \'<div class="my-page">\',',
          '      \'  <header class="my-hero">\',',
          '      \'    <div><p class="my-eyebrow">server plugin</p><h1>{{ t(\'title\') }}</h1><p class="my-lead">{{ t(\'lead\') }}</p></div>\',',
          '      \'    <span class="my-badge">server</span>\',',
          '      \'  </header>\',',
          '      \'  <section class="my-card">\',',
          '      \'    <div class="my-card-head"><h2>{{ t(\'services\') }}</h2>\',',
          '      \'      <el-button size="small" :loading="loading" @click="load">{{ t(\'refresh\') }}</el-button></div>\',',
          '      \'    <el-table :data="rows" size="small" stripe><el-table-column prop="name" label="名称" /><el-table-column prop="status" label="状态" /></el-table>\',',
          '      \'  </section>\',',
          '      \'  <section class="my-card my-form"><el-input v-model="name" placeholder="名字" @keyup.enter="hello" />\',',
          '      \'    <el-button type="primary" :loading="sending" @click="hello">打招呼</el-button></section>\',',
          '      \'  <pre class="my-result">{{ result }}</pre>\',',
          '      \'</div>\',',
          '    ].join(\'\\n\'),',
          '    setup: function () {',
          '      var vue = Jarboot.vue;',
          '      var Request = Jarboot.request;',
          '      var messages = Jarboot.usePluginMessages(\'my-plugin\');',
          '      var rows = vue.ref([]);',
          '      var loading = vue.ref(false);',
          '      var name = vue.ref(\'Jarboot\');',
          '      var sending = vue.ref(false);',
          '      var result = vue.ref(\'\');',
          '',
          '      function load() {',
          '        loading.value = true;',
          '        Request.get(API + \'/items\', {}).then(function (data) { rows.value = data || []; }).finally(function () { loading.value = false; });',
          '      }',
          '      function hello() {',
          '        sending.value = true;',
          '        Request.post(API + \'/hello\', { name: name.value })',
          '          .then(function (data) { result.value = JSON.stringify(data, null, 2); })',
          '          .catch(function (e) { Jarboot.elementPlus.ElMessage.error((e && e.msg) || \'请求失败\'); })',
          '          .finally(function () { sending.value = false; });',
          '      }',
          '      vue.onMounted(load);',
          '      return { t: messages.t, rows: rows, loading: loading, name: name, sending: sending, result: result, load: load, hello: hello };',
          '    },',
          '  });',
          '})();',
        ].join('\n'),
      },
      {
        note: '页面脚本用<b>普通 <code>&lt;script&gt;</code></b> 加载（不是 ES module），所以不要写 <code>import/export</code>；用 IIFE 包起来避免污染全局。模板里不要出现 <code>&lt;jwt&gt;</code> 这类会被当成标签的尖括号文本，放到 <code>setup()</code> 返回的变量里再插值。', kind: 'warn',
      },
      { h3: '写法二：独立 Vite 工程（SFC / TypeScript）' },
      { p: '页面复杂时，在插件工程里放一个<b>自己的前端工程</b>（有自己的 <code>package.json</code>，与控制台仓库无关），用 Vite lib 模式把 SFC 预编译成一个 IIFE：<code>vue</code> 设为 external 并映射到 <code>Jarboot.vue</code>，入口 <code>export default 组件</code>，宿主读取 <code>window.JarbootPlugin.default</code>。' },
      {
        code: 'text',
        title: 'my-plugin/（前端工程作为子目录）',
        text: [
          '├── pom.xml',
          '├── frontend/                        # 独立 Vite 工程：npm install / npm run build',
          '│   ├── package.json',
          '│   ├── tsconfig.json',
          '│   ├── vite.config.ts               # 产物输出到 ../src/main/resources/page',
          '│   └── src/',
          '│       ├── index.ts                 # export default 组件',
          '│       ├── sdk.ts                   # 从 window.Jarboot 取宿主能力',
          '│       ├── env.d.ts                 # Window.Jarboot 类型声明',
          '│       └── page.vue                 # <script setup lang="ts"> + <style scoped>',
          '└── src/main/resources/page/         # 构建产物（index.js / index.css）随 jar 发布；icon.svg、i18n/ 手工维护',
        ].join('\n'),
      },
      {
        code: 'json',
        title: 'frontend/package.json（vue 与控制台同大版本 3.5.x；其余按需）',
        text: [
          '{',
          '  "name": "my-plugin-frontend",',
          '  "private": true,',
          '  "type": "module",',
          '  "scripts": {',
          '    "build": "vue-tsc --noEmit && vite build"',
          '  },',
          '  "dependencies": { "vue": "^3.5.41" },',
          '  "devDependencies": {',
          '    "@vitejs/plugin-vue": "^6.0.8",',
          '    "typescript": "~5.9.3",',
          '    "vite": "^8.2.1",',
          '    "vue-tsc": "^3.3.9"',
          '  }',
          '}',
        ].join('\n'),
      },
      {
        code: 'typescript',
        title: 'frontend/vite.config.ts',
        text: [
          'import { defineConfig } from \'vite\';',
          'import vue from \'@vitejs/plugin-vue\';',
          'import { fileURLToPath } from \'node:url\';',
          '',
          'const root = fileURLToPath(new URL(\'.\', import.meta.url));',
          '// 产物直接写进插件的资源目录，随 jar 发布',
          'const pageDir = fileURLToPath(new URL(\'../src/main/resources/page\', import.meta.url));',
          '',
          'export default defineConfig({',
          '  plugins: [vue()],',
          '  resolve: { alias: { \'@\': root + \'src\' } },',
          '  build: {',
          '    outDir: pageDir,',
          '    emptyOutDir: false,          // page/ 下还有 icon.svg 与 i18n/，不能清空',
          '    copyPublicDir: false,',
          '    lib: {',
          '      entry: root + \'src/index.ts\',',
          '      name: \'JarbootPlugin\',     // 宿主读取 window.JarbootPlugin.default',
          '      formats: [\'iife\'],',
          '      fileName: \'index\',         // 产物固定为 page/index.js',
          '      cssFileName: \'index\',      // 与 page/index.css',
          '    },',
          '    rollupOptions: {',
          '      external: [\'vue\'],          // 绝不能打进第二份 Vue',
          '      output: {',
          '        globals: { vue: \'Jarboot.vue\' },',
          '        entryFileNames: \'index.js\',',
          '      },',
          '    },',
          '  },',
          '});',
        ].join('\n'),
      },
      {
        code: 'typescript',
        title: 'frontend/src/env.d.ts + sdk.ts + index.ts',
        text: [
          '// env.d.ts —— 宿主注入的 SDK（字段见上表；按需补全类型）',
          'export {};',
          'declare global {',
          '  interface Window {',
          '    Jarboot: {',
          '      vue: typeof import(\'vue\');',
          '      router: { useRoute: () => any; useRouter: () => any };',
          '      elementPlus: { ElMessage: any; ElMessageBox: any; ElNotification: any };',
          '      request: { get(url: string, params?: any): Promise<any>; post(url: string, body?: any): Promise<any>;',
          '                put(url: string, body?: any): Promise<any>; delete(url: string, params?: any): Promise<any>; upload(url: string, file: File): Promise<any> };',
          '      usePluginMessages(name: string): { t(key: string, fallback?: string): string; locale: string };',
          '      registerPlugin(name: string, component: any): void;',
          '    };',
          '    JarbootPlugin: { default: any };',
          '  }',
          '}',
          '',
          '// sdk.ts —— 宿主能力统一从这里取，组件里不要 import element-plus / axios / vue-router',
          'export const sdk = window.Jarboot;',
          'export const Request = sdk.request;',
          'export const useRoute = sdk.router.useRoute;',
          'export const useRouter = sdk.router.useRouter;',
          'export const ElMessage = sdk.elementPlus.ElMessage;',
          'export const ElMessageBox = sdk.elementPlus.ElMessageBox;',
          '',
          '// index.ts —— 入口：默认导出页面组件',
          'import Page from \'./page.vue\';',
          'export default Page;',
        ].join('\n'),
      },
      {
        code: 'vue',
        title: 'frontend/src/page.vue（script setup 里正常 import vue：构建时是 external，运行期拿到的是 Jarboot.vue）',
        text: [
          '<script setup lang="ts">',
          'import { ref, onMounted } from \'vue\';',
          'import { Request, ElMessage, useRoute } from \'./sdk\';',
          '',
          'const route = useRoute();',
          'const keyword = ref<string>((route.query.k as string) || \'\');',
          'const rows = ref<any[]>([]);',
          'const loading = ref(false);',
          'async function load() {',
          '  loading.value = true;',
          '  try { rows.value = await Request.get(\'/api/jarboot/plugin-my-plugin/items\', { keyword: keyword.value }); }',
          '  finally { loading.value = false; }',
          '}',
          'onMounted(load);',
          '</script>',
          '',
          '<template>',
          '  <div class="my-page">',
          '    <el-input v-model="keyword" placeholder="关键字" @keyup.enter="load" />',
          '    <el-table v-loading="loading" :data="rows" size="small" stripe>',
          '      <el-table-column prop="name" label="名称" />',
          '    </el-table>',
          '  </div>',
          '</template>',
          '',
          '<style scoped>',
          '.my-page { padding: 16px; color: var(--jb-text); }',
          '</style>',
        ].join('\n'),
      },
      {
        ul: [
          '<b>其它依赖</b>（lodash、dayjs、echarts 等）正常 <code>npm install</code>，会被打进 <code>index.js</code>——宿主只提供 <code>Jarboot.vue</code>，不提供这些；体积敏感时做按需引入。',
          '<b>不要</b> <code>import ElementPlus</code> / <code>element-plus/dist/index.css</code>：组件与样式已由控制台全局注册，再打一份会冲突。需要 SCSS 时在 <code>frontend/</code> 里自己装 <code>sass</code>。',
          '<b>开发期</b>：<code>vite dev</code> 只适合调纯样式（没有 <code>window.Jarboot</code>）。最顺手的迭代方式是 <code>npm run build</code> 后把 <code>page/index.js|css</code> 拷到 <code>${JARBOOT_HOME}/fe/{插件名}/</code>，刷新控制台即生效（无需重启）；最终再打 jar。',
          '<b>集成到 Maven</b>（可选）：用 <code>frontend-maven-plugin</code> 在 <code>generate-resources</code> 阶段执行 <code>npm ci && npm run build</code>，这样 <code>mvn package</code> 一步出 jar；或者把 <code>page/</code> 的构建产物提交进仓库、构建机不需要 Node。',
        ],
      },
      { h3: '请求与错误处理' },
      {
        ul: [
          '<code>Jarboot.request.get(url, params)</code> / <code>post(url, body)</code> / <code>put</code> / <code>delete</code> / <code>upload(url, file)</code>：返回 <code>Promise&lt;data&gt;</code>（已解包）。',
          '<code>code≠0</code> 时控制台自动弹出 <code>msg</code> 并 reject，页面 <code>.catch(function (e) { /* e.msg */ })</code> 兜底即可，不必再弹一次。',
          '401 / 登录过期由控制台统一跳转登录页。',
          '文件上传：<code>Jarboot.request.upload(\'/api/jarboot/plugin-xxx/files\', file)</code>；文件下载/预览直接用 <code>&lt;a href&gt;</code> / <code>&lt;img src&gt;</code>（同源带 Cookie）。',
          '要展示原始响应（比如调试器）可直接用 <code>fetch(url, { credentials: \'same-origin\' })</code>。',
        ],
      },
      { h3: '样式与主题' },
      {
        table: {
          head: ['变量', '用途'],
          rows: [
            ['<code>--jb-bg</code> / <code>--jb-bg-glow</code>', '页面底色与双色晕染（宿主已铺好，一般不用）'],
            ['<code>--jb-panel</code> / <code>--jb-panel-2</code> / <code>--jb-panel-3</code>', '卡片、面板背景'],
            ['<code>--jb-line</code> / <code>--jb-line-soft</code>', '边框、分割线'],
            ['<code>--jb-text</code> / <code>--jb-text-2</code> / <code>--jb-text-3</code>', '主 / 次 / 弱文字'],
            ['<code>--jb-brand-1</code> / <code>--jb-brand-2</code> / <code>--jb-gradient</code> / <code>--jb-brand-soft</code>', '品牌色与渐变'],
            ['<code>--jb-server</code> / <code>--jb-agent</code>（及 <code>-bg</code>）', 'server / agent 类型标识色'],
            ['<code>--jb-ok</code> / <code>--jb-warn</code> / <code>--jb-danger</code>', '语义色'],
            ['<code>--jb-fill</code> / <code>--jb-fill-hover</code> / <code>--jb-card-grad</code> / <code>--jp-mono</code>', '填充、卡片渐变、等宽字体'],
          ],
        },
      },
      {
        ul: [
          '样式放 <code>page/index.css</code>（Vite 工程的 scoped 样式也会被抽到这里），由宿主在页面挂载时以 <code>&lt;link&gt;</code> 挂到 <code>&lt;head&gt;</code>，页面真正卸载时移除（被 keep-alive 缓存的页面保留）。<b>不要写 <code>html/body</code> 级样式</b>，会影响控制台。',
          '类名加插件前缀（如 <code>.my-</code>），避免与控制台和其它插件冲突；不要写死 <code>#fff/#000</code>，否则暗色主题会瞎。',
          '页面高度：宿主容器已减去顶部导航（移动端再减底部导航）并在内部滚动，插件根元素用 <code>min-height:100%</code> 即可，<b>不要用 100vh</b>。',
        ],
      },
      { h3: '国际化' },
      {
        code: 'json',
        title: 'page/i18n/zh-CN.json（嵌套与带点的扁平 key 都支持）',
        text: [
          '{',
          '  "name": "我的插件",                 // 菜单名（必须有）',
          '  "title": "我的插件",',
          '  "lead": "一句话介绍",',
          '  "services": "服务列表",',
          '  "refresh": "刷新",',
          '  "info": { "title": "插件信息", "tip": "提示" }      // 嵌套：t(\'info.title\')',
          '}',
        ].join('\n'),
      },
      { p: '控制台在注册菜单时把三个语言的文件合并进 vue-i18n 的 <code>plugin.{插件名}.*</code>（主界面已有的 key 不会被插件覆盖）；页面用 <code>Jarboot.usePluginMessages(\'{插件名}\').t(key, fallback)</code> 读取，语言切换时自动重新取值。取值走原始对象而不是消息编译器，所以文案里的 <code>|</code>、<code>{</code> 不会被当成语法。' },
      { h3: '菜单、路由与状态保持' },
      {
        ul: [
          '菜单：properties 的 <code>menu.parent</code> / <code>menu.new</code>；子菜单地址 <code>/{父路径}/plugin-{插件名}</code>，单页面主菜单地址就是容器路径（如 <code>/ai</code>）。',
          '状态进地址栏：用 <code>router.replace({ query: { ...route.query, id } })</code>，刷新后按 <code>route.query</code> 恢复（AI 插件的 <code>?session=</code> 就是这样做的）。',
          '<code>menu.keepAlive=true</code> 时页面被缓存：切走再回来不重建（组件状态、流式请求都保留）。缓存期间全局路由会切到别的页面，<b>监听 <code>route</code> 时要判断 <code>route.name</code> 是否仍是本页</b>，别把别的页面的参数当成自己的。',
          '需要感知激活/停用：<code>vue.onActivated</code> / <code>vue.onDeactivated</code>。',
        ],
      },
      { h3: '常见问题' },
      {
        table: {
          head: ['现象', '原因 / 处理'],
          rows: [
            ['打开页面提示「没有注册页面」', '<code>index.js</code> 没调用 <code>Jarboot.registerPlugin</code>（Vite 工程则是入口没有 <code>export default</code>），或名字与目录名不一致'],
            ['提示「加载失败」', '脚本路径 404（jar 内没有 <code>page/index.js</code> 或没解包）或语法错误（看浏览器控制台）'],
            ['页面白屏 / 控制台报两份 Vue', 'Vite 没把 <code>vue</code> 设为 external / 没配 <code>globals</code>，打进了第二份 Vue；或 import 了 <code>element-plus</code>'],
            ['模板不渲染 / 组件不认识', '无构建写法里用了 <code>import</code>（普通脚本不支持）；自定义组件未在 <code>components</code> 里注册；<code>el-*</code> 拼写错误'],
            ['样式不生效或影响了控制台', '<code>index.css</code> 没打进 jar；写了 <code>html/body</code> 级样式或没加前缀'],
            ['文案是 key 不是文字', 'i18n 文件缺失或 key 不对；<code>t(key, fallback)</code> 第二个参数给默认文案'],
            ['第二次进入页面样式重复', '已由宿主按目录引用计数处理；若自己用 JS 插 <code>&lt;style&gt;</code>，请改成 <code>index.css</code>'],
          ],
        },
      },
    ],
  });

  // ---------------------------------------------------------------- 6. 打包分发
  S.push({
    id: 'package',
    title: '打包、分发、升级与卸载',
    blocks: [
      { h3: '构建产物自检' },
      {
        code: 'bash',
        title: 'mvn package 之后',
        text: [
          'unzip -l target/my-plugin.jar',
          '# 必须有：',
          '#   META-INF/jarboot-plugin.properties      （version 已被替换成真实版本号，不是 ${project.version}）',
          '#   page/index.js  page/index.css           （有页面时）',
          '#   META-INF/services/...CommandProcessor   （agent 插件）',
          '# 必须没有：',
          '#   org/springframework/**  io/github/majianzheng/jarboot/api/**  io/github/majianzheng/jarboot/common/**（宿主已有）',
          '#   BOOT-INF/                                  （fat jar，loader.path 不认）',
        ].join('\n'),
      },
      {
        ul: [
          '只对 <code>META-INF/jarboot-plugin.properties</code> 开 filtering；<code>page/</code> 必须<b>关闭</b>，否则 JS 里的 <code>${...}</code> 会被 Maven 当成变量。',
          '插件必须是普通 jar：不要 <code>spring-boot-maven-plugin</code> 的 repackage，不要把 Spring / jarboot 的类打进去（依赖 provided）。',
          'jar 内静态资源限制：单文件 ≤ 10MB、总大小 ≤ 100MB、文件数 ≤ 2000；目录名不能是保留字 <code>jarboot / api-doc / api / assets / public</code>。',
        ],
      },
      { h3: '部署与升级' },
      {
        table: {
          head: ['插件类型', '部署', '生效'],
          rows: [
            ['server', 'jar 放入 <code>${JARBOOT_HOME}/plugins/server/</code>（或控制台上传）', '重启 Server'],
            ['agent', 'jar 放入 <code>${JARBOOT_HOME}/plugins/agent/</code>（或控制台上传）', '重启目标服务'],
            ['页面（两者都适用）', '随 jar 自动解包到 <code>fe/{插件名}/</code>', 'Server 对 <code>fe/</code> 资源设置 <code>Cache-Control: no-cache</code>，升级后刷新即生效'],
          ],
        },
      },
      { p: '升级 = 替换 jar + 重启。Windows 下运行中的 jar 被类加载器占用，先 <code>shutdown.cmd</code> 再覆盖。控制台「插件」页支持上传 jar、重命名显示名、启用/禁用、卸载（删除 jar 与 <code>fe/{插件名}</code>）。' },
      {
        ul: [
          '<b>启用 / 禁用</b>：不想用某个插件又不想删 jar 时，点卡片上的开关即可。禁用会在 jar 旁写一个空标记文件 <code>{插件名}.jar.disabled</code>：控制台立即摘掉它的菜单与页面路由，Server / Agent 下次启动时按标记跳过该插件（server 插件的 Spring Bean 不注册，agent 插件不追加到类路径）。再点一次启用，重启后恢复。',
          '禁用状态随文件走：升级 Jarboot（<code>bin/upgrade.sh</code> 只覆盖 jar，不删标记）或整目录备份后都保持；卸载插件时标记一并删除。',
          '自己写部署脚本也可以直接创建 / 删除 <code>plugins/server/{插件名}.jar.disabled</code>，与界面操作等效。',
        ],
      },
      { h3: '怎么把插件交给使用者' },
      {
        ul: [
          '插件就是一个 jar：<b>GitHub Releases / 内部 Nexus / 公司网盘</b> 都可以分发，Jarboot 不要求任何签名或中心注册。',
          '使用者的安装步骤只有两步：控制台「插件 → 上传 → 选类型」或拷贝到 <code>plugins/server|agent/</code>，然后重启。README 里写清楚这两步即可。',
          'README 建议注明：<b>兼容的 Jarboot 版本范围</b>（编译用的 <code>jarboot.version</code>，以及是否需要 3.4.0+ 的页面运行期加载）、插件类型（server / agent）、是否需要额外配置。',
          '要做「自己的 Jarboot 发行版」时（可选）：解压官方发行包 → 把 jar 放进 <code>plugins/server/</code> → 重新打包。启停脚本不需要改。',
        ],
      },
      { h3: '版本号与兼容矩阵' },
      {
        table: {
          head: ['Jarboot Server', '插件后端（server / agent）', '随 jar 的页面', '说明'],
          rows: [
            ['3.4.0 及以上', '✔', '✔', '页面运行期加载，卸载即清理；本页所述全部能力可用'],
            ['3.3.x 及更早', '✔（编译依赖改用对应版本）', '✘', '控制台不加载插件 jar 内的页面，只能用后端接口 / 在控制台源码里加页面'],
          ],
        },
      },
      { p: '插件版本用你自己的语义化版本（<code>version=${project.version}</code>），与 Jarboot 版本解耦；只在 README 的兼容矩阵里声明「编译基于 jarboot-api x.y.z」。升级 <code>jarboot.version</code> 后重新编译，并用对应版本的 Jarboot 回归一遍。' },
    ],
  });

  // =====================================================================================
  // 页面组件
  // =====================================================================================
  var GROUPS = {
    overview: '开始',
    'quick-start': '开始',
    properties: '开始',
    backend: '开发',
    agent: '开发',
    frontend: '开发',
    package: '发布与调试',
    api: '发布与调试',
  };
  var TOC = S.concat([{ id: 'api', title: '接口在线调试' }]).map(function (s, i) {
    return { id: s.id, title: s.title, num: String(i + 1).padStart(2, '0'), group: GROUPS[s.id] || '' };
  });
  var textCache = {};
  function sectionText(id) {
    if (!textCache[id]) {
      var s = S.filter(function (x) { return x.id === id; })[0];
      textCache[id] = s ? JSON.stringify(s.blocks).toLowerCase() : '';
    }
    return textCache[id];
  }
  function prettyJson(text) {
    try {
      return JSON.stringify(JSON.parse(text), null, 2);
    } catch (e) {
      return null;
    }
  }

  Jarboot.registerPlugin(PLUGIN_ID, {
    template: [
      '<div class="dh">',
      '  <aside class="dh-toc">',
      '    <div class="dh-toc-title">{{ t(\'title\', \'Jarboot 插件开发\') }}</div>',
      '    <input class="dh-search" v-model="keyword" :placeholder="t(\'search\', \'搜索章节，如 menu.parent / SPI / registerPlugin\')" />',
      '    <nav class="dh-nav">',
      '      <template v-for="s in toc" :key="s.id">',
      '        <div v-if="s.showGroup" class="dh-nav-group">{{ s.group }}</div>',
      '        <a class="dh-nav-item" :class="{ active: activeId === s.id }" @click="scrollTo(s.id)"><span class="dh-nav-num">{{ s.num }}</span>{{ s.title }}</a>',
      '      </template>',
      '      <div v-if="!toc.length" class="dh-nav-empty">没有匹配的章节</div>',
      '    </nav>',
      '  </aside>',
      '',
      '  <main class="dh-main">',
      '    <header class="dh-hero">',
      '      <p class="dh-eyebrow">jarboot plugin development guide</p>',
      '      <h1>{{ t(\'title\', \'Jarboot 插件开发\') }}</h1>',
      '      <p class="dh-lead">{{ t(\'lead\') }} <span class="dh-badge muted" style="margin-left: 6px">{{ t(\'doc\', \'文档正文目前为中文\') }}</span></p>',
      '      <div class="dh-meta">',
      '        <span class="dh-badge server">server 插件</span>',
      '        <span class="dh-badge agent">agent 插件</span>',
      '        <span class="dh-badge brand">Vue 3 · 无 iframe</span>',
      '        <span v-if="info" class="dh-badge">示例插件 <b>{{ info.name }}</b> v{{ info.version }}</span>',
      '        <span v-if="info" class="dh-badge">Java <b>{{ info.javaVersion }}</b></span>',
      '        <span v-if="info" class="dh-badge">工作空间 <b>{{ info.workspace }}</b></span>',
      '      </div>',
      '    </header>',
      '',
      '    <section v-for="sec in sections" :key="sec.id" :id="\'dh-sec-\' + sec.id" class="dh-sec">',
      '      <h2><span class="dh-sec-num">{{ sec.num }}</span>{{ sec.title }}</h2>',
      '      <template v-for="(b, bi) in sec.blocks" :key="bi">',
      '        <h3 v-if="b.h3" :id="\'dh-sec-\' + sec.id + \'-\' + bi">{{ b.h3 }}</h3>',
      '        <h4 v-else-if="b.h4">{{ b.h4 }}</h4>',
      '        <p v-else-if="b.p" v-html="b.p"></p>',
      '        <ul v-else-if="b.ul"><li v-for="x in b.ul" v-html="x"></li></ul>',
      '        <ol v-else-if="b.ol"><li v-for="x in b.ol" v-html="x"></li></ol>',
      '        <div v-else-if="b.note" class="dh-note" :class="b.kind" v-html="b.note"></div>',
      '        <div v-else-if="b.steps" class="dh-steps"><div v-for="st in b.steps" class="dh-step"><b><i>•</i>{{ st.t }}</b><span>{{ st.d }}</span></div></div>',
      '        <div v-else-if="b.cmp" class="dh-cmp"><div v-for="c in b.cmp" class="dh-cmp-card"><h4><span class="dh-badge" :class="c.tag">{{ c.title }}</span></h4><ul><li v-for="x in c.ul" v-html="x"></li></ul></div></div>',
      '        <div v-else-if="b.table" class="dh-table-wrap"><table class="dh-table"><thead><tr><th v-for="h in b.table.head" v-html="h"></th></tr></thead><tbody><tr v-for="r in b.table.rows"><td v-for="c in r" v-html="c"></td></tr></tbody></table></div>',
      '        <div v-else-if="b.code" class="dh-code">',
      '          <div class="dh-code-head"><span class="dh-code-lang">{{ b.code }}</span><span v-if="b.title" class="dh-code-title">{{ b.title }}</span>',
      '            <button class="dh-copy" :class="{ done: copiedKey === sec.id + \':\' + bi }" type="button" @click="copyCode(b.text, sec.id + \':\' + bi)">{{ copiedKey === sec.id + \':\' + bi ? \'已复制\' : \'复制\' }}</button></div>',
      '          <pre><code v-text="b.text"></code></pre>',
      '        </div>',
      '      </template>',
      '    </section>',
      '',
      '    <!-- ---------------------------------------------- 接口在线调试 ---------------------------------------------- -->',
      '    <section id="dh-sec-api" class="dh-sec">',
      '      <h2><span class="dh-sec-num">{{ apiNum }}</span>接口在线调试</h2>',
      '      <p>选择一个接口直接发送请求（同源，自动带登录态），查看原始状态码、耗时与响应体；也可以改成任意方法/路径/请求体。接口目录同时覆盖<b>本插件的示例接口</b>与 Jarboot 现有接口。</p>',
      '      <div class="dh-api">',
      '        <div class="dh-api-head">',
      '          <select class="dh-select" :value="apiIndex" @change="pick(+$event.target.value)">',
      '            <optgroup v-for="g in endpointGroups" :key="g.name" :label="g.name"><option v-for="e in g.items" :key="e.index" :value="e.index">[{{ e.method }}] {{ e.path }}</option></optgroup>',
      '          </select>',
      '        </div>',
      '        <div class="dh-api-desc">{{ currentEndpoint.desc }}</div>',
      '        <div class="dh-api-grid">',
      '          <div>',
      '            <div class="dh-field"><span>请求</span><div class="dh-row"><select class="dh-select" v-model="apiMethod"><option>GET</option><option>POST</option><option>PUT</option><option>DELETE</option></select><input class="dh-input" v-model="apiPath" spellcheck="false" /></div></div>',
      '            <div v-if="hasBody" class="dh-field"><span>请求体（JSON）</span><textarea class="dh-textarea" v-model="apiBody" spellcheck="false"></textarea></div>',
      '            <div class="dh-api-actions">',
      '              <button class="dh-btn" :class="{ danger: currentEndpoint.danger }" type="button" :disabled="apiSending" @click="send">{{ apiSending ? \'请求中…\' : \'发送\' }}</button>',
      '              <button class="dh-btn ghost" type="button" @click="applyEndpoint">还原示例</button>',
      '              <span v-if="currentEndpoint.danger" class="dh-badge muted">危险操作，发送前需确认</span>',
      '            </div>',
      '          </div>',
      '          <div class="dh-resp">',
      '            <div class="dh-resp-head"><span v-if="apiStatus !== null" class="dh-status" :class="apiStatus < 400 ? \'ok\' : \'err\'">{{ apiStatus }}</span><span v-if="apiStatus !== null">{{ apiTime }} ms</span><span v-if="apiType">{{ apiType }}</span></div>',
      '            <pre v-if="apiText" class="dh-resp-body">{{ apiText }}</pre>',
      '            <div v-else class="dh-resp-empty">{{ apiError || \'点击「发送」后在这里显示响应\' }}</div>',
      '          </div>',
      '        </div>',
      '      </div>',
      '      <h3>本插件提供的接口</h3>',
      '      <div class="dh-table-wrap"><table class="dh-table"><thead><tr><th>方法</th><th>路径</th><th>说明</th><th></th></tr></thead><tbody>',
      '        <tr v-for="e in ownEndpoints"><td><span class="dh-m" :class="e.method.toLowerCase()">{{ e.method }}</span></td><td><code>{{ e.path }}</code></td><td>{{ e.desc }}</td><td><button class="dh-btn ghost sm" type="button" @click="useInConsole(e)">填入调试器</button></td></tr>',
      '      </tbody></table></div>',
      '      <div class="dh-note">接口统一返回 <code>{code, msg, success, data}</code>，成功 <code>code=0</code>；失败时（如 hello 不传 name）<code>code≠0</code> 且 <code>msg</code> 为提示文案——在调试器里删掉 name 试试。</div>',
      '    </section>',
      '',
      '    <footer class="dh-foot">{{ t(\'title\', \'Jarboot 插件开发\') }} · 参考实现：<a href="https://github.com/majianzheng/jarboot/tree/master/plugins/develop-help-plugin" target="_blank" rel="noopener">github.com/majianzheng/jarboot · plugins/develop-help-plugin</a> · 接口前缀 <code>{{ apiBase }}</code> · 本页面随插件 jar 发布（fe/develop-help-plugin/index.js），由控制台运行期加载</footer>',
      '  </main>',
      '</div>',
    ].join('\n'),
    setup: function () {
      var vue = Jarboot.vue;
      var Request = Jarboot.request;
      var messages = Jarboot.usePluginMessages(PLUGIN_ID);
      var t = messages.t;

      var keyword = vue.ref('');
      var activeId = vue.ref('overview');
      var copiedKey = vue.ref('');
      var info = vue.ref(null);

      var toc = vue.computed(function () {
        var k = keyword.value.trim().toLowerCase();
        return TOC.filter(function (s) {
          return !k || (s.title + ' ' + sectionText(s.id)).toLowerCase().indexOf(k) >= 0;
        }).map(function (s, i, arr) {
          var prev = i > 0 ? arr[i - 1] : null;
          return Object.assign({}, s, { showGroup: !prev || prev.group !== s.group });
        });
      });
      var sections = vue.computed(function () {
        return S.map(function (s) {
          var meta = TOC.filter(function (x) { return x.id === s.id; })[0];
          return Object.assign({ num: meta ? meta.num : '' }, s);
        });
      });
      var apiNum = TOC.filter(function (x) { return x.id === 'api'; })[0].num;

      // ---------- 目录滚动定位 + 当前章节高亮 ----------
      function scrollTo(id) {
        var el = document.getElementById('dh-sec-' + id);
        if (el) {
          el.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }
        activeId.value = id;
      }
      vue.onMounted(function () {
        // 页面在宿主的 .jp-plugin-page 里滚动；监听各章节进入视口来高亮目录
        var host = null;
        var node = null;
        try {
          var rootEl = vue.getCurrentInstance() && vue.getCurrentInstance().proxy && vue.getCurrentInstance().proxy.$el;
          host = rootEl ? rootEl.closest('.jp-plugin-page') : null;
          node = rootEl;
        } catch (e) {
          host = null;
        }
        if (!node || typeof IntersectionObserver === 'undefined') {
          return;
        }
        var observer = new IntersectionObserver(
          function (entries) {
            entries.forEach(function (en) {
              if (en.isIntersecting) {
                activeId.value = en.target.id.replace('dh-sec-', '');
              }
            });
          },
          { root: host || null, rootMargin: '-10% 0px -70% 0px', threshold: 0 }
        );
        node.querySelectorAll('.dh-sec').forEach(function (el) { observer.observe(el); });
        vue.onBeforeUnmount(function () { observer.disconnect(); });
      });

      // ---------- 代码复制 ----------
      function copyCode(text, key) {
        var done = function () {
          copiedKey.value = key;
          setTimeout(function () {
            if (copiedKey.value === key) copiedKey.value = '';
          }, 1500);
        };
        if (navigator.clipboard && navigator.clipboard.writeText) {
          navigator.clipboard.writeText(text).then(done, function () { fallbackCopy(text); done(); });
        } else {
          fallbackCopy(text);
          done();
        }
      }
      function fallbackCopy(text) {
        var ta = document.createElement('textarea');
        ta.value = text;
        ta.style.position = 'fixed';
        ta.style.opacity = '0';
        document.body.appendChild(ta);
        ta.select();
        try { document.execCommand('copy'); } catch (e) { /* ignore */ }
        ta.remove();
      }

      // ---------- 接口在线调试 ----------
      var apiIndex = vue.ref(0);
      var apiMethod = vue.ref('GET');
      var apiPath = vue.ref('');
      var apiBody = vue.ref('');
      var apiSending = vue.ref(false);
      var apiStatus = vue.ref(null);
      var apiTime = vue.ref(0);
      var apiType = vue.ref('');
      var apiText = vue.ref('');
      var apiError = vue.ref('');
      var hasBody = vue.computed(function () { return ['POST', 'PUT', 'PATCH'].indexOf(apiMethod.value) >= 0; });
      var currentEndpoint = vue.computed(function () { return ENDPOINTS[apiIndex.value] || ENDPOINTS[0]; });
      var endpointGroups = (function () {
        var out = [];
        ENDPOINTS.forEach(function (e, i) {
          var g = out.filter(function (x) { return x.name === e.group; })[0];
          if (!g) { g = { name: e.group, items: [] }; out.push(g); }
          g.items.push(Object.assign({ index: i }, e));
        });
        return out;
      })();
      var ownEndpoints = ENDPOINTS.filter(function (e) { return e.group.indexOf('本插件') === 0; });

      function applyEndpoint() {
        var e = currentEndpoint.value;
        apiMethod.value = e.method;
        apiPath.value = e.path;
        apiBody.value = e.body ? JSON.stringify(e.body, null, 2) : '';
      }
      function pick(index) {
        apiIndex.value = index;
        applyEndpoint();
      }
      function useInConsole(e) {
        pick(ENDPOINTS.indexOf(e));
        scrollTo('api');
      }
      function send() {
        var e = currentEndpoint.value;
        if (e.danger && !window.confirm('这是危险操作：' + e.desc + '\\n\\n确定继续？')) {
          return;
        }
        var body = null;
        if (hasBody.value && apiBody.value.trim()) {
          try {
            body = JSON.stringify(JSON.parse(apiBody.value));
          } catch (err) {
            apiStatus.value = null;
            apiText.value = '';
            apiError.value = '请求体不是合法 JSON：' + err.message;
            return;
          }
        }
        apiSending.value = true;
        apiStatus.value = null;
        apiText.value = '';
        apiError.value = '';
        apiType.value = '';
        var options = { method: apiMethod.value, credentials: 'same-origin', headers: {} };
        if (null !== body) {
          options.headers['Content-Type'] = 'application/json';
          options.body = body;
        }
        var start = performance.now();
        fetch(apiPath.value, options)
          .then(function (resp) {
            apiStatus.value = resp.status;
            apiTime.value = Math.round(performance.now() - start);
            apiType.value = resp.headers.get('content-type') || '';
            return resp.text();
          })
          .then(function (text) {
            var pretty = prettyJson(text);
            apiText.value = null !== pretty ? pretty : text;
          })
          .catch(function (err) {
            apiError.value = '请求失败：' + ((err && err.message) || err);
          })
          .finally(function () {
            apiSending.value = false;
          });
      }
      applyEndpoint();

      vue.onMounted(function () {
        Request.get(API_BASE + '/info', {})
          .then(function (data) { info.value = data; })
          .catch(function () { /* 提示由控制台统一弹出 */ });
      });

      return {
        t: t,
        apiBase: API_BASE,
        keyword: keyword,
        activeId: activeId,
        toc: toc,
        sections: sections,
        copiedKey: copiedKey,
        copyCode: copyCode,
        scrollTo: scrollTo,
        info: info,
        apiNum: apiNum,
        apiIndex: apiIndex,
        apiMethod: apiMethod,
        apiPath: apiPath,
        apiBody: apiBody,
        apiSending: apiSending,
        apiStatus: apiStatus,
        apiTime: apiTime,
        apiType: apiType,
        apiText: apiText,
        apiError: apiError,
        hasBody: hasBody,
        currentEndpoint: currentEndpoint,
        endpointGroups: endpointGroups,
        ownEndpoints: ownEndpoints,
        applyEndpoint: applyEndpoint,
        pick: pick,
        useInConsole: useInConsole,
        send: send,
      };
    },
  });
})();

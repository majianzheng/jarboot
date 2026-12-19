# develop-help-plugin

Jarboot **插件开发帮助**：在控制台里提供一份可交互的插件开发文档，并附带一组示例接口与「接口在线调试」。
文档站在**外部插件开发者**的视角——一个与 Jarboot 源码无关的独立 Maven 工程如何开发 server / agent 两类插件；
本插件自身只是 Jarboot 仓库内的参考实现之一，不是插件工程必须继承的模板。

- 菜单：「工具 → 插件开发」（`menu.parent=TOOLS`，`menu.keepAlive=true`）
- 页面：随 jar 发布的 `page/index.js` + `page/index.css`（无构建，`Jarboot.registerPlugin` 注册 Vue 组件），由控制台运行期加载渲染，不使用 iframe
- 接口：`/api/jarboot/plugin-dev-help/info`、`/hello`、`/echo`，页面里的「接口在线调试」可直接调用，也覆盖 Jarboot 现有接口

## 文档内容（页面内）

1. 总览：插件是独立工程产出的 jar；server / agent 两类插件；Jarboot 发行包目录、加载与卸载流程；版本与兼容性（Maven Central 坐标、3.4.0 页面运行期加载要求）；GitHub 参考实现
2. 5 分钟上手：在空目录里从零创建一个独立工程（无 `<parent>` 的 pom、`jarboot-api`/`jarboot-common` provided、`${project.version}` 元数据、后端、无构建页面、打包、控制台上传 / 拷贝部署、重启、验证）
3. `jarboot-plugin.properties` 详解：全部字段与菜单注册方式
4. 后端开发（server）：加载原理、兼容性约束与依赖冲突（shade relocate）、接口规范、jarboot-api（ServiceManager / SettingService / 事件）、数据目录（`JARBOOT_HOME`）、生命周期、与 MCP 插件的关系、远程调试、常见错误
5. Agent 插件开发：独立工程、SPI 文件、`CommandProcessor` 注解、`CommandSession`、完整示例、部署与常见问题
6. 前端开发（Vue 3）：`window.Jarboot` SDK、无构建写法、独立 Vite 工程写法（package.json / vite.config.ts / sdk.ts / SFC）、请求、样式/主题、国际化、路由与 keep-alive
7. 打包、分发、升级与卸载：产物自检、部署方式、分发渠道、版本号与兼容矩阵
8. 接口在线调试

## 开发本插件（Jarboot 仓库内维护者）

下面是**本插件自身**在 Jarboot 仓库里的构建方式，仅对维护这份文档 / 示例接口的人有意义；
插件开发者请以页面内的文档为准，在自己的独立工程里开发。

```bash
# 后端 + 页面资源一起打 jar（页面无构建，改 src/main/resources/page/index.js 即可）
mvn -pl plugins/develop-help-plugin -am -DskipTests package
cp plugins/develop-help-plugin/target/develop-help-plugin.jar "$JARBOOT_HOME/plugins/server/"
# 重启 Jarboot Server
```

目录结构：

```
src/main/java/io/github/majianzheng/jarboot/plugin/devhelp/
├── DevelopHelpPlugin.java            # 入口：常量、生命周期示例
├── controller/DevelopHelpController  # /info /hello /echo（统一响应、异常、审计示例）
├── server/DevelopHelpService         # 业务：注入 SettingService、读取自身元数据
└── model/                            # record：PluginDevInfo / HelloRequest / HelloResponse
src/main/resources/
├── META-INF/jarboot-plugin.properties
└── page/
    ├── index.js                      # 文档内容（sections 数据）+ 页面组件 + 接口调试器
    ├── index.css                     # dh- 前缀样式，只用 --jb-* 变量
    ├── icon.svg
    └── i18n/zh-CN.json | zh-TW.json | en-US.json   # 菜单名与页头文案（文档正文为中文）
```

文档正文维护在 `page/index.js` 顶部的 `S`（sections）数组里：每个 section 由 `blocks` 组成，支持
`h3 / h4 / p / ul / ol / note / code / table / steps / cmp` 块；代码块带语言标签与复制按钮。

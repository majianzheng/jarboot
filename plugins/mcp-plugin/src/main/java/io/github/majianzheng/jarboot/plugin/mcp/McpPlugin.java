package io.github.majianzheng.jarboot.plugin.mcp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * MCP server 插件入口类。
 *
 * <p>加载方式：插件 jar 放在 {@code ${JARBOOT_HOME}/plugins/server/} 下，启动脚本通过
 * {@code -Dloader.path=components/lib,plugins/server} 把该目录交给 Spring Boot 的
 * PropertiesLauncher，插件 jar 因此进入 Server 的主 classpath，和主程序共用同一个 Spring 容器。</p>
 *
 * <p>类能自动生效：主启动类是
 * {@code @SpringBootApplication(scanBasePackages = "io.github.majianzheng.jarboot")}，
 * 插件里的 {@code @Component}/{@code @RestController} 必须放在
 * {@code io.github.majianzheng.jarboot} 这个包前缀下才会被扫描到。</p>
 *
 * <p>职责：承载 MCP over HTTP 端点（{@code POST /mcp}）。协议层与工具定义来自
 * {@code jarboot-api} 的 {@code api.mcp} 包；工具与诊断能力由宿主通过
 * {@code McpToolProvider}/{@code McpDiagnoseExecutor} SPI 注入，插件不自带任何
 * server 内部逻辑。</p>
 *
 * @author majianzheng
 */
@Component
public class McpPlugin {
    private static final Logger log = LoggerFactory.getLogger(McpPlugin.class);

    /**
     * 插件标识，建议与 jar 文件名保持一致，便于日志排查。
     */
    public static final String PLUGIN_ID = "mcp-plugin";

    public McpPlugin() {
        log.info("[{}] 插件 Bean 已创建，等待 Spring 容器就绪", PLUGIN_ID);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        log.info("[{}] server 插件加载完成，插件页面入口：/{}/index.html", PLUGIN_ID, PLUGIN_ID);
    }
}

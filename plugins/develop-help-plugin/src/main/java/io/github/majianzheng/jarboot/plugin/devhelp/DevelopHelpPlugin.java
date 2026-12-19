package io.github.majianzheng.jarboot.plugin.devhelp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * develop-help-plugin 的入口类：Jarboot 插件开发帮助（完整开发文档 + 示例接口 + 接口在线调试）。
 *
 * <p>加载方式：插件 jar 放在 {@code ${JARBOOT_HOME}/plugins/server/} 下，启动脚本通过
 * {@code -Dloader.path=components/lib,plugins/server} 把该目录交给 Spring Boot 的 PropertiesLauncher，
 * 插件 jar 因此进入 Server 的主 classpath，和主程序共用同一个 Spring 容器。</p>
 *
 * <p>为什么类能自动生效：主启动类是
 * {@code @SpringBootApplication(scanBasePackages = "io.github.majianzheng.jarboot")}，
 * 所以插件里的 {@code @Component}/{@code @RestController} 必须放在 {@code io.github.majianzheng.jarboot}
 * 这个包前缀下才会被扫描到；二次开发时可以改子包名，但不要改成其它顶级包名。</p>
 *
 * <p>生命周期：插件和 Server 同生共死，没有独立的类加载器和停止钩子。需要初始化逻辑时优先监听 Spring 事件，
 * 需要释放资源时实现 {@code DisposableBean} 或使用 {@code @PreDestroy}。</p>
 *
 * @author majianzheng
 */
@Component
public class DevelopHelpPlugin {
    private static final Logger log = LoggerFactory.getLogger(DevelopHelpPlugin.class);

    /** 插件标识，与 jar 文件名保持一致，也是页面脚本注册（Jarboot.registerPlugin）用的目录名 */
    public static final String PLUGIN_ID = "develop-help-plugin";

    /** 插件自己的接口前缀：所有 Controller 路径都放在它下面，避免和主工程冲突 */
    public static final String API_BASE = "/api/jarboot/plugin-dev-help";

    public DevelopHelpPlugin() {
        log.info("[{}] 插件 Bean 已创建，等待 Spring 容器就绪", PLUGIN_ID);
    }

    /**
     * Server 完全启动后触发：适合做「需要依赖其它 Bean 已就绪」的初始化，
     * 例如预热缓存、注册定时任务、打印插件入口地址。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        log.info("[{}] server 插件加载完成，接口前缀 {}，页面 fe/{}/index.js", PLUGIN_ID, API_BASE, PLUGIN_ID);
    }
}
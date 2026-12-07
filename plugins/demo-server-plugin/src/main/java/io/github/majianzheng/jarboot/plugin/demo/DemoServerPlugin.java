package io.github.majianzheng.jarboot.plugin.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * server 类型插件的入口类。
 *
 * <p>加载方式：插件 jar 放在 {@code ${JARBOOT_HOME}/plugins/server/} 下，启动脚本通过
 * {@code -Dloader.path=components/lib,plugins/server} 把该目录交给 Spring Boot 的
 * PropertiesLauncher，插件 jar 因此进入 Server 的主 classpath，和主程序共用同一个 Spring 容器。</p>
 *
 * <p>为什么类能自动生效：主启动类是
 * {@code @SpringBootApplication(scanBasePackages = "io.github.majianzheng.jarboot")}，
 * 所以插件里的 {@code @Component}/{@code @RestController} 必须放在
 * {@code io.github.majianzheng.jarboot} 这个包前缀下才会被扫描到。二次开发时可以改子包名，
 * 但不要改成其它顶级包名。</p>
 *
 * <p>生命周期：插件和 Server 同生共死，没有独立的类加载器和停止钩子。需要初始化逻辑时，
 * 优先使用 {@link EventListener} 监听 Spring 事件；需要释放资源时实现
 * {@code DisposableBean} 或使用 {@code @PreDestroy}。</p>
 *
 * @author majianzheng
 */
@Component
public class DemoServerPlugin {
    private static final Logger log = LoggerFactory.getLogger(DemoServerPlugin.class);

    /**
     * 插件标识，建议与 jar 文件名保持一致，便于日志排查。
     */
    public static final String PLUGIN_ID = "demo-server-plugin";

    public DemoServerPlugin() {
        log.info("[{}] 插件 Bean 已创建，等待 Spring 容器就绪", PLUGIN_ID);
    }

    /**
     * Server 完全启动后触发。这里适合做「需要依赖其它 Bean 已就绪」的初始化，
     * 例如预热缓存、注册定时任务、打印插件入口地址。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        log.info("[{}] server 插件加载完成，插件页面入口：/{}/index.html", PLUGIN_ID, PLUGIN_ID);
    }
}
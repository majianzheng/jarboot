package io.github.majianzheng.jarboot.config;

import io.github.majianzheng.jarboot.common.JarbootThreadFactory;
import io.github.majianzheng.jarboot.common.notify.DefaultPublisher;
import io.github.majianzheng.jarboot.common.notify.NotifyReactor;
import io.github.majianzheng.jarboot.utils.PluginPageInstaller;
import io.github.majianzheng.jarboot.utils.SettingUtils;
import io.github.majianzheng.jarboot.ws.MessageSenderSubscriber;
import io.github.majianzheng.jarboot.ws.SendCommandSubscriber;
import org.apache.commons.io.FileUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.socket.server.standard.ServerEndpointExporter;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * jarboot配置类
 * @author majianzheng
 */
@Configuration
public class JarBootConfig implements WebMvcConfigurer {
    private static final int MAX_BUFFER_SIZE = 4096;
    /** 插件目录判定结果的有效期（毫秒）；插件装卸后最迟这么久生效 */
    private static final long PLUGIN_DIR_CACHE_TTL_MS = 2000L;
    @Resource
    private ApplicationContext context;
    @Bean
    public ServerEndpointExporter serverEndpointExporter() {
        return new ServerEndpointExporter();
    }

    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxBinaryMessageBufferSize(MAX_BUFFER_SIZE);
        container.setMaxTextMessageBufferSize(MAX_BUFFER_SIZE);
        return container;
    }

    @Bean
    public ExecutorService taskExecutorService() {
        return new ThreadPoolExecutor(
                4, 128, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(8),
                JarbootThreadFactory.createThreadFactory("task.s-", true));
    }

    @PostConstruct
    public void init() {
        //注册消息发送订阅
        NotifyReactor
                .getInstance()
                .registerSubscriber(
                        new MessageSenderSubscriber(),
                        new DefaultPublisher(32768, "fe.sender.publisher"));
        NotifyReactor
                .getInstance()
                .registerSubscriber(
                        new SendCommandSubscriber(),
                        new DefaultPublisher(16384, "send.command.publisher"));
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        final String profile = "prod";
        if (Arrays.asList(context.getEnvironment().getActiveProfiles()).contains(profile)) {
            registry.addRedirectViewController("/", "/jarboot/index.html");
        }
    }

    /**
     * 给插件页面资源加 Cache-Control: no-cache。
     * <p>插件页面以 iframe 方式按固定地址加载（如 /ai-chat-plugin/assets/app.js），不带版本号或哈希。
     * 默认静态资源处理器的响应没有 Cache-Control，浏览器会按启发式规则缓存数小时，
     * 导致插件升级后用户看到的仍是旧页面。设为 no-cache 后每次都向服务端确认，文件未变化时返回 304。</p>
     * <p>只作用于 {@code ${JARBOOT_HOME}/fe/} 下「带插件标记」的目录（即各插件页面）。
     * 同在 fe/ 下的主界面（fe/jarboot，文件名自带内容哈希）与接口文档（fe/api-doc）不受影响，仍按默认策略缓存。</p>
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            /** 目录是否为插件页面的判定结果缓存：首段目录名 -> {判定时间戳毫秒, 1=插件目录/0=非插件目录} */
            private final java.util.concurrent.ConcurrentMap<String, long[]> pluginDirCache =
                    new java.util.concurrent.ConcurrentHashMap<>();

            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                String first = firstPathSegment(request.getRequestURI(), request.getContextPath());
                if (null != first && isPluginDir(first)) {
                    response.setHeader("Cache-Control", "no-cache");
                }
                return true;
            }

            /** 首段目录是否为插件页面（以插件标记文件为准）。拦截器对每个请求都会执行，结果做短期缓存避免反复访问磁盘 */
            private boolean isPluginDir(String dir) {
                long now = System.currentTimeMillis();
                long[] cached = pluginDirCache.get(dir);
                if (null != cached && now - cached[0] < PLUGIN_DIR_CACHE_TTL_MS) {
                    return cached[1] == 1L;
                }
                boolean isPlugin = new File(
                        FileUtils.getFile(SettingUtils.getHomePath(), "fe", dir), PluginPageInstaller.MARKER_FILE).isFile();
                pluginDirCache.put(dir, new long[]{now, isPlugin ? 1L : 0L});
                return isPlugin;
            }
        });
    }

    /** 取路径首段：/ai-chat-plugin/assets/app.js -> ai-chat-plugin；根路径或空路径返回 null */
    static String firstPathSegment(String uri, String contextPath) {
        String path = null == uri ? "" : uri;
        if (null != contextPath && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        int start = 0;
        while (start < path.length() && path.charAt(start) == '/') {
            start++;
        }
        if (start >= path.length()) {
            return null;
        }
        int end = path.indexOf('/', start);
        return end < 0 ? path.substring(start) : path.substring(start, end);
    }
}

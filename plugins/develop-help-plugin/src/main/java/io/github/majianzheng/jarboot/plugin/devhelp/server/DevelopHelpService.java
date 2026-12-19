package io.github.majianzheng.jarboot.plugin.devhelp.server;

import io.github.majianzheng.jarboot.api.service.SettingService;
import io.github.majianzheng.jarboot.plugin.devhelp.DevelopHelpPlugin;
import io.github.majianzheng.jarboot.plugin.devhelp.model.HelloResponse;
import io.github.majianzheng.jarboot.plugin.devhelp.model.PluginDevInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 插件的业务服务：二次开发的主要落点。Controller 只做参数校验与响应封装，业务写在这里，
 * 与 Jarboot 主工程风格一致。
 *
 * <p>演示了两个接入 Server 的能力：</p>
 * <ol>
 *     <li>读取插件 jar 内自己的元数据（META-INF/jarboot-plugin.properties）；</li>
 *     <li>注入 jarboot-api 里的 {@link SettingService}，直接复用 Server 提供的配置服务。</li>
 * </ol>
 *
 * @author majianzheng
 */
@Service
public class DevelopHelpService {
    private static final Logger log = LoggerFactory.getLogger(DevelopHelpService.class);
    private static final String META_FILE = "META-INF/jarboot-plugin.properties";
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 插件元数据，插件 jar 打包时由 Maven 资源过滤写入版本号 */
    private final Properties metadata = new Properties();
    /** 调用次数，仅用于演示「有状态插件」；真实插件请考虑并发与持久化 */
    private final AtomicLong callCount = new AtomicLong();
    /** 复用 Jarboot Server 的配置服务，拿到工作空间等运行信息 */
    private final SettingService settingService;

    public DevelopHelpService(SettingService settingService) {
        this.settingService = settingService;
        loadMetadata();
    }

    /**
     * 插件信息，供页面展示
     * @return 插件信息
     */
    public PluginDevInfo info() {
        return new PluginDevInfo(
                metadata.getProperty("name", DevelopHelpPlugin.PLUGIN_ID),
                metadata.getProperty("version", "unknown"),
                metadata.getProperty("author", "unknown"),
                metadata.getProperty("description", ""),
                "server",
                System.getProperty("java.version", "unknown"),
                workspace(),
                now(),
                DevelopHelpPlugin.API_BASE);
    }

    /**
     * 示例业务方法：返回一句问候语，并累计调用次数
     * @param name 名称，调用方已保证非空
     * @return 问候结果
     */
    public HelloResponse hello(String name) {
        long count = callCount.incrementAndGet();
        String message = "Hello, " + name.trim() + "! 这是 develop-help-plugin 返回的第 " + count + " 次问候。";
        return new HelloResponse(message, now(), count);
    }

    /**
     * 回显接口：把请求体原样返回，供页面的「接口在线调试」演示任意 JSON 的收发
     * @param body 任意 JSON 对象
     * @return 回显结果
     */
    public Map<String, Object> echo(Map<String, Object> body) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("received", null == body ? Map.of() : body);
        out.put("serverTime", now());
        return out;
    }

    private String workspace() {
        try {
            String workspace = settingService.getSystemSetting().getWorkspace();
            return null == workspace ? "-" : workspace;
        } catch (Exception e) {
            // 插件页面不应因为宿主配置读取失败而整体报错，降级展示即可
            log.warn("[{}] 读取工作空间失败：{}", DevelopHelpPlugin.PLUGIN_ID, e.getMessage());
            return "-";
        }
    }

    private String now() {
        return LocalDateTime.now().format(TIME_FORMATTER);
    }

    /**
     * 读取插件 jar 内的元数据。
     *
     * <p>注意不能直接用 {@code getClassLoader().getResourceAsStream("META-INF/jarboot-plugin.properties")}：
     * 所有插件 jar 都在同一个 classpath 上，这个文件名是固定的，很容易读到别的插件的元数据。
     * 这里先定位本类所在的 jar（IDE 里则是 target/classes 目录），再从自己的 jar 里读取。</p>
     */
    private void loadMetadata() {
        try {
            URL location = DevelopHelpPlugin.class.getProtectionDomain().getCodeSource().getLocation();
            if (null == location) {
                log.warn("[{}] 无法定位插件 jar，插件信息使用默认值", DevelopHelpPlugin.PLUGIN_ID);
                return;
            }
            File self = new File(location.toURI());
            if (self.isFile()) {
                // 打包后：jar 文件
                try (JarFile jar = new JarFile(self)) {
                    JarEntry entry = jar.getJarEntry(META_FILE);
                    if (null != entry) {
                        try (Reader reader = new InputStreamReader(jar.getInputStream(entry), StandardCharsets.UTF_8)) {
                            metadata.load(reader);
                        }
                    }
                }
            } else {
                // IDE 调试：target/classes 目录
                File metaFile = new File(self, META_FILE);
                if (metaFile.isFile()) {
                    try (Reader reader = Files.newBufferedReader(metaFile.toPath(), StandardCharsets.UTF_8)) {
                        metadata.load(reader);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[{}] 读取插件元数据失败：{}", DevelopHelpPlugin.PLUGIN_ID, e.getMessage());
        }
    }
}
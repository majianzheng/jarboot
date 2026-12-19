package io.github.majianzheng.jarboot.config;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.io.File;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 被禁用的 server 插件不注册 Spring Bean。
 *
 * <p>插件 jar 通过 <code>-Dloader.path=...,plugins/server</code> 整体进入 classpath，类加载层面无法排除；
 * 这里在 Bean 定义阶段把「来源为禁用 jar」的 Bean 定义移除（接口、Service、监听器、定时任务都不会出现），
 * 效果与卸载一致，只是 jar 文件留在原位，随时可以再启用。</p>
 *
 * <p>禁用标记是 jar 旁的 <code>{jar}.disabled</code> 文件（见 {@code PluginsServiceImpl#setPluginEnabled}）。
 * 本处理器只做文件判断、不依赖数据库：它在容器最早期执行，此时数据源尚未就绪。</p>
 *
 * @author majianzheng
 */
@Slf4j
@Component
public class PluginBeanExcludePostProcessor implements BeanDefinitionRegistryPostProcessor, Ordered {
    /** 与 PluginsServiceImpl.DISABLED_SUFFIX 一致（启动期不依赖 Service，故在此重复声明） */
    static final String DISABLED_SUFFIX = ".disabled";
    private static final String SERVER_DIR = "server";

    @Override
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) throws BeansException {
        Set<String> disabled = disabledServerJars();
        if (disabled.isEmpty()) {
            return;
        }
        ClassLoader classLoader =
                registry instanceof ConfigurableListableBeanFactory ? ((ConfigurableListableBeanFactory) registry).getBeanClassLoader() : null;
        Map<String, String> removed = new LinkedHashMap<>();
        for (String beanName : registry.getBeanDefinitionNames()) {
            AnnotatedBeanDefinition definition;
            try {
                definition = registry.getBeanDefinition(beanName) instanceof AnnotatedBeanDefinition abd ? abd : null;
            } catch (RuntimeException e) {
                continue;
            }
            if (null == definition) {
                continue;
            }
            // @Bean 工厂方法产生的定义：归属是声明方法的配置类；扫描得到的组件：归属就是 Bean 自己的类
            String owner = null != definition.getFactoryMethodMetadata()
                    ? definition.getFactoryMethodMetadata().getDeclaringClassName()
                    : definition.getBeanClassName();
            if (null == owner || owner.isEmpty()) {
                continue;
            }
            Class<?> clazz;
            try {
                clazz = ClassUtils.forName(owner, classLoader);
            } catch (Throwable e) {
                // 类找不到的 Bean 定义交给容器自己报错，这里不做处理
                continue;
            }
            String jar = pluginJarOf(clazz);
            if (null != jar && disabled.contains(jar)) {
                registry.removeBeanDefinition(beanName);
                removed.put(beanName, owner);
            }
        }
        if (!removed.isEmpty()) {
            log.info("[plugin] Disabled server plugin{} skipped, beans removed: {}", disabled.size() > 1 ? "s" : "", removed.keySet());
        }
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        // 无需处理
    }

    /**
     * 必须晚于 ConfigurationClassPostProcessor（它负责解析 @ComponentScan / @Bean 并注册定义），
     * 取最低优先级保证在所有 PriorityOrdered 的注册处理器之后执行
     */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    /** 启动时处于禁用状态的 server 插件 jar 文件名 */
    static Set<String> disabledServerJars() {
        String home = System.getProperty(CommonConst.JARBOOT_HOME);
        if (null == home || home.isEmpty()) {
            home = System.getenv(CommonConst.JARBOOT_HOME);
        }
        if (null == home || home.isEmpty()) {
            return Set.of();
        }
        File dir = new File(new File(home, "plugins"), SERVER_DIR);
        File[] markers = dir.listFiles((d, name) -> name.endsWith(CommonConst.JAR_EXT + DISABLED_SUFFIX));
        if (null == markers || 0 == markers.length) {
            return Set.of();
        }
        return Stream.of(markers)
                .map(File::getName)
                .map(name -> name.substring(0, name.length() - DISABLED_SUFFIX.length()))
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * 类所属的插件 jar 文件名：仅当类的 code source 位于 ${JARBOOT_HOME}/plugins/server/*.jar 时返回
     * @param clazz 类
     * @return jar 文件名，不是 server 插件里的类返回 null
     */
    static String pluginJarOf(Class<?> clazz) {
        try {
            if (null == clazz.getProtectionDomain() || null == clazz.getProtectionDomain().getCodeSource()) {
                return null;
            }
            URL location = clazz.getProtectionDomain().getCodeSource().getLocation();
            if (null == location) {
                return null;
            }
            File jar = toJarFile(location);
            if (null == jar) {
                return null;
            }
            String name = jar.getName();
            if (!name.endsWith(CommonConst.JAR_EXT)) {
                return null;
            }
            File pluginDir = jar.getParentFile();
            if (null == pluginDir || !SERVER_DIR.equals(pluginDir.getName())) {
                return null;
            }
            File pluginsDir = pluginDir.getParentFile();
            if (null == pluginsDir || !"plugins".equals(pluginsDir.getName())) {
                return null;
            }
            return name;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * code source 地址还原为 jar 文件：普通 classpath 是 file: 地址，嵌套 jar 时是 jar:file:...!/ 地址
     * @return jar 文件，无法识别返回 null
     */
    private static File toJarFile(URL location) {
        try {
            if ("file".equalsIgnoreCase(location.getProtocol())) {
                try {
                    return new File(location.toURI());
                } catch (Exception e) {
                    return new File(URLDecoder.decode(location.getPath(), StandardCharsets.UTF_8));
                }
            }
            if ("jar".equalsIgnoreCase(location.getProtocol())) {
                String spec = location.toString();
                int start = spec.indexOf("file:");
                int bang = spec.indexOf('!');
                if (start < 0 || bang <= start) {
                    return null;
                }
                return new File(URLDecoder.decode(spec.substring(start + "file:".length(), bang), StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }
}

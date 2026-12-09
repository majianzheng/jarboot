package io.github.majianzheng.jarboot.dev;

import java.io.File;
import java.lang.instrument.Instrumentation;
import java.util.Arrays;
import java.util.jar.JarFile;

/**
 * 开发期专用：把 ${JARBOOT_HOME}/plugins/server/*.jar 追加到 system classpath。
 * <p>
 * 生产环境由启动脚本通过 {@code -Dloader.path=...,plugins/server}（Spring Boot PropertiesLauncher）
 * 加载 server 插件；IDE 直接运行 mainClass 不会读取 loader.path，插件 Controller 因此不在 classpath 上，
 * 插件页面调用后端接口会 404。本 agent 用 Instrumentation 把插件 jar 追加进 system class loader search，
 * 行为与 loader.path 等价，使 IDE 调试与生产一致。
 * <p>
 * 用法（.vscode/launch.json 已配置）：
 * <pre>
 * -javaagent:${workspaceFolder}/tools/target/jarboot-tools.jar=plugins/server
 * </pre>
 * 参数为相对于 JARBOOT_HOME 的目录（可多个，用 ; 或 , 分隔），为空时默认 plugins/server。
 * 只在调试配置里使用，不进入发布包的启动脚本。
 *
 * @author majianzheng
 */
public class DevClasspathAgent {
    private DevClasspathAgent() {
    }

    public static void premain(String args, Instrumentation inst) {
        append(args, inst);
    }

    /** 支持 attach 时动态追加（运行中的 server 安装新插件后可不重启） */
    public static void agentmain(String args, Instrumentation inst) {
        append(args, inst);
    }

    private static synchronized void append(String args, Instrumentation inst) {
        final String home = System.getProperty("JARBOOT_HOME", System.getenv("JARBOOT_HOME"));
        if (null == home || home.isEmpty()) {
            log("JARBOOT_HOME not set, skip loading plugins");
            return;
        }
        final String dirs = null == args || args.trim().isEmpty() ? "plugins/server" : args;
        for (String dir : dirs.split("[;,]")) {
            final File folder = new File(home, dir.trim());
            if (!folder.isDirectory()) {
                log("plugin dir not found, skip: " + folder.getAbsolutePath());
                continue;
            }
            final File[] jars = folder.listFiles((d, name) -> name.toLowerCase().endsWith(".jar"));
            if (null == jars || 0 == jars.length) {
                log("no plugin jar in " + folder.getAbsolutePath());
                continue;
            }
            Arrays.sort(jars);
            for (File jar : jars) {
                try (JarFile jf = new JarFile(jar)) {
                    inst.appendToSystemClassLoaderSearch(jf);
                    log("plugin added to classpath: " + jar.getName());
                } catch (Exception e) {
                    log("failed to add plugin " + jar.getName() + ": " + e.getMessage());
                }
            }
        }
    }

    private static void log(String msg) {
        System.out.println("[dev-classpath-agent] " + msg);
    }
}

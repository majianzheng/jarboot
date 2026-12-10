package io.github.majianzheng.jarboot.mcp.spi;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.majianzheng.jarboot.api.mcp.McpJson;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 在线诊断命令目录提供者。
 * <p>
 * 从 {@code components/jarboot-core.jar} 中扫描命令实现类上的注解
 * （{@code @Name/@Summary/@Description/@Argument/@Option}）生成结构化目录，
 * 供 MCP 工具 {@code list_commands} / {@code command_help} 暴露给 AI。
 * 数据直接来源于命令定义注解，与 jarboot-core 的实际实现零漂移：
 * core 新增或修改命令后，重启 server（或刷新缓存）即自动生效。
 * <p>
 * server 模块不依赖 jarboot-core（那是注入目标进程的 agent 包），
 * 因此通过反射 + 独立 ClassLoader 读取注解。
 *
 * @author majianzheng
 */
@Component
public class DiagnoseCommandCatalog {
    private static final Logger logger = LoggerFactory.getLogger(DiagnoseCommandCatalog.class);

    /** 命令实现类所在的包 */
    private static final String IMPL_PACKAGE = "io.github.majianzheng.jarboot.core.cmd.impl.";
    /** 需要排除的内部命令（不对外暴露） */
    private static final List<String> EXCLUDED = Arrays.asList(
            "exit", "cancel", "heartbeat", "sessionInvalid", "shutdown", "close", "window", "help");
    /** jar 内内部命令包 */
    private static final String INTERNAL_PACKAGE = "io.github.majianzheng.jarboot.core.cmd.internal.";

    private volatile List<ObjectNode> cache;

    /** 目录条目：name/summary/usage/arguments/options */
    private List<ObjectNode> load() {
        List<ObjectNode> cached = cache;
        if (null != cached) {
            return cached;
        }
        synchronized (this) {
            if (null != cache) {
                return cache;
            }
            List<ObjectNode> list = new ArrayList<>(24);
            final File coreJar = resolveCoreJar();
            if (null == coreJar || !coreJar.exists()) {
                logger.warn("jarboot-core.jar not found, command catalog is empty.");
                cache = list;
                return list;
            }
            try (JarFile jar = new JarFile(coreJar)) {
                List<String> classNames = new ArrayList<>(32);
                var entries = jar.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (!name.endsWith(".class") || name.contains("$")) {
                        continue;
                    }
                    String clsName = name.substring(0, name.length() - ".class".length()).replace('/', '.');
                    if (clsName.startsWith(INTERNAL_PACKAGE) || !clsName.startsWith(IMPL_PACKAGE)) {
                        continue;
                    }
                    classNames.add(clsName);
                }
                // core jar 及其依赖共用一个 loader，保证注解类可解析
                ClassLoader loader = buildLoader(coreJar);
                for (String clsName : classNames) {
                    try {
                        Class<?> cls = loader.loadClass(clsName);
                        ObjectNode node = describe(cls);
                        if (null != node && !EXCLUDED.contains(node.get("name").asText())) {
                            list.add(node);
                        }
                    } catch (Throwable e) {
                        logger.debug("skip command class {}: {}", clsName, e.getMessage());
                    }
                }
                list.sort(Comparator.comparing(n -> n.get("name").asText()));
            } catch (Exception e) {
                logger.error("Scan command catalog failed: {}", e.getMessage(), e);
            }
            cache = list;
            return list;
        }
    }

    /** 定位 components/jarboot-core.jar */
    private File resolveCoreJar() {
        // 优先实时读系统属性（测试可控；SettingUtils.homePath 是类加载时固化的静态值）
        String home = System.getProperty("JARBOOT_HOME");
        if (StringUtils.isEmpty(home)) {
            try {
                home = io.github.majianzheng.jarboot.utils.SettingUtils.getHomePath();
            } catch (Exception e) {
                // 启动早期可能未初始化
            }
        }
        if (StringUtils.isEmpty(home)) {
            home = System.getenv("JARBOOT_HOME");
        }
        if (StringUtils.isEmpty(home)) {
            return null;
        }
        return new File(home, "components/jarboot-core.jar");
    }

    /** 独立 URLClassLoader 读取 core jar 注解，避免污染 server 的 classpath */
    private ClassLoader buildLoader(File coreJar) {
        // 注解类（Name/Summary/...）在 jarboot-api 中，server 自身已依赖，
        // 因此父 loader 用当前类路径 loader，子 loader 只加载 core jar
        return new java.net.URLClassLoader(
                new java.net.URL[]{fileUrl(coreJar)}, DiagnoseCommandCatalog.class.getClassLoader());
    }

    private static java.net.URL fileUrl(File file) {
        try {
            return file.toURI().toURL();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 读取单个命令类的结构化定义 */
    private ObjectNode describe(Class<?> cls) {
        Annotation nameAnn = cls.getAnnotation(nameClass());
        if (null == nameAnn) {
            return null;
        }
        final String name = annoString(nameAnn, "value");
        ObjectNode node = McpJson.emptyObject();
        node.put("name", name);

        Annotation summary = cls.getAnnotation(summaryClass());
        node.put("summary", null == summary ? StringUtils.EMPTY : annoString(summary, "value"));

        Annotation desc = cls.getAnnotation(descriptionClass());
        node.put("description", null == desc ? StringUtils.EMPTY : annoString(desc, "value"));

        ArrayNode args = McpJson.MAPPER.createArrayNode();
        ArrayNode opts = McpJson.MAPPER.createArrayNode();

        // 参数按注解的 index 预排序后写入，usage 行顺序一致
        List<ObjectNode> argList = new ArrayList<>(4);
        List<ObjectNode> optList = new ArrayList<>(8);
        for (Method method : cls.getDeclaredMethods()) {
            Annotation argAnn = method.getAnnotation(argumentClass());
            if (null != argAnn) {
                ObjectNode p = McpJson.emptyObject();
                p.put("argName", annoString(argAnn, "argName"));
                p.put("index", annoInt(argAnn, "index"));
                p.put("required", annoBoolean(argAnn, "required"));
                p.put("description", annoString(method.getAnnotation(descriptionClass()), "value"));
                argList.add(p);
            }
            Annotation optAnn = method.getAnnotation(optionClass());
            if (null != optAnn) {
                ObjectNode p = McpJson.emptyObject();
                String shortName = annoString(optAnn, "shortName");
                String longName = annoString(optAnn, "longName");
                boolean flag = annoBoolean(optAnn, "flag");
                if (!OptionConst.NO_NAME.equals(shortName)) {
                    p.put("short", "-" + shortName);
                }
                if (!OptionConst.NO_NAME.equals(longName)) {
                    p.put("long", "--" + longName);
                }
                p.put("flag", flag);
                p.put("argName", annoString(optAnn, "argName"));
                p.put("required", annoBoolean(optAnn, "required"));
                p.put("description", annoString(method.getAnnotation(descriptionClass()), "value"));
                optList.add(p);
            }
        }
        // usage 行：name 必填参数 <x> 可选参数 [y]，严格按 index 排序
        StringBuilder usage = new StringBuilder(name);
        argList.sort(Comparator.comparingInt(n -> n.get("index").asInt()));
        for (ObjectNode arg : argList) {
            usage.append(' ').append(arg.get("required").asBoolean()
                    ? "<" + arg.get("argName").asText() + ">"
                    : "[" + arg.get("argName").asText() + "]");
        }
        for (ObjectNode opt : optList) {
            if (opt.get("required").asBoolean()) {
                usage.append(' ').append(shortOrLong(
                        opt.path("short").asText("").replaceFirst("^-", ""),
                        opt.path("long").asText("").replaceFirst("^--", "")));
            }
        }
        argList.forEach(args::add);
        optList.forEach(opts::add);
        node.set("arguments", args);
        node.set("options", opts);
        node.put("usage", usage.toString());
        return node;
    }

    private static String shortOrLong(String shortName, String longName) {
        return OptionConst.NO_NAME.equals(shortName)
                ? "--" + longName + " <" + "value>"
                : "-" + shortName + " <value>";
    }

    // ---- 注解类引用：统一走反射，避免 server 编译期依赖 jarboot-core ----
    // 注解本身定义在 jarboot-api（server 已依赖），这里直接用类字面量即可

    private static Class<? extends Annotation> nameClass() {
        return io.github.majianzheng.jarboot.api.cmd.annotation.Name.class;
    }

    private static Class<? extends Annotation> summaryClass() {
        return io.github.majianzheng.jarboot.api.cmd.annotation.Summary.class;
    }

    private static Class<? extends Annotation> descriptionClass() {
        return io.github.majianzheng.jarboot.api.cmd.annotation.Description.class;
    }

    private static Class<? extends Annotation> argumentClass() {
        return io.github.majianzheng.jarboot.api.cmd.annotation.Argument.class;
    }

    private static Class<? extends Annotation> optionClass() {
        return io.github.majianzheng.jarboot.api.cmd.annotation.Option.class;
    }

    /** Option.NO_NAME 常量（避免直接引用导致类初始化顺序问题） */
    private static final class OptionConst {
        static final String NO_NAME = "\u0000";
    }

    private static String annoString(Annotation ann, String method) {
        if (null == ann) {
            return StringUtils.EMPTY;
        }
        return invoke(ann, method, String.class, StringUtils.EMPTY);
    }

    private static int annoInt(Annotation ann, String method) {
        if (null == ann) {
            return 0;
        }
        return invoke(ann, method, int.class, 0);
    }

    private static boolean annoBoolean(Annotation ann, String method) {
        if (null == ann) {
            return false;
        }
        return invoke(ann, method, boolean.class, false);
    }

    @SuppressWarnings("unchecked")
    private static <T> T invoke(Annotation ann, String method, Class<T> type, T def) {
        try {
            Method m = ann.annotationType().getMethod(method);
            Object v = m.invoke(ann);
            return null == v ? def : (T) v;
        } catch (Exception e) {
            return def;
        }
    }

    /** 刷新缓存（core jar 更新后调用） */
    public void refresh() {
        synchronized (this) {
            cache = null;
        }
    }

    /** 全量目录 JSON */
    public String catalogJson() {
        List<ObjectNode> list = load();
        ObjectNode result = McpJson.emptyObject();
        ArrayNode arr = McpJson.MAPPER.createArrayNode();
        list.forEach(arr::add);
        result.set("commands", arr);
        result.put("count", list.size());
        return toJson(result);
    }

    /** 单命令详情 JSON；不存在返回 null */
    public String commandJson(String name) {
        for (ObjectNode node : load()) {
            if (node.get("name").asText().equalsIgnoreCase(name)) {
                return toJson(node);
            }
        }
        return null;
    }

    /** 供 MCP 工具调用：目录 or 单命令详情 */
    public String describe(String name) {
        if (StringUtils.isEmpty(name)) {
            return catalogJson();
        }
        String one = commandJson(name);
        return null == one ? "未找到命令: " + name + "，可用 list_commands 查看全部" : one;
    }

    private static String toJson(Object value) {
        try {
            return McpJson.MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("命令目录序列化失败", e);
        }
    }
}

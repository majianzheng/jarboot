package io.github.majianzheng.jarboot.utils;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;

/**
 * 读取插件jar内的元数据，一次打开读完META-INF/jarboot-plugin.properties、MANIFEST与page目录信息
 * @author majianzheng
 */
public final class PluginMetaReader {
    private static final Logger logger = LoggerFactory.getLogger(PluginMetaReader.class);
    private static final String META_ENTRY = "META-INF/jarboot-plugin.properties";
    /** 插件页面入口：普通脚本，由控制台运行期直接加载并渲染（不使用 iframe，也不打进控制台包） */
    private static final String PAGE_ENTRY = "page/index.js";
    /** 移动端页面入口：插件 jar 内 page/mobile/index.js（独立 Vue/Vant 包，由移动端控制台宿主加载） */
    private static final String MOBILE_PAGE_ENTRY = "page/mobile/index.js";
    /** 插件 jar 内的静态资源目录：index.js/index.css（页面）、icon.svg（菜单图标）、i18n/（多语言） */
    private static final String PAGE_PREFIX = "page/";
    private static final int MAX_VERSION_LEN = 64;
    private static final int MAX_AUTHOR_LEN = 128;
    private static final int MAX_DESCRIPTION_LEN = 1024;
    private static final int MAX_ERROR_LEN = 512;

    private PluginMetaReader() {
    }

    /**
     * 读取jar内的插件元数据
     * @param jarFile 插件jar文件
     * @return 元数据，jar损坏时各字段为空并带有metaError
     */
    public static PluginMetaData read(File jarFile) {
        PluginMetaData data = new PluginMetaData();
        try (JarFile jar = new JarFile(jarFile)) {
            Manifest manifest = jar.getManifest();
            Properties properties = new Properties();
            ZipEntry metaEntry = jar.getEntry(META_ENTRY);
            if (null != metaEntry) {
                try (Reader reader = new InputStreamReader(jar.getInputStream(metaEntry), StandardCharsets.UTF_8)) {
                    properties.load(reader);
                }
            }
            data.setVersion(truncate(firstNotEmpty(properties.getProperty("version"),
                    manifestValue(manifest, "Implementation-Version"),
                    manifestValue(manifest, "Bundle-Version")), MAX_VERSION_LEN));
            data.setAuthor(truncate(firstNotEmpty(properties.getProperty("author"),
                    manifestValue(manifest, "Implementation-Vendor"),
                    manifestValue(manifest, "Implementation-Vendor-Id")), MAX_AUTHOR_LEN));
            data.setDescription(truncate(firstNotEmpty(properties.getProperty("description"),
                    manifestValue(manifest, "Jarboot-Plugin-Description")), MAX_DESCRIPTION_LEN));
            // 插件界面随插件 jar 发布：hasPage = jar 内存在 page/index.js（页面脚本），解包到 fe/{dir} 后由控制台运行期加载
            data.setHasPage(null != jar.getEntry(PAGE_ENTRY));
            data.setHasMobilePage(null != jar.getEntry(MOBILE_PAGE_ENTRY));
            data.setPageFiles(countPageFiles(jar));
            data.setMenu(readMenuDeclaration(properties));
        } catch (Exception e) {
            logger.warn("Read plugin meta failed, jar: " + jarFile.getAbsolutePath(), e);
        data.setHasPage(false);
        data.setHasMobilePage(false);
        data.setPageFiles(0);
            data.setMetaError(truncate(e.getMessage(), MAX_ERROR_LEN));
        }
        return data;
    }

    /**
     * 插件名，jar文件名去掉.jar后缀，保留-plugin这样的后缀
     * @param fileName jar文件名
     * @return 插件名
     */
    public static String nameOf(String fileName) {
        if (null == fileName) {
            return "";
        }
        if (fileName.length() > CommonConst.JAR_EXT.length() && fileName.endsWith(CommonConst.JAR_EXT)) {
            return fileName.substring(0, fileName.length() - CommonConst.JAR_EXT.length());
        }
        return fileName;
    }

    private static int countPageFiles(JarFile jar) {
        int count = 0;
        Enumeration<JarEntry> entries = jar.entries();
        while (entries.hasMoreElements()) {
            JarEntry entry = entries.nextElement();
            if (!entry.isDirectory() && entry.getName().startsWith(PAGE_PREFIX)) {
                count++;
            }
        }
        return count;
    }

    /** 菜单/模块标识只允许大写字母、数字、下划线，防止任意字符串进入菜单系统 */
    private static final Pattern MENU_KEY = Pattern.compile("^[A-Z][A-Z0-9_]{0,31}$");
    /** 图标名：字母开头，允许大小写、数字、连字符、下划线（兼容 icon-xxx 与 HomeFilled 两种） */
    private static final Pattern ICON_KEY = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{0,31}$");
    private static final int MAX_MENU_JSON_LEN = 512;

    /**
     * 读取菜单注册声明并规范化为 JSON。
     * <p>支持的属性：
     * <ul>
     *   <li>{@code menu.parent=TOOLS}：注册为某主菜单的子菜单</li>
     *   <li>{@code menu.new=MY_MENU}：新建主菜单（可配合 {@code menu.icon}、{@code menu.order}）</li>
     *   <li>{@code menu.title}：新建主菜单时的显示名（缺省用插件展示名）</li>
     *   <li>{@code menu.keepAlive}：为 true 时页面被控制台 keep-alive 缓存</li>
     * </ul>
     * 二者互斥，同时给出时以 {@code menu.parent} 优先；都不合法时返回 null（不进菜单）。
     * @param properties 插件属性
     * @return 规范化后的 JSON，或 null
     */
    private static String readMenuDeclaration(Properties properties) {
        final String parent = trimToNull(properties.getProperty("menu.parent"));
        final String isNew = trimToNull(properties.getProperty("menu.new"));
        final Map<String, Object> menu = new LinkedHashMap<>(8);
        if (null != parent) {
            if (!MENU_KEY.matcher(parent).matches()) {
                logger.warn("Plugin menu.parent is invalid, ignore: {}", parent);
                return null;
            }
            menu.put("parent", parent);
        } else if (null != isNew) {
            if (!MENU_KEY.matcher(isNew).matches()) {
                logger.warn("Plugin menu.new is invalid, ignore: {}", isNew);
                return null;
            }
            menu.put("new", isNew);
            final String title = trimToNull(properties.getProperty("menu.title"));
            if (null != title) {
                menu.put("title", truncate(title, 64));
            }
        } else {
            // 未声明菜单：仅在插件管理页可见
            return null;
        }
        final String icon = trimToNull(properties.getProperty("menu.icon"));
        if (null != icon && ICON_KEY.matcher(icon).matches()) {
            menu.put("icon", icon);
        }
        final String order = trimToNull(properties.getProperty("menu.order"));
        if (null != order) {
            try {
                menu.put("order", Integer.parseInt(order));
            } catch (NumberFormatException ignored) {
                // 非法排序值忽略，走默认顺序
            }
        }
        // menu.keepAlive=true：页面被控制台 keep-alive 缓存（切走再回来不丢状态，如 AI 对话页）
        if (Boolean.parseBoolean(trimToNull(properties.getProperty("menu.keepAlive")))) {
            menu.put("keepAlive", true);
        }
        try {
            final String json = JsonUtils.toJsonString(menu);
            return null == json ? null : truncate(json, MAX_MENU_JSON_LEN);
        } catch (Exception e) {
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (null == value) {
            return null;
        }
        final String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String manifestValue(Manifest manifest, String key) {
        if (null == manifest) {
            return null;
        }
        Attributes attributes = manifest.getMainAttributes();
        return null == attributes ? null : attributes.getValue(key);
    }

    private static String firstNotEmpty(String... values) {
        for (String value : values) {
            if (null != value && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String truncate(String value, int maxLength) {
        if (null == value) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    /**
     * 插件jar内读出的元数据
     */
    public static class PluginMetaData {
        private String version;
        private String author;
        private String description;
        private boolean hasPage;
        private boolean hasMobilePage;
        private int pageFiles;
        private String metaError;
        /** 菜单注册声明 JSON，null 表示不进菜单 */
        private String menu;

        public String getMenu() {
            return menu;
        }

        public void setMenu(String menu) {
            this.menu = menu;
        }

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }

        public String getAuthor() {
            return author;
        }

        public void setAuthor(String author) {
            this.author = author;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public boolean isHasPage() {
            return hasPage;
        }

        public boolean isHasMobilePage() {
            return hasMobilePage;
        }

        public void setHasMobilePage(boolean hasMobilePage) {
            this.hasMobilePage = hasMobilePage;
        }

        public void setHasPage(boolean hasPage) {
            this.hasPage = hasPage;
        }

        public int getPageFiles() {
            return pageFiles;
        }

        public void setPageFiles(int pageFiles) {
            this.pageFiles = pageFiles;
        }

        public String getMetaError() {
            return metaError;
        }

        public void setMetaError(String metaError) {
            this.metaError = metaError;
        }
    }
}

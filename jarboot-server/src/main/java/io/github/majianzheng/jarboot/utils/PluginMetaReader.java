package io.github.majianzheng.jarboot.utils;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.Properties;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;

/**
 * 读取插件jar内的元数据，一次打开读完META-INF/jarboot-plugin.properties、MANIFEST与page目录信息
 * @author majianzheng
 */
public final class PluginMetaReader {
    private static final Logger logger = LoggerFactory.getLogger(PluginMetaReader.class);
    private static final String META_ENTRY = "META-INF/jarboot-plugin.properties";
    private static final String PAGE_ENTRY = "page/index.html";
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
            data.setHasPage(null != jar.getEntry(PAGE_ENTRY));
            data.setPageFiles(countPageFiles(jar));
        } catch (Exception e) {
            logger.warn("Read plugin meta failed, jar: " + jarFile.getAbsolutePath(), e);
            data.setHasPage(false);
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
        private int pageFiles;
        private String metaError;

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
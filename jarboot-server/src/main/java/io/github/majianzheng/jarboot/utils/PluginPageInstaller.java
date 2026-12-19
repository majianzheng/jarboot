package io.github.majianzheng.jarboot.utils;

import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

/**
 * 把插件 jar 内 page/ 目录的前端资源解包到 ${JARBOOT_HOME}/fe/{dir}/，由静态资源处理器直接对外提供。
 * 目录是 jar 的派生副本：允许人工改动，同步时只覆盖 jar 内存在的同名文件，不删除多余文件。
 * @author majianzheng
 */
@Component
public class PluginPageInstaller {
    private static final Logger logger = LoggerFactory.getLogger(PluginPageInstaller.class);
    private static final String FE_DIR = "fe";
    private static final String PAGE_PREFIX = "page/";
    /** 插件前端目录的标记文件；对外公开，供缓存策略判断某个目录是否为插件页面 */
    public static final String MARKER_FILE = ".jarboot-plugin";
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final long MAX_TOTAL_BYTES = 100L * 1024 * 1024;
    private static final int MAX_FILES = 2000;
    private static final Pattern DIR_PATTERN = Pattern.compile("[A-Za-z0-9._-]{1,128}");
    /** 与控制台、接口文档、静态资源同名的目录不允许插件占用 */
    // "m" 为移动端控制台目录（/jarboot/m/），禁止插件占用
    private static final Set<String> RESERVED_DIRS = new HashSet<>(Arrays.asList("jarboot", "api-doc", "api", "assets", "public", "m"));

    @Value("${JARBOOT_HOME:}")
    private String jarbootHome;

    /**
     * 同步结果
     */
    public static class Result {
        private boolean ok;
        private boolean skipped;
        private String dir;
        private String pageHash;
        private int fileCount;
        private String error;

        public boolean isOk() {
            return ok;
        }

        public void setOk(boolean ok) {
            this.ok = ok;
        }

        public boolean isSkipped() {
            return skipped;
        }

        public void setSkipped(boolean skipped) {
            this.skipped = skipped;
        }

        public String getDir() {
            return dir;
        }

        public void setDir(String dir) {
            this.dir = dir;
        }

        public String getPageHash() {
            return pageHash;
        }

        public void setPageHash(String pageHash) {
            this.pageHash = pageHash;
        }

        public int getFileCount() {
            return fileCount;
        }

        public void setFileCount(int fileCount) {
            this.fileCount = fileCount;
        }

        public String getError() {
            return error;
        }

        public void setError(String error) {
            this.error = error;
        }
    }

    /**
     * 校验并返回可用的插件前端目录名
     * @param dir 目录名
     * @return 是否可用
     */
    public boolean isValidDir(String dir) {
        if (null == dir || !DIR_PATTERN.matcher(dir).matches()) {
            return false;
        }
        return !RESERVED_DIRS.contains(dir.toLowerCase(Locale.ROOT));
    }

    /**
     * 计算 jar 内 page/ 资源的内容指纹，只读中央目录，不解压
     * @param jarFile jar 文件
     * @return 指纹，失败返回 null
     */
    public String hashOf(File jarFile) {
        try (JarFile jar = new JarFile(jarFile)) {
            List<String> items = new ArrayList<>();
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().startsWith(PAGE_PREFIX)) {
                    continue;
                }
                items.add(entry.getName() + '|' + entry.getSize() + '|' + entry.getCrc());
            }
            Collections.sort(items);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String item : items) {
                digest.update(item.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) '\n');
            }
            return toHex(digest.digest());
        } catch (Exception e) {
            logger.warn("Compute plugin page hash failed, jar: " + jarFile.getName(), e);
            return null;
        }
    }

    /**
     * 同步插件前端资源到 fe/{dir}
     * @param type 插件类型
     * @param fileName jar 文件名
     * @param dir 目标目录名
     * @param jarFile jar 文件
     * @param previousHash 上次同步的指纹，一致时跳过
     * @return 同步结果
     */
    public Result sync(String type, String fileName, String dir, File jarFile, String previousHash) {
        Result result = new Result();
        result.setDir(dir);
        if (!isValidDir(dir)) {
            result.setError("非法的插件前端目录名: " + dir);
            return result;
        }
        String hash = hashOf(jarFile);
        result.setPageHash(hash);
        File feRoot = getFeRoot();
        File target = new File(feRoot, dir);
        if (null != hash && hash.equals(previousHash) && target.isDirectory()) {
            result.setOk(true);
            result.setSkipped(true);
            return result;
        }
        try {
            FileUtils.forceMkdir(feRoot);
            FileUtils.forceMkdir(target);
        } catch (IOException e) {
            result.setError("创建插件前端目录失败: " + e.getMessage());
            return result;
        }
        Path targetRoot = canonical(target);
        long total = 0L;
        int count = 0;
        try (JarFile jar = new JarFile(jarFile)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String entryName = entry.getName();
                if (entry.isDirectory() || !entryName.startsWith(PAGE_PREFIX)) {
                    continue;
                }
                String relative = entryName.substring(PAGE_PREFIX.length());
                if (!isSafeRelative(relative)) {
                    result.setError("非法的插件页面资源路径: " + entryName);
                    return result;
                }
                if (entry.getSize() > MAX_FILE_BYTES) {
                    result.setError("插件页面资源超出单文件上限: " + entryName);
                    return result;
                }
                total += Math.max(entry.getSize(), 0L);
                if (total > MAX_TOTAL_BYTES) {
                    result.setError("插件页面资源超出总大小上限");
                    return result;
                }
                if (++count > MAX_FILES) {
                    result.setError("插件页面资源文件数量超出上限");
                    return result;
                }
                File dst = new File(target, relative);
                if (!canonical(dst).startsWith(targetRoot)) {
                    result.setError("非法的插件页面资源路径: " + entryName);
                    return result;
                }
                writeEntry(jar, entry, dst);
            }
            if (count == 0) {
                result.setError("插件 jar 内没有 page/ 资源");
                return result;
            }
            writeMarker(target, type, fileName);
            result.setOk(true);
            result.setFileCount(count);
            return result;
        } catch (Exception e) {
            logger.warn("Install plugin page failed, jar: " + fileName, e);
            result.setError(e.getMessage());
            return result;
        }
    }

    /**
     * 删除插件前端目录，卸载插件时调用
     * @param dir 目录名
     */
    public void removeDirectory(String dir) {
        if (!isValidDir(dir)) {
            return;
        }
        File target = new File(getFeRoot(), dir);
        if (!target.exists()) {
            return;
        }
        Path root = canonical(getFeRoot());
        if (!canonical(target).startsWith(root)) {
            return;
        }
        try {
            FileUtils.forceDelete(target);
        } catch (IOException e) {
            logger.warn("Remove plugin fe dir failed: " + dir, e);
        }
    }

    /**
     * 清理没有对应插件的孤儿目录，只删带标记的目录，用户自己建的目录不动
     * @param expected 当前插件占用的目录名
     */
    public void cleanup(Set<String> expected) {
        File feRoot = getFeRoot();
        if (!feRoot.isDirectory()) {
            return;
        }
        File[] children = feRoot.listFiles(File::isDirectory);
        if (null == children) {
            return;
        }
        for (File child : children) {
            String name = child.getName();
            if (name.startsWith(".") || RESERVED_DIRS.contains(name.toLowerCase(Locale.ROOT)) || expected.contains(name)) {
                continue;
            }
            if (!new File(child, MARKER_FILE).isFile()) {
                continue;
            }
            try {
                FileUtils.forceDelete(child);
                logger.info("Remove orphan plugin fe dir: {}", name);
            } catch (IOException e) {
                logger.warn("Remove orphan plugin fe dir failed: " + name, e);
            }
        }
    }

    private void writeEntry(JarFile jar, JarEntry entry, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (null != parent) {
            FileUtils.forceMkdir(parent);
        }
        Path tmp = Files.createTempFile(parent.toPath(), ".jbt-", ".tmp");
        try {
            try (InputStream is = jar.getInputStream(entry); OutputStream os = Files.newOutputStream(tmp)) {
                byte[] buffer = new byte[8192];
                int size;
                while ((size = is.read(buffer)) != -1) {
                    os.write(buffer, 0, size);
                }
            }
            Files.move(tmp, dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void writeMarker(File target, String type, String fileName) throws IOException {
        String content = "type=" + type + System.lineSeparator() + "file=" + fileName + System.lineSeparator();
        FileUtils.writeStringToFile(new File(target, MARKER_FILE), content, StandardCharsets.UTF_8, false);
    }

    private boolean isSafeRelative(String relative) {
        if (null == relative || relative.isEmpty() || relative.indexOf('\0') >= 0 || relative.indexOf('\\') >= 0) {
            return false;
        }
        if (relative.startsWith("/") || relative.contains(":")) {
            return false;
        }
        return !Arrays.asList(relative.split("/")).contains("..");
    }

    private Path canonical(File file) {
        try {
            return file.getCanonicalFile().toPath();
        } catch (IOException e) {
            return file.getAbsoluteFile().toPath();
        }
    }

    private String toHex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            builder.append(Character.forDigit((b >> 4) & 0xF, 16));
            builder.append(Character.forDigit(b & 0xF, 16));
        }
        return builder.toString();
    }

    private File getFeRoot() {
        return FileUtils.getFile(this.jarbootHome, FE_DIR);
    }
}

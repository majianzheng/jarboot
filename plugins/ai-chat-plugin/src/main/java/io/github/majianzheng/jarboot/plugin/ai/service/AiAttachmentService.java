package io.github.majianzheng.jarboot.plugin.ai.service;

import io.github.majianzheng.jarboot.plugin.ai.model.AiAttachment;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 附件存储服务：保存到 {@code ${JARBOOT_HOME}/data/ai-chat/uploads/}。
 *
 * <p>图片走视觉模型（base64 data URL）；文本类文件解析为纯文本注入
 * {@code <document_content>}；其它格式只把文件名/大小/类型告知模型。</p>
 *
 * @author majianzheng
 */
@Service
public class AiAttachmentService {
    private static final Logger log = LoggerFactory.getLogger(AiAttachmentService.class);
    private static final String DIR = "uploads";
    /** 单文件上限 20MB */
    private static final long MAX_BYTES = 20L * 1024 * 1024;
    /** 文本提取上限（字符） */
    private static final int MAX_TEXT_CHARS = 30000;
    /** 可直接按文本解析的扩展名 */
    private static final Set<String> TEXT_EXT = new HashSet<>(Arrays.asList(
            "txt", "md", "markdown", "csv", "tsv", "json", "log", "xml", "yml", "yaml",
            "properties", "java", "js", "ts", "tsx", "jsx", "py", "sql", "sh", "bat",
            "ps1", "ini", "cfg", "conf", "html", "htm", "rst", "go", "rs", "c", "cpp",
            "h", "hpp", "gradle", "toml", "svg", "vue"));

    @Value("${JARBOOT_HOME:}")
    private String jarbootHome;

    /**
     * 保存上传文件。
     * @param in 输入流
     * @param name 原始文件名
     * @param mime MIME
     * @return 附件元数据
     * @throws IOException 保存失败
     */
    public AiAttachment save(InputStream in, String name, String mime) throws IOException {
        String id = "f_" + Long.toString(System.currentTimeMillis(), 36)
                + "_" + Long.toString((long) (Math.random() * 0xffffff), 36);
        File dir = getDir();
        FileUtils.forceMkdir(dir);
        File file = new File(dir, id + "_" + sanitizeFileName(name));
        FileUtils.copyInputStreamToFile(in, file);
        if (file.length() > MAX_BYTES) {
            FileUtils.deleteQuietly(file);
            throw new IOException("文件超过 20MB 上限");
        }
        AiAttachment a = new AiAttachment();
        a.setId(id);
        a.setName(null == name ? "file" : name);
        a.setMime(null == mime ? "" : mime);
        a.setSize(file.length());
        a.setKind(kindOf(a.getName(), a.getMime()));
        return a;
    }

    /**
     * 按 id 查找文件。
     * @param id 附件 id
     * @return 文件；不存在返回 null
     */
    public File load(String id) {
        if (null == id || id.isBlank() || id.contains("..") || id.contains("/") || id.contains("\\")) {
            return null;
        }
        File dir = getDir();
        File[] files = dir.isDirectory() ? dir.listFiles((d, n) -> n.startsWith(id + "_")) : null;
        return null != files && files.length > 0 ? files[0] : null;
    }

    /**
     * 删除附件。
     * @param id 附件 id
     * @return 是否成功
     */
    public boolean delete(String id) {
        File f = load(id);
        return null != f && f.delete();
    }

    /**
     * 提取文本（仅文本类文件）。
     * @param file 文件
     * @param name 文件名
     * @return 文本；不可解析返回 null
     */
    public String extractText(File file, String name) {
        if (null == file || !file.isFile()) {
            return null;
        }
        String ext = extOf(name);
        if (!TEXT_EXT.contains(ext)) {
            return null;
        }
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            if (isBinary(bytes)) {
                return null;
            }
            String text = new String(bytes, StandardCharsets.UTF_8);
            return text.length() > MAX_TEXT_CHARS
                    ? text.substring(0, MAX_TEXT_CHARS) + "\n…（文件过长，已截断）" : text;
        } catch (Exception e) {
            log.warn("读取附件文本失败: {}", name, e);
            return null;
        }
    }

    /**
     * 附件类别：image / document / other。
     * @param name 文件名
     * @param mime MIME
     * @return 类别
     */
    public static String kindOf(String name, String mime) {
        String m = null == mime ? "" : mime.toLowerCase(Locale.ROOT);
        if (m.startsWith("image/")) {
            return "image";
        }
        String ext = extOf(name);
        if ("png".equals(ext) || "jpg".equals(ext) || "jpeg".equals(ext) || "gif".equals(ext)
                || "webp".equals(ext) || "bmp".equals(ext)) {
            return "image";
        }
        return TEXT_EXT.contains(ext) ? "document" : "other";
    }

    private File getDir() {
        return FileUtils.getFile(jarbootHome, "data", "ai-chat", DIR);
    }

    private static String extOf(String name) {
        if (null == name) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String sanitizeFileName(String name) {
        String n = null == name ? "file" : name.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
        return n.isEmpty() ? "file" : n;
    }

    private static boolean isBinary(byte[] bytes) {
        int len = Math.min(bytes.length, 8192);
        for (int i = 0; i < len; i++) {
            if (bytes[i] == 0) {
                return true;
            }
        }
        return false;
    }
}

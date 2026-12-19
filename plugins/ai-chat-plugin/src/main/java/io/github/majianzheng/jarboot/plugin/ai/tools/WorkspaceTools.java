package io.github.majianzheng.jarboot.plugin.ai.tools;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 工作空间检索工具：列目录/文件、读取文件内容、全局文本检索。
 *
 * <p>所有路径都被限制在 Jarboot 工作空间根目录内，防止越权访问；
 * 默认跳过 {@code .git}、{@code node_modules} 等无关目录，并跳过二进制文件。</p>
 *
 * @author majianzheng
 */
public class WorkspaceTools {
    /** 单文件读取上限（字符） */
    private static final int MAX_READ_CHARS = 20000;
    /** 检索文件大小上限（字节） */
    private static final long MAX_SEARCH_FILE_BYTES = 10L * 1024 * 1024;
    /** 输出上限（字符） */
    private static final int MAX_OUTPUT_CHARS = 24000;

    private final File root;

    public WorkspaceTools(File root) {
        this.root = canonical(root);
    }

    public File getRoot() {
        return root;
    }

    /**
     * 列出目录/文件。
     *
     * @param path     相对路径（空为根目录）
     * @param recursive 是否递归
     * @param maxDepth 最大深度（递归时生效）
     * @param maxEntries 最多条目
     * @return 列表文本
     */
    public String listFiles(String path, boolean recursive, int maxDepth, int maxEntries) {
        File dir = resolve(path);
        if (null == dir) {
            return "路径不存在: " + path;
        }
        if (!dir.isDirectory()) {
            return "不是目录: " + path;
        }
        int limit = maxEntries <= 0 ? 200 : Math.min(maxEntries, 1000);
        int depth = maxDepth <= 0 ? 3 : Math.min(maxDepth, 10);
        StringBuilder sb = new StringBuilder();
        sb.append("目录：").append(rel(dir)).append('\n');
        int[] count = {0};
        try {
            if (recursive) {
                walk(dir, 1, depth, limit, sb, count);
            } else {
                File[] children = dir.listFiles();
                if (null == children || 0 == children.length) {
                    sb.append("（空目录）");
                    return sb.toString();
                }
                java.util.Arrays.sort(children);
                for (File f : children) {
                    if (count[0] >= limit) {
                        sb.append("…（已达 ").append(limit).append(" 条上限）\n");
                        break;
                    }
                    appendEntry(sb, f);
                    count[0]++;
                }
            }
        } catch (IOException e) {
            return "遍历失败: " + e.getMessage();
        }
        sb.append("共 ").append(count[0]).append(" 项");
        return truncate(sb.toString());
    }

    private void walk(File dir, int cur, int maxDepth, int limit, StringBuilder sb, int[] count) throws IOException {
        File[] children = dir.listFiles();
        if (null == children) {
            return;
        }
        java.util.Arrays.sort(children);
        for (File f : children) {
            if (count[0] >= limit) {
                sb.append("…（已达 ").append(limit).append(" 条上限）\n");
                return;
            }
            if (skip(f)) {
                continue;
            }
            appendEntry(sb, f);
            count[0]++;
            if (f.isDirectory() && cur < maxDepth) {
                walk(f, cur + 1, maxDepth, limit, sb, count);
            }
        }
    }

    private void appendEntry(StringBuilder sb, File f) {
        sb.append(f.isDirectory() ? "[DIR]  " : "[FILE] ");
        sb.append(rel(f));
        if (f.isFile()) {
            sb.append("  (").append(human(f.length())).append(')');
        }
        sb.append('\n');
    }

    /**
     * 读取文件内容。
     *
     * @param path    相对路径
     * @param maxChars 最多字符
     * @return 文件内容
     */
    public String readFile(String path, int maxChars) {
        File file = resolve(path);
        if (null == file) {
            return "文件不存在: " + path;
        }
        if (!file.isFile()) {
            return "不是文件: " + path;
        }
        int limit = maxChars <= 0 ? MAX_READ_CHARS : Math.min(maxChars, MAX_READ_CHARS);
        try {
            if (file.length() > MAX_SEARCH_FILE_BYTES) {
                return "文件过大（" + human(file.length()) + "），拒绝读取";
            }
            byte[] bytes = Files.readAllBytes(file.toPath());
            if (isBinary(bytes)) {
                return "二进制文件，无法按文本读取: " + path;
            }
            String content = new String(bytes, StandardCharsets.UTF_8);
            if (content.length() > limit) {
                content = content.substring(0, limit)
                        + "\n\n【…文件共 " + content.length() + " 字符，已截断，仅显示前 " + limit + " 字符…】";
            }
            return "文件：" + rel(file) + "\n" + content;
        } catch (IOException e) {
            return "读取失败: " + e.getMessage();
        }
    }

    /**
     * 全局文本检索。
     *
     * @param pattern      关键词或正则
     * @param path         起始目录（空为根目录）
     * @param caseSensitive 是否区分大小写
     * @param maxResults   最多结果数
     * @return 检索结果
     */
    public String searchText(String pattern, String path, boolean caseSensitive, int maxResults) {
        if (null == pattern || pattern.isBlank()) {
            return "pattern is required";
        }
        File dir = resolve(path);
        if (null == dir) {
            return "路径不存在: " + path;
        }
        if (!dir.isDirectory()) {
            dir = dir.getParentFile();
        }
        int limit = maxResults <= 0 ? 100 : Math.min(maxResults, 500);
        Pattern regex;
        try {
            regex = Pattern.compile(Pattern.quote(pattern),
                    caseSensitive ? 0 : Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            return "正则错误: " + e.getMessage();
        }
        List<String> hits = new ArrayList<>();
        try {
            searchWalk(dir, regex, limit, hits);
        } catch (IOException e) {
            return "检索失败: " + e.getMessage();
        }
        if (hits.isEmpty()) {
            return "未找到匹配内容: " + pattern;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("检索「").append(pattern).append("」共 ").append(hits.size()).append(" 条：\n");
        for (String h : hits) {
            sb.append(h).append('\n');
        }
        return truncate(sb.toString());
    }

    private void searchWalk(File dir, Pattern regex, int limit, List<String> hits) throws IOException {
        if (hits.size() >= limit) {
            return;
        }
        File[] children = dir.listFiles();
        if (null == children) {
            return;
        }
        java.util.Arrays.sort(children);
        for (File f : children) {
            if (hits.size() >= limit) {
                return;
            }
            if (skip(f)) {
                continue;
            }
            if (f.isDirectory()) {
                searchWalk(f, regex, limit, hits);
                continue;
            }
            if (!f.isFile() || f.length() > MAX_SEARCH_FILE_BYTES || f.length() == 0) {
                continue;
            }
            try {
                byte[] bytes = Files.readAllBytes(f.toPath());
                if (isBinary(bytes)) {
                    continue;
                }
                String content = new String(bytes, StandardCharsets.UTF_8);
                String[] lines = content.split("\n", -1);
                for (int i = 0; i < lines.length && hits.size() < limit; i++) {
                    Matcher m = regex.matcher(lines[i]);
                    if (m.find()) {
                        String line = lines[i].trim();
                        if (line.length() > 200) {
                            line = line.substring(0, 200) + "…";
                        }
                        hits.add(rel(f) + ":" + (i + 1) + ": " + line);
                    }
                }
            } catch (IOException ignore) {
                // 单文件读取失败不影响整体检索
            }
        }
    }

    // ==================== 内部 ====================

    /** 解析相对路径并确保在工作空间内 */
    private File resolve(String path) {
        String p = null == path ? "" : path.trim();
        File f;
        if (p.isEmpty() || ".".equals(p)) {
            f = root;
        } else {
            f = new File(root, p.replace('\\', '/'));
        }
        File c = canonical(f);
        if (null == c || !c.toPath().startsWith(root.toPath())) {
            return null;
        }
        return c;
    }

    private static File canonical(File f) {
        try {
            return f.getCanonicalFile();
        } catch (IOException e) {
            return f.getAbsoluteFile();
        }
    }

    private static boolean skip(File f) {
        String n = f.getName();
        return ".git".equals(n) || "node_modules".equals(n) || ".idea".equals(n);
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

    private String rel(File f) {
        String r = root.toPath().relativize(f.toPath()).toString().replace('\\', '/');
        return r.isEmpty() ? "." : r;
    }

    private static String human(long n) {
        if (n >= 1024L * 1024 * 1024) {
            return String.format(Locale.ROOT, "%.2f GB", n / 1073741824.0);
        }
        if (n >= 1024L * 1024) {
            return String.format(Locale.ROOT, "%.2f MB", n / 1048576.0);
        }
        if (n >= 1024L) {
            return String.format(Locale.ROOT, "%.2f KB", n / 1024.0);
        }
        return n + " B";
    }

    private static String truncate(String s) {
        return s.length() > MAX_OUTPUT_CHARS ? s.substring(0, MAX_OUTPUT_CHARS) + "\n…（输出过长，已截断）" : s;
    }
}

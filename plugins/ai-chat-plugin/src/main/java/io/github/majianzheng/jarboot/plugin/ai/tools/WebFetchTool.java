package io.github.majianzheng.jarboot.plugin.ai.tools;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 网页抓取工具：抓取指定 URL 的正文，去除脚本/样式/标签后返回纯文本。
 *
 * <p>配合联网搜索使用：搜索只返回标题与摘要，需要详细内容时用它读取原文。
 * 仅支持 http/https，禁止访问内网回环与链路本地地址，避免被模型诱导访问宿主自身接口。
 * 仅使用 JDK 内置 HttpURLConnection，无第三方依赖。</p>
 *
 * @author majianzheng
 */
public final class WebFetchTool {
    /** 正文最多返回的字符数（约 12k tokens） */
    private static final int MAX_CHARS = 24000;
    /** 最多读取的原始字节数，防止超大页面占满内存 */
    private static final long MAX_BYTES = 4L * 1024 * 1024;
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";
    private static final Pattern CHARSET = Pattern.compile("(?i)charset=[\"']?([A-Za-z0-9_-]+)");

    private WebFetchTool() {
    }

    /**
     * 抓取网页正文。
     *
     * @param rawUrl 地址
     * @return 标题 + 正文纯文本
     * @throws Exception 地址非法、网络失败等
     */
    public static String fetch(String rawUrl) throws Exception {
        if (null == rawUrl || rawUrl.isBlank()) {
            throw new IllegalArgumentException("url is required");
        }
        URL url = new URL(rawUrl.trim());
        String protocol = url.getProtocol();
        if (!"http".equalsIgnoreCase(protocol) && !"https".equalsIgnoreCase(protocol)) {
            throw new IllegalArgumentException("仅支持 http/https 地址");
        }
        String host = url.getHost();
        if (null == host || host.isEmpty()) {
            throw new IllegalArgumentException("地址缺少主机名");
        }
        if (isBlockedHost(host)) {
            throw new IllegalArgumentException("出于安全限制，不能抓取本机或内网地址");
        }
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("User-Agent", UA);
        conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/json;text/*;q=0.9,*/*;q=0.8");
        conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new RuntimeException("网页返回 HTTP " + code);
            }
            String type = conn.getContentType();
            // 非文本类资源（图片、压缩包等）没有可读内容
            if (null != type && !type.startsWith("text/")
                    && !type.contains("json") && !type.contains("xml") && !type.contains("javascript")) {
                throw new RuntimeException("目标不是文本内容: " + type);
            }
            byte[] body = readLimited(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            Charset cs = resolveCharset(type, body);
            String html = new String(body, cs);
            return extract(html, url.toString());
        } finally {
            conn.disconnect();
        }
    }

    /**
     * 是否为本机/内网/链路本地地址。
     * <p>模型可能被网页内容诱导去请求宿主自身或内网服务（SSRF），这些地址一律拒绝。
     * 域名会解析后判断，因此 {@code localhost}、解析到 127.0.0.1 的域名同样会被拦截。</p>
     * @param host 主机名或 IP
     * @return 是否禁止访问
     */
    static boolean isBlockedHost(String host) {
        String h = host.toLowerCase();
        if ("localhost".equals(h) || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal")) {
            return true;
        }
        try {
            for (java.net.InetAddress addr : java.net.InetAddress.getAllByName(host)) {
                if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress() || addr.isMulticastAddress()) {
                    return true;
                }
                // IPv6 唯一本地地址 fc00::/7
                byte[] b = addr.getAddress();
                if (b.length == 16 && (b[0] & 0xFE) == 0xFC) {
                    return true;
                }
            }
        } catch (java.net.UnknownHostException e) {
            // 域名解析不了：交给后续连接阶段报错，这里不拦截
            return false;
        }
        return false;
    }

    private static byte[] readLimited(InputStream is) throws Exception {
        if (null == is) {
            return new byte[0];
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        // 按原始字节读取；字符集要等拿到响应头/meta 后才能确定，不能提前解码
        byte[] buffer = new byte[8192];
        long total = 0;
        int n;
        try {
            while ((n = is.read(buffer)) != -1) {
                total += n;
                if (total > MAX_BYTES) {
                    break;
                }
                out.write(buffer, 0, n);
            }
        } finally {
            try {
                is.close();
            } catch (Exception ignore) {
                // 关闭失败不影响已读取的内容
            }
        }
        return out.toByteArray();
    }

    /** 响应头里的 charset 优先，其次从 HTML meta 推断，最后按内容是否像 UTF-8 兜底 */
    private static Charset resolveCharset(String contentType, byte[] body) {
        if (null != contentType) {
            Matcher m = CHARSET.matcher(contentType);
            if (m.find()) {
                Charset cs = lookup(m.group(1));
                if (null != cs) {
                    return cs;
                }
            }
        }
        // meta 声明在文件头部，只探测前 4KB
        String head = new String(body, 0, Math.min(body.length, 4096), StandardCharsets.ISO_8859_1);
        Matcher m = CHARSET.matcher(head);
        if (m.find()) {
            Charset cs = lookup(m.group(1));
            if (null != cs) {
                return cs;
            }
        }
        return StandardCharsets.UTF_8;
    }

    private static Charset lookup(String name) {
        try {
            return Charset.isSupported(name) ? Charset.forName(name) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String extract(String html, String url) {
        // 页面内容来自任意网址，可达数 MB。这里全部用 indexOf 的线性扫描而不是 [\s\S]*? 这类
        // 懒惰量词正则：后者遇到大量未闭合的起始标签时每个位置都要重新扫到结尾，是 O(n²)。
        String title = extractTitle(html);
        String s = cut(html, "<script", "</script>");
        s = cut(s, "<style", "</style>");
        s = cut(s, "<noscript", "</noscript>");
        s = cut(s, "<!--", "-->");
        s = cut(s, "<head", "</head>");
        s = cut(s, "<svg", "</svg>");
        // 删除所有标签；块级标签换成换行以保留段落结构
        s = stripTags(s);
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&ldquo;", "“").replace("&rdquo;", "”")
                .replace("&middot;", "·").replace("&hellip;", "…");
        // 多个空白压成一个，多个空行压成一个
        s = s.replaceAll("[\\t\\x0B\\f\\r ]+", " ").replaceAll("\\n\\s*\\n+", "\n").trim();
        StringBuilder out = new StringBuilder();
        if (!title.isEmpty()) {
            out.append("标题：").append(title).append('\n');
        }
        out.append("地址：").append(url).append("\n\n").append(s);
        if (out.length() > MAX_CHARS) {
            out.setLength(MAX_CHARS);
            out.append("\n\n【网页内容过长，已截断，仅保留前 ").append(MAX_CHARS).append(" 个字符】");
        }
        return out.toString();
    }

    /** <title>…</title> 之间的内容（忽略大小写）；没有闭合的 </title> 时返回空串 */
    private static String extractTitle(String html) {
        String low = html.toLowerCase(Locale.ROOT);
        int b = low.indexOf("<title");
        if (b < 0) {
            return "";
        }
        int open = low.indexOf('>', b);
        int close = low.indexOf("</title", open);
        if (open < 0 || close < 0) {
            return "";
        }
        return clean(html.substring(open + 1, close), 200);
    }

    /**
     * 删除 {@code <open …> … </close>} 片段（忽略大小写），整体 O(n)。
     * 没有闭合标签时从那里开始原样保留，不删除。
     */
    private static String cut(String s, String open, String close) {
        String low = s.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(s.length());
        int from = 0;
        for (int i = low.indexOf(open); i >= 0; i = low.indexOf(open, from)) {
            int e = low.indexOf(close, i + open.length());
            if (e < 0) {
                break;
            }
            sb.append(s, from, i).append(' ');
            from = e + close.length();
        }
        return sb.append(s, from, s.length()).toString();
    }

    private static final Set<String> BLOCK_TAGS = Set.of("br", "p", "div", "li", "tr", "h1", "h2", "h3", "h4", "h5",
            "h6", "section", "article", "blockquote", "pre", "table", "thead", "tbody", "ul", "ol", "dl", "dt", "dd", "hr");

    /** 删除所有 {@code <…>} 标签，O(n)；块级标签换成换行；后面没有 &gt; 的孤立 &lt; 按普通字符保留 */
    private static String stripTags(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '<') {
                int e = s.indexOf('>', i + 1);
                if (e < 0) {
                    sb.append(c);
                    continue;
                }
                sb.append(isBlockTag(s, i + 1, e) ? '\n' : ' ');
                i = e;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean isBlockTag(String s, int begin, int end) {
        if (begin < end && s.charAt(begin) == '/') {
            ++begin;
        }
        int nameEnd = begin;
        while (nameEnd < end && Character.isLetterOrDigit(s.charAt(nameEnd))) {
            ++nameEnd;
        }
        return nameEnd > begin && BLOCK_TAGS.contains(s.substring(begin, nameEnd).toLowerCase(Locale.ROOT));
    }

    private static String clean(String s, int max) {
        if (null == s) {
            return "";
        }
        // 先截断再清理，避免对超长标题做后续处理
        String t = stripTags(s.length() > max * 8 ? s.substring(0, max * 8) : s).replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}

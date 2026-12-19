package io.github.majianzheng.jarboot.plugin.ai.tools;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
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
    private static final Pattern TITLE = Pattern.compile("(?is)<title[^>]*>(.*?)</title>");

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
        String title = "";
        Matcher tm = TITLE.matcher(html);
        if (tm.find()) {
            title = clean(tm.group(1), 200);
        }
        String s = html
                .replaceAll("(?is)<script[\\s\\S]*?</script>", " ")
                .replaceAll("(?is)<style[\\s\\S]*?</style>", " ")
                .replaceAll("(?is)<noscript[\\s\\S]*?</noscript>", " ")
                .replaceAll("(?is)<!--[\\s\\S]*?-->", " ")
                .replaceAll("(?is)<head[\\s\\S]*?</head>", " ")
                .replaceAll("(?is)<svg[\\s\\S]*?</svg>", " ");
        // 块级标签转换为换行，保留段落结构
        s = s.replaceAll("(?i)</?(?:br|p|div|li|tr|h[1-6]|section|article|blockquote|pre|table|thead|tbody|ul|ol|dl|dt|dd|hr)\\b[^>]*>", "\n");
        s = s.replaceAll("<[^>]+>", " ");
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

    private static String clean(String s, int max) {
        if (null == s) {
            return "";
        }
        String t = s.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}

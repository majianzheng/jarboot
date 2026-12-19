package io.github.majianzheng.jarboot.plugin.ai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import io.github.majianzheng.jarboot.plugin.ai.service.McpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 联网搜索工具：对标参考项目 {@code hx-agent/abyss} 的 {@code web_search} 多来源链。
 *
 * <p>默认来源顺序 {@code parallel → bing → baidu}，按配置顺序尝试，优先返回可用结果：</p>
 * <ul>
 *   <li><b>parallel</b>：Parallel Search 的 <b>Streamable HTTP MCP</b>
 *       （{@code https://search.parallel.ai/mcp}），<b>免费匿名、无需 API Key</b>，
 *       返回带正文摘录（excerpts）的高质量结果，是首选来源；</li>
 *   <li><b>bing</b>：Bing 网页搜索（兜底）；</li>
 *   <li><b>baidu</b>：百度网页搜索（兜底）。</li>
 * </ul>
 *
 * <p>仅使用 JDK 内置 HttpURLConnection，无第三方依赖。</p>
 *
 * @author majianzheng
 */
public final class WebSearchTool {
    private static final Logger logger = LoggerFactory.getLogger(WebSearchTool.class);
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";
    /** Parallel Search 的免费 MCP 端点（Streamable HTTP，匿名可用） */
    private static final String PARALLEL_MCP_URL = "https://search.parallel.ai/mcp";
    /** 默认来源顺序：Parallel MCP 优先，Bing / 百度兜底 */
    private static final List<String> DEFAULT_PROVIDERS = Arrays.asList("parallel", "bing", "baidu");

    private WebSearchTool() {
    }

    /** 搜索配置（来源顺序 + 可选 Key） */
    public static class Config {
        /** 来源顺序：parallel / bing / baidu */
        public List<String> providers = DEFAULT_PROVIDERS;
        /** Parallel API Key（可选，留空即匿名免费调用） */
        public String parallelApiKey = "";
        /** 单来源最多尝试条数 */
        public int maxResults = 8;
    }

    /** 单条搜索结果 */
    private static class SearchResult {
        final String title;
        final String url;
        final String snippet;

        SearchResult(String title, String url, String snippet) {
            this.title = title;
            this.url = url;
            this.snippet = snippet;
        }
    }

    /**
     * 执行搜索（按配置顺序尝试各来源，优先返回可用结果）。
     *
     * @param query  关键词
     * @param config 搜索配置
     * @return 结果文本
     */
    public static String search(String query, Config config) {
        if (null == query || query.isBlank()) {
            throw new IllegalArgumentException("query is required");
        }
        Config cfg = null == config ? new Config() : config;
        List<String> providers = (null == cfg.providers || cfg.providers.isEmpty())
                ? DEFAULT_PROVIDERS : cfg.providers;
        int max = cfg.maxResults <= 0 ? 8 : Math.min(cfg.maxResults, 15);
        List<String> notes = new ArrayList<>();
        for (String p : providers) {
            if (null == p || p.isBlank()) {
                continue;
            }
            try {
                if ("parallel".equalsIgnoreCase(p)) {
                    List<SearchResult> rs = parallelSearch(query, max, cfg);
                    if (!rs.isEmpty()) {
                        return formatResults("parallel", rs);
                    }
                    notes.add("Parallel:无结果");
                } else if ("bing".equalsIgnoreCase(p)) {
                    List<SearchResult> rs = searchBing(query, max);
                    if (!rs.isEmpty()) {
                        return formatResults("bing", rs);
                    }
                    notes.add("Bing:无结果");
                } else if ("baidu".equalsIgnoreCase(p)) {
                    List<SearchResult> rs = searchBaidu(query, max);
                    if (!rs.isEmpty()) {
                        return formatResults("baidu", rs);
                    }
                    notes.add("百度:无结果");
                }
            } catch (Exception e) {
                logger.warn("搜索来源 {} 失败: {}", p, e.getMessage());
                notes.add(p + ":" + e.getMessage());
            }
        }
        return "搜索结果为空" + (notes.isEmpty() ? "，请调整关键词后重试。" : "（" + String.join("；", notes) + "）");
    }

    // ==================== Parallel Search MCP（免费，无需 key） ====================

    private static List<SearchResult> parallelSearch(String query, int max, Config cfg) throws Exception {
        Map<String, String> headers = new HashMap<>();
        if (null != cfg && null != cfg.parallelApiKey && !cfg.parallelApiKey.isBlank()) {
            headers.put("Authorization", "Bearer " + cfg.parallelApiKey.trim());
        }
        McpClient client = new McpClient(PARALLEL_MCP_URL, headers, 45000);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("objective", query);
        args.put("search_queries", java.util.Collections.singletonList(query));
        args.put("session_id", "jarboot-" + UUID.randomUUID());
        args.put("model_name", "jarboot");
        JsonNode result = client.callTool("web_search", args);
        if (null == result) {
            return new ArrayList<>();
        }
        if (result.path("isError").asBoolean(false)) {
            throw new RuntimeException("Parallel 搜索失败: " + extractText(result));
        }
        String text = extractText(result);
        JsonNode raw;
        try {
            raw = (null == text || text.isBlank()) ? result : JsonUtils.readAsJsonNode(text);
        } catch (Exception e) {
            throw new RuntimeException("Parallel 返回非 JSON: " + abbreviate(text, 200));
        }
        List<SearchResult> out = new ArrayList<>();
        JsonNode results = raw.path("results");
        if (results.isArray()) {
            for (JsonNode x : results) {
                String title = clean(x.path("title").asText(""), 120);
                String url = x.path("url").asText("");
                String snippet = clean(joinExcerpts(x.path("excerpts")), 300);
                if (title.isEmpty() || url.isEmpty()) {
                    continue;
                }
                out.add(new SearchResult(title, url, snippet));
                if (out.size() >= max) {
                    break;
                }
            }
        }
        return out;
    }

    /** Parallel 的 excerpts 可能是字符串数组，拼成一段摘要 */
    private static String joinExcerpts(JsonNode excerpts) {
        if (null == excerpts || excerpts.isNull() || excerpts.isMissingNode()) {
            return "";
        }
        if (excerpts.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode e : excerpts) {
                String s = e.asText("");
                if (!s.isBlank()) {
                    if (sb.length() > 0) {
                        sb.append(' ');
                    }
                    sb.append(s);
                }
            }
            return sb.toString();
        }
        return excerpts.asText("");
    }

    /** 提取 MCP tools/call 结果里的文本内容 */
    private static String extractText(JsonNode result) {
        if (null == result) {
            return "";
        }
        JsonNode content = result.path("content");
        if (content.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode c : content) {
                String type = c.path("type").asText("");
                if ("text".equals(type) || "resource".equals(type)) {
                    String t = c.path("text").asText("");
                    if (t.isEmpty()) {
                        t = c.path("content").asText("");
                    }
                    if (!t.isBlank()) {
                        if (sb.length() > 0) {
                            sb.append('\n');
                        }
                        sb.append(t);
                    }
                }
            }
            return sb.toString();
        }
        return result.toString();
    }

    // ==================== Bing / 百度（兜底） ====================

    private static List<SearchResult> searchBing(String query, int max) throws Exception {
        List<SearchResult> out = new ArrayList<>();
        String url = "https://www.bing.com/search?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8.name())
                + "&setlang=zh-Hans&cc=cn";
        String html = fetch(url);
        if (null == html) {
            return out;
        }
        Matcher blockMatcher = Pattern.compile("<li class=\"b_algo\"").matcher(html);
        List<String> blocks = new ArrayList<>();
        while (blockMatcher.find()) {
            int start = blockMatcher.end();
            int next = html.indexOf("<li class=\"b_algo\"", start);
            blocks.add(html.substring(start, next < 0 ? html.length() : next));
        }
        for (String block : blocks) {
            Matcher a = Pattern.compile("<h2[^>]*>\\s*<a[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>").matcher(block);
            if (!a.find()) {
                continue;
            }
            String title = clean(a.group(2), 120);
            if (title.isEmpty() || a.group(1).isEmpty()) {
                continue;
            }
            Matcher p = Pattern.compile("<p[^>]*>([\\s\\S]*?)</p>").matcher(block);
            String snippet = p.find() ? clean(p.group(1), 260) : "";
            out.add(new SearchResult(title, a.group(1), snippet));
            if (out.size() >= max) {
                break;
            }
        }
        return out;
    }

    private static List<SearchResult> searchBaidu(String query, int max) throws Exception {
        List<SearchResult> out = new ArrayList<>();
        String url = "https://www.baidu.com/s?wd=" + URLEncoder.encode(query, StandardCharsets.UTF_8.name())
                + "&ie=utf-8";
        String html = fetch(url);
        if (null == html) {
            return out;
        }
        Matcher m = Pattern.compile("<h3[^>]*class=\"[^\"]*(?:t|title)[^\"]*\"[^>]*>\\s*<a[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>").matcher(html);
        while (m.find()) {
            String title = clean(m.group(2), 120);
            if (title.isEmpty() || m.group(1).isEmpty()) {
                continue;
            }
            out.add(new SearchResult(title, m.group(1), ""));
            if (out.size() >= max) {
                break;
            }
        }
        return out;
    }

    // ==================== 工具方法 ====================

    private static String fetch(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            int code = conn.getResponseCode();
            if (code != 200) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            return sb.toString();
        } catch (Exception e) {
            logger.debug("fetch failed: {}", urlStr, e);
            return null;
        } finally {
            if (null != conn) {
                conn.disconnect();
            }
        }
    }

    private static String formatResults(String engine, List<SearchResult> results) {
        StringBuilder sb = new StringBuilder();
        sb.append("搜索结果（来源：").append(engine).append("）：\n");
        for (int i = 0; i < results.size(); i++) {
            SearchResult r = results.get(i);
            sb.append(i + 1).append(". 【").append(r.title).append("】\n");
            if (null != r.snippet && !r.snippet.isBlank()) {
                sb.append("   ").append(r.snippet).append('\n');
            }
            sb.append("   ").append(r.url).append('\n');
        }
        return sb.toString();
    }

    private static String clean(String s, int max) {
        if (null == s) {
            return "";
        }
        String t = s
                .replaceAll("(?i)<script[\\s\\S]*?</script>", " ")
                .replaceAll("(?i)<style[\\s\\S]*?</style>", " ")
                .replaceAll("(?i)<!--[\\s\\S]*?-->", " ")
                .replaceAll("(?i)</?(?:br|p|div|li|tr|td|th|table|thead|tbody|tfoot|ul|ol|h[1-6])\\b[^>]*>", " ")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("&amp;", "&")
                .replaceAll("&lt;", "<")
                .replaceAll("&gt;", ">")
                .replaceAll("&quot;", "\"")
                .replaceAll("&#39;", "'")
                .replaceAll("&nbsp;", " ")
                .replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String abbreviate(String s, int max) {
        if (null == s) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }
}

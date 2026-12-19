package io.github.majianzheng.jarboot.plugin.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * MCP (Model Context Protocol) 客户端 —— Streamable HTTP 传输。
 *
 * <p>对标参考项目 {@code hx-agent/abyss/src/mcp/client.ts}：提供 {@code initialize} /
 * {@code tools/list} / {@code tools/call} 三个标准方法。首次调用握手并记录
 * {@code Mcp-Session-Id}，会话失效（400/401/404）时自动重建并重试一次。</p>
 *
 * <p>响应既可能是 JSON，也可能是 SSE（{@code text/event-stream}）；SSE 时取最后一个
 * {@code data:} 行作为结果。</p>
 *
 * @author majianzheng
 */
public class McpClient {
    private static final Logger log = LoggerFactory.getLogger(McpClient.class);
    private static final String PROTOCOL_VERSION = "2024-11-05";

    private final String url;
    private final Map<String, String> headers;
    private final int readTimeoutMs;
    private String sessionId = "";
    private boolean inited = false;
    private int nextId = 0;

    public McpClient(String url, Map<String, String> headers) {
        this(url, headers, 30000);
    }

    public McpClient(String url, Map<String, String> headers, int readTimeoutMs) {
        this.url = url;
        this.headers = headers;
        this.readTimeoutMs = readTimeoutMs;
    }

    /**
     * 调用 MCP 工具。
     *
     * @param name 工具名
     * @param arguments 入参
     * @return {@code tools/call} 的 result（含 content / isError）
     * @throws Exception 调用失败
     */
    public JsonNode callTool(String name, Map<String, Object> arguments) throws Exception {
        ensureInit();
        try {
            return rpc("tools/call", toolParams(name, arguments));
        } catch (Exception e) {
            if (!isSessionError(e)) {
                throw e;
            }
            log.info("MCP 会话失效，重建后重试: {}", e.getMessage());
            reset();
            ensureInit();
            return rpc("tools/call", toolParams(name, arguments));
        }
    }

    private ObjectNode toolParams(String name, Map<String, Object> arguments) {
        ObjectNode params = JsonNodeFactory.instance.objectNode();
        params.put("name", name);
        if (null == arguments || arguments.isEmpty()) {
            params.putObject("arguments");
        } else {
            try {
                params.set("arguments", JsonUtils.readAsJsonNode(JsonUtils.toJsonString(arguments)));
            } catch (Exception e) {
                params.putObject("arguments");
            }
        }
        return params;
    }

    private void ensureInit() throws Exception {
        if (inited) {
            return;
        }
        ObjectNode params = JsonNodeFactory.instance.objectNode();
        params.put("protocolVersion", PROTOCOL_VERSION);
        params.putObject("capabilities");
        ObjectNode clientInfo = params.putObject("clientInfo");
        clientInfo.put("name", "jarboot-ai");
        clientInfo.put("version", "1.0.0");
        rpc("initialize", params);
        try {
            ObjectNode notif = JsonNodeFactory.instance.objectNode();
            notif.put("jsonrpc", "2.0");
            notif.put("method", "notifications/initialized");
            post(notif, false);
        } catch (Exception e) {
            // 部分服务器不要求回报，忽略
        }
        inited = true;
    }

    private void reset() {
        inited = false;
        sessionId = "";
    }

    private JsonNode rpc(String method, ObjectNode params) throws Exception {
        ObjectNode req = JsonNodeFactory.instance.objectNode();
        req.put("jsonrpc", "2.0");
        req.put("id", ++nextId);
        req.put("method", method);
        if (null != params) {
            req.set("params", params);
        }
        JsonNode resp = post(req, true);
        if (null == resp) {
            throw new RuntimeException("MCP 无响应: " + method);
        }
        JsonNode error = resp.get("error");
        if (null != error && !error.isNull()) {
            throw new RuntimeException("MCP " + method + " 失败: " + error.path("message").asText(""));
        }
        return resp.get("result");
    }

    private JsonNode post(ObjectNode payload, boolean needResult) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(readTimeoutMs);
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("Accept", "application/json, text/event-stream");
        if (null != headers) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (null != e.getKey() && null != e.getValue()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
        }
        if (null != sessionId && !sessionId.isEmpty()) {
            conn.setRequestProperty("Mcp-Session-Id", sessionId);
        }
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(JsonUtils.toJsonBytes(payload));
            os.flush();
        }

        int code = conn.getResponseCode();
        InputStream is = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
        String sid = conn.getHeaderField("mcp-session-id");
        if (null != sid && !sid.trim().isEmpty()) {
            sessionId = sid.trim();
        }
        String body = readAll(is);
        if (code < 200 || code >= 300) {
            throw new RuntimeException("MCP HTTP " + code + ": " + body);
        }
        if (!needResult) {
            return null;
        }
        String ct = conn.getContentType();
        if (null != ct && ct.toLowerCase().contains("text/event-stream")) {
            String last = null;
            for (String line : body.split("\n")) {
                String l = line.trim();
                if (l.startsWith("data:")) {
                    String d = l.substring(5).trim();
                    if (!d.isEmpty()) {
                        last = d;
                    }
                }
            }
            return null == last ? null : JsonUtils.readAsJsonNode(last);
        }
        if (null == body || body.isBlank()) {
            return null;
        }
        return JsonUtils.readAsJsonNode(body);
    }

    private static boolean isSessionError(Exception e) {
        String msg = null == e ? "" : String.valueOf(e.getMessage());
        return msg.contains("MCP HTTP 400") || msg.contains("MCP HTTP 401")
                || msg.contains("MCP HTTP 404") || msg.toLowerCase().contains("not initialized");
    }

    private static String readAll(InputStream is) throws Exception {
        if (null == is) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }
}

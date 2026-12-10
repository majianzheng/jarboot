package io.github.majianzheng.jarboot.api.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MCP over HTTP（JSON-RPC 2.0）服务端：只负责协议分发，传输由 {@link McpController} 承担。
 * <p>HTTP 端点挂在 jarboot 主服务既有端口上，不另开端口；每条请求由控制器创建独立实例，
 * 因此这里不保存跨请求的运行状态。
 * @author majianzheng
 */
public class JarbootMcpServer {
    private static final Logger logger = LoggerFactory.getLogger(JarbootMcpServer.class);
    private static final String SERVER_NAME = "jarboot";
    private static final String DEFAULT_VERSION = "3.3.0";

    private final Map<String, McpTool> tools = new LinkedHashMap<>(16);
    private final String version;

    public JarbootMcpServer(List<McpTool> toolList) {
        this(toolList, DEFAULT_VERSION);
    }

    public JarbootMcpServer(List<McpTool> toolList, String version) {
        if (null != toolList) {
            toolList.forEach(tool -> tools.put(tool.getName(), tool));
        }
        this.version = null == version || version.isBlank() ? DEFAULT_VERSION : version;
    }

    /**
     * 处理一条 JSON-RPC 消息。
     * @param line 消息文本（HTTP POST 的请求体）
     * @return 应答文本；通知类消息无需应答时返回 {@code null}
     */
    public String dispatch(String line) {
        if (null == line || line.isBlank()) {
            return null;
        }
        JsonNode msg = McpJson.parse(line);
        if (null == msg || !msg.isObject()) {
            return toJson(McpJson.parseError(null));
        }
        final JsonNode id = msg.get("id");
        final boolean notification = null == id || id.isNull();
        JsonNode methodNode = msg.get("method");
        if (null == methodNode || !methodNode.isTextual()) {
            return toJson(McpJson.invalidRequest(id));
        }
        final String method = methodNode.asText();
        final JsonNode params = msg.has("params") ? msg.get("params") : McpJson.emptyObject();
        switch (method) {
            case "initialize":
                return notification ? null : toJson(McpJson.successResponse(id, initializeResult(params)));
            case "ping":
                return notification ? null : toJson(McpJson.successResponse(id, McpJson.emptyObject()));
            case "tools/list":
                return notification ? null : toJson(McpJson.successResponse(id, toolsListResult()));
            case "tools/call":
                return notification ? null : toJson(callTool(id, params));
            case "resources/list":
            case "prompts/list":
                return notification ? null : toJson(McpJson.successResponse(id, McpJson.emptyObject()));
            case "notifications/initialized":
            case "notifications/cancelled":
            case "notifications/roots/list_changed":
            case "notifications/tools/list_changed":
                return null;
            default:
                logger.warn("Unsupported MCP method: {}", method);
                return toJson(McpJson.methodNotFound(id));
        }
    }

    private ObjectNode initializeResult(JsonNode params) {
        String protocolVersion = "2024-11-05";
        if (null != params && params.has("protocolVersion") && params.get("protocolVersion").isTextual()) {
            String requested = params.get("protocolVersion").asText();
            if (null != requested && !requested.isBlank()) {
                protocolVersion = requested;
            }
        }
        ObjectNode result = McpJson.emptyObject();
        result.put("protocolVersion", protocolVersion);

        ObjectNode capabilities = McpJson.emptyObject();
        ObjectNode toolsCap = McpJson.emptyObject();
        toolsCap.put("listChanged", false);
        capabilities.set("tools", toolsCap);
        result.set("capabilities", capabilities);

        ObjectNode serverInfo = McpJson.emptyObject();
        serverInfo.put("name", SERVER_NAME);
        serverInfo.put("version", version);
        result.set("serverInfo", serverInfo);

        result.put("instructions",
                "这是 Jarboot 进程/服务管理平台的 MCP 服务，通过主服务 HTTP 端口提供。"
                        + "可用工具管理 Java 服务生命周期（list/start/stop/restart）"
                        + "与在线诊断（execute_command：jvm/thread/heapdump/jad/sc/trace/watch/tt/ognl 等）。"
                        + "诊断流程：1) list_services 或 list_jvm_processes 获取目标的服务名或 sid；"
                        + "2) list_commands 查看全部诊断命令、command_help 确认单个命令的参数格式；"
                        + "3) execute_command 执行并读取输出。"
                        + "未附加的进程先 attach_process。");
        return result;
    }

    private ObjectNode toolsListResult() {
        ObjectNode result = McpJson.emptyObject();
        ArrayNode list = McpJson.MAPPER.createArrayNode();
        tools.values().forEach(tool -> list.add(
                McpJson.toolDefinition(tool.getName(), tool.getDescription(), tool.getInputSchema())));
        result.set("tools", list);
        return result;
    }

    private ObjectNode callTool(JsonNode id, JsonNode params) {
        if (null == params || !params.isObject()) {
            return McpJson.invalidParams(id, "params must be an object");
        }
        JsonNode nameNode = params.get("name");
        if (null == nameNode || !nameNode.isTextual()) {
            return McpJson.invalidParams(id, "tool name is required");
        }
        final String name = nameNode.asText();
        McpTool tool = tools.get(name);
        if (null == tool) {
            return McpJson.successResponse(id, McpJson.toolResult("未知工具: " + name, true));
        }
        JsonNode args = params.has("arguments") ? params.get("arguments") : McpJson.emptyObject();
        try {
            String text = tool.invoke(args);
            return McpJson.successResponse(id, McpJson.toolResult(text, false));
        } catch (IllegalArgumentException e) {
            logger.warn("MCP tool {} parameter error: {}", name, e.getMessage());
            return McpJson.successResponse(id, McpJson.toolResult("参数错误: " + e.getMessage(), true));
        } catch (Throwable t) {
            logger.error("MCP tool {} execute failed", name, t);
            return McpJson.successResponse(id, McpJson.toolResult("执行失败: " + t.getMessage(), true));
        }
    }

    private static String toJson(ObjectNode node) {
        try {
            return McpJson.MAPPER.writeValueAsString(node);
        } catch (Exception e) {
            throw new IllegalStateException("MCP 应答序列化失败", e);
        }
    }
}

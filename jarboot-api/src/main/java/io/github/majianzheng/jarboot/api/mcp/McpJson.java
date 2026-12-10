package io.github.majianzheng.jarboot.api.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * MCP JSON 构建与序列化工具。
 * @author majianzheng
 */
public final class McpJson {
    public static final ObjectMapper MAPPER = new ObjectMapper();

    private static final int PARSE_ERROR = -32700;
    private static final int INVALID_REQUEST = -32600;
    private static final int METHOD_NOT_FOUND = -32601;
    private static final int INVALID_PARAMS = -32602;

    private McpJson() {
    }

    public static ObjectNode emptyObject() {
        return MAPPER.createObjectNode();
    }

    public static ObjectNode successResponse(JsonNode id, JsonNode result) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("jsonrpc", "2.0");
        node.set("id", id);
        node.set("result", result);
        return node;
    }

    public static ObjectNode errorResponse(JsonNode id, int code, String message) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("jsonrpc", "2.0");
        node.set("id", id);
        ObjectNode error = MAPPER.createObjectNode();
        error.put("code", code);
        error.put("message", message);
        node.set("error", error);
        return node;
    }

    public static ObjectNode parseError(JsonNode id) {
        return errorResponse(id, PARSE_ERROR, "Parse error");
    }

    public static ObjectNode invalidRequest(JsonNode id) {
        return errorResponse(id, INVALID_REQUEST, "Invalid Request");
    }

    public static ObjectNode methodNotFound(JsonNode id) {
        return errorResponse(id, METHOD_NOT_FOUND, "Method not found");
    }

    public static ObjectNode invalidParams(JsonNode id, String reason) {
        return errorResponse(id, INVALID_PARAMS, "Invalid params: " + reason);
    }

    /**
     * 构建工具返回结果（text 内容）。
     * @param text    文本
     * @param isError 是否错误
     * @return result
     */
    public static ObjectNode toolResult(String text, boolean isError) {
        ObjectNode result = MAPPER.createObjectNode();
        ArrayNode content = MAPPER.createArrayNode();
        ObjectNode textContent = MAPPER.createObjectNode();
        textContent.put("type", "text");
        textContent.put("text", null == text ? "" : text);
        content.add(textContent);
        result.set("content", content);
        result.put("isError", isError);
        return result;
    }

    /**
     * 构建 MCP 工具定义对象。
     * @param name         工具名
     * @param description  描述
     * @param inputSchema  入参 schema
     * @return tool 节点
     */
    public static ObjectNode toolDefinition(String name, String description, JsonNode inputSchema) {
        ObjectNode tool = MAPPER.createObjectNode();
        tool.put("name", name);
        tool.put("description", description);
        tool.set("inputSchema", inputSchema);
        return tool;
    }

    /** @return 对象类型 schema */
    public static ObjectNode objectSchema() {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.putObject("properties");
        schema.putArray("required");
        return schema;
    }

    public static ObjectNode property(ObjectNode schema, String name, String type, String description) {
        ObjectNode properties = (ObjectNode) schema.get("properties");
        ObjectNode prop = MAPPER.createObjectNode();
        prop.put("type", type);
        if (null != description && !description.isBlank()) {
            prop.put("description", description);
        }
        properties.set(name, prop);
        return prop;
    }

    public static ObjectNode required(ObjectNode schema, String... names) {
        ArrayNode required = (ArrayNode) schema.get("required");
        for (String name : names) {
            required.add(name);
        }
        return schema;
    }

    /**
     * 解析 JSON 文本。
     * @param text 文本
     * @return JsonNode 或 null（解析失败）
     */
    public static JsonNode parse(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (Exception e) {
            return null;
        }
    }
}

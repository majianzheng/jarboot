package io.github.majianzheng.jarboot.api.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * MCP 工具定义。
 * @author majianzheng
 */
public class McpTool {
    private final String name;
    private final String description;
    private final ObjectNode inputSchema;
    private final ToolHandler handler;

    public McpTool(String name, String description, ObjectNode inputSchema, ToolHandler handler) {
        this.name = name;
        this.description = description;
        this.inputSchema = inputSchema;
        this.handler = handler;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public ObjectNode getInputSchema() {
        return inputSchema;
    }

    /**
     * 执行工具。
     * @param params 调用参数
     * @return 文本结果
     */
    public String invoke(JsonNode params) throws Exception {
        return handler.handle(null == params || !params.isObject() ? McpJson.emptyObject() : params);
    }

    @FunctionalInterface
    public interface ToolHandler {
        /**
         * 执行逻辑
         * @param params 参数
         * @return 结果文本
         * @throws Exception 执行异常
         */
        String handle(JsonNode params) throws Exception;
    }
}

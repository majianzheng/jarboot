package io.github.majianzheng.jarboot.plugin.ai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 工具定义，与 MCP 工具结构保持一致，方便向模型暴露 function schema 并执行。
 *
 * @author majianzheng
 */
public class AiTool {
    private final String name;
    private final String label;
    private final String description;
    /** 类别（设置页按类别分组展示），如：联网、服务管理、进程与诊断、服务器监控 */
    private final String category;
    private final ObjectNode inputSchema;
    private final ToolHandler handler;

    public AiTool(String name, String description, ObjectNode inputSchema, ToolHandler handler) {
        this(name, name, description, inputSchema, handler);
    }

    public AiTool(String name, String label, String description, ObjectNode inputSchema, ToolHandler handler) {
        this(name, label, description, "", inputSchema, handler);
    }

    public AiTool(String name, String label, String description, String category,
                  ObjectNode inputSchema, ToolHandler handler) {
        this.name = name;
        this.label = null == label || label.isBlank() ? name : label;
        this.description = description;
        this.category = null == category ? "" : category;
        this.inputSchema = inputSchema;
        this.handler = handler;
    }

    public String getName() {
        return name;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    public String getCategory() {
        return category;
    }

    public ObjectNode getInputSchema() {
        return inputSchema;
    }

    /**
     * 执行工具。
     * @param params 调用参数
     * @return 文本结果
     * @throws Exception 执行异常
     */
    public String invoke(JsonNode params) throws Exception {
        return handler.handle(null == params || !params.isObject() ? objectNode() : params);
    }

    @FunctionalInterface
    public interface ToolHandler {
        String handle(JsonNode params) throws Exception;
    }

    private static ObjectNode objectNode() {
        return com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
    }
}

package io.github.majianzheng.jarboot.plugin.ai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工具注册表：向模型暴露 OpenAI function schema，并按名执行工具。
 *
 * <p>内置常用工具：获取当前时间、联网搜索、服务查询 / 启停 / 重启等。</p>
 *
 * @author majianzheng
 */
public class AiToolRegistry {
    private final Map<String, AiTool> tools = new LinkedHashMap<>(16);

    public void register(AiTool tool) {
        if (null != tool) {
            tools.put(tool.getName(), tool);
        }
    }

    public AiTool get(String name) {
        return tools.get(name);
    }

    /**
     * 构建 OpenAI function schema 列表（供 /chat/completions 的 tools 参数）。
     * <p>只输出规范内的字段（name / description / parameters）。中文显示名 label 仅用于前端展示，
     * 不能放进发给模型的 schema——严格的网关会因未知字段拒绝整个请求。</p>
     * @return schema 列表
     */
    public List<ObjectNode> listSchemas() {
        List<ObjectNode> list = new ArrayList<>(tools.size());
        tools.values().forEach(tool -> {
            ObjectNode fn = JsonNodeFactory.instance.objectNode();
            fn.put("name", tool.getName());
            fn.put("description", tool.getDescription());
            ObjectNode parameters = null == tool.getInputSchema()
                    ? objectSchema() : tool.getInputSchema().deepCopy();
            // 数组属性必须声明元素类型，否则部分模型接口会校验失败
            JsonNode properties = parameters.get("properties");
            if (null != properties && properties.isObject()) {
                java.util.Iterator<JsonNode> values = properties.elements();
                while (values.hasNext()) {
                    JsonNode prop = values.next();
                    if (prop.isObject() && "array".equals(prop.path("type").asText("")) && !prop.has("items")) {
                        ((ObjectNode) prop).putObject("items").put("type", "string");
                    }
                }
            }
            fn.set("parameters", parameters);
            ObjectNode schema = JsonNodeFactory.instance.objectNode();
            schema.put("type", "function");
            schema.set("function", fn);
            list.add(schema);
        });
        return list;
    }

    /**
     * 执行工具。
     * @param name 工具名
     * @param args 入参
     * @return {@code {status, data|error}}
     */
    public Map<String, Object> execute(String name, JsonNode args) {
        Map<String, Object> result = new LinkedHashMap<>(4);
        AiTool tool = tools.get(name);
        if (null == tool) {
            result.put("status", "error");
            result.put("error", "工具不存在: " + name);
            return result;
        }
        try {
            String text = tool.invoke(args);
            result.put("status", "finished");
            result.put("data", text);
        } catch (IllegalArgumentException e) {
            result.put("status", "error");
            result.put("error", "参数错误: " + e.getMessage());
        } catch (Throwable t) {
            result.put("status", "error");
            result.put("error", "执行失败: " + t.getMessage());
        }
        return result;
    }

    /**
     * 派生出一个只包含指定名称之外工具的新注册表（原注册表不变，工具实例共享）。
     * 用于按配置关闭个别工具：关闭的工具既不下发给模型，也无法被调用。
     * @param disabledNames 要排除的工具名
     * @return 过滤后的注册表
     */
    public AiToolRegistry without(java.util.Collection<String> disabledNames) {
        AiToolRegistry out = new AiToolRegistry();
        if (null == disabledNames || disabledNames.isEmpty()) {
            tools.values().forEach(out::register);
            return out;
        }
        java.util.Set<String> disabled = new java.util.HashSet<>();
        for (String n : disabledNames) {
            if (null != n) {
                disabled.add(n.trim());
            }
        }
        for (java.util.Map.Entry<String, AiTool> e : tools.entrySet()) {
            if (!disabled.contains(e.getKey())) {
                out.register(e.getValue());
            }
        }
        return out;
    }

    /**
     * 工具清单：名称 / 显示名 / 说明 / 类别，供设置页分组展示每个工具并提供单独开关。
     * @return 清单（按注册顺序）
     */
    public List<Map<String, String>> describe() {
        List<Map<String, String>> list = new ArrayList<>(tools.size());
        tools.values().forEach(tool -> {
            Map<String, String> item = new LinkedHashMap<>(8);
            item.put("name", tool.getName());
            item.put("label", tool.getLabel());
            item.put("description", tool.getDescription());
            item.put("category", tool.getCategory());
            list.add(item);
        });
        return list;
    }

    /** 构建对象类型 schema */
    public static ObjectNode objectSchema() {
        ObjectNode schema = JsonNodeFactory.instance.objectNode();
        schema.put("type", "object");
        schema.putObject("properties");
        schema.putArray("required");
        return schema;
    }

    public static ObjectNode property(ObjectNode schema, String name, String type, String description) {
        ObjectNode properties = (ObjectNode) schema.get("properties");
        ObjectNode prop = JsonNodeFactory.instance.objectNode();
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

    public List<String> getNames() {
        return new ArrayList<>(tools.keySet());
    }
}

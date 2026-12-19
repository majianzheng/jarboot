package io.github.majianzheng.jarboot.plugin.ai.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AI 内置工具集。
 * 回归：构造 {@link AiTool} 时把「类别」参数误放到「描述」的位置（两者都是 String，编译器无法发现），
 * 导致发给模型的工具描述变成 "web" 这种无意义内容。
 *
 * @author majianzheng
 */
class BuiltinToolsProviderTest {
    /** 当前注册的全部工具（顺序无关） */
    private static final List<String> EXPECTED = List.of(
            "get_current_time", "ask_user",
            "list_services", "get_service", "start_service", "stop_service", "restart_service",
            "execute_command", "web_search", "web_fetch",
            "run_script", "list_files", "read_file", "search_text");

    private BuiltinToolsProvider provider;

    @BeforeEach
    void setUp() {
        provider = new BuiltinToolsProvider();
    }

    @Test
    void registersEveryBuiltinToolExactlyOnce() {
        List<String> names = provider.build().getNames();
        assertEquals(EXPECTED.size(), names.size(), "工具数量变了: " + names);
        for (String name : EXPECTED) {
            assertTrue(names.contains(name), "缺少工具: " + name);
        }
        assertEquals(names.size(), names.stream().distinct().count(), "工具名重复");
        // 同一个 provider 多次 build 返回同一份注册表
        assertTrue(provider.build() == provider.build());
    }

    @Test
    void descriptionAndCategoryAreNotSwapped() {
        AiToolRegistry registry = provider.build();
        for (String name : registry.getNames()) {
            AiTool tool = registry.get(name);
            String label = tool.getLabel();
            String description = tool.getDescription();
            String category = tool.getCategory();
            assertTrue(description.length() >= 8, name + " 的描述过短，疑似与类别参数写反: " + description);
            assertTrue(!category.equals(description), name + " 类别与描述相同");
            assertFalse(label.isBlank(), name + " 缺少显示名");
            assertFalse(category.isBlank(), name + " 缺少类别");
        }
        assertEquals("联网搜索", registry.get("web_search").getCategory());
        assertEquals("联网搜索", registry.get("web_fetch").getCategory());
    }

    @Test
    void schemasSentToModelFollowOpenAiFunctionSpec() {
        for (ObjectNode schema : provider.build().listSchemas()) {
            JsonNode fn = schema.get("function");
            assertEquals("function", schema.get("type").asText(), "顶层 type");
            // 只允许规范内字段：label 仅供前端展示，不能发给模型（严格网关会拒绝未知字段）
            fn.fieldNames().forEachRemaining(field -> assertTrue(
                    "name".equals(field) || "description".equals(field) || "parameters".equals(field),
                    "function 含非规范字段: " + field));
            ObjectNode params = (ObjectNode) fn.get("parameters");
            assertEquals("object", params.get("type").asText());
            JsonNode properties = params.get("properties");
            if (null != properties) {
                properties.forEach(prop -> {
                    if ("array".equals(prop.path("type").asText(""))) {
                        assertTrue(prop.has("items"), fn.get("name").asText() + " 的数组属性缺少 items");
                    }
                });
            }
        }
    }

    @Test
    void withoutDropsDisabledToolsButKeepsTheRest() {
        AiToolRegistry full = provider.build();
        AiToolRegistry filtered = full.without(List.of("stop_service", "restart_service"));
        assertEquals(full.getNames().size() - 2, filtered.getNames().size());
        assertFalse(filtered.getNames().contains("stop_service"));
        assertFalse(filtered.getNames().contains("restart_service"));
        assertTrue(filtered.getNames().contains("start_service"));
        // 空名单返回等价的全量注册表
        assertEquals(full.getNames(), full.without(null).getNames());
    }
}

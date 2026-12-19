package io.github.majianzheng.jarboot.plugin.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.majianzheng.jarboot.plugin.ai.model.ToolCallInfo;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 三种 API 协议的请求转换与 SSE 解析（不访问网络，用固定的事件流）
 */
public class LlmClientProtocolTest {

    // ------------------------------------------------------------------ OpenAI Responses

    @Test
    public void responsesStreamParsesTextReasoningToolCallsAndUsage() throws Exception {
        String stream = String.join("\n",
                "event: response.created",
                "data: {\"type\":\"response.created\",\"response\":{\"id\":\"resp_1\"}}",
                "",
                "data: {\"type\":\"response.reasoning_summary_text.delta\",\"delta\":\"想一想\"}",
                "data: {\"type\":\"response.output_text.delta\",\"delta\":\"你好\"}",
                "data: {\"type\":\"response.output_text.delta\",\"delta\":\"，世界\"}",
                "data: {\"type\":\"response.output_item.added\",\"item\":{\"type\":\"function_call\",\"id\":\"fc_1\",\"call_id\":\"call_1\",\"name\":\"list_services\"}}",
                "data: {\"type\":\"response.function_call_arguments.delta\",\"item_id\":\"fc_1\",\"delta\":\"{\\\"host\\\":\\\"\"}",
                "data: {\"type\":\"response.function_call_arguments.delta\",\"item_id\":\"fc_1\",\"delta\":\"local\\\"}\"}",
                "data: {\"type\":\"response.output_item.added\",\"item\":{\"type\":\"function_call\",\"id\":\"fc_2\",\"call_id\":\"call_2\",\"name\":\"get_time\"}}",
                "data: {\"type\":\"response.function_call_arguments.done\",\"item_id\":\"fc_2\",\"arguments\":\"{}\"}",
                "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"usage\":{\"input_tokens\":12,\"output_tokens\":34}}}",
                "data: [DONE]",
                "");
        LlmClient.CompletionResult result = new LlmClient.CompletionResult();
        List<String> events = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new StringReader(stream))) {
            LlmClient.parseResponsesStream(reader, result, e -> events.add(e.getType() + ":" + e.getData()), true);
        }
        assertTrue(result.streamed);
        assertEquals("你好，世界", result.content);
        assertEquals("想一想", result.reasoning);
        assertEquals(12, result.promptTokens);
        assertEquals(34, result.completionTokens);
        assertEquals(2, result.toolCalls.size());
        ToolCallInfo first = result.toolCalls.get(0);
        assertEquals("call_1", first.getId());
        assertEquals("fc_1", first.getItemId());
        assertEquals("list_services", first.getTool());
        assertEquals("{\"host\":\"local\"}", first.getArgs());
        assertEquals("{}", result.toolCalls.get(1).getArgs());
        assertEquals("completed", result.finishReason);
        // 推送顺序：先思考后正文，工具调用事件由上层 chat() 推送，这里只验证增量
        assertEquals("reasoning_delta:想一想", events.get(0));
        assertEquals(3, events.size());
    }

    @Test
    public void responsesNonStreamFallbackReadsCompletedOutput() throws Exception {
        String stream = String.join("\n",
                "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"usage\":{\"input_tokens\":5,\"output_tokens\":7},"
                        + "\"output\":[{\"type\":\"reasoning\",\"summary\":[{\"type\":\"summary_text\",\"text\":\"思考\"}]},"
                        + "{\"type\":\"message\",\"role\":\"assistant\",\"content\":[{\"type\":\"output_text\",\"text\":\"完整回答\"}]},"
                        + "{\"type\":\"function_call\",\"id\":\"fc_9\",\"call_id\":\"call_9\",\"name\":\"tool\",\"arguments\":\"{\\\"a\\\":1}\",\"status\":\"completed\"}]}}",
                "");
        LlmClient.CompletionResult result = new LlmClient.CompletionResult();
        try (BufferedReader reader = new BufferedReader(new StringReader(stream))) {
            LlmClient.parseResponsesStream(reader, result, e -> {}, true);
        }
        assertFalse(result.streamed);
        assertEquals("完整回答", result.content);
        assertEquals("思考", result.reasoning);
        assertEquals(1, result.toolCalls.size());
        assertEquals("call_9", result.toolCalls.get(0).getId());
        assertEquals("{\"a\":1}", result.toolCalls.get(0).getArgs());
        assertEquals(5, result.promptTokens);
    }

    @Test
    public void responsesInputItemsFollowResponsesApiShape() {
        List<ObjectNode> messages = new ArrayList<>();
        messages.add(msg("system", "你是助手"));
        ObjectNode user = JsonNodeFactory.instance.objectNode();
        user.put("role", "user");
        ArrayNode parts = user.putArray("content");
        parts.addObject().put("type", "text").put("text", "看图");
        parts.addObject().put("type", "image_url").putObject("image_url").put("url", "data:image/png;base64,AAAA");
        messages.add(user);
        ObjectNode assistant = JsonNodeFactory.instance.objectNode();
        assistant.put("role", "assistant");
        assistant.put("content", "");
        ArrayNode tcs = assistant.putArray("tool_calls");
        ObjectNode tc = tcs.addObject();
        tc.put("id", "call_1");
        tc.put("type", "function");
        tc.put("item_id", "fc_1");
        tc.putObject("function").put("name", "list_services").put("arguments", "{}");
        messages.add(assistant);
        ObjectNode tool = JsonNodeFactory.instance.objectNode();
        tool.put("role", "tool");
        tool.put("tool_call_id", "call_1");
        tool.put("content", "result");
        messages.add(tool);

        List<ObjectNode> items = new ArrayList<>();
        for (ObjectNode m : messages) {
            items.addAll(LlmClient.toResponsesItems(m));
        }
        assertEquals(4, items.size());
        assertEquals("system", items.get(0).path("role").asText());
        assertEquals("input_text", items.get(0).path("content").path(0).path("type").asText());
        assertEquals("input_image", items.get(1).path("content").path(1).path("type").asText());
        assertEquals("data:image/png;base64,AAAA", items.get(1).path("content").path(1).path("image_url").asText());
        assertEquals("function_call", items.get(2).path("type").asText());
        assertEquals("fc_1", items.get(2).path("id").asText());
        assertEquals("call_1", items.get(2).path("call_id").asText());
        assertEquals("list_services", items.get(2).path("name").asText());
        assertEquals("function_call_output", items.get(3).path("type").asText());
        assertEquals("call_1", items.get(3).path("call_id").asText());
        assertEquals("result", items.get(3).path("output").asText());
    }

    // ------------------------------------------------------------------ Anthropic Messages

    @Test
    public void anthropicStreamParsesThinkingTextToolUseAndUsage() throws Exception {
        String stream = String.join("\n",
                "event: message_start",
                "data: {\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":21,\"output_tokens\":1}}}",
                "",
                "event: content_block_start",
                "data: {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"thinking\",\"thinking\":\"\"}}",
                "event: content_block_delta",
                "data: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"分析中\"}}",
                "event: content_block_start",
                "data: {\"type\":\"content_block_start\",\"index\":1,\"content_block\":{\"type\":\"text\",\"text\":\"\"}}",
                "event: content_block_delta",
                "data: {\"type\":\"content_block_delta\",\"index\":1,\"delta\":{\"type\":\"text_delta\",\"text\":\"Claude 回答\"}}",
                "event: content_block_start",
                "data: {\"type\":\"content_block_start\",\"index\":2,\"content_block\":{\"type\":\"tool_use\",\"id\":\"toolu_1\",\"name\":\"list_services\",\"input\":{}}}",
                "event: content_block_delta",
                "data: {\"type\":\"content_block_delta\",\"index\":2,\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"{\\\"host\\\":\"}}",
                "event: content_block_delta",
                "data: {\"type\":\"content_block_delta\",\"index\":2,\"delta\":{\"type\":\"input_json_delta\",\"partial_json\":\"\\\"local\\\"}\"}}",
                "event: message_delta",
                "data: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"tool_use\"},\"usage\":{\"output_tokens\":88}}",
                "event: message_stop",
                "data: {\"type\":\"message_stop\"}",
                "");
        LlmClient.CompletionResult result = new LlmClient.CompletionResult();
        List<String> events = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new StringReader(stream))) {
            LlmClient.parseAnthropicStream(reader, result, e -> events.add(e.getType() + ":" + e.getData()), true);
        }
        assertTrue(result.streamed);
        assertEquals("Claude 回答", result.content);
        assertEquals("分析中", result.reasoning);
        assertEquals(21, result.promptTokens);
        assertEquals(88, result.completionTokens);
        assertEquals("tool_use", result.finishReason);
        assertEquals(1, result.toolCalls.size());
        assertEquals("toolu_1", result.toolCalls.get(0).getId());
        assertEquals("list_services", result.toolCalls.get(0).getTool());
        assertEquals("{\"host\":\"local\"}", result.toolCalls.get(0).getArgs());
        assertEquals("reasoning_delta:分析中", events.get(0));
        assertEquals("text_delta:Claude 回答", events.get(1));
    }

    @Test
    public void anthropicMessagesMergeToolResultsAndConvertImages() {
        List<ObjectNode> messages = new ArrayList<>();
        messages.add(msg("system", "系统提示"));
        ObjectNode user = JsonNodeFactory.instance.objectNode();
        user.put("role", "user");
        ArrayNode parts = user.putArray("content");
        parts.addObject().put("type", "text").put("text", "看图");
        parts.addObject().put("type", "image_url").putObject("image_url").put("url", "data:image/jpeg;base64,QUJD");
        messages.add(user);
        ObjectNode assistant = JsonNodeFactory.instance.objectNode();
        assistant.put("role", "assistant");
        assistant.put("content", "");
        ArrayNode tcs = assistant.putArray("tool_calls");
        ObjectNode tc = tcs.addObject();
        tc.put("id", "toolu_1");
        tc.put("type", "function");
        tc.putObject("function").put("name", "list_services").put("arguments", "{\"host\":\"local\"}");
        ObjectNode tc2 = tcs.addObject();
        tc2.put("id", "toolu_2");
        tc2.put("type", "function");
        tc2.putObject("function").put("name", "get_time").put("arguments", "");
        messages.add(assistant);
        messages.add(toolMsg("toolu_1", "r1"));
        messages.add(toolMsg("toolu_2", "r2"));
        messages.add(msg("user", "继续"));

        List<ObjectNode> out = new ArrayList<>();
        StringBuilder system = new StringBuilder();
        for (ObjectNode m : messages) {
            LlmClient.toAnthropicMessage(m, out, system);
        }
        assertEquals("系统提示", system.toString());
        // user(含图) → assistant(tool_use) → user(两个 tool_result + 后续提问合并)
        assertEquals(3, out.size());
        JsonNode image = out.get(0).path("content").path(1).path("source");
        assertEquals("base64", image.path("type").asText());
        assertEquals("image/jpeg", image.path("media_type").asText());
        assertEquals("QUJD", image.path("data").asText());
        JsonNode toolUses = out.get(1).path("content");
        assertEquals("tool_use", toolUses.path(0).path("type").asText());
        assertEquals("local", toolUses.path(0).path("input").path("host").asText());
        assertTrue(toolUses.path(1).path("input").isObject());
        JsonNode merged = out.get(2).path("content");
        assertEquals(3, merged.size());
        assertEquals("tool_result", merged.path(0).path("type").asText());
        assertEquals("toolu_1", merged.path(0).path("tool_use_id").asText());
        assertEquals("toolu_2", merged.path(1).path("tool_use_id").asText());
        assertEquals("text", merged.path(2).path("type").asText());
        assertEquals("继续", merged.path(2).path("text").asText());
    }

    // ------------------------------------------------------------------ 推理等级参数

    @Test
    public void reasoningLevelMapsToEachProtocol() {
        ObjectNode openai = JsonNodeFactory.instance.objectNode();
        LlmClient.applyReasoning(openai, "high", AiModelRef.PROTOCOL_OPENAI);
        assertEquals("high", openai.path("reasoning_effort").asText());

        ObjectNode responses = JsonNodeFactory.instance.objectNode();
        LlmClient.applyReasoning(responses, "low", AiModelRef.PROTOCOL_RESPONSES);
        assertEquals("low", responses.path("reasoning").path("effort").asText());

        ObjectNode claude = JsonNodeFactory.instance.objectNode();
        LlmClient.applyReasoning(claude, "low", AiModelRef.PROTOCOL_ANTHROPIC);
        assertEquals("enabled", claude.path("thinking").path("type").asText());
        assertEquals(2048, claude.path("thinking").path("budget_tokens").asInt());
        assertEquals(4096, LlmClient.anthropicBudget("4096"));
        assertEquals(0, LlmClient.anthropicBudget("关闭思考"));
        ObjectNode off = JsonNodeFactory.instance.objectNode();
        LlmClient.applyReasoning(off, "off", AiModelRef.PROTOCOL_ANTHROPIC);
        assertFalse(off.has("thinking"));

        // 参数值是 JSON 对象时直接合并进请求体
        ObjectNode merged = JsonNodeFactory.instance.objectNode();
        LlmClient.applyReasoning(merged, "{\"thinking\":{\"type\":\"disabled\"}}", AiModelRef.PROTOCOL_OPENAI);
        assertEquals("disabled", merged.path("thinking").path("type").asText());
        assertFalse(merged.has("reasoning_effort"));

        ObjectNode none = JsonNodeFactory.instance.objectNode();
        LlmClient.applyReasoning(none, "  ", AiModelRef.PROTOCOL_OPENAI);
        assertEquals(0, none.size());
    }

    private static ObjectNode msg(String role, String text) {
        ObjectNode n = JsonNodeFactory.instance.objectNode();
        n.put("role", role);
        n.put("content", text);
        return n;
    }

    private static ObjectNode toolMsg(String callId, String text) {
        ObjectNode n = JsonNodeFactory.instance.objectNode();
        n.put("role", "tool");
        n.put("tool_call_id", callId);
        n.put("content", text);
        return n;
    }
}

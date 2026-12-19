package io.github.majianzheng.jarboot.plugin.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import io.github.majianzheng.jarboot.plugin.ai.model.AiStreamEvent;
import io.github.majianzheng.jarboot.plugin.ai.model.ToolCallInfo;
import io.github.majianzheng.jarboot.plugin.ai.tools.AiToolRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模型对话客户端：逐 token 流式输出 + 工具调用 ReAct 循环 + 摘要补全。
 *
 * <p>按提供方的 API 协议（{@link AiModelRef#getProtocol()}）分三种实现，对外统一为
 * "OpenAI Chat Completions 格式的 message 数组进、统一的流式事件出"：</p>
 * <ul>
 *   <li>{@code openai-completions}：{@code POST {base}/chat/completions}，SSE {@code choices[0].delta}</li>
 *   <li>{@code openai-responses}：{@code POST {base}/responses}，SSE {@code response.output_text.delta} 等事件，
 *       工具为扁平的 {@code function_call} 项与 {@code function_call_output} 回填</li>
 *   <li>{@code anthropic}：{@code POST {base}/messages}（x-api-key），SSE {@code content_block_delta}，
 *       工具为 {@code tool_use} / {@code tool_result}</li>
 * </ul>
 *
 * <p>工具循环全程维护符合 OpenAI 规范的 message 数组：助手消息（含 {@code tool_calls}）→
 * 工具结果消息（含 {@code tool_call_id}）→ 再次请求，各协议在发请求前转换成自己的格式。
 * 过长的工具结果会被截断，避免单条输出撑爆上下文。</p>
 *
 * @author majianzheng
 */
public class LlmClient {
    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);
    private static final Pattern DATA_URL = Pattern.compile("^data:([^;]+);base64,(.*)$", Pattern.DOTALL);
    private static final int DEFAULT_MAX_TOKENS = 32768;

    /** 一次对话（可能含多个工具轮次）的结果 */
    public static class ChatResult {
        public String content = "";
        public String reasoning = "";
        public List<ToolCallInfo> tools = new ArrayList<>();
        public int promptTokens;
        public int completionTokens;
        /** 本轮总耗时（毫秒） */
        public long durationMs;
        /** 思考阶段耗时（毫秒）：首个思考增量 → 首个正文/工具调用事件 */
        public long thinkMs;
    }

    /** 单次补全结果 */
    static class CompletionResult {
        String content = "";
        String reasoning = "";
        List<ToolCallInfo> toolCalls;
        String finishReason;
        int promptTokens;
        int completionTokens;
        boolean streamed;
    }

    /**
     * 执行一次对话（可能包含多个工具调用轮次）。
     *
     * @param ref 当前模型
     * @param openaiMessages OpenAI 格式上下文（system + 历史 + 当前用户消息）
     * @param tools 工具注册表
     * @param enableTools 是否启用工具
     * @param enableReasoning 是否推送思考增量
     * @param maxToolRounds 工具循环最大轮次
     * @param reasoningLevel 推理等级档位（模型启用推理等级时生效）
     * @param emitter 流式事件回调
     * @return 对话结果（正文/思考/工具轨迹/用量）
     */
    public ChatResult chat(AiModelRef ref, List<ObjectNode> openaiMessages, AiToolRegistry tools,
                           boolean enableTools, boolean enableReasoning, int maxToolRounds,
                           String reasoningLevel, StreamEmitter emitter) {
        ChatResult out = new ChatResult();
        if (null == ref || !ref.isValid()) {
            emitter.onEvent(new AiStreamEvent("error",
                    "AI 模型未配置：请先在「AI 设置」里选择提供方并填写 API Key 与模型"));
            return out;
        }
        final long startedAt = System.currentTimeMillis();
        // 记录思考阶段耗时：首个 reasoning_delta 到首个 text_delta / tool_call
        final long[] thinkStart = {0L};
        final long[] thinkEnd = {0L};
        final StreamEmitter origin = emitter;
        emitter = event -> {
            final String type = event.getType();
            if ("reasoning_delta".equals(type)) {
                if (thinkStart[0] == 0L) {
                    thinkStart[0] = System.currentTimeMillis();
                }
            } else if (("text_delta".equals(type) || "tool_call".equals(type)) && thinkStart[0] != 0L && thinkEnd[0] == 0L) {
                thinkEnd[0] = System.currentTimeMillis();
            }
            origin.onEvent(event);
        };
        String reasoningValue = ref.reasoningValue(reasoningLevel);
        try {
            int rounds = Math.max(1, maxToolRounds);
            for (int round = 0; round < rounds; round++) {
                CompletionResult r = completion(ref, openaiMessages, tools, enableTools,
                        emitter, true, reasoningValue);
                out.promptTokens += r.promptTokens;
                out.completionTokens += r.completionTokens;
                emitUsage(emitter, r);
                if (!r.streamed) {
                    if (enableReasoning && null != r.reasoning && !r.reasoning.isEmpty()) {
                        emitter.onEvent(new AiStreamEvent("reasoning_delta", r.reasoning));
                    }
                    if (null != r.content && !r.content.isEmpty()) {
                        emitter.onEvent(new AiStreamEvent("text_delta", r.content));
                    }
                }
                if (null != r.toolCalls && !r.toolCalls.isEmpty()) {
                    // 先推送 tool_call 事件给前端
                    for (ToolCallInfo call : r.toolCalls) {
                        emitter.onEvent(new AiStreamEvent("tool_call", call));
                    }
                    // 1) 追加助手 tool_calls 消息
                    ObjectNode assistantMsg = JsonNodeFactory.instance.objectNode();
                    assistantMsg.put("role", "assistant");
                    assistantMsg.put("content", null == r.content ? "" : r.content);
                    ArrayNode tcs = assistantMsg.putArray("tool_calls");
                    for (ToolCallInfo call : r.toolCalls) {
                        ObjectNode tc = JsonNodeFactory.instance.objectNode();
                        tc.put("id", call.getId());
                        tc.put("type", "function");
                        if (!isBlank(call.getItemId())) {
                            // OpenAI Responses 协议回填 function_call 项时要带 item id；其它协议不会设置该字段
                            tc.put("item_id", call.getItemId());
                        }
                        ObjectNode fn = tc.putObject("function");
                        fn.put("name", call.getTool());
                        fn.put("arguments", null == call.getArgs() ? "{}" : call.getArgs());
                        tcs.add(tc);
                    }
                    openaiMessages.add(assistantMsg);
                    // 记录思考（工具轮次也可能有思考）
                    if (null != r.reasoning && !r.reasoning.isBlank()) {
                        out.reasoning = (null == out.reasoning ? "" : out.reasoning) + r.reasoning;
                    }
                    // 2) 逐个执行工具，追加 tool 消息
                    for (ToolCallInfo call : r.toolCalls) {
                        JsonNode args = safeArgs(call.getArgs());
                        Map<String, Object> exec = tools.execute(call.getTool(), args);
                        String text;
                        if ("error".equals(exec.get("status"))) {
                            text = String.valueOf(exec.get("error"));
                        } else {
                            text = String.valueOf(exec.get("data"));
                        }
                        text = ContextCompactor.condenseToolResult(call.getTool(), text);
                        call.setStatus("error".equals(exec.get("status")) ? "error" : "success");
                        call.setResult(text);
                        out.tools.add(call);
                        emitter.onEvent(new AiStreamEvent("tool_result", call));

                        ObjectNode toolMsg = JsonNodeFactory.instance.objectNode();
                        toolMsg.put("role", "tool");
                        toolMsg.put("tool_call_id", call.getId());
                        toolMsg.put("content", text);
                        openaiMessages.add(toolMsg);
                    }
                    // 下一轮基于工具结果继续
                    continue;
                }
                // 无工具调用：最终回答
                out.content = null == r.content ? "" : r.content;
                if (null != r.reasoning && !r.reasoning.isBlank()) {
                    out.reasoning = (null == out.reasoning ? "" : out.reasoning) + r.reasoning;
                }
                return out;
            }
            emitter.onEvent(new AiStreamEvent("error", "工具调用次数过多，已自动停止"));
            return out;
        } catch (Exception e) {
            log.error("AI 对话失败", e);
            emitter.onEvent(new AiStreamEvent("error", "AI 对话失败: " + e.getMessage()));
            return out;
        } finally {
            final long now = System.currentTimeMillis();
            out.durationMs = now - startedAt;
            out.thinkMs = thinkStart[0] == 0L ? 0L : (thinkEnd[0] == 0L ? now : thinkEnd[0]) - thinkStart[0];
        }
    }

    /**
     * 一次性补全（无工具、不推送增量），用于生成滚动摘要。
     *
     * @param ref 当前模型
     * @param messages OpenAI 格式消息
     * @return 补全文本
     * @throws Exception 调用失败
     */
    public String complete(AiModelRef ref, List<ObjectNode> messages) throws Exception {
        CompletionResult r = completion(ref, messages, null, false, null, false, null);
        return r.content;
    }

    /**
     * 按协议执行一次补全，解析 SSE 并累积结果。
     */
    private CompletionResult completion(AiModelRef ref, List<ObjectNode> messages,
                                        AiToolRegistry tools, boolean enableTools,
                                        StreamEmitter emitter, boolean emitDeltas,
                                        String reasoningValue) throws Exception {
        String protocol = AiModelRef.normalizeProtocol(ref.getProtocol());
        if (AiModelRef.PROTOCOL_RESPONSES.equals(protocol)) {
            return responsesCompletion(ref, messages, tools, enableTools, emitter, emitDeltas, reasoningValue);
        }
        if (AiModelRef.PROTOCOL_ANTHROPIC.equals(protocol)) {
            return anthropicCompletion(ref, messages, tools, enableTools, emitter, emitDeltas, reasoningValue);
        }
        return chatCompletions(ref, messages, tools, enableTools, emitter, emitDeltas, reasoningValue);
    }

    // =====================================================================================
    // OpenAI Chat Completions
    // =====================================================================================

    private CompletionResult chatCompletions(AiModelRef ref, List<ObjectNode> messages,
                                             AiToolRegistry tools, boolean enableTools,
                                             StreamEmitter emitter, boolean emitDeltas,
                                             String reasoningValue) throws Exception {
        ObjectNode body = JsonNodeFactory.instance.objectNode();
        body.put("model", ref.getModel());
        body.put("stream", true);
        body.putObject("stream_options").put("include_usage", true);
        // 不下发全局 max-token 限制：只有模型自身配置了最大输出时才携带
        Integer mt = maxOutputTokens(ref);
        if (null != mt) {
            body.put("max_tokens", mt);
        }
        ArrayNode msgArr = body.putArray("messages");
        messages.forEach(msgArr::add);
        if (enableTools && null != tools) {
            List<ObjectNode> schemas = tools.listSchemas();
            if (!schemas.isEmpty()) {
                ArrayNode toolsArr = body.putArray("tools");
                schemas.forEach(toolsArr::add);
                body.put("tool_choice", "auto");
            }
        }
        applyReasoning(body, reasoningValue, AiModelRef.PROTOCOL_OPENAI);

        HttpURLConnection conn = post(trimTrailingSlash(ref.getBaseUrl()) + "/chat/completions",
                bearerHeaders(ref), body);
        CompletionResult result = new CompletionResult();
        StringBuilder contentSb = new StringBuilder();
        StringBuilder reasoningSb = new StringBuilder();
        Map<Integer, ToolCallInfo> toolMap = new LinkedHashMap<>();
        boolean streamed = false;
        try (BufferedReader reader = reader(conn)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                String data = line.substring(5).trim();
                if (data.isEmpty()) {
                    continue;
                }
                if ("[DONE]".equals(data)) {
                    break;
                }
                JsonNode json;
                try {
                    json = JsonUtils.readAsJsonNode(data);
                } catch (Exception e) {
                    continue;
                }
                if (null == json) {
                    continue;
                }
                // 没有 choices 且带 error：网关用 200 返回错误体
                String errMsg = json.path("error").path("message").asText("");
                if (!errMsg.isEmpty()) {
                    throw new RuntimeException("LLM 网关返回错误: " + errMsg);
                }
                streamed = true;
                JsonNode choice = json.path("choices").path(0);
                JsonNode delta = choice.path("delta");
                String text = delta.path("content").asText("");
                String reasoning = delta.path("reasoning_content").asText(delta.path("reasoning").asText(""));
                // 同一个分块里可能同时带思考的结尾与正文的开头（网关在两种输出交界处会这样合并）：
                // 必须先推思考再推正文，保持模型真实的输出顺序，否则思考的尾巴会落到正文后面，
                // 前端时间轴就会多出一个只有标点的"思考"节点
                if (!reasoning.isEmpty()) {
                    reasoningSb.append(reasoning);
                    if (emitDeltas) {
                        emitter.onEvent(new AiStreamEvent("reasoning_delta", reasoning));
                    }
                }
                if (!text.isEmpty()) {
                    contentSb.append(text);
                    if (emitDeltas) {
                        emitter.onEvent(new AiStreamEvent("text_delta", text));
                    }
                }
                JsonNode toolCalls = delta.path("tool_calls");
                if (toolCalls.isArray()) {
                    for (JsonNode tc : toolCalls) {
                        int index = tc.path("index").asInt(0);
                        String id = tc.path("id").asText("");
                        String fnName = tc.path("function").path("name").asText("");
                        String fnArgs = tc.path("function").path("arguments").asText("");
                        ToolCallInfo acc = toolMap.get(index);
                        if (null == acc) {
                            acc = new ToolCallInfo(id, fnName, fnArgs);
                            toolMap.put(index, acc);
                        } else {
                            if (!id.isEmpty()) {
                                acc.setId(id);
                            }
                            if (!fnName.isEmpty()) {
                                acc.setTool(fnName);
                            }
                            if (!fnArgs.isEmpty()) {
                                acc.setArgs((null == acc.getArgs() ? "" : acc.getArgs()) + fnArgs);
                            }
                        }
                    }
                }
                String finishReason = choice.path("finish_reason").asText("");
                if (!finishReason.isEmpty() && !"null".equals(finishReason)) {
                    result.finishReason = finishReason;
                }
                JsonNode usage = json.path("usage");
                if (usage.isObject()) {
                    result.promptTokens = Math.max(result.promptTokens, usage.path("prompt_tokens").asInt(0));
                    result.completionTokens = Math.max(result.completionTokens, usage.path("completion_tokens").asInt(0));
                }
            }
        } finally {
            conn.disconnect();
        }
        result.streamed = streamed;
        result.content = contentSb.toString();
        result.reasoning = reasoningSb.toString();
        result.toolCalls = finishToolCalls(new ArrayList<>(toolMap.values()));
        return result;
    }

    // =====================================================================================
    // OpenAI Responses
    // =====================================================================================

    private CompletionResult responsesCompletion(AiModelRef ref, List<ObjectNode> messages,
                                                 AiToolRegistry tools, boolean enableTools,
                                                 StreamEmitter emitter, boolean emitDeltas,
                                                 String reasoningValue) throws Exception {
        ObjectNode body = JsonNodeFactory.instance.objectNode();
        body.put("model", ref.getModel());
        body.put("stream", true);
        ArrayNode input = body.putArray("input");
        for (ObjectNode m : messages) {
            for (ObjectNode item : toResponsesItems(m)) {
                input.add(item);
            }
        }
        Integer mt = maxOutputTokens(ref);
        if (null != mt) {
            body.put("max_output_tokens", mt);
        }
        if (enableTools && null != tools) {
            List<ObjectNode> schemas = tools.listSchemas();
            if (!schemas.isEmpty()) {
                ArrayNode toolsArr = body.putArray("tools");
                for (ObjectNode schema : schemas) {
                    // Chat Completions 的 {type:function, function:{...}} → Responses 的扁平 {type:function, name, ...}
                    JsonNode fn = schema.path("function");
                    ObjectNode t = toolsArr.addObject();
                    t.put("type", "function");
                    t.put("name", fn.path("name").asText(schema.path("name").asText("")));
                    if (fn.hasNonNull("description")) {
                        t.put("description", fn.path("description").asText());
                    }
                    if (fn.has("parameters")) {
                        t.set("parameters", fn.path("parameters"));
                    }
                }
                body.put("tool_choice", "auto");
            }
        }
        applyReasoning(body, reasoningValue, AiModelRef.PROTOCOL_RESPONSES);

        HttpURLConnection conn = post(trimTrailingSlash(ref.getBaseUrl()) + "/responses",
                bearerHeaders(ref), body);
        CompletionResult result = new CompletionResult();
        try (BufferedReader reader = reader(conn)) {
            parseResponsesStream(reader, result, emitter, emitDeltas);
        } finally {
            conn.disconnect();
        }
        return result;
    }

    /**
     * 把 OpenAI Chat Completions 的一条消息转换成 Responses API 的 input 项（可能一对多）
     * @param m OpenAI 格式消息
     * @return input 项列表
     */
    static List<ObjectNode> toResponsesItems(ObjectNode m) {
        List<ObjectNode> out = new ArrayList<>();
        String role = m.path("role").asText("");
        JsonNode content = m.path("content");
        if ("tool".equals(role)) {
            ObjectNode item = JsonNodeFactory.instance.objectNode();
            item.put("type", "function_call_output");
            item.put("call_id", m.path("tool_call_id").asText(""));
            item.put("output", content.isTextual() ? content.asText() : content.toString());
            out.add(item);
            return out;
        }
        if ("assistant".equals(role)) {
            JsonNode toolCalls = m.path("tool_calls");
            boolean hasTools = toolCalls.isArray() && !toolCalls.isEmpty();
            if (hasTools) {
                if (content.isTextual() && !content.asText().isBlank()) {
                    out.add(messageItem("assistant", "output_text", content.asText()));
                }
                for (JsonNode tc : toolCalls) {
                    ObjectNode item = JsonNodeFactory.instance.objectNode();
                    item.put("type", "function_call");
                    if (tc.hasNonNull("item_id")) {
                        item.put("id", tc.path("item_id").asText(""));
                    }
                    item.put("call_id", tc.path("id").asText(""));
                    item.put("name", tc.path("function").path("name").asText(""));
                    item.put("arguments", tc.path("function").path("arguments").asText("{}"));
                    item.put("status", "completed");
                    out.add(item);
                }
                return out;
            }
            out.add(messageItem("assistant", "output_text", content.isTextual() ? content.asText() : ""));
            return out;
        }
        // system / developer / user：统一 input_text
        if (content.isTextual()) {
            out.add(messageItem(role, "input_text", content.asText()));
            return out;
        }
        if (content.isArray()) {
            ObjectNode item = JsonNodeFactory.instance.objectNode();
            item.put("role", "user");
            ArrayNode parts = item.putArray("content");
            for (JsonNode part : content) {
                if ("image_url".equals(part.path("type").asText(""))) {
                    ObjectNode img = parts.addObject();
                    img.put("type", "input_image");
                    img.put("image_url", part.path("image_url").path("url").asText(""));
                } else {
                    ObjectNode txt = parts.addObject();
                    txt.put("type", "input_text");
                    txt.put("text", part.path("text").asText(""));
                }
            }
            out.add(item);
        }
        return out;
    }

    private static ObjectNode messageItem(String role, String contentType, String text) {
        ObjectNode item = JsonNodeFactory.instance.objectNode();
        item.put("role", role);
        ArrayNode parts = item.putArray("content");
        ObjectNode txt = parts.addObject();
        txt.put("type", contentType);
        txt.put("text", null == text ? "" : text);
        return item;
    }

    /**
     * 解析 Responses API 的 SSE 事件流
     * @param reader 响应体
     * @param result 累积结果
     * @param emitter 事件回调
     * @param emitDeltas 是否推送增量
     */
    static void parseResponsesStream(BufferedReader reader, CompletionResult result,
                                     StreamEmitter emitter, boolean emitDeltas) throws Exception {
        StringBuilder contentSb = new StringBuilder();
        StringBuilder reasoningSb = new StringBuilder();
        Map<String, ToolCallInfo> byItem = new LinkedHashMap<>();
        boolean anyDelta = false;
        String line;
        while ((line = reader.readLine()) != null) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String data = line.substring(5).trim();
            if (data.isEmpty()) {
                continue;
            }
            if ("[DONE]".equals(data)) {
                break;
            }
            JsonNode json = JsonUtils.readAsJsonNode(data);
            if (null == json) {
                continue;
            }
            String type = json.path("type").asText("");
            switch (type) {
                case "response.output_text.delta": {
                    String text = json.path("delta").asText("");
                    if (!text.isEmpty()) {
                        anyDelta = true;
                        contentSb.append(text);
                        if (emitDeltas) {
                            emitter.onEvent(new AiStreamEvent("text_delta", text));
                        }
                    }
                    break;
                }
                case "response.reasoning_summary_text.delta":
                case "response.reasoning_text.delta": {
                    String text = json.path("delta").asText("");
                    if (!text.isEmpty()) {
                        anyDelta = true;
                        reasoningSb.append(text);
                        if (emitDeltas) {
                            emitter.onEvent(new AiStreamEvent("reasoning_delta", text));
                        }
                    }
                    break;
                }
                case "response.output_item.added": {
                    JsonNode item = json.path("item");
                    if ("function_call".equals(item.path("type").asText(""))) {
                        ToolCallInfo call = new ToolCallInfo(item.path("call_id").asText(""), item.path("name").asText(""), "");
                        call.setItemId(item.path("id").asText(""));
                        byItem.put(itemKey(call), call);
                    }
                    break;
                }
                case "response.function_call_arguments.delta": {
                    ToolCallInfo call = byItem.get(json.path("item_id").asText(""));
                    if (null != call) {
                        call.setArgs((null == call.getArgs() ? "" : call.getArgs()) + json.path("delta").asText(""));
                    }
                    break;
                }
                case "response.function_call_arguments.done": {
                    ToolCallInfo call = byItem.get(json.path("item_id").asText(""));
                    if (null != call && json.hasNonNull("arguments")) {
                        call.setArgs(json.path("arguments").asText("{}"));
                    }
                    break;
                }
                case "response.output_item.done": {
                    JsonNode item = json.path("item");
                    if ("function_call".equals(item.path("type").asText(""))) {
                        ToolCallInfo call = byItem.get(item.path("id").asText(""));
                        if (null == call) {
                            call = new ToolCallInfo(item.path("call_id").asText(""), item.path("name").asText(""), "");
                            call.setItemId(item.path("id").asText(""));
                            byItem.put(itemKey(call), call);
                        }
                        if (item.hasNonNull("arguments")) {
                            call.setArgs(item.path("arguments").asText("{}"));
                        }
                        if (item.hasNonNull("name") && !item.path("name").asText("").isEmpty()) {
                            call.setTool(item.path("name").asText());
                        }
                    }
                    break;
                }
                case "response.completed":
                case "response.incomplete": {
                    JsonNode response = json.path("response");
                    readResponsesUsage(response.path("usage"), result);
                    String status = response.path("status").asText("");
                    if (!status.isEmpty()) {
                        result.finishReason = status;
                    }
                    if (!anyDelta) {
                        // 网关不支持流式、一次性返回完整 response 的情况
                        readResponsesOutput(response.path("output"), contentSb, reasoningSb, byItem);
                    }
                    break;
                }
                case "response.failed": {
                    JsonNode error = json.path("response").path("error");
                    throw new RuntimeException("LLM 网关返回错误: " + error.path("message").asText(type));
                }
                case "error": {
                    throw new RuntimeException("LLM 网关返回错误: "
                            + json.path("message").asText(json.path("error").path("message").asText(type)));
                }
                default:
                    break;
            }
        }
        result.streamed = anyDelta;
        result.content = contentSb.toString();
        result.reasoning = reasoningSb.toString();
        result.toolCalls = finishToolCalls(new ArrayList<>(byItem.values()));
    }

    /** 非流式返回时从 response.output 读取正文 / 思考 / 工具调用 */
    private static void readResponsesOutput(JsonNode output, StringBuilder contentSb, StringBuilder reasoningSb,
                                            Map<String, ToolCallInfo> byItem) {
        if (!output.isArray()) {
            return;
        }
        for (JsonNode item : output) {
            String type = item.path("type").asText("");
            if ("message".equals(type)) {
                for (JsonNode part : item.path("content")) {
                    if ("output_text".equals(part.path("type").asText("")) || "text".equals(part.path("type").asText(""))) {
                        contentSb.append(part.path("text").asText(""));
                    }
                }
            } else if ("reasoning".equals(type)) {
                for (JsonNode part : item.path("summary")) {
                    reasoningSb.append(part.path("text").asText(""));
                }
            } else if ("function_call".equals(type)) {
                ToolCallInfo call = new ToolCallInfo(item.path("call_id").asText(""), item.path("name").asText(""),
                        item.path("arguments").asText("{}"));
                call.setItemId(item.path("id").asText(""));
                byItem.put(itemKey(call), call);
            }
        }
    }

    private static void readResponsesUsage(JsonNode usage, CompletionResult result) {
        if (!usage.isObject()) {
            return;
        }
        result.promptTokens = Math.max(result.promptTokens, usage.path("input_tokens").asInt(0));
        result.completionTokens = Math.max(result.completionTokens, usage.path("output_tokens").asInt(0));
    }

    private static String itemKey(ToolCallInfo call) {
        return !isBlank(call.getItemId()) ? call.getItemId() : call.getId();
    }

    // =====================================================================================
    // Anthropic Messages
    // =====================================================================================

    private CompletionResult anthropicCompletion(AiModelRef ref, List<ObjectNode> messages,
                                                 AiToolRegistry tools, boolean enableTools,
                                                 StreamEmitter emitter, boolean emitDeltas,
                                                 String reasoningValue) throws Exception {
        ObjectNode body = JsonNodeFactory.instance.objectNode();
        body.put("model", ref.getModel());
        body.put("stream", true);
        // Anthropic 的 max_tokens 是必填：模型未配置最大输出时用协议默认值
        Integer mt = maxOutputTokens(ref);
        body.put("max_tokens", null != mt && mt > 0 ? mt : DEFAULT_MAX_TOKENS);
        List<ObjectNode> converted = new ArrayList<>();
        StringBuilder system = new StringBuilder();
        for (ObjectNode m : messages) {
            toAnthropicMessage(m, converted, system);
        }
        if (system.length() > 0) {
            body.put("system", system.toString().trim());
        }
        ArrayNode arr = body.putArray("messages");
        converted.forEach(arr::add);
        if (enableTools && null != tools) {
            List<ObjectNode> schemas = tools.listSchemas();
            if (!schemas.isEmpty()) {
                ArrayNode toolsArr = body.putArray("tools");
                for (ObjectNode schema : schemas) {
                    JsonNode fn = schema.path("function");
                    ObjectNode t = toolsArr.addObject();
                    t.put("name", fn.path("name").asText(schema.path("name").asText("")));
                    if (fn.hasNonNull("description")) {
                        t.put("description", fn.path("description").asText());
                    }
                    t.set("input_schema", fn.has("parameters") ? fn.path("parameters")
                            : JsonNodeFactory.instance.objectNode());
                }
                body.putObject("tool_choice").put("type", "auto");
            }
        }
        applyReasoning(body, reasoningValue, AiModelRef.PROTOCOL_ANTHROPIC);
        // 开启思考时 budget 必须小于 max_tokens
        JsonNode thinking = body.get("thinking");
        if (null != thinking && thinking.has("budget_tokens")) {
            int budget = thinking.path("budget_tokens").asInt(0);
            if (body.path("max_tokens").asInt(0) <= budget) {
                body.put("max_tokens", budget + 1024);
            }
        }

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "text/event-stream");
        if (!isBlank(ref.getApiKey())) {
            headers.put("x-api-key", ref.getApiKey());
        }
        headers.put("anthropic-version", "2023-06-01");
        HttpURLConnection conn = post(trimTrailingSlash(ref.getBaseUrl()) + "/messages", headers, body);

        CompletionResult result = new CompletionResult();
        String contentType = null == conn.getContentType() ? "" : conn.getContentType();
        if (contentType.contains("application/json")) {
            // 网关不支持流式，直接返回完整 message
            JsonNode message = JsonUtils.readAsJsonNode(readAll(conn.getInputStream()));
            conn.disconnect();
            parseAnthropicMessage(message, result);
            return result;
        }
        try (BufferedReader reader = reader(conn)) {
            parseAnthropicStream(reader, result, emitter, emitDeltas);
        } finally {
            conn.disconnect();
        }
        return result;
    }

    /**
     * 把 OpenAI 格式消息转成 Anthropic Messages 格式；相邻同角色消息合并（tool_result 紧跟上一条也合并进 user）
     * @param m OpenAI 消息
     * @param out 目标消息列表
     * @param system 累积的 system 文本
     */
    static void toAnthropicMessage(ObjectNode m, List<ObjectNode> out, StringBuilder system) {
        String role = m.path("role").asText("");
        JsonNode content = m.path("content");
        if ("system".equals(role) || "developer".equals(role)) {
            if (system.length() > 0) {
                system.append("\n\n");
            }
            system.append(content.isTextual() ? content.asText() : content.toString());
            return;
        }
        ObjectNode msg = JsonNodeFactory.instance.objectNode();
        ArrayNode parts;
        if ("assistant".equals(role)) {
            msg.put("role", "assistant");
            parts = msg.putArray("content");
            if (content.isTextual() && !content.asText().isBlank()) {
                parts.addObject().put("type", "text").put("text", content.asText());
            }
            JsonNode toolCalls = m.path("tool_calls");
            if (toolCalls.isArray()) {
                for (JsonNode tc : toolCalls) {
                    ObjectNode use = parts.addObject();
                    use.put("type", "tool_use");
                    use.put("id", tc.path("id").asText(""));
                    use.put("name", tc.path("function").path("name").asText(""));
                    use.set("input", safeArgs(tc.path("function").path("arguments").asText("{}")));
                }
            }
            if (parts.isEmpty()) {
                parts.addObject().put("type", "text").put("text", "");
            }
            appendOrMerge(out, msg, "assistant");
            return;
        }
        if ("tool".equals(role)) {
            msg.put("role", "user");
            parts = msg.putArray("content");
            ObjectNode res = parts.addObject();
            res.put("type", "tool_result");
            res.put("tool_use_id", m.path("tool_call_id").asText(""));
            res.put("content", content.isTextual() ? content.asText() : content.toString());
            appendOrMerge(out, msg, "user");
            return;
        }
        // user
        msg.put("role", "user");
        parts = msg.putArray("content");
        if (content.isTextual()) {
            parts.addObject().put("type", "text").put("text", content.asText());
        } else if (content.isArray()) {
            for (JsonNode part : content) {
                if ("image_url".equals(part.path("type").asText(""))) {
                    ObjectNode img = parts.addObject();
                    img.put("type", "image");
                    img.set("source", imageSource(part.path("image_url").path("url").asText("")));
                } else {
                    parts.addObject().put("type", "text").put("text", part.path("text").asText(""));
                }
            }
        }
        if (parts.isEmpty()) {
            parts.addObject().put("type", "text").put("text", "");
        }
        appendOrMerge(out, msg, "user");
    }

    private static void appendOrMerge(List<ObjectNode> out, ObjectNode msg, String role) {
        if (!out.isEmpty() && role.equals(out.get(out.size() - 1).path("role").asText())) {
            // Anthropic 要求 user / assistant 交替：相邻同角色消息的 content 合并
            JsonNode lastContent = out.get(out.size() - 1).path("content");
            if (lastContent.isArray()) {
                for (JsonNode part : msg.path("content")) {
                    ((ArrayNode) lastContent).add(part);
                }
                return;
            }
        }
        out.add(msg);
    }

    /** data URL → base64 source；http(s) URL → url source */
    private static ObjectNode imageSource(String url) {
        ObjectNode source = JsonNodeFactory.instance.objectNode();
        Matcher matcher = DATA_URL.matcher(url);
        if (matcher.matches()) {
            source.put("type", "base64");
            source.put("media_type", matcher.group(1));
            source.put("data", matcher.group(2));
        } else {
            source.put("type", "url");
            source.put("url", url);
        }
        return source;
    }

    /**
     * 解析 Anthropic Messages 的 SSE 事件流
     */
    static void parseAnthropicStream(BufferedReader reader, CompletionResult result,
                                     StreamEmitter emitter, boolean emitDeltas) throws Exception {
        StringBuilder contentSb = new StringBuilder();
        StringBuilder reasoningSb = new StringBuilder();
        Map<Integer, ToolCallInfo> toolsByIndex = new LinkedHashMap<>();
        boolean anyDelta = false;
        String line;
        while ((line = reader.readLine()) != null) {
            if (!line.startsWith("data:")) {
                continue;
            }
            String data = line.substring(5).trim();
            if (data.isEmpty()) {
                continue;
            }
            JsonNode json = JsonUtils.readAsJsonNode(data);
            if (null == json) {
                continue;
            }
            String type = json.path("type").asText("");
            switch (type) {
                case "message_start": {
                    JsonNode usage = json.path("message").path("usage");
                    result.promptTokens = Math.max(result.promptTokens, usage.path("input_tokens").asInt(0));
                    break;
                }
                case "content_block_start": {
                    JsonNode block = json.path("content_block");
                    // index 在事件顶层（content_block 里没有）
                    int index = json.path("index").asInt(block.path("index").asInt(0));
                    if ("tool_use".equals(block.path("type").asText(""))) {
                        toolsByIndex.put(index, new ToolCallInfo(block.path("id").asText(""), block.path("name").asText(""), ""));
                    }
                    break;
                }
                case "content_block_delta": {
                    int index = json.path("index").asInt(0);
                    JsonNode delta = json.path("delta");
                    String deltaType = delta.path("type").asText("");
                    if ("text_delta".equals(deltaType)) {
                        String text = delta.path("text").asText("");
                        if (!text.isEmpty()) {
                            anyDelta = true;
                            contentSb.append(text);
                            if (emitDeltas) {
                                emitter.onEvent(new AiStreamEvent("text_delta", text));
                            }
                        }
                    } else if ("thinking_delta".equals(deltaType)) {
                        String text = delta.path("thinking").asText("");
                        if (!text.isEmpty()) {
                            anyDelta = true;
                            reasoningSb.append(text);
                            if (emitDeltas) {
                                emitter.onEvent(new AiStreamEvent("reasoning_delta", text));
                            }
                        }
                    } else if ("input_json_delta".equals(deltaType)) {
                        ToolCallInfo call = toolsByIndex.get(index);
                        if (null != call) {
                            call.setArgs((null == call.getArgs() ? "" : call.getArgs()) + delta.path("partial_json").asText(""));
                        }
                    }
                    break;
                }
                case "message_delta": {
                    JsonNode usage = json.path("usage");
                    result.completionTokens = Math.max(result.completionTokens, usage.path("output_tokens").asInt(0));
                    String stop = json.path("delta").path("stop_reason").asText("");
                    if (!stop.isEmpty()) {
                        result.finishReason = stop;
                    }
                    break;
                }
                case "error": {
                    JsonNode error = json.path("error");
                    throw new RuntimeException("LLM 网关返回错误: " + error.path("message").asText(type));
                }
                default:
                    break;
            }
        }
        result.streamed = anyDelta;
        result.content = contentSb.toString();
        result.reasoning = reasoningSb.toString();
        result.toolCalls = finishToolCalls(new ArrayList<>(toolsByIndex.values()));
    }

    /** 非流式返回的完整 message 对象 */
    private static void parseAnthropicMessage(JsonNode message, CompletionResult result) {
        if (null == message) {
            return;
        }
        StringBuilder contentSb = new StringBuilder();
        StringBuilder reasoningSb = new StringBuilder();
        List<ToolCallInfo> calls = new ArrayList<>();
        for (JsonNode block : message.path("content")) {
            String type = block.path("type").asText("");
            if ("text".equals(type)) {
                contentSb.append(block.path("text").asText(""));
            } else if ("thinking".equals(type)) {
                reasoningSb.append(block.path("thinking").asText(""));
            } else if ("tool_use".equals(type)) {
                calls.add(new ToolCallInfo(block.path("id").asText(""), block.path("name").asText(""),
                        block.path("input").toString()));
            }
        }
        JsonNode usage = message.path("usage");
        result.promptTokens = usage.path("input_tokens").asInt(0);
        result.completionTokens = usage.path("output_tokens").asInt(0);
        result.finishReason = message.path("stop_reason").asText("");
        result.content = contentSb.toString();
        result.reasoning = reasoningSb.toString();
        result.toolCalls = finishToolCalls(calls);
    }

    // =====================================================================================
    // 公共部分
    // =====================================================================================

    /**
     * 推理等级参数落到请求体：
     * 参数值是 JSON 对象时直接合并进请求体（如 {"thinking":{"type":"disabled"}}）；
     * 否则 OpenAI Chat Completions 用 reasoning_effort，Responses 用 reasoning.effort，
     * Anthropic 用 thinking.budget_tokens（数字直接当预算，off/none 等表示关闭，其它档位按预设预算）。
     */
    static void applyReasoning(ObjectNode body, String value, String protocol) {
        if (isBlank(value)) {
            return;
        }
        String v = value.trim();
        if (v.startsWith("{")) {
            JsonNode node = JsonUtils.readAsJsonNode(v);
            if (null != node && node.isObject()) {
                body.setAll((ObjectNode) node);
            }
            return;
        }
        if (AiModelRef.PROTOCOL_RESPONSES.equals(protocol)) {
            body.putObject("reasoning").put("effort", v);
            return;
        }
        if (AiModelRef.PROTOCOL_ANTHROPIC.equals(protocol)) {
            int budget = anthropicBudget(v);
            if (budget > 0) {
                body.putObject("thinking").put("type", "enabled").put("budget_tokens", budget);
            }
            return;
        }
        body.put("reasoning_effort", v);
    }

    /** Anthropic 思考预算：数字直接用；关闭类档位返回 0；其它按 low/medium/high 预设 */
    static int anthropicBudget(String value) {
        String v = value.trim().toLowerCase(Locale.ROOT);
        if ("off".equals(v) || "none".equals(v) || "disabled".equals(v) || "关闭".equals(v) || "关闭思考".equals(v)) {
            return 0;
        }
        if (v.matches("\\d+")) {
            return Integer.parseInt(v);
        }
        switch (v) {
            case "low":
                return 2048;
            case "high":
                return 24576;
            case "xhigh":
            case "max":
                return 49152;
            default:
                return 8192;
        }
    }

    /** 单次请求的最大输出 token：模型未配置时默认 32K */
    private static Integer maxOutputTokens(AiModelRef ref) {
        Integer mt = ref.getMaxOutputTokens();
        return null != mt && mt > 0 ? mt : DEFAULT_MAX_TOKENS;
    }

    private static Map<String, String> bearerHeaders(AiModelRef ref) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("Accept", "text/event-stream");
        if (!isBlank(ref.getApiKey())) {
            headers.put("Authorization", "Bearer " + ref.getApiKey());
        }
        return headers;
    }

    /** 发送 JSON 请求并检查状态码 */
    private static HttpURLConnection post(String url, Map<String, String> headers, ObjectNode body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(120000);
        for (Map.Entry<String, String> h : headers.entrySet()) {
            conn.setRequestProperty(h.getKey(), h.getValue());
        }
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(JsonUtils.toJsonBytes(body));
            os.flush();
        }
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            String responseText = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            conn.disconnect();
            // 模型不支持这么大的 max_tokens（超出模型上限）时，去掉该参数重试一次，交给提供方用默认值
            if (code == 400 && (body.has("max_tokens") || body.has("max_output_tokens"))
                    && (responseText.contains("max_tokens") || responseText.contains("max_output_tokens")
                        || responseText.contains("max completion tokens") || responseText.contains("maximum"))) {
                body.remove("max_tokens");
                body.remove("max_output_tokens");
                return post(url, headers, body);
            }
            throw new RuntimeException("LLM 网关返回 " + code + ": " + responseText);
        }
        return conn;
    }

    private static BufferedReader reader(HttpURLConnection conn) throws Exception {
        return new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
    }

    /** 补齐工具调用：空参数补 {}，空 id 生成一个；没有工具调用返回 null */
    private static List<ToolCallInfo> finishToolCalls(List<ToolCallInfo> calls) {
        if (calls.isEmpty()) {
            return null;
        }
        for (ToolCallInfo call : calls) {
            if (null == call.getArgs() || call.getArgs().isBlank()) {
                call.setArgs("{}");
            }
            if (null == call.getId() || call.getId().isBlank()) {
                call.setId("call_" + System.nanoTime());
            }
        }
        return calls;
    }

    private void emitUsage(StreamEmitter emitter, CompletionResult r) {
        if (r.promptTokens > 0 || r.completionTokens > 0) {
            Map<String, Object> usage = new LinkedHashMap<>();
            usage.put("promptTokens", r.promptTokens);
            usage.put("completionTokens", r.completionTokens);
            usage.put("totalTokens", r.promptTokens + r.completionTokens);
            emitter.onEvent(new AiStreamEvent("usage", usage));
        }
    }

    private static JsonNode safeArgs(String args) {
        if (null == args || args.isBlank()) {
            return JsonNodeFactory.instance.objectNode();
        }
        try {
            JsonNode node = JsonUtils.readAsJsonNode(args);
            return null != node && node.isObject() ? node : JsonNodeFactory.instance.objectNode();
        } catch (Exception e) {
            return JsonNodeFactory.instance.objectNode();
        }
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

    private static String trimTrailingSlash(String s) {
        return null == s ? "" : s.replaceAll("/+$", "");
    }

    private static boolean isBlank(String s) {
        return null == s || s.trim().isEmpty();
    }

    /**
     * 流式事件回调接口。
     */
    public interface StreamEmitter {
        void onEvent(AiStreamEvent event);
    }
}

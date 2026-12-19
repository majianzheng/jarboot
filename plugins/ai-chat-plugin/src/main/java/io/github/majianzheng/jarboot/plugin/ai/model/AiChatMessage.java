package io.github.majianzheng.jarboot.plugin.ai.model;

import java.util.List;
import java.util.Map;

/**
 * 对话消息（OpenAI 兼容格式 + UI 展示所需的思考/工具轨迹）。
 *
 * <p>assistant 消息可携带 {@code reasoning}（思考过程）与 {@code tools}（本轮工具调用轨迹）。
 * 重建 LLM 上下文时，带 tools 的 assistant 消息会展开为：
 * assistant(tool_calls) → tool(result)... → assistant(最终回答)。</p>
 *
 * @author majianzheng
 */
public class AiChatMessage {
    /** role：system / user / assistant / tool */
    private String role;
    /** 文本内容 */
    private String content;
    /** assistant 需要回传给模型时携带的消息 id */
    private String messageId;
    /** assistant 的思考过程（仅展示，不回传模型） */
    private String reasoning;
    /** assistant 本轮的工具调用轨迹（展开为 tool_calls + tool 结果回传模型） */
    private List<ToolCallInfo> tools;
    /** user 消息附带的附件（图片/文档元数据，用于回放） */
    private List<AiAttachment> files;
    /** 消息时间（毫秒时间戳）：user 为发送时间，assistant 为回答完成时间；历史回放时展示 */
    private Long timestamp;
    /** assistant：本轮回答总耗时（毫秒，含工具调用） */
    private Long durationMs;
    /** assistant：思考阶段耗时（毫秒） */
    private Long thinkMs;
    /** assistant：token 用量（promptTokens / completionTokens / totalTokens） */
    private Map<String, Object> usage;

    public AiChatMessage() {
    }

    public AiChatMessage(String role, String content) {
        this.role = role;
        this.content = content;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getReasoning() {
        return reasoning;
    }

    public void setReasoning(String reasoning) {
        this.reasoning = reasoning;
    }

    public List<AiAttachment> getFiles() {
        return files;
    }

    public void setFiles(List<AiAttachment> files) {
        this.files = files;
    }

    public List<ToolCallInfo> getTools() {
        return tools;
    }

    public void setTools(List<ToolCallInfo> tools) {
        this.tools = tools;
    }

    public Long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Long timestamp) {
        this.timestamp = timestamp;
    }

    public Long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Long durationMs) {
        this.durationMs = durationMs;
    }

    public Long getThinkMs() {
        return thinkMs;
    }

    public void setThinkMs(Long thinkMs) {
        this.thinkMs = thinkMs;
    }

    public Map<String, Object> getUsage() {
        return usage;
    }

    public void setUsage(Map<String, Object> usage) {
        this.usage = usage;
    }
}

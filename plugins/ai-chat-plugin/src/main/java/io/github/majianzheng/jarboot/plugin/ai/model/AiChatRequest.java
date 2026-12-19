package io.github.majianzheng.jarboot.plugin.ai.model;

import java.util.List;

/**
 * 对话请求（前端发起）。
 *
 * @author majianzheng
 */
public class AiChatRequest {
    /** 会话 id，同一会话内连续对话保留上下文 */
    private String sessionId;
    /** 用户输入 */
    private String message;
    /** 完整上下文（前端每次携带全部历史） */
    private List<AiChatMessage> messages;
    /** 本轮附带的附件（图片/文档） */
    private List<AiAttachment> attachments;
    /** 本轮使用的推理等级档位（为空用配置里的当前档位） */
    private String reasoningLevel;

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public List<AiChatMessage> getMessages() {
        return messages;
    }

    public void setMessages(List<AiChatMessage> messages) {
        this.messages = messages;
    }

    public List<AiAttachment> getAttachments() {
        return attachments;
    }

    public void setAttachments(List<AiAttachment> attachments) {
        this.attachments = attachments;
    }

    public String getReasoningLevel() {
        return reasoningLevel;
    }

    public void setReasoningLevel(String reasoningLevel) {
        this.reasoningLevel = reasoningLevel;
    }
}

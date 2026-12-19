package io.github.majianzheng.jarboot.plugin.ai.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 会话：元信息 + 全部消息 + 滚动摘要（上下文压缩的结果）。
 *
 * <p>持久化在 {@code ${JARBOOT_HOME}/data/ai-chat/sessions/<id>.json}。
 * {@code summary} 覆盖 {@code messages[0 .. summarizedCount-1]}；未覆盖的部分参与上下文窗口规划。</p>
 *
 * @author majianzheng
 */
public class AiSession {
    private String id = "";
    /** 标题（默认取首条用户消息前 30 字） */
    private String title = "";
    private long createdAt;
    private long updatedAt;
    /** 滚动摘要（可能为空） */
    private String summary = "";
    /** summary 已覆盖的消息条数 */
    private int summarizedCount = 0;
    /** 全部消息（user / assistant / tool），按时间正序 */
    private List<AiChatMessage> messages = new ArrayList<>();

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public int getSummarizedCount() {
        return summarizedCount;
    }

    public void setSummarizedCount(int summarizedCount) {
        this.summarizedCount = summarizedCount;
    }

    public List<AiChatMessage> getMessages() {
        return messages;
    }

    public void setMessages(List<AiChatMessage> messages) {
        this.messages = messages;
    }
}

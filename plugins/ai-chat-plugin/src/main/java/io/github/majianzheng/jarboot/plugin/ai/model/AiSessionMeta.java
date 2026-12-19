package io.github.majianzheng.jarboot.plugin.ai.model;

/**
 * 会话列表项（侧边栏用）：只含元信息，不含消息正文。
 *
 * @author majianzheng
 */
public class AiSessionMeta {
    private String id = "";
    private String title = "";
    private long createdAt;
    private long updatedAt;
    private int messageCount;
    /** 是否已有滚动摘要（用于展示「已压缩」标记） */
    private boolean compacted;
    /** 是否为固定的「主对话」会话（置顶、不可删除） */
    private boolean main;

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

    public int getMessageCount() {
        return messageCount;
    }

    public void setMessageCount(int messageCount) {
        this.messageCount = messageCount;
    }

    public boolean isCompacted() {
        return compacted;
    }

    public void setCompacted(boolean compacted) {
        this.compacted = compacted;
    }

    public boolean isMain() {
        return main;
    }

    public void setMain(boolean main) {
        this.main = main;
    }
}

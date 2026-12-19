package io.github.majianzheng.jarboot.plugin.ai.model;

/**
 * 流式事件（后端 -> 前端）。以换行分隔的 JSON 推送给插件页面。
 *
 * <p>事件类型：</p>
 * <ul>
 *   <li>{@code reasoning_delta}：模型思考增量</li>
 *   <li>{@code text_delta}：正文增量</li>
 *   <li>{@code tool_call}：模型发起工具调用</li>
 *   <li>{@code tool_result}：工具执行结果</li>
 *   <li>{@code message_start}：助手消息开始</li>
 *   <li>{@code message_end}：本轮回答结束</li>
 *   <li>{@code error}：出错</li>
 * </ul>
 *
 * @author majianzheng
 */
public class AiStreamEvent {
    private String type;
    private Object data;
    private String message;

    public AiStreamEvent() {
    }

    public AiStreamEvent(String type, Object data) {
        this.type = type;
        this.data = data;
    }

    public AiStreamEvent(String type, String message) {
        this.type = type;
        this.message = message;
        this.data = message;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Object getData() {
        return data;
    }

    public void setData(Object data) {
        this.data = data;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}

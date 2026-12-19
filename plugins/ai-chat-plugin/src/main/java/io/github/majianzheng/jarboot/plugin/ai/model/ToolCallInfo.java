package io.github.majianzheng.jarboot.plugin.ai.model;

/**
 * 工具调用卡片的描述（对前端暴露的工具执行状态）。
 *
 * @author majianzheng
 */
public class ToolCallInfo {
    /** 工具调用 id（用于把调用与结果关联起来） */
    private String id;
    /** OpenAI Responses 协议里 function_call 项的 item id（回填历史时需要；其它协议为空） */
    private String itemId;
    /** 工具名 */
    private String tool;
    /** 入参 JSON（字符串） */
    private String args;
    /** 状态：running / success / error */
    private String status = "running";
    /** 结果文本 */
    private String result;

    public ToolCallInfo() {
    }

    public ToolCallInfo(String id, String tool, String args) {
        this.id = id;
        this.tool = tool;
        this.args = args;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getItemId() {
        return itemId;
    }

    public void setItemId(String itemId) {
        this.itemId = itemId;
    }

    public String getTool() {
        return tool;
    }

    public void setTool(String tool) {
        this.tool = tool;
    }

    public String getArgs() {
        return args;
    }

    public void setArgs(String args) {
        this.args = args;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getResult() {
        return result;
    }

    public void setResult(String result) {
        this.result = result;
    }
}

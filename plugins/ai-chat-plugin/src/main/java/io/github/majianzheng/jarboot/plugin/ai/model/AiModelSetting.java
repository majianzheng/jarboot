package io.github.majianzheng.jarboot.plugin.ai.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 单个模型的参数配置（参考 abyss / hx_soft_platform 的模型面板）：
 * 模型 ID、显示名、上下文窗口、最大输出 token、输入类型、推理等级。
 *
 * <p>自定义提供方的模型列表就是这些配置的集合（提供方不一定有 /models 接口，由用户自己填写）；
 * 官方提供方的模型 ID 来自 /models，这里的配置只作为某个模型的参数覆盖。</p>
 *
 * @author majianzheng
 */
public class AiModelSetting {
    /** 模型 ID（请求里的 model） */
    private String model = "";
    /** 显示名，可留空 */
    private String name = "";
    /** 上下文窗口（token），为空用全局设置 */
    private Integer contextWindow;
    /** 最大输出 token 数，为空用全局设置 */
    private Integer maxOutputTokens;
    /** 输入类型：文本 */
    private Boolean inputText = true;
    /** 输入类型：图片（视觉） */
    private Boolean inputImage = true;
    /** 是否启用推理等级 */
    private Boolean reasoningEnabled = false;
    /** 推理等级档位 → API 参数值 */
    private List<AiReasoningLevel> reasoningLevels = new ArrayList<>();

    public AiModelSetting() {
    }

    public AiModelSetting(String model) {
        this.model = model;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Integer getContextWindow() {
        return contextWindow;
    }

    public void setContextWindow(Integer contextWindow) {
        this.contextWindow = contextWindow;
    }

    public Integer getMaxOutputTokens() {
        return maxOutputTokens;
    }

    public void setMaxOutputTokens(Integer maxOutputTokens) {
        this.maxOutputTokens = maxOutputTokens;
    }

    public Boolean getInputText() {
        return inputText;
    }

    public void setInputText(Boolean inputText) {
        this.inputText = inputText;
    }

    public Boolean getInputImage() {
        return inputImage;
    }

    public void setInputImage(Boolean inputImage) {
        this.inputImage = inputImage;
    }

    public Boolean getReasoningEnabled() {
        return reasoningEnabled;
    }

    public void setReasoningEnabled(Boolean reasoningEnabled) {
        this.reasoningEnabled = reasoningEnabled;
    }

    public List<AiReasoningLevel> getReasoningLevels() {
        return reasoningLevels;
    }

    public void setReasoningLevels(List<AiReasoningLevel> reasoningLevels) {
        this.reasoningLevels = null == reasoningLevels ? new ArrayList<>() : reasoningLevels;
    }

    /** 显示名优先，否则模型 ID */
    public String displayName() {
        return null == name || name.isBlank() ? model : name.trim();
    }
}

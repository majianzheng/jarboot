package io.github.majianzheng.jarboot.plugin.ai.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 解析后的「当前可用模型」：提供方 + 模型目录项的合并结果，供 LLM 客户端直接使用。
 *
 * @author majianzheng
 */
public class AiModelRef {
    private String providerKey = "";
    private String providerLabel = "";
    private String baseUrl = "";
    private String apiKey = "";
    private String model = "";
    private String modelLabel = "";
    private Integer contextWindow;
    private Integer maxOutputTokens;
    private String tokenizer = "char";
    /** API 协议：openai-completions / openai-responses / anthropic */
    private String protocol = "openai-completions";
    /** 模型是否支持图片输入 */
    private boolean inputImage = true;
    /** 是否启用推理等级 */
    private boolean reasoningEnabled = false;
    /** 推理等级档位 → API 参数值 */
    private List<AiReasoningLevel> reasoningLevels = new ArrayList<>();
    /** baseUrl 与 model 是否齐备 */
    private boolean valid = false;

    /** 支持的协议：OpenAI Chat Completions（默认） */
    public static final String PROTOCOL_OPENAI = "openai-completions";
    /** 支持的协议：OpenAI Responses */
    public static final String PROTOCOL_RESPONSES = "openai-responses";
    /** 支持的协议：Anthropic Messages */
    public static final String PROTOCOL_ANTHROPIC = "anthropic";

    /** 协议是否可识别；未知协议按 OpenAI Chat Completions 处理 */
    public static String normalizeProtocol(String protocol) {
        if (null == protocol || protocol.isBlank()) {
            return PROTOCOL_OPENAI;
        }
        String p = protocol.trim().toLowerCase();
        if (PROTOCOL_RESPONSES.equals(p) || "openai_responses".equals(p) || "responses".equals(p)) {
            return PROTOCOL_RESPONSES;
        }
        if (PROTOCOL_ANTHROPIC.equals(p) || "anthropic-messages".equals(p) || "anthropic_messages".equals(p)) {
            return PROTOCOL_ANTHROPIC;
        }
        return PROTOCOL_OPENAI;
    }

    /**
     * 按档位取 API 参数值
     * @param level 档位名，为空取第一档
     * @return 参数值；没有配置档位时返回 null
     */
    public String reasoningValue(String level) {
        if (!reasoningEnabled || null == reasoningLevels || reasoningLevels.isEmpty()) {
            return null;
        }
        for (AiReasoningLevel l : reasoningLevels) {
            if (null != l && null != level && !level.isBlank() && level.trim().equalsIgnoreCase(l.getLevel())) {
                return l.getValue();
            }
        }
        if (null == level || level.isBlank()) {
            return reasoningLevels.get(0).getValue();
        }
        return null;
    }

    public String getProviderKey() {
        return providerKey;
    }

    public void setProviderKey(String providerKey) {
        this.providerKey = providerKey;
    }

    public String getProviderLabel() {
        return providerLabel;
    }

    public void setProviderLabel(String providerLabel) {
        this.providerLabel = providerLabel;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getModelLabel() {
        return modelLabel;
    }

    public void setModelLabel(String modelLabel) {
        this.modelLabel = modelLabel;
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

    public String getTokenizer() {
        return tokenizer;
    }

    public void setTokenizer(String tokenizer) {
        this.tokenizer = tokenizer;
    }

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }

    public boolean isInputImage() {
        return inputImage;
    }

    public void setInputImage(boolean inputImage) {
        this.inputImage = inputImage;
    }

    public boolean isReasoningEnabled() {
        return reasoningEnabled;
    }

    public void setReasoningEnabled(boolean reasoningEnabled) {
        this.reasoningEnabled = reasoningEnabled;
    }

    public List<AiReasoningLevel> getReasoningLevels() {
        return reasoningLevels;
    }

    public void setReasoningLevels(List<AiReasoningLevel> reasoningLevels) {
        this.reasoningLevels = null == reasoningLevels ? new ArrayList<>() : reasoningLevels;
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }
}

package io.github.majianzheng.jarboot.plugin.ai.model;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模型提供方（对应参考项目「模型」页的 provider 卡片）。
 *
 * <p><b>官方提供方</b>（DeepSeek / 智谱 GLM / 通义千问 / Kimi / 豆包）只需填写 API Key，
 * <b>模型列表由其 {@code /models} 接口自动获取</b>，不提供手工维护的模型目录；
 * <b>自定义提供方</b>额外填写 Base URL。</p>
 *
 * @author majianzheng
 */
public class AiProvider {
    /** 提供方 key（presets 固定；自定义可为 custom_xxx） */
    private String key = "";
    /** 显示名 */
    private String label = "";
    /** 是否自定义提供方 */
    private Boolean custom = false;
    /** OpenAI 兼容 Base URL（官方提供方固定，自定义可编辑） */
    private String baseUrl = "";
    /** API Key */
    private String apiKey = "";
    /** API 协议：openai-completions（Chat Completions）/ openai-responses / anthropic */
    private String protocol = "openai-completions";
    /** 自定义提供方的显示名 */
    private String displayName = "";
    /** 从提供方 {@code /models} 接口获取的模型 ID 列表（缓存，非用户配置） */
    private List<String> models = new ArrayList<>();
    /**
     * 用户维护的模型参数配置（自定义提供方的模型列表就是它；官方提供方只是对某个模型的参数覆盖）。
     * 为空表示尚未自定义过任何模型参数。
     */
    private List<AiModelSetting> modelSettings = new ArrayList<>();
    /**
     * 用户从列表里删掉的模型 ID：再次「获取可用模型」时跳过它们，避免删掉的模型因为接口仍返回而又回来；
     * 手动重新添加同名模型时从中移除
     */
    private List<String> hiddenModels = new ArrayList<>();
    /** 模型列表获取时间（毫秒时间戳） */
    private Long modelsFetchedAt;
    /** 是否已配置（填了 API Key） */
    private Boolean configured = false;
    /**
     * 官方提供方各协议对应的 Base URL（协议 → URL）；自定义提供方为空，直接用 {@link #baseUrl}。
     * 非空时 {@link #baseUrl} 必须是其中与当前 {@link #protocol} 对应的那一个。
     */
    private Map<String, String> endpoints = new LinkedHashMap<>();
    /** 官方提供方拉取模型列表（/models）用的地址，始终是 OpenAI 兼容接口 */
    private String modelsUrl = "";

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public Boolean getCustom() {
        return custom;
    }

    public void setCustom(Boolean custom) {
        this.custom = custom;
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

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public List<String> getModels() {
        return models;
    }

    public void setModels(List<String> models) {
        this.models = models;
    }

    /**
     * 兼容旧版配置：早期 models 是 [{model, name, ...}] 对象数组，新版统一为模型 ID 字符串数组。
     */
    @JsonSetter("models")
    public void setModelsFromJson(JsonNode node) {
        List<String> out = new ArrayList<>();
        if (null != node && node.isArray()) {
            for (JsonNode n : node) {
                if (n.isObject()) {
                    String id = n.path("model").asText(n.path("id").asText(""));
                    if (!id.isBlank()) {
                        out.add(id);
                    }
                } else if (n.isValueNode()) {
                    String id = n.asText("");
                    if (!id.isBlank()) {
                        out.add(id);
                    }
                }
            }
        }
        this.models = out;
    }

    public Long getModelsFetchedAt() {
        return modelsFetchedAt;
    }

    public List<AiModelSetting> getModelSettings() {
        return modelSettings;
    }

    public void setModelSettings(List<AiModelSetting> modelSettings) {
        this.modelSettings = null == modelSettings ? new ArrayList<>() : modelSettings;
    }

    public List<String> getHiddenModels() {
        return hiddenModels;
    }

    public void setHiddenModels(List<String> hiddenModels) {
        this.hiddenModels = null == hiddenModels ? new ArrayList<>() : hiddenModels;
    }

    public void setModelsFetchedAt(Long modelsFetchedAt) {
        this.modelsFetchedAt = modelsFetchedAt;
    }

    public Boolean getConfigured() {
        return configured;
    }

    public Map<String, String> getEndpoints() {
        return endpoints;
    }

    public void setEndpoints(Map<String, String> endpoints) {
        this.endpoints = null == endpoints ? new LinkedHashMap<>() : endpoints;
    }

    public String getModelsUrl() {
        return modelsUrl;
    }

    public void setModelsUrl(String modelsUrl) {
        this.modelsUrl = null == modelsUrl ? "" : modelsUrl;
    }

    public void setConfigured(Boolean configured) {
        this.configured = configured;
    }
}

package io.github.majianzheng.jarboot.plugin.ai.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * AI 模型配置（提供方 + 当前模型 + 搜索/脚本工具开关）。
 *
 * <p>官方提供方只需 API Key，模型列表由 {@code GET /models} 自动获取并缓存；
 * 自定义提供方额外填写 Base URL。</p>
 *
 * <p>对话参数（温度 / 最大输出 / 系统提示词 / 工具开关 / 全局上下文窗口）已移除：
 * 不再下发 max-token 限制，系统提示词固定使用内置角色，工具始终启用（仅保留 disabledTools 黑名单）。
 * 旧配置文件里残留的这些键在反序列化时被忽略，不会导致加载失败。</p>
 *
 * @author majianzheng
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AiModelConfig {
    /** 提供方列表 */
    private List<AiProvider> providers = new ArrayList<>();
    /** 当前选中的提供方 key */
    private String currentProvider = "";
    /** 当前选中的模型 ID（来自提供方 /models 接口） */
    private String currentModel = "";
    /** 当前选中的推理等级档位（模型启用了推理等级时有效，为空取第一档） */
    private String currentReasoningLevel = "";

    // ---- 对话行为 ----
    /** 是否展示思考过程 */
    private Boolean enableReasoning = true;
    /** 工具调用最大轮次 */
    private Integer maxToolRounds = 8;
    /** 禁用的工具名列表 */
    private List<String> disabledTools = new ArrayList<>();

    // ---- 上下文与压缩 ----
    /** 是否启用上下文压缩（滚动摘要） */
    private Boolean enableCompact = true;
    /** 触发压缩的窗口占用比例（默认 0.8） */
    private Double compactThreshold = 0.8;
    /** 分词算法：deepseek / cl100k / char（估算用） */
    private String tokenizer = "char";

    // ---- 联网搜索 ----
    /** 搜索来源顺序：parallel（免费 MCP）/ bing / baidu */
    private List<String> searchProviders = new ArrayList<>(Arrays.asList("parallel", "bing", "baidu"));
    /** Parallel Search API Key（可选，留空即匿名免费调用） */
    private String parallelApiKey = "";

    // ---- 脚本执行工具 ----
    /** 默认脚本类型：auto / powershell / gitbash / wsl / bash */
    private String scriptShell = "auto";
    /** 脚本执行超时（秒） */
    private Integer scriptTimeoutSeconds = 60;
    /** 是否启用脚本执行工具 */
    private Boolean enableScriptTool = true;
    /** 是否启用 workspace 文件检索工具 */
    private Boolean enableWorkspaceTool = true;
    /** 是否把图片附件发送给模型（需模型支持视觉） */
    private Boolean enableVision = true;

    public List<AiProvider> getProviders() {
        return providers;
    }

    public void setProviders(List<AiProvider> providers) {
        this.providers = providers;
    }

    public String getCurrentProvider() {
        return currentProvider;
    }

    public void setCurrentProvider(String currentProvider) {
        this.currentProvider = currentProvider;
    }

    public String getCurrentModel() {
        return currentModel;
    }

    public void setCurrentModel(String currentModel) {
        this.currentModel = currentModel;
    }

    public String getCurrentReasoningLevel() {
        return currentReasoningLevel;
    }

    public void setCurrentReasoningLevel(String currentReasoningLevel) {
        this.currentReasoningLevel = currentReasoningLevel;
    }

    public Boolean getEnableReasoning() {
        return enableReasoning;
    }

    public void setEnableReasoning(Boolean enableReasoning) {
        this.enableReasoning = enableReasoning;
    }

    public Integer getMaxToolRounds() {
        return maxToolRounds;
    }

    public void setMaxToolRounds(Integer maxToolRounds) {
        this.maxToolRounds = maxToolRounds;
    }

    public List<String> getDisabledTools() {
        return disabledTools;
    }

    public void setDisabledTools(List<String> disabledTools) {
        this.disabledTools = disabledTools;
    }

    public Boolean getEnableCompact() {
        return enableCompact;
    }

    public void setEnableCompact(Boolean enableCompact) {
        this.enableCompact = enableCompact;
    }

    public Double getCompactThreshold() {
        return compactThreshold;
    }

    public void setCompactThreshold(Double compactThreshold) {
        this.compactThreshold = compactThreshold;
    }

    public String getTokenizer() {
        return tokenizer;
    }

    public void setTokenizer(String tokenizer) {
        this.tokenizer = tokenizer;
    }

    public List<String> getSearchProviders() {
        return searchProviders;
    }

    public void setSearchProviders(List<String> searchProviders) {
        this.searchProviders = searchProviders;
    }

    public String getParallelApiKey() {
        return parallelApiKey;
    }

    public void setParallelApiKey(String parallelApiKey) {
        this.parallelApiKey = parallelApiKey;
    }

    public String getScriptShell() {
        return scriptShell;
    }

    public void setScriptShell(String scriptShell) {
        this.scriptShell = scriptShell;
    }

    public Integer getScriptTimeoutSeconds() {
        return scriptTimeoutSeconds;
    }

    public void setScriptTimeoutSeconds(Integer scriptTimeoutSeconds) {
        this.scriptTimeoutSeconds = scriptTimeoutSeconds;
    }

    public Boolean getEnableScriptTool() {
        return enableScriptTool;
    }

    public void setEnableScriptTool(Boolean enableScriptTool) {
        this.enableScriptTool = enableScriptTool;
    }

    public Boolean getEnableVision() {
        return enableVision;
    }

    public void setEnableVision(Boolean enableVision) {
        this.enableVision = enableVision;
    }

    public Boolean getEnableWorkspaceTool() {
        return enableWorkspaceTool;
    }

    public void setEnableWorkspaceTool(Boolean enableWorkspaceTool) {
        this.enableWorkspaceTool = enableWorkspaceTool;
    }
}

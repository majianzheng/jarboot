package io.github.majianzheng.jarboot.plugin.ai.service;

import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import io.github.majianzheng.jarboot.plugin.ai.model.AiProvider;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置提供方预设：DeepSeek / 智谱 GLM / 通义千问 / Kimi / 豆包。
 *
 * <p>官方提供方固定「各协议的 Base URL」（只提供官方文档声明支持的协议，见各预设的 endpoints），不内置任何「模型目录」——模型列表由各提供方的
 * {@code GET /models} 接口自动获取（见 {@link AiConfigService#fetchModels}），
 * 避免凭空填写不存在的模型 ID。</p>
 *
 * <p>自建网关（如内网的 vLLM / one-api）不属于预设，由用户以「自定义提供方」自行添加；
 * 旧配置里以预设 key 保存过的提供方，移出预设后自动按自定义提供方加载，数据不丢。</p>
 *
 * @author majianzheng
 */
public final class AiProviders {
    private AiProviders() {
    }

    /** 预设提供方（key / label / baseUrl） */
    private static final List<AiProvider> PRESETS = new ArrayList<>();

    static {
        // 各协议的 Base URL 均来自提供方官方文档；LlmClient 会在后面拼 /chat/completions、/responses、/messages，
        // 所以 Anthropic 协议写到 .../v1（官方 SDK 的 baseURL 不带 /v1，由 SDK 自己补）
        PRESETS.add(preset("deepseek", "DeepSeek", "https://api.deepseek.com/v1/models",
                endpoints("openai-completions", "https://api.deepseek.com/v1",
                        AiModelRef.PROTOCOL_ANTHROPIC, "https://api.deepseek.com/anthropic/v1")));
        PRESETS.add(preset("zhipu", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4/models",
                endpoints("openai-completions", "https://open.bigmodel.cn/api/paas/v4",
                        AiModelRef.PROTOCOL_RESPONSES, "https://open.bigmodel.cn/api/v1",
                        AiModelRef.PROTOCOL_ANTHROPIC, "https://open.bigmodel.cn/api/anthropic/v1")));
        PRESETS.add(preset("qwen", "通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1/models",
                endpoints("openai-completions", "https://dashscope.aliyuncs.com/compatible-mode/v1")));
        PRESETS.add(preset("moonshot", "Kimi Moonshot", "https://api.moonshot.cn/v1/models",
                endpoints("openai-completions", "https://api.moonshot.cn/v1",
                        AiModelRef.PROTOCOL_RESPONSES, "https://api.moonshot.cn/v1",
                        AiModelRef.PROTOCOL_ANTHROPIC, "https://api.moonshot.cn/anthropic/v1")));
        PRESETS.add(preset("doubao", "豆包", "https://ark.cn-beijing.volces.com/api/v3/models",
                endpoints("openai-completions", "https://ark.cn-beijing.volces.com/api/v3",
                        AiModelRef.PROTOCOL_RESPONSES, "https://ark.cn-beijing.volces.com/api/v3",
                        AiModelRef.PROTOCOL_ANTHROPIC, "https://ark.cn-beijing.volces.com/api/compatible/v1")));
    }

    private static Map<String, String> endpoints(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    private static AiProvider preset(String key, String label, String modelsUrl, Map<String, String> endpoints) {
        AiProvider p = new AiProvider();
        p.setKey(key);
        p.setLabel(label);
        p.setCustom(false);
        p.setEndpoints(endpoints);
        p.setModelsUrl(modelsUrl);
        p.setBaseUrl(null == endpoints ? null : endpoints.get("openai-completions"));
        p.setProtocol("openai-completions");
        p.setDisplayName(label);
        p.setApiKey("");
        p.setModels(new ArrayList<>());
        p.setConfigured(false);
        return p;
    }

    /** 全部预设提供方（深拷贝） */
    public static List<AiProvider> presets() {
        List<AiProvider> out = new ArrayList<>(PRESETS.size());
        for (AiProvider p : PRESETS) {
            AiProvider c = new AiProvider();
            c.setKey(p.getKey());
            c.setLabel(p.getLabel());
            c.setCustom(false);
            c.setBaseUrl(p.getBaseUrl());
            c.setProtocol(p.getProtocol());
            // endpoints 必须复制：否则调用方修改副本会污染全局 PRESETS
            c.setEndpoints(null == p.getEndpoints() ? new LinkedHashMap<>() : new LinkedHashMap<>(p.getEndpoints()));
            c.setModelsUrl(p.getModelsUrl());
            c.setDisplayName(p.getLabel());
            c.setApiKey("");
            c.setModels(new ArrayList<>());
            c.setConfigured(false);
            out.add(c);
        }
        return out;
    }

    /** 是否官方提供方（带固定 endpoints） */
    public static boolean hasEndpoints(AiProvider provider) {
        return null != provider && null != provider.getEndpoints() && !provider.getEndpoints().isEmpty();
    }

    /**
     * 提供方当前协议实际要请求的 Base URL：官方提供方固定取 {@code endpoints} 里对应协议的地址
     * （配置里存的 baseUrl 即使被改过也不生效），自定义提供方用自己的 baseUrl。
     */
    public static String effectiveBaseUrl(AiProvider provider) {
        if (null == provider) {
            return "";
        }
        if (hasEndpoints(provider)) {
            String protocol = AiModelRef.normalizeProtocol(provider.getProtocol());
            String url = provider.getEndpoints().get(protocol);
            return null != url ? url : provider.getEndpoints().values().iterator().next();
        }
        return provider.getBaseUrl();
    }

    /** 拉取模型列表用的地址：官方提供方固定为 OpenAI 兼容的 /models 地址，自定义提供方用 baseUrl */
    public static String modelsUrl(AiProvider provider) {
        if (null == provider) {
            return "";
        }
        if (hasEndpoints(provider) && null != provider.getModelsUrl() && !provider.getModelsUrl().isBlank()) {
            return provider.getModelsUrl();
        }
        return provider.getBaseUrl();
    }

    /** 提供方是否支持某协议（自定义提供方没有 endpoints，视为三种协议都可以选） */
    public static boolean supportsProtocol(AiProvider provider, String protocol) {
        if (!hasEndpoints(provider)) {
            return true;
        }
        return provider.getEndpoints().containsKey(AiModelRef.normalizeProtocol(protocol));
    }

    /** 按 key 查预设（不含自定义） */
    public static AiProvider findPreset(String key) {
        if (null == key || key.isBlank()) {
            return null;
        }
        for (AiProvider p : PRESETS) {
            if (p.getKey().equalsIgnoreCase(key)) {
                return p;
            }
        }
        return null;
    }

    /** 是否预设提供方 key */
    public static boolean isPreset(String key) {
        return null != findPreset(key);
    }
}

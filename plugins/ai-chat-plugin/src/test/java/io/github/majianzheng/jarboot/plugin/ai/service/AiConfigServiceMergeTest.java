package io.github.majianzheng.jarboot.plugin.ai.service;

import io.github.majianzheng.jarboot.plugin.ai.model.AiModelConfig;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelSetting;
import io.github.majianzheng.jarboot.plugin.ai.model.AiReasoningLevel;
import io.github.majianzheng.jarboot.plugin.ai.model.AiProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 配置落盘 / 读取时的合并与规范化（预设提供方、旧版自定义提供方）
 */
class AiConfigServiceMergeTest {
    @TempDir
    Path home;

    private AiConfigService service;

    @BeforeEach
    void setUp() {
        service = new AiConfigService();
        ReflectionTestUtils.setField(service, "jarbootHome", home.toString());
    }

    @Test
    void legacyCustomGatewaySavedUnderPresetKeyLoadsAsCustomProvider() {
        // 旧版把自建网关以预设 key 保存：移出预设后必须原样作为自定义提供方加载，数据不丢
        AiModelConfig saved = new AiModelConfig();
        AiProvider p = new AiProvider();
        p.setKey("haiXun");
        p.setDisplayName("海询AI");
        p.setBaseUrl("http://10.0.0.1:8000/v1");
        p.setApiKey("sk-legacy");
        p.setModels(new ArrayList<>(List.of("deepseek-v4-flash", "glm-5.3")));
        p.setConfigured(true);
        saved.setProviders(new ArrayList<>(List.of(p)));
        saved.setCurrentProvider("haiXun");
        saved.setCurrentModel("deepseek-v4-flash");
        service.saveConfig(saved);

        AiModelConfig loaded = service.getConfig();
        AiProvider loadedProvider = loaded.getProviders().stream().filter(x -> "haiXun".equals(x.getKey())).findFirst().orElseThrow();
        assertTrue(loadedProvider.getCustom());
        assertEquals("海询AI", loadedProvider.getLabel());
        assertEquals("http://10.0.0.1:8000/v1", loadedProvider.getBaseUrl());
        assertEquals("sk-legacy", loadedProvider.getApiKey());
        assertTrue(loadedProvider.getConfigured());
        // 旧版只有 models：按 ID 补成模型配置，模型列表 = 配置的 ID
        assertEquals(2, loadedProvider.getModelSettings().size());
        assertEquals(List.of("deepseek-v4-flash", "glm-5.3"), loadedProvider.getModels());
        assertEquals("haiXun", loaded.getCurrentProvider());
        assertEquals("deepseek-v4-flash", loaded.getCurrentModel());
        // 预设提供方仍然都在
        assertTrue(loaded.getProviders().stream().anyMatch(x -> "deepseek".equals(x.getKey()) && !Boolean.TRUE.equals(x.getCustom())));
        // 预设里不再有自建网关
        assertFalse(loaded.getProviders().stream().anyMatch(x -> "haiXun".equals(x.getKey()) && !Boolean.TRUE.equals(x.getCustom())));
    }

    @Test
    void presetKeepsProtocolHiddenModelsAndSettingsFromSavedConfig() {
        AiModelConfig saved = new AiModelConfig();
        // 智谱官方支持 Responses 协议，地址应跟着协议切到官方文档的 /api/v1
        AiProvider p = new AiProvider();
        p.setKey("zhipu");
        p.setApiKey("sk-1");
        p.setProtocol("openai-responses");
        p.setBaseUrl("https://stale.example.com/v9");
        p.setHiddenModels(new ArrayList<>(List.of("glm-x", "glm-x", " ")));
        AiModelSetting s = new AiModelSetting("glm-5.3");
        s.setContextWindow(64000);
        p.setModelSettings(new ArrayList<>(List.of(s)));
        p.setModels(new ArrayList<>(List.of("glm-5.3")));
        p.setConfigured(true);
        saved.setProviders(new ArrayList<>(List.of(p)));
        service.saveConfig(saved);

        AiModelConfig loaded = service.getConfig();
        AiProvider loadedProvider = loaded.getProviders().stream().filter(x -> "zhipu".equals(x.getKey())).findFirst().orElseThrow();
        assertEquals("openai-responses", loadedProvider.getProtocol());
        assertEquals("https://open.bigmodel.cn/api/v1", loadedProvider.getBaseUrl());
        assertEquals(List.of("glm-x"), loadedProvider.getHiddenModels());
        assertEquals(1, loadedProvider.getModelSettings().size());
        assertEquals(64000, loadedProvider.getModelSettings().get(0).getContextWindow().intValue());
        assertEquals(AiModelRef.PROTOCOL_OPENAI, loaded.getProviders().stream().filter(x -> "deepseek".equals(x.getKey())).findFirst().orElseThrow().getProtocol());
    }

    @Test
    void presetProtocolMustBeSupportedByProvider() {
        // 通义千问官方只有 OpenAI 兼容接口：旧配置里写了别的协议要回到 OpenAI 兼容
        AiModelConfig saved = new AiModelConfig();
        AiProvider qwen = new AiProvider();
        qwen.setKey("qwen");
        qwen.setApiKey("sk-1");
        qwen.setProtocol("anthropic");
        qwen.setConfigured(true);
        AiProvider deepseek = new AiProvider();
        deepseek.setKey("deepseek");
        deepseek.setApiKey("sk-2");
        deepseek.setProtocol("anthropic");
        deepseek.setConfigured(true);
        saved.setProviders(new ArrayList<>(List.of(qwen, deepseek)));
        service.saveConfig(saved);

        AiModelConfig loaded = service.getConfig();
        AiProvider q = loaded.getProviders().stream().filter(x -> "qwen".equals(x.getKey())).findFirst().orElseThrow();
        assertEquals(AiModelRef.PROTOCOL_OPENAI, q.getProtocol());
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1", q.getBaseUrl());
        AiProvider d = loaded.getProviders().stream().filter(x -> "deepseek".equals(x.getKey())).findFirst().orElseThrow();
        assertEquals("anthropic", d.getProtocol());
        assertEquals("https://api.deepseek.com/anthropic/v1", d.getBaseUrl());

        // 各预设模型列表地址始终是 OpenAI 兼容接口
        for (AiProvider preset : AiProviders.presets()) {
            assertTrue(AiProviders.modelsUrl(preset).endsWith("/models"), preset.getKey());
            assertTrue(AiProviders.hasEndpoints(preset));
        }
        assertFalse(AiProviders.supportsProtocol(q, "openai-responses"));
        assertFalse(AiProviders.supportsProtocol(d, "openai-responses"));
        assertTrue(AiProviders.supportsProtocol(d, "anthropic"));
        assertTrue(AiProviders.supportsProtocol(new AiProvider(), "openai-responses"));
    }

    @Test
    void reasoningLevelsAreNormalizedAndRemovedLevelsDropped() {
        AiModelConfig saved = new AiModelConfig();
        AiProvider p = new AiProvider();
        p.setKey("deepseek");
        p.setApiKey("sk-1");
        p.setConfigured(true);
        AiModelSetting s = new AiModelSetting("deepseek-reasoner");
        s.setReasoningEnabled(true);
        s.setReasoningLevels(new ArrayList<>(List.of(
                level("off", ""), level("minimal", "low"), level("MINIMAL", "low"), level(" none ", "x"),
                level("", "y"), level(" low ", " low "), level("Low", "medium"), level("high", null))));
        p.setModelSettings(new ArrayList<>(List.of(s)));
        p.setModels(new ArrayList<>(List.of("deepseek-reasoner")));
        saved.setProviders(new ArrayList<>(List.of(p)));
        saved.setCurrentProvider("deepseek");
        saved.setCurrentModel("deepseek-reasoner");
        saved.setCurrentReasoningLevel("OFF");
        service.saveConfig(saved);

        AiModelConfig loaded = service.getConfig();
        AiProvider d = loaded.getProviders().stream().filter(x -> "deepseek".equals(x.getKey())).findFirst().orElseThrow();
        AiModelSetting setting = d.getModelSettings().get(0);
        assertEquals(List.of("low", "Low", "high"), // 同名档位去重（区分大小写）
                setting.getReasoningLevels().stream().map(AiReasoningLevel::getLevel).toList());
        assertEquals("medium", setting.getReasoningLevels().get(1).getValue()); // value 被 trim
        assertEquals("", setting.getReasoningLevels().get(2).getValue()); // null value → ""
        assertTrue(setting.getReasoningEnabled());
        // 已移除的档位不能作为当前档位：回到第一个可用档位
        assertEquals("low", loaded.getCurrentReasoningLevel());
    }

    @Test
    void reasoningDisabledWhenAllLevelsRemovedOrNotEnabled() {
        AiModelConfig saved = new AiModelConfig();
        AiProvider p = new AiProvider();
        p.setKey("deepseek");
        p.setApiKey("sk-1");
        p.setConfigured(true);
        AiModelSetting onlyRemoved = new AiModelSetting("m");
        onlyRemoved.setReasoningEnabled(true);
        onlyRemoved.setReasoningLevels(new ArrayList<>(List.of(level("off", ""), level("none", ""))));
        AiModelSetting notEnabled = new AiModelSetting("m2");
        notEnabled.setReasoningLevels(new ArrayList<>(List.of(level("low", "low"))));
        p.setModelSettings(new ArrayList<>(List.of(onlyRemoved, notEnabled)));
        p.setModels(new ArrayList<>(List.of("m", "m2")));
        saved.setProviders(new ArrayList<>(List.of(p)));
        saved.setCurrentProvider("deepseek");
        saved.setCurrentModel("m");
        saved.setCurrentReasoningLevel("off");
        service.saveConfig(saved);

        AiModelConfig loaded = service.getConfig();
        AiProvider d = loaded.getProviders().stream().filter(x -> "deepseek".equals(x.getKey())).findFirst().orElseThrow();
        AiModelSetting a = d.getModelSettings().stream().filter(x -> "m".equals(x.getModel())).findFirst().orElseThrow();
        AiModelSetting b = d.getModelSettings().stream().filter(x -> "m2".equals(x.getModel())).findFirst().orElseThrow();
        assertTrue(a.getReasoningLevels().isEmpty());
        assertFalse(a.getReasoningEnabled());
        assertEquals(1, b.getReasoningLevels().size());
        assertFalse(b.getReasoningEnabled()); // 未开启推理时即使有档位也不启用
        assertNull(loaded.getCurrentReasoningLevel()); // 当前模型未启用推理 → 无当前档位
    }

    @Test
    void customProviderDefaultsProtocolAndModelsFromSettings() {
        AiModelConfig saved = new AiModelConfig();
        AiProvider p = new AiProvider();
        p.setKey("mine");
        p.setBaseUrl(" http://10.0.0.1:8000/v1 ");
        p.setProtocol("   ");
        p.setConfigured(true);
        p.setModelSettings(new ArrayList<>(List.of(new AiModelSetting("a"), new AiModelSetting(" b "),
                new AiModelSetting("a"), new AiModelSetting(""))));
        saved.setProviders(new ArrayList<>(List.of(p)));
        service.saveConfig(saved);

        AiModelConfig loaded = service.getConfig();
        AiProvider m = loaded.getProviders().stream().filter(x -> "mine".equals(x.getKey())).findFirst().orElseThrow();
        assertTrue(m.getCustom());
        assertEquals("mine", m.getLabel()); // 未设置显示名时用 key
        assertEquals("openai-completions", m.getProtocol());
        assertEquals(List.of("a", "b"), m.getModels());
        assertEquals(2, m.getModelSettings().size());
        assertTrue(m.getConfigured());
    }

    @Test
    void maxOutputTokensFallsBackTo32768() throws Exception {
        java.lang.reflect.Method m = LlmClient.class.getDeclaredMethod("maxOutputTokens", AiModelRef.class);
        m.setAccessible(true);
        AiModelRef ref = new AiModelRef();
        assertEquals(32768, ((Integer) m.invoke(null, ref)).intValue());
        ref.setMaxOutputTokens(0);
        assertEquals(32768, ((Integer) m.invoke(null, ref)).intValue());
        ref.setMaxOutputTokens(-5);
        assertEquals(32768, ((Integer) m.invoke(null, ref)).intValue());
        ref.setMaxOutputTokens(8192);
        assertEquals(8192, ((Integer) m.invoke(null, ref)).intValue());
    }

    private static AiReasoningLevel level(String level, String value) {
        AiReasoningLevel l = new AiReasoningLevel();
        l.setLevel(level);
        l.setValue(value);
        return l;
    }
}

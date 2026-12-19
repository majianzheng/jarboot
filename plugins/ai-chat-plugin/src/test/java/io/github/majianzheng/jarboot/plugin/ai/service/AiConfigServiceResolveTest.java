package io.github.majianzheng.jarboot.plugin.ai.service;

import io.github.majianzheng.jarboot.plugin.ai.model.AiModelConfig;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelSetting;
import io.github.majianzheng.jarboot.plugin.ai.model.AiProvider;
import io.github.majianzheng.jarboot.plugin.ai.model.AiReasoningLevel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 当前模型 → 模型引用：每个模型的参数配置覆盖全局设置
 */
public class AiConfigServiceResolveTest {

    @Test
    public void modelSettingOverridesGlobalValues() {
        AiModelConfig config = new AiModelConfig();
        config.setCurrentProvider("custom_x");
        config.setCurrentModel("deepseek-v4-flash-vision-exp");

        AiProvider p = new AiProvider();
        p.setKey("custom_x");
        p.setCustom(true);
        p.setLabel("我的网关");
        p.setBaseUrl("https://gw.example.com/v1");
        p.setApiKey("k");
        p.setProtocol("openai-responses");
        AiModelSetting vision = new AiModelSetting("deepseek-v4-flash-vision-exp");
        vision.setName("DeepSeek-V4-Flash-Vision-Exp");
        vision.setContextWindow(300000);
        vision.setMaxOutputTokens(32000);
        vision.setInputImage(true);
        vision.setReasoningEnabled(true);
        vision.setReasoningLevels(new ArrayList<>(Arrays.asList(
                new AiReasoningLevel("off", "关闭思考"), new AiReasoningLevel("low", "low"))));
        AiModelSetting plain = new AiModelSetting("glm-5.3-flash");
        plain.setReasoningEnabled(true);
        plain.setReasoningLevels(new ArrayList<>(List.of(new AiReasoningLevel("low", "low"))));
        p.setModelSettings(new ArrayList<>(List.of(vision, plain)));
        p.setModels(new ArrayList<>(List.of(vision.getModel(), plain.getModel())));
        p.setConfigured(true);
        config.setProviders(new ArrayList<>(List.of(p)));

        AiModelRef ref = AiConfigService.buildRef(config);
        assertTrue(ref.isValid());
        assertEquals("openai-responses", ref.getProtocol());
        assertEquals("DeepSeek-V4-Flash-Vision-Exp", ref.getModelLabel());
        assertEquals(300000, ref.getContextWindow().intValue());
        assertEquals(32000, ref.getMaxOutputTokens().intValue());
        assertTrue(ref.isInputImage());
        assertTrue(ref.isReasoningEnabled());
        assertEquals("low", ref.reasoningValue("low"));
        assertEquals("关闭思考", ref.reasoningValue(null));
        assertNull(ref.reasoningValue("unknown"));

        // 没有配置参数的模型：上下文窗口为空（由调用方回落到默认窗口），显示名回落到模型 ID
        config.setCurrentModel("glm-5.3-flash");
        AiModelRef ref2 = AiConfigService.buildRef(config);
        assertEquals("glm-5.3-flash", ref2.getModelLabel());
        assertNull(ref2.getContextWindow());
        assertNull(ref2.getMaxOutputTokens());
        assertTrue(ref2.isInputImage());
        assertEquals("low", ref2.reasoningValue(""));
    }

    @Test
    public void legacyConfigWithRemovedKeysStillLoads() throws Exception {
        // 旧配置文件里残留的 temperature / maxTokens / systemPrompt / enableTools / contextWindow 不能导致加载失败
        String legacy = "{\"currentProvider\":\"custom_x\",\"currentModel\":\"m1\",\"temperature\":0.3,"
                + "\"maxTokens\":2048,\"systemPrompt\":\"x\",\"enableTools\":false,\"contextWindow\":64000,"
                + "\"providers\":[{\"key\":\"custom_x\",\"custom\":true,\"baseUrl\":\"http://gw/v1\",\"apiKey\":\"k\","
                + "\"models\":[\"m1\"],\"configured\":true}]}";
        AiModelConfig config = io.github.majianzheng.jarboot.common.utils.JsonUtils
                .readValue(legacy, AiModelConfig.class);
        assertNotNull(config);
        assertEquals("custom_x", config.getCurrentProvider());
        AiModelRef ref = AiConfigService.buildRef(config);
        assertTrue(ref.isValid());
        assertNull(ref.getContextWindow());
    }

    @Test
    public void modelWithImageDisabledOrNoReasoningIsReflected() {
        AiModelConfig config = new AiModelConfig();
        config.setCurrentProvider("custom_y");
        config.setCurrentModel("text-only");
        AiProvider p = new AiProvider();
        p.setKey("custom_y");
        p.setCustom(true);
        p.setBaseUrl("http://10.0.0.1:8000/v1");
        p.setProtocol("anthropic");
        AiModelSetting s = new AiModelSetting("text-only");
        s.setInputImage(false);
        s.setReasoningEnabled(true);
        s.setReasoningLevels(new ArrayList<>());
        p.setModelSettings(new ArrayList<>(List.of(s)));
        p.setModels(new ArrayList<>(List.of("text-only")));
        p.setConfigured(true);
        config.setProviders(new ArrayList<>(List.of(p)));

        AiModelRef ref = AiConfigService.buildRef(config);
        assertEquals("anthropic", ref.getProtocol());
        assertFalse(ref.isInputImage());
        // 开关打开但没有档位：视为未启用
        assertFalse(ref.isReasoningEnabled());
        assertNull(ref.reasoningValue(""));
    }
}

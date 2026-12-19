package io.github.majianzheng.jarboot.plugin.ai.service;

import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import io.github.majianzheng.jarboot.plugin.ai.model.AiProvider;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 内置提供方预设：每个提供方按协议给出的官方接入地址、模型列表地址及协议支持情况
 */
class AiProvidersTest {
    @Test
    void presetsExposeOfficialEndpointsPerProtocol() {
        Map<String, AiProvider> byKey = new LinkedHashMap<>();
        for (AiProvider p : AiProviders.presets()) {
            byKey.put(p.getKey(), p);
        }
        assertEquals(5, byKey.size());
        assertTrue(byKey.containsKey("deepseek") && byKey.containsKey("zhipu") && byKey.containsKey("qwen")
                && byKey.containsKey("moonshot") && byKey.containsKey("doubao"));

        AiProvider deepseek = byKey.get("deepseek");
        assertEquals("DeepSeek", deepseek.getLabel());
        assertEquals(2, deepseek.getEndpoints().size());
        assertEquals("https://api.deepseek.com/v1", AiProviders.effectiveBaseUrl(proto(deepseek, AiModelRef.PROTOCOL_OPENAI)));
        assertEquals("https://api.deepseek.com/anthropic/v1", AiProviders.effectiveBaseUrl(proto(deepseek, AiModelRef.PROTOCOL_ANTHROPIC)));
        assertEquals("https://api.deepseek.com/v1/models", AiProviders.modelsUrl(deepseek));

        AiProvider zhipu = byKey.get("zhipu");
        assertEquals("智谱 GLM", zhipu.getLabel());
        assertEquals(3, zhipu.getEndpoints().size());
        assertEquals("https://open.bigmodel.cn/api/paas/v4", AiProviders.effectiveBaseUrl(proto(zhipu, AiModelRef.PROTOCOL_OPENAI)));
        assertEquals("https://open.bigmodel.cn/api/v1", AiProviders.effectiveBaseUrl(proto(zhipu, AiModelRef.PROTOCOL_RESPONSES)));
        assertEquals("https://open.bigmodel.cn/api/anthropic/v1", AiProviders.effectiveBaseUrl(proto(zhipu, AiModelRef.PROTOCOL_ANTHROPIC)));

        AiProvider qwen = byKey.get("qwen");
        assertEquals("通义千问", qwen.getLabel());
        assertEquals(1, qwen.getEndpoints().size());
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1", AiProviders.effectiveBaseUrl(proto(qwen, AiModelRef.PROTOCOL_OPENAI)));

        AiProvider moonshot = byKey.get("moonshot");
        assertEquals("Kimi Moonshot", moonshot.getLabel());
        assertEquals(3, moonshot.getEndpoints().size());
        assertEquals("https://api.moonshot.cn/v1", AiProviders.effectiveBaseUrl(proto(moonshot, AiModelRef.PROTOCOL_OPENAI)));
        assertEquals("https://api.moonshot.cn/v1", AiProviders.effectiveBaseUrl(proto(moonshot, AiModelRef.PROTOCOL_RESPONSES)));
        assertEquals("https://api.moonshot.cn/anthropic/v1", AiProviders.effectiveBaseUrl(proto(moonshot, AiModelRef.PROTOCOL_ANTHROPIC)));

        AiProvider doubao = byKey.get("doubao");
        assertEquals("豆包", doubao.getLabel());
        assertEquals(3, doubao.getEndpoints().size());
        assertEquals("https://ark.cn-beijing.volces.com/api/v3", AiProviders.effectiveBaseUrl(proto(doubao, AiModelRef.PROTOCOL_OPENAI)));
        assertEquals("https://ark.cn-beijing.volces.com/api/v3", AiProviders.effectiveBaseUrl(proto(doubao, AiModelRef.PROTOCOL_RESPONSES)));
        assertEquals("https://ark.cn-beijing.volces.com/api/compatible/v1", AiProviders.effectiveBaseUrl(proto(doubao, AiModelRef.PROTOCOL_ANTHROPIC)));

        for (AiProvider p : AiProviders.presets()) {
            assertTrue(AiProviders.hasEndpoints(p), p.getKey());
            assertTrue(AiProviders.modelsUrl(p).endsWith("/models"), p.getKey());
            assertTrue(AiProviders.modelsUrl(p).startsWith("https://"), p.getKey());
            assertFalse(Boolean.TRUE.equals(p.getCustom()));
            assertEquals("", p.getApiKey());
            assertFalse(Boolean.TRUE.equals(p.getConfigured()));
            assertEquals(AiModelRef.PROTOCOL_OPENAI, p.getProtocol());
            assertEquals(AiProviders.effectiveBaseUrl(p), p.getBaseUrl());
        }
    }

    private static AiProvider proto(AiProvider p, String protocol) {
        p.setProtocol(protocol);
        return p;
    }

    @Test
    void supportsProtocolFollowsEndpointsAndNormalizesAliases() {
        AiProvider qwen = AiProviders.findPreset("QWEN");
        assertTrue(AiProviders.supportsProtocol(qwen, "openai"));
        assertTrue(AiProviders.supportsProtocol(qwen, "OPENAI-COMPLETIONS"));
        assertTrue(AiProviders.supportsProtocol(qwen, " openai_completions "));
        assertFalse(AiProviders.supportsProtocol(qwen, AiModelRef.PROTOCOL_RESPONSES));
        assertFalse(AiProviders.supportsProtocol(qwen, AiModelRef.PROTOCOL_ANTHROPIC));
        assertFalse(AiProviders.supportsProtocol(qwen, "responses"));
        assertTrue(AiProviders.supportsProtocol(qwen, null)); // 未知/空协议视为默认的 OpenAI 兼容协议

        assertTrue(AiProviders.supportsProtocol(AiProviders.findPreset("zhipu"), "responses"));
        assertTrue(AiProviders.supportsProtocol(AiProviders.findPreset("zhipu"), "anthropic-messages"));
        assertTrue(AiProviders.supportsProtocol(AiProviders.findPreset("deepseek"), "anthropic_messages"));
        assertTrue(AiProviders.supportsProtocol(AiProviders.findPreset("moonshot"), "openai-responses"));
        assertTrue(AiProviders.supportsProtocol(AiProviders.findPreset("doubao"), "anthropic"));

        // 自定义提供方没有协议地址表：任何协议都允许，使用其 baseUrl
        AiProvider custom = new AiProvider();
        custom.setKey("mine");
        custom.setBaseUrl("http://10.0.0.1:8000/v1");
        assertFalse(AiProviders.hasEndpoints(custom));
        assertTrue(AiProviders.supportsProtocol(custom, "anthropic"));
        assertTrue(AiProviders.supportsProtocol(custom, null));
        assertEquals("http://10.0.0.1:8000/v1", AiProviders.effectiveBaseUrl(custom));
        assertEquals("http://10.0.0.1:8000/v1", AiProviders.modelsUrl(custom));

        assertEquals("openai-completions", AiModelRef.normalizeProtocol(null));
        assertEquals("openai-completions", AiModelRef.normalizeProtocol("  "));
        assertEquals("openai-completions", AiModelRef.normalizeProtocol("unknown"));
        assertEquals("openai-responses", AiModelRef.normalizeProtocol("OpenAI_Responses"));
        assertEquals("anthropic", AiModelRef.normalizeProtocol("Anthropic-Messages"));
    }

    @Test
    void effectiveBaseUrlFallsBackWhenProtocolMissingOrNull() {
        AiProvider deepseek = AiProviders.findPreset("deepseek");
        assertEquals("", AiProviders.effectiveBaseUrl(null));
        assertEquals("", AiProviders.modelsUrl(null));
        deepseek.setProtocol(null);
        // 协议未知时取地址表里第一个地址
        assertEquals("https://api.deepseek.com/v1", AiProviders.effectiveBaseUrl(deepseek));
        deepseek.setBaseUrl("https://ignored.example.com");
        assertEquals("https://api.deepseek.com/v1", AiProviders.effectiveBaseUrl(deepseek));
        // 预设模型列表地址不随协议变化
        assertEquals("https://api.deepseek.com/v1/models", AiProviders.modelsUrl(deepseek));
    }

    @Test
    void presetsAreCopiesAndLookupIsCaseInsensitive() {
        List<AiProvider> first = AiProviders.presets();
        AiProvider mutated = first.get(0);
        mutated.setApiKey("leak");
        mutated.getEndpoints().clear();
        assertNotSame(mutated, AiProviders.presets().get(0));
        assertEquals("", AiProviders.presets().get(0).getApiKey());
        assertTrue(AiProviders.hasEndpoints(AiProviders.presets().get(0)));

        assertEquals("deepseek", AiProviders.findPreset("DeepSeek").getKey());
        assertNull(AiProviders.findPreset(" zhipu ")); // 不做 trim
        assertTrue(AiProviders.isPreset("DOUBAO"));
        assertFalse(AiProviders.isPreset("haiXun"));
        assertFalse(AiProviders.isPreset(null));
        assertNull(AiProviders.findPreset("not-exist"));
    }
}

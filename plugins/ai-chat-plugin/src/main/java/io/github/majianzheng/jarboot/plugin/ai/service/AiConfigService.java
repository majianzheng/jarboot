package io.github.majianzheng.jarboot.plugin.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelConfig;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelSetting;
import io.github.majianzheng.jarboot.plugin.ai.model.AiReasoningLevel;
import io.github.majianzheng.jarboot.plugin.ai.model.AiProvider;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 模型配置持久化、解析与模型列表获取。
 *
 * <p>配置写入 {@code ${JARBOOT_HOME}/data/ai-chat/ai-config.json}。官方提供方只需 API Key，
 * 模型列表通过 {@link #fetchModels} 从提供方 {@code GET /models} 自动获取并缓存到配置里。</p>
 *
 * @author majianzheng
 */
@Service
public class AiConfigService {
    private static final Logger logger = LoggerFactory.getLogger(AiConfigService.class);
    private static final String CONFIG_DIR = "ai-chat";
    private static final String CONFIG_FILE = "ai-config.json";

    @Value("${JARBOOT_HOME:}")
    private String jarbootHome;

    /**
     * 读取配置（已合并预设提供方）。
     * @return 配置
     */
    public AiModelConfig getConfig() {
        AiModelConfig saved = loadRaw();
        if (null == saved) {
            saved = new AiModelConfig();
        }
        mergePresets(saved);
        normalize(saved);
        return saved;
    }

    /**
     * 保存配置（原样持久化）。
     * @param config 配置
     */
    public synchronized void saveConfig(AiModelConfig config) {
        if (null == config) {
            return;
        }
        try {
            // 与读取时同一套规范化：清理空模型配置、去重、校验当前模型，保证落盘的 JSON 干净
            mergePresets(config);
            normalize(config);
            File dir = FileUtils.getFile(jarbootHome, "data", CONFIG_DIR);
            FileUtils.forceMkdir(dir);
            File file = new File(dir, CONFIG_FILE);
            FileUtils.writeStringToFile(file, JsonUtils.toPrettyJsonString(config),
                    StandardCharsets.UTF_8, false);
        } catch (Exception e) {
            throw new RuntimeException("保存 AI 模型配置失败: " + e.getMessage(), e);
        }
    }

    /**
     * 从提供方拉取模型列表并写入缓存。
     *
     * @param providerKey 提供方 key（官方提供方据此取固定 Base URL；自定义可为空）
     * @param apiKey API Key（为空时用已保存的）
     * @param baseUrl 自定义提供方的 Base URL（官方提供方可为空）
     * @return 模型 ID 列表
     */
    public synchronized List<String> fetchModels(String providerKey, String apiKey, String baseUrl) {
        AiModelConfig config = getConfig();
        AiProvider target = findProvider(config, providerKey);
        // 官方提供方固定用其 OpenAI 兼容的 /models 地址（与所选协议无关），自定义提供方用表单里的地址
        String url;
        if (AiProviders.hasEndpoints(target)) {
            url = AiProviders.modelsUrl(target);
        } else {
            url = !isBlank(baseUrl) ? baseUrl.trim()
                    : (null != target && !isBlank(target.getBaseUrl()) ? target.getBaseUrl() : "");
        }
        String key = !isBlank(apiKey) ? apiKey.trim() : (null != target ? target.getApiKey() : "");
        if (isBlank(url)) {
            throw new RuntimeException("请先填写 API 地址");
        }
        List<String> models = requestModels(url, key);
        // 写回缓存
        if (null != target) {
            // 拉到的模型补进用户维护的模型列表：已存在的保留参数，用户删过的（hiddenModels）跳过
            List<AiModelSetting> settings = settingsFrom(target);
            for (String id : models) {
                if (null == findSetting(settings, id) && !isHidden(target, id)) {
                    settings.add(new AiModelSetting(id));
                }
            }
            target.setModelSettings(settings);
            target.setModels(modelIds(settings));
            target.setModelsFetchedAt(System.currentTimeMillis());
            if (!isBlank(apiKey)) {
                target.setApiKey(apiKey.trim());
                target.setConfigured(true);
            }
            config.setProviders(mergeProviderIntoConfig(config, target));
            saveConfig(config);
        }
        return models;
    }

    private List<AiProvider> mergeProviderIntoConfig(AiModelConfig config, AiProvider target) {
        List<AiProvider> out = new ArrayList<>();
        boolean replaced = false;
        if (null != config.getProviders()) {
            for (AiProvider p : config.getProviders()) {
                if (null != p && null != target.getKey() && target.getKey().equals(p.getKey())) {
                    out.add(target);
                    replaced = true;
                } else {
                    out.add(p);
                }
            }
        }
        if (!replaced) {
            out.add(target);
        }
        return out;
    }

    private List<String> requestModels(String baseUrl, String apiKey) {
        List<String> out = new ArrayList<>();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(trimTrailingSlash(baseUrl) + "/models");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Accept", "application/json");
            if (!isBlank(apiKey)) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            String body = readAll(is);
            if (code < 200 || code >= 300) {
                throw new RuntimeException("获取模型列表失败 HTTP " + code + ": " + abbreviate(body, 300));
            }
            JsonNode node = JsonUtils.readAsJsonNode(body);
            JsonNode data = null == node ? null : node.path("data");
            if (null != data && data.isArray()) {
                for (JsonNode item : data) {
                    String id = item.isObject() ? item.path("id").asText("") : item.asText("");
                    if (!isBlank(id) && !out.contains(id) && isChatModel(id)) {
                        out.add(id);
                    }
                }
            }
            if (out.isEmpty()) {
                throw new RuntimeException("提供方未返回任何模型（响应：" + abbreviate(body, 200) + "）");
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("获取模型列表失败: " + e.getMessage(), e);
        } finally {
            if (null != conn) {
                conn.disconnect();
            }
        }
        return out;
    }

    /**
     * 解析当前选用的模型。
     * @return 模型引用；未配置时 {@code valid=false}
     */
    public AiModelRef resolveModel() {
        return buildRef(getConfig());
    }

    /**
     * 把配置解析成模型引用：提供方 + 当前模型 + 该模型的参数配置（协议 / 上下文窗口 / 最大输出 / 输入类型 / 推理等级）。
     * 独立成静态方法便于单测。
     * @param config 已合并预设的配置
     * @return 模型引用；未配置时 {@code valid=false}
     */
    static AiModelRef buildRef(AiModelConfig config) {
        AiModelRef ref = new AiModelRef();
        AiProvider provider = findProvider(config, config.getCurrentProvider());
        if (null == provider) {
            for (AiProvider p : config.getProviders()) {
                if (Boolean.TRUE.equals(p.getConfigured()) && null != p.getModels() && !p.getModels().isEmpty()) {
                    provider = p;
                    break;
                }
            }
        }
        if (null == provider) {
            return ref;
        }
        String model = trim(config.getCurrentModel());
        if (isBlank(model) && null != provider.getModels() && !provider.getModels().isEmpty()) {
            model = provider.getModels().get(0);
        }
        AiModelSetting setting = findSetting(provider.getModelSettings(), model);
        ref.setProviderKey(provider.getKey());
        ref.setProviderLabel(firstNonBlank(provider.getDisplayName(), provider.getLabel(), provider.getKey()));
        ref.setBaseUrl(trim(AiProviders.effectiveBaseUrl(provider)));
        ref.setApiKey(trim(provider.getApiKey()));
        ref.setModel(model);
        ref.setModelLabel(null != setting ? setting.displayName() : model);
        ref.setProtocol(AiModelRef.normalizeProtocol(provider.getProtocol()));
        // 上下文窗口只有「按模型」配置（全局 contextWindow 已移除）：未配置时由调用方回落到默认窗口
        ref.setContextWindow(null != setting && null != setting.getContextWindow() && setting.getContextWindow() > 0
                ? setting.getContextWindow() : null);
        ref.setMaxOutputTokens(null != setting && null != setting.getMaxOutputTokens() && setting.getMaxOutputTokens() > 0
                ? setting.getMaxOutputTokens() : null);
        ref.setInputImage(null == setting || null == setting.getInputImage() || setting.getInputImage());
        ref.setReasoningEnabled(null != setting && Boolean.TRUE.equals(setting.getReasoningEnabled())
                && null != setting.getReasoningLevels() && !setting.getReasoningLevels().isEmpty());
        if (ref.isReasoningEnabled()) {
            List<AiReasoningLevel> levels = new ArrayList<>();
            for (AiReasoningLevel l : setting.getReasoningLevels()) {
                if (null != l && !isBlank(l.getLevel()) && null != l.getValue()) {
                    levels.add(new AiReasoningLevel(l.getLevel().trim(), l.getValue().trim()));
                }
            }
            ref.setReasoningLevels(levels);
            ref.setReasoningEnabled(!levels.isEmpty());
        }
        ref.setTokenizer(firstNonBlank(config.getTokenizer(), "char", "char"));
        ref.setValid(!isBlank(ref.getBaseUrl()) && !isBlank(model));
        return ref;
    }

    /** 在提供方的模型配置里按模型 ID 查找 */
    public static AiModelSetting findSetting(AiProvider provider, String model) {
        return null == provider ? null : findSetting(provider.getModelSettings(), model);
    }

    private static AiModelSetting findSetting(List<AiModelSetting> settings, String model) {
        if (null == settings || isBlank(model)) {
            return null;
        }
        for (AiModelSetting s : settings) {
            if (null != s && model.equals(trim(s.getModel()))) {
                return s;
            }
        }
        return null;
    }

    /** 模型配置的 ID 列表（去空、去重，保持顺序） */
    private static List<String> modelIds(List<AiModelSetting> settings) {
        List<String> out = new ArrayList<>();
        if (null == settings) {
            return out;
        }
        for (AiModelSetting s : settings) {
            String id = null == s ? "" : trim(s.getModel());
            if (!id.isEmpty() && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    private AiModelConfig loadRaw() {
        File file = getConfigFile();
        if (file.isFile()) {
            try {
                String json = FileUtils.readFileToString(file, StandardCharsets.UTF_8);
                AiModelConfig config = JsonUtils.readValue(json, AiModelConfig.class);
                if (null != config) {
                    return config;
                }
            } catch (Exception e) {
                logger.warn("读取 AI 模型配置失败，将使用默认配置", e);
            }
        }
        return null;
    }

    /** 把预设提供方并入配置：预设 baseUrl/label 固定，apiKey / 已获取的模型缓存取保存值。 */
    private void mergePresets(AiModelConfig config) {
        Map<String, AiProvider> savedByKey = new LinkedHashMap<>();
        if (null != config.getProviders()) {
            for (AiProvider p : config.getProviders()) {
                if (null != p && !isBlank(p.getKey())) {
                    savedByKey.put(p.getKey(), p);
                }
            }
        }
        List<AiProvider> merged = new ArrayList<>();
        for (AiProvider preset : AiProviders.presets()) {
            AiProvider saved = savedByKey.remove(preset.getKey());
            if (null != saved) {
                preset.setApiKey(trim(saved.getApiKey()));
                preset.setConfigured(Boolean.TRUE.equals(saved.getConfigured()) || !isBlank(saved.getApiKey()));
                // 协议可在设置页修改，但只能选该提供方官方支持的协议；不支持的（如旧配置）回到 OpenAI 兼容
                String protocol = AiModelRef.normalizeProtocol(saved.getProtocol());
                preset.setProtocol(AiProviders.supportsProtocol(preset, protocol) ? protocol : AiModelRef.PROTOCOL_OPENAI);
                preset.setBaseUrl(AiProviders.effectiveBaseUrl(preset));
                preset.setModelsFetchedAt(saved.getModelsFetchedAt());
                // 模型列表只在真正配置了 API Key 时保留；未配置的提供方不保留任何模型
                if (preset.getConfigured()) {
                    preset.setHiddenModels(cleanHidden(saved.getHiddenModels()));
                    preset.setModelSettings(settingsFrom(saved));
                    preset.setModelsFetchedAt(saved.getModelsFetchedAt());
                }
                if (!isBlank(saved.getDisplayName())) {
                    preset.setDisplayName(saved.getDisplayName());
                }
            }
            merged.add(preset);
        }
        for (AiProvider custom : savedByKey.values()) {
            if (null == custom) {
                continue;
            }
            custom.setCustom(true);
            if (isBlank(custom.getLabel())) {
                custom.setLabel(firstNonBlank(custom.getDisplayName(), custom.getKey()));
            }
            if (isBlank(custom.getProtocol())) {
                custom.setProtocol("openai-completions");
            }
            custom.setHiddenModels(cleanHidden(custom.getHiddenModels()));
            custom.setModelSettings(settingsFrom(custom));
            custom.setModels(modelIds(custom.getModelSettings()));
            custom.setConfigured(Boolean.TRUE.equals(custom.getConfigured())
                    || (!isBlank(custom.getBaseUrl()) && !custom.getModels().isEmpty()));
            merged.add(custom);
        }
        config.setProviders(merged);
    }

    /**
     * 提供方的模型配置：以保存的 modelSettings 为准；
     * 旧版配置只有拉取到的 models、没有模型配置时，按 ID 补成默认配置，用户随后可逐个调参。
     * 模型列表（models）始终等于这些配置的 ID。
     * @param saved 保存的提供方
     * @return 规范化后的模型配置
     */
    private static List<AiModelSetting> settingsFrom(AiProvider saved) {
        List<AiModelSetting> settings = cleanSettings(saved.getModelSettings());
        if (settings.isEmpty() && null != saved.getModels()) {
            for (String id : saved.getModels()) {
                if (!isBlank(id) && isChatModel(id)) {
                    settings.add(new AiModelSetting(id));
                }
            }
        }
        return settings;
    }

    /** 用户是否已从列表里删除过该模型 */
    private static boolean isHidden(AiProvider provider, String model) {
        if (null == provider || null == provider.getHiddenModels() || isBlank(model)) {
            return false;
        }
        for (String h : provider.getHiddenModels()) {
            if (model.equals(trim(h))) {
                return true;
            }
        }
        return false;
    }

    /** 去空、去重的已删除模型列表 */
    private static List<String> cleanHidden(List<String> hidden) {
        List<String> out = new ArrayList<>();
        if (null == hidden) {
            return out;
        }
        for (String h : hidden) {
            if (!isBlank(h) && !out.contains(h.trim())) {
                out.add(h.trim());
            }
        }
        return out;
    }

    /** 去掉空模型 ID 的配置、去重，并规范化推理档位 */
    private static List<AiModelSetting> cleanSettings(List<AiModelSetting> settings) {
        List<AiModelSetting> out = new ArrayList<>();
        if (null == settings) {
            return out;
        }
        for (AiModelSetting s : settings) {
            if (null == s || isBlank(s.getModel())) {
                continue;
            }
            s.setModel(s.getModel().trim());
            boolean dup = false;
            for (AiModelSetting exist : out) {
                if (exist.getModel().equals(s.getModel())) {
                    dup = true;
                    break;
                }
            }
            if (dup) {
                continue;
            }
            List<AiReasoningLevel> levels = new ArrayList<>();
            if (null != s.getReasoningLevels()) {
                for (AiReasoningLevel l : s.getReasoningLevels()) {
                    // off / minimal 不是推理档位（是否推理由开关控制），历史配置里的直接丢弃
                    if (null != l && !isBlank(l.getLevel()) && !REMOVED_LEVELS.contains(l.getLevel().trim().toLowerCase())) {
                        levels.add(new AiReasoningLevel(l.getLevel().trim(), null == l.getValue() ? "" : l.getValue().trim()));
                    }
                }
            }
            s.setReasoningLevels(levels);
            s.setReasoningEnabled(Boolean.TRUE.equals(s.getReasoningEnabled()) && !levels.isEmpty());
            out.add(s);
        }
        return out;
    }

    /** 保证 currentProvider/currentModel 指向一个存在的模型。 */
    private void normalize(AiModelConfig config) {
        AiProvider provider = findProvider(config, config.getCurrentProvider());
        boolean modelValid = null != provider && !isBlank(config.getCurrentModel())
                && (null == provider.getModels() || provider.getModels().isEmpty()
                || provider.getModels().contains(config.getCurrentModel()));
        if (!modelValid) {
            outer:
            for (AiProvider p : config.getProviders()) {
                if (null == p.getModels() || p.getModels().isEmpty()) {
                    continue;
                }
                for (String m : p.getModels()) {
                    if (!isBlank(m)) {
                        config.setCurrentProvider(p.getKey());
                        config.setCurrentModel(m);
                        break outer;
                    }
                }
            }
        }
        if (null != config.getCompactThreshold()) {
            double t = config.getCompactThreshold();
            config.setCompactThreshold(t < 0.3 ? 0.3 : (Math.min(t, 0.95)));
        }
        if (null == config.getMaxToolRounds() || config.getMaxToolRounds() < 1) {
            config.setMaxToolRounds(8);
        }
        if (isBlank(config.getScriptShell())) {
            config.setScriptShell("auto");
        }
        if (null == config.getScriptTimeoutSeconds() || config.getScriptTimeoutSeconds() < 5) {
            config.setScriptTimeoutSeconds(60);
        }
        normalizeReasoningLevel(config);
    }

    /** 当前推理等级必须是当前模型的一个档位，否则取该模型的第一个档位 */
    private void normalizeReasoningLevel(AiModelConfig config) {
        AiModelSetting setting = findSetting(findProvider(config, config.getCurrentProvider()), config.getCurrentModel());
        List<String> levels = new ArrayList<>();
        if (null != setting && null != setting.getReasoningLevels()) {
            for (AiReasoningLevel l : setting.getReasoningLevels()) {
                if (null != l && !isBlank(l.getLevel())) {
                    levels.add(l.getLevel().trim());
                }
            }
        }
        String current = config.getCurrentReasoningLevel();
        if (levels.isEmpty()) {
            config.setCurrentReasoningLevel(null);
            return;
        }
        if (null != current && levels.stream().anyMatch(x -> x.equalsIgnoreCase(current.trim()))) {
            return;
        }
        config.setCurrentReasoningLevel(levels.get(0));
    }

    /** 不再支持的档位名 */
    private static final List<String> REMOVED_LEVELS = java.util.Arrays.asList("off", "minimal", "none");

    private static AiProvider findProvider(AiModelConfig config, String key) {
        if (isBlank(key) || null == config.getProviders()) {
            return null;
        }
        for (AiProvider p : config.getProviders()) {
            if (null != p && key.equalsIgnoreCase(p.getKey())) {
                return p;
            }
        }
        return null;
    }

    private File getConfigFile() {
        return FileUtils.getFile(jarbootHome, "data", CONFIG_DIR, CONFIG_FILE);
    }

    private static String firstNonBlank(String a, String b) {
        return firstNonBlank(a, b, b);
    }

    private static String firstNonBlank(String a, String b, String c) {
        if (!isBlank(a)) {
            return a;
        }
        if (!isBlank(b)) {
            return b;
        }
        return c;
    }

    private static String trim(String s) {
        return null == s ? "" : s.trim();
    }

    private static String trimTrailingSlash(String s) {
        return null == s ? "" : s.replaceAll("/+$", "");
    }

    /** 过滤非对话模型（embedding / rerank / 语音 / 图像生成等） */
    private static boolean isChatModel(String id) {
        if (null == id) {
            return false;
        }
        String s = id.toLowerCase(java.util.Locale.ROOT);
        return !s.contains("embedding") && !s.contains("rerank") && !s.contains("bge-")
                && !s.contains("whisper") && !s.contains("tts") && !s.contains("speech")
                && !s.contains("audio") && !s.contains("moderation") && !s.contains("ocr")
                && !s.contains("realtime") && !s.contains("image-gen");
    }

    private static String abbreviate(String s, int max) {
        if (null == s) {
            return "";
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }

    private static String readAll(InputStream is) throws Exception {
        if (null == is) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static boolean isBlank(String s) {
        return null == s || s.trim().isEmpty();
    }
}

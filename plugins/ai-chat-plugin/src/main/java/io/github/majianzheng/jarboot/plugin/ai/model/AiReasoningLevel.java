package io.github.majianzheng.jarboot.plugin.ai.model;

/**
 * 推理等级的一档：档位名（界面上选择）与真正发给提供方的 API 参数值。
 *
 * <p>例如 DeepSeek：档位 {@code off} → 参数值 {@code none}；GLM：档位 {@code medium} → 参数值 {@code medium}。
 * 参数值按协议落到请求里：OpenAI Chat Completions 为 {@code reasoning_effort}，
 * OpenAI Responses 为 {@code reasoning.effort}，Anthropic 为 {@code thinking.budget_tokens}；
 * 参数值是 JSON 对象时直接合并进请求体（如 {@code {"thinking":{"type":"disabled"}}）。</p>
 *
 * @author majianzheng
 */
public class AiReasoningLevel {
    /** 档位（off / low / medium / high 或自定义名称） */
    private String level = "";
    /** 发给提供方的 API 参数值 */
    private String value = "";

    public AiReasoningLevel() {
    }

    public AiReasoningLevel(String level, String value) {
        this.level = level;
        this.value = value;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }
}

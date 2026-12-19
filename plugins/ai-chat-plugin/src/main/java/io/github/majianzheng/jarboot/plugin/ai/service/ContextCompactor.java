package io.github.majianzheng.jarboot.plugin.ai.service;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.majianzheng.jarboot.plugin.ai.model.AiChatMessage;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import io.github.majianzheng.jarboot.plugin.ai.model.ToolCallInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 上下文窗口规划与压缩（对应参考项目 {@code contextWindow.ts} + {@code runner.ts} 轮末压缩）。
 *
 * <p>核心口径：</p>
 * <ul>
 *   <li>固定开销 = system + 工具 schema + 当前用户消息；</li>
 *   <li>预算 = 上下文窗口 × 阈值（默认 0.8）；有效预算 = max(预算, 固定开销 + 4096)；</li>
 *   <li>从最新往旧累加 token，直到超预算，且保底保留 minKeep 条；</li>
 *   <li>窗口起点对齐到 user 消息，避免以「无头回答」开头；</li>
 *   <li>被挤出的早期对话滚动生成中文摘要，插回 system，实现「压缩后仍记得早期结论」。</li>
 * </ul>
 *
 * <p>token 估算采用与参考项目一致的快速启发式：CJK 约 1 token/字，其它约 4 字符/token。</p>
 *
 * @author majianzheng
 */
public final class ContextCompactor {
    private static final Logger log = LoggerFactory.getLogger(ContextCompactor.class);
    /** 摘要请求最大重试次数 */
    private static final int SUMMARY_MAX_RETRIES = 2;
    /** 工具结果超过该长度即截断（约 4k tokens） */
    private static final int MAX_TOOL_RESULT_CHARS = 8000;
    /** 模型未声明上下文窗口时的兜底值 */
    public static final int DEFAULT_CONTEXT_WINDOW = 128000;
    /** 触发压缩的窗口占用比例（内部默认值，不对外暴露配置） */
    public static final double COMPACT_THRESHOLD = 0.8;

    private ContextCompactor() {
    }

    /** 窗口规划结果 */
    public static class Plan {
        /** 固定开销 token */
        public int fixedTokens;
        /** 上下文预算（窗口×阈值） */
        public int ctxBudget;
        /** 有效预算 */
        public int effectiveBudget;
        /** 保留条数 */
        public int keep;
        /** 保留的历史（旧→新） */
        public List<AiChatMessage> kept = new ArrayList<>();
        /** 被挤出、待摘要的历史（旧→新） */
        public List<AiChatMessage> dropped = new ArrayList<>();
        /** 全量估算 */
        public int totalEstimate;
    }

    /**
     * 规划上下文窗口。
     *
     * @param systemPrompt 系统提示词（含摘要）
     * @param toolSchemasJson 工具 schema JSON（估算固定开销）
     * @param userContent 本轮用户消息
     * @param history 未摘要的历史（旧→新）
     * @param contextWindow 模型上下文窗口
     * @param threshold 触发阈值
     * @param minKeep 保底保留条数
     * @return 规划结果
     */
    public static Plan plan(String systemPrompt, String toolSchemasJson, String userContent,
                            List<AiChatMessage> history, int contextWindow, double threshold, int minKeep) {
        Plan plan = new Plan();
        int ctxWindow = Math.max(16384, contextWindow);
        plan.ctxBudget = Math.max(8192, (int) Math.floor(ctxWindow * clamp(threshold, 0.3, 0.95)));
        plan.fixedTokens = estimateTextTokens(systemPrompt)
                + estimateTextTokens(toolSchemasJson)
                + estimateTextTokens(userContent);
        plan.effectiveBudget = Math.max(plan.ctxBudget, plan.fixedTokens + 4096);

        int size = null == history ? 0 : history.size();
        int[] perMessage = new int[size];
        int total = plan.fixedTokens;
        for (int i = 0; i < size; i++) {
            perMessage[i] = estimateMessageTokens(history.get(i));
            total += perMessage[i];
        }
        plan.totalEstimate = total;

        // 从最新往旧累加，直到超预算（保底 minKeep 条）
        int keep = 0;
        int acc = 0;
        for (int i = size - 1; i >= 0; i--) {
            int t = perMessage[i];
            if (acc + t + plan.fixedTokens > plan.effectiveBudget && keep >= Math.max(1, minKeep)) {
                break;
            }
            acc += t;
            keep++;
        }
        int keepFrom = size - keep;
        keepFrom = alignStart(history, keepFrom);
        plan.keep = size - keepFrom;
        for (int i = 0; i < keepFrom; i++) {
            plan.dropped.add(history.get(i));
        }
        for (int i = keepFrom; i < size; i++) {
            plan.kept.add(history.get(i));
        }
        return plan;
    }

    /**
     * 把窗口起点对齐到 user 消息（避免以无头的 assistant 回答开头）。
     *
     * @param history 历史（旧→新）
     * @param start 原始起点
     * @return 对齐后的起点
     */
    public static int alignStart(List<AiChatMessage> history, int start) {
        int size = null == history ? 0 : history.size();
        int s = Math.max(0, Math.min(start, size));
        if (s >= size) {
            return s;
        }
        while (s > 0 && !"user".equals(history.get(s).getRole())) {
            s--;
        }
        while (s < size && !"user".equals(history.get(s).getRole())) {
            s++;
        }
        return s;
    }

    /**
     * 生成滚动摘要（prior + 被挤出的消息 → 新摘要）。失败返回 null（上层退化为滑动窗口）。
     *
     * @param client LLM 客户端
     * @param ref 当前模型
     * @param priorSummary 此前摘要
     * @param dropped 被挤出的消息
     * @return 新摘要，失败返回 null
     */
    public static String summarize(LlmClient client, AiModelRef ref, String priorSummary,
                                   List<AiChatMessage> dropped) {
        if (null == dropped || dropped.isEmpty() || null == client || null == ref || !ref.isValid()) {
            return null;
        }
        StringBuilder lines = new StringBuilder();
        for (int i = 0; i < dropped.size(); i++) {
            AiChatMessage m = dropped.get(i);
            String who = "user".equals(m.getRole()) ? "用户" : "AI";
            String content = null == m.getContent() ? "" : m.getContent();
            if (content.length() > 900) {
                content = content.substring(0, 900) + "…";
            }
            lines.append(i + 1).append(". 【").append(who).append("】").append(content).append('\n');
        }
        StringBuilder user = new StringBuilder();
        if (null != priorSummary && !priorSummary.isBlank()) {
            user.append("【此前已整理的摘要】\n").append(priorSummary).append("\n\n");
        }
        user.append("【待整理的对话】\n").append(lines).append("\n")
                .append("请输出纯文本摘要（不要任何前缀/后记），必须保留：用户的核心目标与偏好、")
                .append("已确认的关键事实与数据、已完成与未完成的事项、重要结论。长度为 200~500 字。");
        List<com.fasterxml.jackson.databind.node.ObjectNode> messages = new ArrayList<>(2);
        com.fasterxml.jackson.databind.node.ObjectNode sys =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        sys.put("role", "system");
        sys.put("content", "你是对话整理助手。把【用户与AI的一段早期对话】整理为中文摘要，用于后续对话继续参考。");
        messages.add(sys);
        com.fasterxml.jackson.databind.node.ObjectNode usr =
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        usr.put("role", "user");
        usr.put("content", user.toString());
        messages.add(usr);
        for (int attempt = 0; attempt <= SUMMARY_MAX_RETRIES; attempt++) {
            try {
                String summary = client.complete(ref, messages);
                if (null != summary && !summary.isBlank()) {
                    return summary.trim();
                }
                log.warn("[compact] 摘要为空（第 {} 次请求）", attempt + 1);
            } catch (Exception e) {
                log.warn("[compact] 摘要生成第 {}/{} 次请求失败: {}", attempt + 1, SUMMARY_MAX_RETRIES + 1, e.getMessage());
            }
        }
        return null;
    }

    /**
     * 压缩过长的工具结果（保留开头 + 截断提示），避免单条工具输出撑爆上下文。
     *
     * @param toolName 工具名
     * @param raw 原始结果
     * @return 压缩后的结果
     */
    public static String condenseToolResult(String toolName, String raw) {
        if (null == raw || raw.length() <= MAX_TOOL_RESULT_CHARS) {
            return raw;
        }
        return raw.substring(0, 6000)
                + "\n\n【…工具 " + toolName + " 返回内容过长（" + raw.length() + " 字符），已截断，仅保留开头部分…】";
    }

    /** 估算一条消息的 token（含思考与工具轨迹） */
    public static int estimateMessageTokens(AiChatMessage m) {
        if (null == m) {
            return 0;
        }
        int n = estimateTextTokens(m.getContent()) + estimateTextTokens(m.getReasoning());
        if (null != m.getTools()) {
            for (ToolCallInfo tc : m.getTools()) {
                n += estimateTextTokens(tc.getTool()) + estimateTextTokens(tc.getArgs())
                        + estimateTextTokens(tc.getResult());
            }
        }
        return n;
    }

    /** 快速启发式：CJK 约 1 token/字，其它约 4 字符/token */
    public static int estimateTextTokens(String text) {
        if (null == text || text.isEmpty()) {
            return 0;
        }
        int cjk = 0;
        int other = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (isCjk(cp)) {
                cjk++;
            } else {
                other++;
            }
        }
        return Math.max(1, cjk + (int) Math.ceil(other / 4.0));
    }

    private static boolean isCjk(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF)
                || (cp >= 0x3040 && cp <= 0x30FF)
                || (cp >= 0xAC00 && cp <= 0xD7AF)
                || (cp >= 0x3400 && cp <= 0x4DBF);
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : (Math.min(v, max));
    }
}

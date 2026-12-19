package io.github.majianzheng.jarboot.plugin.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import io.github.majianzheng.jarboot.plugin.ai.model.AiAttachment;
import io.github.majianzheng.jarboot.plugin.ai.model.AiChatMessage;
import io.github.majianzheng.jarboot.plugin.ai.model.AiChatRequest;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelConfig;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelRef;
import io.github.majianzheng.jarboot.plugin.ai.model.AiSession;
import io.github.majianzheng.jarboot.plugin.ai.model.AiSessionMeta;
import io.github.majianzheng.jarboot.plugin.ai.model.AiStreamEvent;
import io.github.majianzheng.jarboot.plugin.ai.model.ToolCallInfo;
import io.github.majianzheng.jarboot.plugin.ai.tools.AiToolRegistry;
import io.github.majianzheng.jarboot.plugin.ai.tools.BuiltinToolsProvider;
import org.apache.commons.io.FileUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * AI 对话服务：会话管理、上下文窗口规划与压缩、调用 LLM，并把流式事件推给 Controller。
 *
 * <p>会话按 {@code sessionId} 持久化到 {@code ${JARBOOT_HOME}/data/ai-chat/sessions/<sid>.json}。
 * 每轮请求：加载会话 → 追加用户消息 → 规划上下文窗口（固定开销 + 预算 + 保底条数 + 起点对齐 user）
 * → 被挤出的早期对话滚动生成中文摘要并插回 system → 调用 LLM（含工具 ReAct 循环）→ 回写会话。</p>
 *
 * @author majianzheng
 */
@Service
public class AiChatService {
    private static final Logger log = LoggerFactory.getLogger(AiChatService.class);
    private static final String SESSION_DIR = "sessions";
    private static final String DEFAULT_SYSTEM_PROMPT =
            "你是 Jarboot 平台的 AI 助手，用于协助用户进行服务管理、在线诊断与日常问答。" +
            "调用工具前先想清楚，工具返回结果后请向用户简洁说明。" +
            "涉及启停/重启服务等有副作用的操作，请先确认用户意图再执行。" +
            "回答请使用与用户提问相同的语言（默认中文）。";
    private static final int MIN_KEEP = 8;

    @Value("${JARBOOT_HOME:}")
    private String jarbootHome;

    @Resource
    private AiConfigService aiConfigService;

    @Resource
    private BuiltinToolsProvider toolsProvider;

    @Resource
    private AiAttachmentService attachmentService;

    private AiToolRegistry toolRegistry;
    private final LlmClient llmClient = new LlmClient();

    // ==================== 会话管理 ====================

    /** 固定的「主对话」会话 id（置顶、不可删除；进入页面默认选中） */
    public static final String MAIN_SESSION_ID = "main";
    /** 「主对话」标题 */
    public static final String MAIN_SESSION_TITLE = "主对话";

    /**
      * 确保主对话存在（首次调用时创建），并返回它。
      * @return 主对话
      */
    public AiSession ensureMainSession() {
        AiSession main = getSession(MAIN_SESSION_ID);
        if (null != main) {
            return main;
        }
        main = new AiSession();
        long now = System.currentTimeMillis();
        main.setId(MAIN_SESSION_ID);
        main.setTitle(MAIN_SESSION_TITLE);
        main.setCreatedAt(now);
        main.setUpdatedAt(now);
        saveSession(main);
        return main;
    }

    /**
     * 新建会话。
     * @return 会话
     */
    public AiSession createSession() {
        AiSession session = new AiSession();
        long now = System.currentTimeMillis();
        session.setId(newSessionId());
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        saveSession(session);
        return session;
    }

    /**
     * 会话列表（按更新时间倒序，只含元信息）。
     * @return 列表
     */
    public List<AiSessionMeta> listSessions() {
        ensureMainSession();
        List<AiSessionMeta> out = new ArrayList<>();
        File dir = getSessionDir();
        File[] files = dir.isDirectory() ? dir.listFiles((d, name) -> name.endsWith(".json")) : null;
        if (null == files) {
            return out;
        }
        for (File f : files) {
            AiSession s = readSessionFile(f);
            if (null == s) {
                continue;
            }
            AiSessionMeta meta = new AiSessionMeta();
            meta.setId(s.getId());
            meta.setTitle(s.getTitle());
            meta.setCreatedAt(s.getCreatedAt());
            meta.setUpdatedAt(s.getUpdatedAt());
            meta.setMessageCount(null == s.getMessages() ? 0 : s.getMessages().size());
            meta.setCompacted(null != s.getSummary() && !s.getSummary().isBlank());
            meta.setMain(isMainSession(s.getId()));
            out.add(meta);
        }
        // 主对话永远置顶，其余按更新时间倒序
        out.sort(Comparator.comparing((AiSessionMeta m) -> !isMainSession(m.getId()))
                .thenComparing(Comparator.comparingLong(AiSessionMeta::getUpdatedAt).reversed()));
        return out;
    }

    private static boolean isMainSession(String id) {
        return MAIN_SESSION_ID.equals(id);
    }

    /**
     * 获取会话（含消息）。
     * @param id 会话 id
     * @return 会话；不存在返回 null
     */
    public AiSession getSession(String id) {
        File file = getSessionFile(id);
        return null == file ? null : readSessionFile(file);
    }

    /**
     * 重命名会话。
     * @param id 会话 id
     * @param title 新标题
     * @return 是否成功
     */
    public boolean renameSession(String id, String title) {
        if (isMainSession(id)) {
            return false;
        }
        AiSession session = getSession(id);
        if (null == session) {
            return false;
        }
        session.setTitle(null == title ? "" : title.trim());
        session.setUpdatedAt(System.currentTimeMillis());
        saveSession(session);
        return true;
    }

    /**
     * 删除会话。
     * @param id 会话 id
     * @return 是否成功
     */
    public boolean deleteSession(String id) {
        if (isMainSession(id)) {
            return false;
        }
        File file = getSessionFile(id);
        if (null != file && file.isFile()) {
            return file.delete();
        }
        return false;
    }

    /**
     * 批量删除会话（主对话不会被删除）。
     * @param ids 会话 id 列表
     * @return 实际删除的数量
     */
    public int deleteSessions(List<String> ids) {
        int n = 0;
        if (null == ids) {
            return n;
        }
        for (String id : ids) {
            if (deleteSession(id)) {
                n++;
            }
        }
        return n;
    }

    /**
     * 撤回消息：保留 index 之前的消息，删除 index 及之后的消息。
     * @param id 会话 id
     * @param index 要撤回的消息下标（从 0 开始）
     * @return 是否成功
     */
    public boolean truncateSession(String id, int index) {
        AiSession session = getSession(id);
        if (null == session || index < 0 || index >= session.getMessages().size()) {
            return false;
        }
        session.setMessages(new ArrayList<>(session.getMessages().subList(0, index)));
        session.setUpdatedAt(System.currentTimeMillis());
        saveSession(session);
        return true;
    }

    // ==================== 对话 ====================

    /**
     * 处理一次对话请求。会同步阻塞直到回答结束，期间通过 emitter 推送流式事件。
     *
     * @param request 请求
     * @param emitter 回调
     */
    public void chat(AiChatRequest request, LlmClient.StreamEmitter emitter) {
        AiModelConfig config = aiConfigService.getConfig();
        AiModelRef ref = aiConfigService.resolveModel();

        String sid = nvl(request.getSessionId());
        AiSession session = getSession(sid);
        boolean isNew = false;
        if (null == session) {
            session = new AiSession();
            session.setId(sid);
            long now = System.currentTimeMillis();
            session.setCreatedAt(now);
            session.setUpdatedAt(now);
            if (isMainSession(sid)) {
                session.setTitle(MAIN_SESSION_TITLE);
            }
            isNew = true;
        }

        String userText = request.getMessage();
        if (null == userText || userText.isBlank()) {
            emitter.onEvent(new AiStreamEvent("error", "消息不能为空"));
            return;
        }
        UserContent uc = buildUserContent(request, config, ref.isInputImage());

        // 追加用户消息（附件元数据一并持久化，便于回放）
        AiChatMessage userMsg = new AiChatMessage("user", userText);
        userMsg.setFiles(request.getAttachments());
        userMsg.setTimestamp(System.currentTimeMillis());
        session.getMessages().add(userMsg);
        if (null == session.getTitle() || session.getTitle().isBlank()) {
            session.setTitle(deriveTitle(userText));
        }

        // 未摘要的尾部（不含刚加入的当前用户消息）
        int summarized = Math.max(0, Math.min(session.getSummarizedCount(), session.getMessages().size()));
        List<AiChatMessage> tail = new ArrayList<>();
        for (int i = summarized; i < session.getMessages().size() - 1; i++) {
            tail.add(session.getMessages().get(i));
        }

        String basePrompt = buildSystemPrompt();
        int contextWindow = null != ref.getContextWindow() && ref.getContextWindow() > 0
                ? ref.getContextWindow() : ContextCompactor.DEFAULT_CONTEXT_WINDOW;

        ContextCompactor.Plan plan = ContextCompactor.plan(basePrompt, toolSchemasJson(enabledRegistry(config)),
                uc.text, tail, contextWindow, ContextCompactor.COMPACT_THRESHOLD, MIN_KEEP);

        // 滚动压缩始终启用：上下文占用超出窗口预算时，把被挤出的早期对话折叠成摘要插回 system
        if (!plan.dropped.isEmpty()) {
            String summary = ContextCompactor.summarize(llmClient, ref, session.getSummary(), plan.dropped);
            if (null != summary && !summary.isBlank()) {
                session.setSummary(summary);
                session.setSummarizedCount(summarized + plan.dropped.size());
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("dropped", plan.dropped.size());
                data.put("summary", summary);
                emitter.onEvent(new AiStreamEvent("compaction", data));
            } else {
                log.info("[compact] 摘要生成失败，退化为滑动窗口（丢弃 {} 条）", plan.dropped.size());
            }
        }

        // 组装 OpenAI 消息
        List<ObjectNode> openai = new ArrayList<>();
        openai.add(systemNode(basePrompt, session.getSummary()));
        for (AiChatMessage m : plan.kept) {
            openai.addAll(toOpenAI(m));
        }
        openai.add(userNode(uc.text, uc.images));

        // 思考过程始终推送给前端展示；工具始终启用（仅按 disabledTools 黑名单过滤）
        boolean enableReasoning = true;
        AiToolRegistry registry = enabledRegistry(config);
        int maxToolRounds = null == config.getMaxToolRounds() || config.getMaxToolRounds() < 1
                ? 8 : config.getMaxToolRounds();
        // 推理等级：本次请求指定优先，否则用配置里的当前档位（模型未启用推理等级时为空）
        String reasoningLevel = !isBlank(request.getReasoningLevel()) ? request.getReasoningLevel().trim()
                : (null == config.getCurrentReasoningLevel() ? "" : config.getCurrentReasoningLevel().trim());

        // 会话信息先推给前端
        Map<String, Object> sessionInfo = new LinkedHashMap<>();
        sessionInfo.put("id", session.getId());
        sessionInfo.put("title", session.getTitle());
        sessionInfo.put("isNew", isNew);
        emitter.onEvent(new AiStreamEvent("session", sessionInfo));
        emitter.onEvent(new AiStreamEvent("message_start", null));

        LlmClient.ChatResult result = llmClient.chat(ref, openai,
                registry, registry.listSchemas().size() > 0, enableReasoning, maxToolRounds, reasoningLevel, emitter);

        // 保存助手回答（含思考与工具轨迹）
        AiChatMessage assistantMsg = new AiChatMessage("assistant", result.content);
        assistantMsg.setReasoning(result.reasoning);
        assistantMsg.setTools(result.tools);
        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("promptTokens", result.promptTokens);
        usage.put("completionTokens", result.completionTokens);
        usage.put("totalTokens", result.promptTokens + result.completionTokens);
        assistantMsg.setUsage(usage);
        assistantMsg.setDurationMs(result.durationMs);
        assistantMsg.setThinkMs(result.thinkMs);
        assistantMsg.setTimestamp(System.currentTimeMillis());
        session.getMessages().add(assistantMsg);
        session.setUpdatedAt(assistantMsg.getTimestamp());
        saveSession(session);

        emitter.onEvent(new AiStreamEvent("usage", usage));
        // 结束事件带上服务端统计的耗时/时间，前端以服务端为准
        Map<String, Object> end = new LinkedHashMap<>();
        end.put("durationMs", result.durationMs);
        end.put("thinkMs", result.thinkMs);
        end.put("timestamp", assistantMsg.getTimestamp());
        emitter.onEvent(new AiStreamEvent("message_end", end));
    }

    // ==================== 内部 ====================

    /** 全部工具注册表（缓存） */
    /**
     * 构建系统提示词：内置角色提示 + Jarboot 业务信息 + 诊断命令目录 + 工作空间路径。
     * 诊断目录与业务信息直接注入上下文，模型无需再调用工具查询。
     */
    private String buildSystemPrompt() {
        String catalog;
        try {
            catalog = toolsProvider.diagnosticCatalog();
        } catch (Exception e) {
            catalog = "";
        }
        String workspace;
        try {
            workspace = toolsProvider.workspaceRoot().getAbsolutePath();
        } catch (Exception e) {
            workspace = "";
        }
        return SystemPromptBuilder.build(catalog, workspace);
    }

    private AiToolRegistry toolRegistry() {
        if (null == toolRegistry) {
            toolRegistry = toolsProvider.build();
        }
        return toolRegistry;
    }

    /** 本轮用户内容：文本（含文档注入）+ 图片 data URL */
    private static class UserContent {
        String text = "";
        List<String> images = new ArrayList<>();
    }

    /**
     * 构建本轮用户内容：
     * <ul>
     *   <li>图片：开启视觉时转成 base64 data URL 发给模型；否则只告知文件名；</li>
     *   <li>文本类文件：提取正文，以 {@code <document_content>} 注入；</li>
     *   <li>其它格式：只告知文件名/类型/大小。</li>
     * </ul>
     */
    private UserContent buildUserContent(AiChatRequest request, AiModelConfig config, boolean modelSupportsImage) {
        UserContent uc = new UserContent();
        String text = null == request.getMessage() ? "" : request.getMessage();
        StringBuilder sb = new StringBuilder(text);
        List<AiAttachment> atts = request.getAttachments();
        boolean vision = (null == config.getEnableVision() || config.getEnableVision()) && modelSupportsImage;
        if (null != atts && !atts.isEmpty()) {
            for (AiAttachment att : atts) {
                if (null == att || isBlank(att.getId())) {
                    continue;
                }
                File f = attachmentService.load(att.getId());
                if (null == f) {
                    sb.append("\n\n<attachment name=\"").append(escXml(att.getName()))
                            .append("\" note=\"文件不存在或已过期\"/>");
                    continue;
                }
                if ("image".equals(att.getKind()) && vision) {
                    try {
                        byte[] bytes = Files.readAllBytes(f.toPath());
                        String mime = isBlank(att.getMime()) ? "image/png" : att.getMime();
                        uc.images.add("data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes));
                    } catch (Exception e) {
                        sb.append("\n\n<attachment name=\"").append(escXml(att.getName()))
                                .append("\" note=\"图片读取失败\"/>");
                    }
                    continue;
                }
                String docText = attachmentService.extractText(f, att.getName());
                if (null != docText && !docText.isBlank()) {
                    sb.append("\n\n<document_content name=\"").append(escXml(att.getName())).append("\">\n")
                            .append(sanitizeAttachmentText(docText))
                            .append("\n</document_content>");
                } else {
                    sb.append("\n\n<attachment name=\"").append(escXml(att.getName()))
                            .append("\" type=\"").append(escXml(att.getMime()))
                            .append("\" size=\"").append(att.getSize())
                            .append("\" note=\"").append("image".equals(att.getKind())
                                    ? "图片（当前未启用视觉，无法查看内容）" : "该格式暂不支持内容解析")
                            .append("\"/>");
                }
            }
        }
        uc.text = sb.toString();
        return uc;
    }

    /** 附件文本清洗：去零宽/控制字符 + 防 XML 边界逃逸 + 压缩空行（对标 abyss sanitizeAttachmentText） */
    private static String sanitizeAttachmentText(String raw) {
        if (null == raw) {
            return "";
        }
        String s = raw.replaceAll("[\u200b\u200c\u200d\ufeff\u2060\u200e\u200f\u202a-\u202e]", "");
        s = s.replaceAll("[\u0000-\u0008\u000b-\u001f\u007f]", "");
        s = java.util.regex.Pattern.compile("(?i)</?document_content>")
                .matcher(s).replaceAll(mr -> mr.group().replace("<", "&lt;").replace(">", "&gt;"));
        s = s.replaceAll("[ \t]+$", "").replaceAll("\n{3,}", "\n\n").trim();
        return s;
    }

    private static String escXml(String s) {
        if (null == s) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static boolean isBlank(String s) {
        return null == s || s.trim().isEmpty();
    }

    /** 按配置过滤掉已关闭的工具 */
    private AiToolRegistry enabledRegistry(AiModelConfig config) {
        return toolRegistry().without(null == config ? null : config.getDisabledTools());
    }

    /** 全部可用工具清单（名称/显示名/说明），供设置页展示每个工具并提供单独开关 */
    public List<Map<String, String>> describeTools() {
        return toolRegistry().describe();
    }

    private String toolSchemasJson(AiToolRegistry registry) {
        try {
            return JsonUtils.toJsonString(registry.listSchemas());
        } catch (Exception e) {
            return "";
        }
    }

    private List<ObjectNode> toOpenAI(AiChatMessage m) {
        List<ObjectNode> out = new ArrayList<>();
        if (null == m) {
            return out;
        }
        String role = m.getRole();
        if ("assistant".equals(role) && null != m.getTools() && !m.getTools().isEmpty()) {
            ObjectNode a = JsonNodeFactory.instance.objectNode();
            a.put("role", "assistant");
            a.put("content", "");
            ArrayNode tcs = a.putArray("tool_calls");
            for (ToolCallInfo tc : m.getTools()) {
                ObjectNode tcn = JsonNodeFactory.instance.objectNode();
                tcn.put("id", null == tc.getId() ? "" : tc.getId());
                tcn.put("type", "function");
                ObjectNode fn = tcn.putObject("function");
                fn.put("name", tc.getTool());
                fn.put("arguments", null == tc.getArgs() ? "{}" : tc.getArgs());
                if (!isBlank(tc.getItemId())) {
                    // OpenAI Responses 协议回填 function_call 项时要带 item id；其它协议不会设置该字段
                    tcn.put("item_id", tc.getItemId());
                }
                tcs.add(tcn);
            }
            out.add(a);
            for (ToolCallInfo tc : m.getTools()) {
                ObjectNode t = JsonNodeFactory.instance.objectNode();
                t.put("role", "tool");
                t.put("tool_call_id", null == tc.getId() ? "" : tc.getId());
                t.put("content", null == tc.getResult() ? "" : tc.getResult());
                out.add(t);
            }
            if (null != m.getContent() && !m.getContent().isBlank()) {
                ObjectNode fa = JsonNodeFactory.instance.objectNode();
                fa.put("role", "assistant");
                fa.put("content", m.getContent());
                out.add(fa);
            }
            return out;
        }
        ObjectNode n = JsonNodeFactory.instance.objectNode();
        n.put("role", role);
        n.put("content", null == m.getContent() ? "" : m.getContent());
        out.add(n);
        return out;
    }

    private ObjectNode systemNode(String basePrompt, String summary) {
        ObjectNode n = JsonNodeFactory.instance.objectNode();
        n.put("role", "system");
        StringBuilder sb = new StringBuilder(basePrompt);
        if (null != summary && !summary.isBlank()) {
            sb.append("\n\n【此前对话摘要】\n").append(summary);
        }
        n.put("content", sb.toString());
        return n;
    }

    private ObjectNode userNode(String text, List<String> images) {
        ObjectNode n = JsonNodeFactory.instance.objectNode();
        n.put("role", "user");
        if (null == images || images.isEmpty()) {
            n.put("content", text);
            return n;
        }
        ArrayNode arr = n.putArray("content");
        ObjectNode textPart = arr.addObject();
        textPart.put("type", "text");
        textPart.put("text", text);
        for (String url : images) {
            ObjectNode img = arr.addObject();
            img.put("type", "image_url");
            img.putObject("image_url").put("url", url);
        }
        return n;
    }

    private AiSession readSessionFile(File file) {
        if (null == file || !file.isFile()) {
            return null;
        }
        try {
            String json = FileUtils.readFileToString(file, StandardCharsets.UTF_8);
            JsonNode node = JsonUtils.readAsJsonNode(json);
            if (null == node) {
                return null;
            }
            AiSession session;
            // 兼容旧格式：纯消息数组
            if (node.isArray()) {
                session = new AiSession();
                session.setId(file.getName().replaceFirst("\\.json$", ""));
                List<AiChatMessage> messages = JsonUtils.readList(json, AiChatMessage.class);
                session.setMessages(null == messages ? new ArrayList<>() : messages);
                session.setCreatedAt(file.lastModified());
                session.setUpdatedAt(file.lastModified());
                return session;
            }
            session = JsonUtils.readValue(json, AiSession.class);
            if (null != session && (null == session.getId() || session.getId().isBlank())) {
                session.setId(file.getName().replaceFirst("\\.json$", ""));
            }
            return session;
        } catch (Exception e) {
            log.warn("读取会话文件 {} 失败", null == file ? "" : file.getName(), e);
            return null;
        }
    }

    private void saveSession(AiSession session) {
        if (null == session || null == session.getId() || session.getId().isBlank()) {
            return;
        }
        try {
            File dir = getSessionDir();
            FileUtils.forceMkdir(dir);
            File file = newSessionFile(dir, session.getId());
            if (null == file) {
                log.warn("拒绝写入非法会话 id");
                return;
            }
            FileUtils.writeStringToFile(file, JsonUtils.toPrettyJsonString(session),
                    StandardCharsets.UTF_8, false);
        } catch (Exception e) {
            log.warn("保存会话 {} 失败", session.getId(), e);
        }
    }

    private File getSessionDir() {
        return FileUtils.getFile(jarbootHome, "data", "ai-chat", SESSION_DIR);
    }

    /** 会话 id 白名单：只允许服务端生成的字符集（字母、数字、下划线、连字符），最长 64 位 */
    private static final Pattern SESSION_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    /**
     * 定位已有会话的文件。
     *
     * <p>请求里的 id 永远不直接拼进路径：先按白名单校验，再到会话目录里按文件名精确匹配，
     * 因此无法把读取/删除导向会话目录之外（例如 {@code ..\..\x}、{@code C:\x}、{@code /etc/x}）。</p>
     *
     * @param id 会话 id，可能来自请求
     * @return 会话文件；id 非法或文件不存在时返回 {@code null}
     */
    private File getSessionFile(String id) {
        if (!isValidSessionId(id)) {
            return null;
        }
        File dir = getSessionDir();
        File[] matches = dir.isDirectory() ? dir.listFiles((d, name) -> name.equals(id + ".json")) : null;
        return null == matches || 0 == matches.length ? null : matches[0];
    }

    /** 新建/覆盖会话文件用的路径，id 同样先过白名单；非法时返回 {@code null} */
    private static File newSessionFile(File dir, String id) {
        return isValidSessionId(id) ? new File(dir, id + ".json") : null;
    }

    private static boolean isValidSessionId(String id) {
        return null != id && SESSION_ID_PATTERN.matcher(id).matches();
    }

    private static String newSessionId() {
        return "s_" + Long.toString(System.currentTimeMillis(), 36)
                + "_" + Long.toString((long) (Math.random() * 0xffffff), 36);
    }

    private static String deriveTitle(String text) {
        String t = text.replaceAll("\\s+", " ").trim();
        return t.length() > 30 ? t.substring(0, 30) + "…" : t;
    }

    private static String nvl(String s) {
        // 请求带来的 sessionId 只有在符合白名单时才会被采用，否则换一个服务端生成的 id，
        // 避免把请求体里的任意字符串当成会话文件名写盘
        return isValidSessionId(s) ? s : newSessionId();
    }
}

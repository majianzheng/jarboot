package io.github.majianzheng.jarboot.plugin.ai.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.majianzheng.jarboot.common.pojo.ResponseVo;
import io.github.majianzheng.jarboot.common.utils.HttpResponseUtils;
import io.github.majianzheng.jarboot.plugin.ai.model.AiAttachment;
import io.github.majianzheng.jarboot.plugin.ai.model.AiChatRequest;
import io.github.majianzheng.jarboot.plugin.ai.model.AiModelConfig;
import io.github.majianzheng.jarboot.plugin.ai.model.AiSession;
import io.github.majianzheng.jarboot.plugin.ai.model.AiSessionMeta;
import io.github.majianzheng.jarboot.plugin.ai.service.AiAttachmentService;
import io.github.majianzheng.jarboot.plugin.ai.service.AiChatService;
import io.github.majianzheng.jarboot.plugin.ai.service.AiConfigService;
import io.github.majianzheng.jarboot.plugin.ai.service.LlmClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * AI 对话插件对外接口。
 *
 * <p>路径统一放在 {@code /api/jarboot/plugin-ai} 下。对话接口以 NDJSON 流式返回：
 * 每行一个 JSON 事件（{@code type}/{@code data}），前端用 fetch + ReadableStream 逐行解析。
 * 所有接口与 Server 同源，浏览器自动携带 JWT Cookie，无需显式鉴权。</p>
 *
 * @author majianzheng
 */
@RestController
@RequestMapping("/api/jarboot/plugin-ai")
public class AiChatController {
    private static final Logger log = LoggerFactory.getLogger(AiChatController.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Resource
    private AiConfigService aiConfigService;

    @Resource
    private AiChatService aiChatService;

    @Resource
    private AiAttachmentService attachmentService;

    /** 获取当前 AI 模型配置（已合并内置提供方）。 */
    @GetMapping("/config")
    public ResponseVo<AiModelConfig> getConfig() {
        return HttpResponseUtils.success(aiConfigService.getConfig());
    }

    /** 保存 AI 模型配置。 */
    @PutMapping("/config")
    public ResponseVo<AiModelConfig> saveConfig(@RequestBody AiModelConfig config) {
        aiConfigService.saveConfig(config);
        return HttpResponseUtils.success(aiConfigService.getConfig());
    }

    /** 全部可用工具清单（名称/显示名/说明），供设置页逐个展示并提供开关。 */
    @GetMapping("/tools")
    public ResponseVo<List<Map<String, String>>> listTools() {
        return HttpResponseUtils.success(aiChatService.describeTools());
    }

    /** 从提供方拉取可用模型列表并写入缓存（「获取可用模型」）。 */
    @PostMapping("/models")
    public ResponseVo<List<String>> fetchModels(@RequestBody Map<String, String> body) {
        String provider = null == body ? null : body.get("provider");
        String apiKey = null == body ? null : body.get("apiKey");
        String baseUrl = null == body ? null : body.get("baseUrl");
        try {
            return HttpResponseUtils.success(aiConfigService.fetchModels(provider, apiKey, baseUrl));
        } catch (RuntimeException e) {
            // 提供方返回 401/403 等失败属于可预期的业务结果：用业务错误响应返回可读原因，
            // 避免前端收到 HTTP 500 后只能展示 axios 的原始错误文案。
            return HttpResponseUtils.error(e.getMessage());
        }
    }

    /** 上传附件（multipart/form-data，字段名 file）。 */
    @PostMapping("/files")
    public ResponseVo<AiAttachment> uploadFile(@RequestParam("file") MultipartFile file) throws IOException {
        return HttpResponseUtils.success(attachmentService.save(
                file.getInputStream(), file.getOriginalFilename(), file.getContentType()));
    }

    /** 读取附件（图片预览/下载）。 */
    @GetMapping("/files/{id}")
    public void downloadFile(@PathVariable("id") String id, HttpServletResponse response) throws IOException {
        File f = attachmentService.load(id);
        if (null == f) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String stored = f.getName();
        String name = stored.contains("_") ? stored.substring(stored.indexOf('_') + 1) : stored;
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        String mime;
        switch (ext) {
            case "png": mime = "image/png"; break;
            case "jpg": case "jpeg": mime = "image/jpeg"; break;
            case "gif": mime = "image/gif"; break;
            case "webp": mime = "image/webp"; break;
            case "bmp": mime = "image/bmp"; break;
            case "pdf": mime = "application/pdf"; break;
            case "txt": case "md": case "log": mime = "text/plain; charset=utf-8"; break;
            default: mime = "application/octet-stream"; break;
        }
        response.setContentType(mime);
        response.setHeader("Content-Disposition",
                "inline; filename*=UTF-8''" + URLEncoder.encode(name, StandardCharsets.UTF_8.name()));
        Files.copy(f.toPath(), response.getOutputStream());
    }

    /** 删除附件。 */
    @DeleteMapping("/files/{id}")
    public ResponseVo<Boolean> deleteFile(@PathVariable("id") String id) {
        return HttpResponseUtils.success(attachmentService.delete(id));
    }

    /** 会话列表（侧边栏）。 */
    @GetMapping("/sessions")
    public ResponseVo<List<AiSessionMeta>> listSessions() {
        return HttpResponseUtils.success(aiChatService.listSessions());
    }

    /** 新建会话。 */
    @PostMapping("/sessions")
    public ResponseVo<AiSession> createSession() {
        return HttpResponseUtils.success(aiChatService.createSession());
    }

    /** 获取会话（含消息）。 */
    @GetMapping("/sessions/{id}")
    public ResponseVo<AiSession> getSession(@PathVariable("id") String id) {
        AiSession session = aiChatService.getSession(id);
        if (null == session) {
            return HttpResponseUtils.error("会话不存在: " + id, null);
        }
        return HttpResponseUtils.success(session);
    }

    /** 重命名会话。 */
    @PutMapping("/sessions/{id}/title")
    public ResponseVo<Boolean> renameSession(@PathVariable("id") String id,
                                              @RequestBody Map<String, String> body) {
        String title = null == body ? null : body.get("title");
        return HttpResponseUtils.success(aiChatService.renameSession(id, title));
    }

    /** 撤回消息：删除 index 及之后的消息（用于用户消息「撤回重发」）。 */
    @PutMapping("/sessions/{id}/truncate")
    public ResponseVo<Boolean> truncateSession(@PathVariable("id") String id,
                                                @RequestParam("index") int index) {
        return HttpResponseUtils.success(aiChatService.truncateSession(id, index));
    }

    /** 删除会话。 */
    @DeleteMapping("/sessions/{id}")
    public ResponseVo<Boolean> deleteSession(@PathVariable("id") String id) {
        return HttpResponseUtils.success(aiChatService.deleteSession(id));
    }

    /** 批量删除会话（请求体为 id 数组；固定的主对话不会被删除）。 */
    @DeleteMapping("/sessions")
    public ResponseVo<Integer> deleteSessions(@RequestBody List<String> ids) {
        return HttpResponseUtils.success(aiChatService.deleteSessions(ids));
    }

    /**
     * 对话（NDJSON 流式返回，每条消息一行 JSON）。
     *
     * @param request 对话请求
     * @param response HTTP 响应
     */
    @PostMapping("/chat")
    public void chat(@RequestBody AiChatRequest request, HttpServletResponse response) {
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/x-ndjson");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        try (PrintWriter writer = response.getWriter()) {
            LlmClient.StreamEmitter emitter = event -> {
                try {
                    String line = MAPPER.writeValueAsString(event);
                    writer.write(line);
                    writer.write('\n');
                    writer.flush();
                } catch (Exception e) {
                    log.warn("发送流式事件失败", e);
                }
            };
            aiChatService.chat(request, emitter);
        } catch (Exception e) {
            log.error("AI 对话接口异常", e);
        }
    }
}

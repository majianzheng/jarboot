package io.github.majianzheng.jarboot.plugin.mcp;

import io.github.majianzheng.jarboot.api.mcp.JarbootMcpServer;
import io.github.majianzheng.jarboot.api.mcp.McpToolProvider;
import org.apache.commons.io.IOUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * MCP HTTP 端点（由 mcp 插件提供）：挂在 jarboot 主服务既有端口上，不另开端口。
 * <p>
 * 协议为 JSON-RPC 2.0（Streamable HTTP 的单条请求/应答形态）：
 * 客户端 POST 一条 JSON 消息，服务端返回一条 JSON 应答；通知类消息返回 202。
 * 鉴权复用主服务的 JWT 机制（{@code Authorization: Bearer <jwt>}）。
 * 工具与诊断能力由宿主经 {@link McpToolProvider} SPI 注入，插件只负责协议分发。
 * <p>
 * 说明：宿主 Spring Security 的 JWT filter 已拦截 {@code /mcp}；此处再读一次 token 作为兜底，
 * 保证插件在未带 token 时返回 401 而不是交给安全链报"未登录"。
 *
 * @author majianzheng
 */
@RestController
@RequestMapping("/mcp")
public class McpController {
    private static final String SESSION_HEADER = "Mcp-Session-Id";

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String TOKEN_COOKIE_NAME = "jt_token";
    private static final String ACCESS_TOKEN = "accessToken";
    private static final String TOKEN_PREFIX = "Bearer ";

    @Resource
    private McpToolProvider toolProvider;

    /**
     * 处理一条 MCP JSON-RPC 请求。
     *
     * @param request HTTP 请求（请求体为一行 JSON）
     * @return JSON-RPC 应答，或通知的 202
     * @throws IOException 读取请求体失败
     */
    @PostMapping
    public ResponseEntity<String> handle(HttpServletRequest request) throws IOException {
        final String token = getToken(request);
        if (null == token || token.isBlank()) {
            return json(HttpStatus.UNAUTHORIZED,
                    "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32001,\"message\":\"Unauthorized\"}}");
        }
        final String body = IOUtils.toString(request.getInputStream(), StandardCharsets.UTF_8);
        final String response =
                new JarbootMcpServer(toolProvider.buildTools(), toolProvider.version()).dispatch(body);
        if (null == response) {
            // notifications/initialized 等通知无需应答
            return ResponseEntity.accepted().build();
        }
        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (null != body && body.contains("\"method\"") && body.contains("initialize")) {
            headers.set(SESSION_HEADER, UUID.randomUUID().toString());
        }
        return new ResponseEntity<>(response, headers, HttpStatus.OK);
    }

    /** 从 Cookie/Authorization 头/查询参数读取 JWT 令牌（与宿主 CommonUtils.getToken 同源逻辑） */
    private static String getToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (TOKEN_COOKIE_NAME.equals(cookie.getName())) {
                    String token = cookie.getValue();
                    if (token.startsWith(TOKEN_PREFIX)) {
                        token = token.substring(TOKEN_PREFIX.length());
                    }
                    return token;
                }
            }
        }
        String bearerToken = request.getHeader(AUTHORIZATION_HEADER);
        if (!isBlank(bearerToken)) {
            if (bearerToken.startsWith(TOKEN_PREFIX)) {
                return bearerToken.substring(TOKEN_PREFIX.length());
            }
            return bearerToken;
        }
        String jwt = request.getParameter(ACCESS_TOKEN);
        if (!isBlank(jwt)) {
            return jwt;
        }
        return null;
    }

    private static boolean isBlank(String value) {
        return null == value || value.trim().isEmpty();
    }

    private static ResponseEntity<String> json(HttpStatus status, String body) {
        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new ResponseEntity<>(body, headers, status);
    }
}

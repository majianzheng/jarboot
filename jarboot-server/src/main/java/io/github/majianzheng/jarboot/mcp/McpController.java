package io.github.majianzheng.jarboot.mcp;

import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.service.ServerRuntimeService;
import io.github.majianzheng.jarboot.utils.CommonUtils;
import org.apache.commons.io.IOUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * MCP HTTP 端点：挂在 jarboot 主服务既有端口上，不另开端口。
 * <p>
 * 协议为 JSON-RPC 2.0（Streamable HTTP 的单条请求/应答形态）：
 * 客户端 POST 一条 JSON 消息，服务端返回一条 JSON 应答；通知类消息返回 202。
 * 鉴权复用主服务的 JWT 机制（{@code Authorization: Bearer <jwt>}）。
 * 工具实现全部复用服务端自身能力，不依赖 jarboot-client。
 *
 * @author majianzheng
 */
@RestController
@RequestMapping("/mcp")
public class McpController {
    private static final String SESSION_HEADER = "Mcp-Session-Id";

    @Resource
    private JarbootTools jarbootTools;

    @Resource
    private ServerRuntimeService serverRuntimeService;

    /**
     * 处理一条 MCP JSON-RPC 请求。
     *
     * @param request HTTP 请求（请求体为一行 JSON）
     * @return JSON-RPC 应答，或通知的 202
     * @throws IOException 读取请求体失败
     */
    @PostMapping
    public ResponseEntity<String> handle(HttpServletRequest request) throws IOException {
        final String token = CommonUtils.getToken(request);
        if (StringUtils.isBlank(token)) {
            return json(HttpStatus.UNAUTHORIZED,
                    "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32001,\"message\":\"Unauthorized\"}}");
        }
        final String body = IOUtils.toString(request.getInputStream(), StandardCharsets.UTF_8);
        final ServerRuntimeInfo runtimeInfo = serverRuntimeService.getServerRuntimeInfo();
        final String version = null == runtimeInfo ? null : runtimeInfo.getVersion();
        final String response = new JarbootMcpServer(jarbootTools.buildTools(), version).dispatch(body);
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

    private static ResponseEntity<String> json(HttpStatus status, String body) {
        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new ResponseEntity<>(body, headers, status);
    }
}

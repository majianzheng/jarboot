package io.github.majianzheng.jarboot.security;

import io.github.majianzheng.jarboot.common.utils.HttpUtils;
import io.github.majianzheng.jarboot.common.utils.HttpResponseUtils;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 跨站请求防护
 * <p>
 * 项目基于Cookie维持登录态（jt_token）且为前后端分离的单页应用，Spring Security 的 CSRF 已关闭
 * （{@link JarbootAuthConfig#filterChain}）。为弥补CSRF防护缺失，这里对会修改状态的请求
 * （非 GET/HEAD/OPTIONS/TRACE）校验 Origin 头：若请求携带 Origin，则其协议与主机必须与当前请求的
 * 协议与主机（兼容反向代理的 X-Forwarded-Proto / X-Forwarded-Host）一致，否则返回403。
 * </p>
 * <ul>
 *     <li>浏览器发起的跨站请求会携带 Origin，因此可以被拦截；同源的前端（ui2、移动端、插件页面）不受影响。</li>
 *     <li>不携带 Origin 的请求（CLI、MCP、SDK 等非浏览器客户端）直接放行。</li>
 *     <li>配合登录态Cookie的 SameSite=Lax，共同降低CSRF风险。</li>
 * </ul>
 * 注意：若通过反向代理访问且代理改写了 Host 头，需正确传递 X-Forwarded-Host / X-Forwarded-Proto。
 * @author majianzheng
 */
@Slf4j
@Component
// 排在 Spring Security 过滤链（{@link SecurityProperties#DEFAULT_FILTER_ORDER}）之前，
// 使安全配置中忽略（ignoring）的登录接口、公开接口同样受到保护
@Order(SecurityProperties.DEFAULT_FILTER_ORDER - 20)
public class OriginCsrfFilter extends OncePerRequestFilter {
    private static final Set<String> SAFE_METHODS = new HashSet<>(Arrays.asList("GET", "HEAD", "OPTIONS", "TRACE"));
    private static final String FORWARDED_PROTO_HEADER = "X-Forwarded-Proto";
    private static final String FORWARDED_HOST_HEADER = "X-Forwarded-Host";
    private static final int HTTP_DEFAULT_PORT = 80;
    private static final int HTTPS_DEFAULT_PORT = 443;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SAFE_METHODS.contains(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        // 非浏览器客户端不带Origin，放行
        if (StringUtils.isBlank(origin)) {
            chain.doFilter(request, response);
            return;
        }
        if (isSameOrigin(origin, request)) {
            chain.doFilter(request, response);
            return;
        }
        log.warn("Cross-site request rejected! origin: {}, host: {}, uri: {}", origin,
                request.getHeader(HttpHeaders.HOST), request.getRequestURI());
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(HttpUtils.CONTENT_TYPE_JSON);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(JsonUtils.toJsonString(HttpResponseUtils.setResponseVo(null,
                HttpServletResponse.SC_FORBIDDEN, "跨站请求被拒绝！")));
    }

    /**
     * 判断Origin与当前请求（协议 + 主机 + 端口）是否同源
     * @param origin 请求头Origin
     * @param request 当前请求
     * @return 是否同源
     */
    static boolean isSameOrigin(String origin, HttpServletRequest request) {
        final URI uri;
        try {
            uri = new URI(origin.trim());
        } catch (URISyntaxException e) {
            return false;
        }
        final String scheme = uri.getScheme();
        final String host = uri.getHost();
        // 形如 "null" 的Origin，或格式不合法的Origin，一律视为不同源
        if (StringUtils.isBlank(scheme) || StringUtils.isBlank(host)) {
            return false;
        }
        String requestScheme = firstHeaderValue(request.getHeader(FORWARDED_PROTO_HEADER));
        if (StringUtils.isBlank(requestScheme)) {
            requestScheme = request.getScheme();
        }
        String requestHost = firstHeaderValue(request.getHeader(FORWARDED_HOST_HEADER));
        if (StringUtils.isBlank(requestHost)) {
            requestHost = request.getHeader(HttpHeaders.HOST);
        }
        if (StringUtils.isBlank(requestHost)) {
            // 无Host头时回退到服务端解析出的主机与端口
            requestHost = request.getServerName() + ":" + request.getServerPort();
        }
        return scheme.equalsIgnoreCase(requestScheme) && isSameHostAndPort(host, uri.getPort(), requestHost, requestScheme);
    }

    /**
     * 比较主机与端口（Origin未指定端口时取协议默认端口；host头形如 host 或 host:port，IPv6形如 [::1]:port）
     */
    private static boolean isSameHostAndPort(String originHost, int originPort, String requestHostHeader, String scheme) {
        String requestHost = requestHostHeader.trim().toLowerCase();
        int requestPort = -1;
        if (requestHost.startsWith("[")) {
            // IPv6
            int end = requestHost.indexOf(']');
            if (end < 0) {
                return false;
            }
            String portStr = requestHost.substring(end + 1);
            requestPort = parsePort(portStr.startsWith(":") ? portStr.substring(1) : portStr);
            requestHost = requestHost.substring(0, end + 1);
        } else if (requestHost.contains(":")) {
            int idx = requestHost.lastIndexOf(':');
            requestPort = parsePort(requestHost.substring(idx + 1));
            requestHost = requestHost.substring(0, idx);
        }
        if (!originHost.equalsIgnoreCase(requestHost)) {
            return false;
        }
        int defaultPort = "https".equalsIgnoreCase(scheme) ? HTTPS_DEFAULT_PORT : HTTP_DEFAULT_PORT;
        return (originPort < 0 ? defaultPort : originPort) == (requestPort < 0 ? defaultPort : requestPort);
    }

    private static int parsePort(String portStr) {
        if (StringUtils.isBlank(portStr)) {
            return -1;
        }
        try {
            return Integer.parseInt(portStr.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String firstHeaderValue(String headerValue) {
        if (StringUtils.isBlank(headerValue)) {
            return null;
        }
        return headerValue.split(",")[0].trim();
    }
}

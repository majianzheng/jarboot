package io.github.majianzheng.jarboot.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.http.HttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OriginCsrfFilter 单元测试：非安全方法请求的 Origin 同源校验
 */
class OriginCsrfFilterTest {
    private static final String SELF_ORIGIN = "http://localhost:9899";

    private final OriginCsrfFilter filter = new OriginCsrfFilter();

    private MockHttpServletResponse doFilter(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }

    private MockHttpServletRequest request(String method, String origin) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/jarboot/service/kill");
        request.addHeader("Host", "localhost:9899");
        if (null != origin) {
            request.addHeader("Origin", origin);
        }
        return request;
    }

    @Test
    void sameOriginPostIsAllowed() throws Exception {
        assertEquals(HttpServletResponse.SC_OK, doFilter(request("POST", SELF_ORIGIN)).getStatus());
        assertEquals(HttpServletResponse.SC_OK, doFilter(request("DELETE", SELF_ORIGIN)).getStatus());
    }

    @Test
    void crossOriginPostIsRejected() throws Exception {
        MockHttpServletResponse response = doFilter(request("POST", "http://evil.example.com"));
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(HttpUtilsContentType.JSON, response.getContentType());
        assertTrue(response.getContentAsString().contains("403"));
    }

    @Test
    void crossOriginByPortOrSchemeIsRejected() throws Exception {
        // 仅端口不同
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(request("POST", "http://localhost:9898")).getStatus());
        // 仅协议不同（https页面向http同主机发请求）
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(request("POST", "https://localhost:9899")).getStatus());
        // 空Origin（如沙箱iframe）
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(request("POST", "null")).getStatus());
        // 非法Origin
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(request("POST", "not a url")).getStatus());
    }

    @Test
    void requestWithoutOriginIsAllowed() throws Exception {
        // CLI / MCP / SDK 等非浏览器客户端不携带Origin
        assertEquals(HttpServletResponse.SC_OK, doFilter(request("POST", null)).getStatus());
        assertEquals(HttpServletResponse.SC_OK, doFilter(request("PUT", "")).getStatus());
    }

    @Test
    void safeMethodsAreAllowed() throws Exception {
        for (String method : new String[]{"GET", "HEAD", "OPTIONS", "TRACE"}) {
            assertEquals(HttpServletResponse.SC_OK, doFilter(request(method, "http://evil.example.com")).getStatus(), method);
        }
    }

    @Test
    void defaultPortsAreNormalized() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x");
        request.addHeader("Host", "api.example.com");
        request.setScheme("https");
        request.setSecure(true);
        request.addHeader("Origin", "https://api.example.com:443");
        assertEquals(HttpServletResponse.SC_OK, doFilter(request).getStatus());

        MockHttpServletRequest http = new MockHttpServletRequest("POST", "/x");
        http.addHeader("Host", "www.example.com:80");
        http.addHeader("Origin", "http://www.example.com");
        assertEquals(HttpServletResponse.SC_OK, doFilter(http).getStatus());
    }

    @Test
    void forwardedHeadersAreRespected() throws Exception {
        // 反向代理以https对外提供服务，后端为http，Host被改写为后端地址
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/jarboot/auth/login");
        request.addHeader("Host", "10.0.0.5:9899");
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("X-Forwarded-Host", "jarboot.example.com");
        request.addHeader("Origin", "https://jarboot.example.com");
        assertEquals(HttpServletResponse.SC_OK, doFilter(request).getStatus());

        // 多级代理：取第一个值
        MockHttpServletRequest multi = new MockHttpServletRequest("POST", "/x");
        multi.addHeader("Host", "10.0.0.5:9899");
        multi.addHeader("X-Forwarded-Proto", "https, http");
        multi.addHeader("X-Forwarded-Host", "jarboot.example.com, 10.0.0.6");
        multi.addHeader("Origin", "https://jarboot.example.com");
        assertEquals(HttpServletResponse.SC_OK, doFilter(multi).getStatus());

        // 代理头与Origin主机不一致
        MockHttpServletRequest mismatch = new MockHttpServletRequest("POST", "/x");
        mismatch.addHeader("Host", "10.0.0.5:9899");
        mismatch.addHeader("X-Forwarded-Proto", "https");
        mismatch.addHeader("X-Forwarded-Host", "jarboot.example.com");
        mismatch.addHeader("Origin", "https://evil.example.com");
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(mismatch).getStatus());
    }

    @Test
    void isSameOriginUnit() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x");
        request.addHeader("Host", "127.0.0.1:9899");
        assertTrue(OriginCsrfFilter.isSameOrigin("http://127.0.0.1:9899", request));
        assertTrue(OriginCsrfFilter.isSameOrigin("http://127.0.0.1:9899/", request));
        assertFalse(OriginCsrfFilter.isSameOrigin("http://127.0.0.1:9898", request));
        assertFalse(OriginCsrfFilter.isSameOrigin("http://127.0.0.2:9899", request));

        // 未携带Host头时回退到 serverName
        MockHttpServletRequest noHost = new MockHttpServletRequest("POST", "/x");
        noHost.setServerName("localhost");
        noHost.setServerPort(9899);
        assertTrue(OriginCsrfFilter.isSameOrigin("http://localhost:9899", noHost));
    }

    @Test
    void ipv6AndCaseInsensitiveHostsAreHandled() throws Exception {
        MockHttpServletRequest v6 = new MockHttpServletRequest("POST", "/x");
        v6.addHeader("Host", "[::1]:9899");
        assertTrue(OriginCsrfFilter.isSameOrigin("http://[::1]:9899", v6));
        assertFalse(OriginCsrfFilter.isSameOrigin("http://[::1]:9898", v6));
        assertFalse(OriginCsrfFilter.isSameOrigin("http://[::2]:9899", v6));
        // 未加方括号的 IPv6 不是合法的 Origin host
        assertFalse(OriginCsrfFilter.isSameOrigin("http://::1:9899", v6));
        v6.addHeader("Origin", "http://[::1]:9899");
        assertEquals(HttpServletResponse.SC_OK, doFilter(v6).getStatus());
        v6 = new MockHttpServletRequest("POST", "/x");
        v6.addHeader("Host", "[::1]:9899");
        v6.addHeader("Origin", "http://[::1]:9898");
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(v6).getStatus());

        // 主机名、协议不区分大小写
        assertTrue(OriginCsrfFilter.isSameOrigin("HTTP://LOCALHOST:9899", request("POST", null)));
        assertTrue(OriginCsrfFilter.isSameOrigin(" http://localhost:9899 ", request("POST", null)));
        MockHttpServletRequest upper = new MockHttpServletRequest("POST", "/x");
        upper.addHeader("Host", "LOCALHOST:9899");
        upper.addHeader("Origin", "http://LocalHost:9899");
        assertEquals(HttpServletResponse.SC_OK, doFilter(upper).getStatus());
    }

    @Test
    void originWithPathIsAllowedAndPatchIsProtected() throws Exception {
        // 浏览器发送的 Origin 不含路径，但按规范解析时忽略多余部分不影响同源判断
        assertEquals(HttpServletResponse.SC_OK, doFilter(request("POST", "http://localhost:9899/jarboot/index.html")).getStatus());
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(request("PATCH", "http://evil.example.com")).getStatus());
        assertEquals(HttpServletResponse.SC_OK, doFilter(request("PATCH", SELF_ORIGIN)).getStatus());
        // 带用户信息的 Origin 与跨域等价
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(request("POST", "http://localhost:9899@evil.example.com")).getStatus());
    }

    @Test
    void forwardedProtoMustMatchOriginScheme() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x");
        request.addHeader("Host", "localhost:9899");
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("Origin", "http://localhost:9899");
        assertEquals(HttpServletResponse.SC_FORBIDDEN, doFilter(request).getStatus());

        MockHttpServletRequest upper = new MockHttpServletRequest("POST", "/x");
        upper.addHeader("Host", "localhost:9899");
        upper.addHeader("X-Forwarded-Proto", "HTTPS");
        upper.addHeader("Origin", "https://localhost:9899");
        assertEquals(HttpServletResponse.SC_OK, doFilter(upper).getStatus());

        // 仅转发主机不同、协议相同时放行
        MockHttpServletRequest hostOnly = new MockHttpServletRequest("POST", "/x");
        hostOnly.addHeader("Host", "localhost:9899");
        hostOnly.addHeader("X-Forwarded-Host", "jarboot.example.com");
        hostOnly.addHeader("Origin", "http://jarboot.example.com");
        assertEquals(HttpServletResponse.SC_OK, doFilter(hostOnly).getStatus());
    }

    /** 简单持有常量，避免直接依赖HttpUtils类初始化（会创建HttpClient） */
    private static final class HttpUtilsContentType {
        static final String JSON = "application/json;charset=UTF-8";
    }
}

package io.github.majianzheng.jarboot.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 控制台入口分发：移动设备自动跳转移动版，手动偏好优先于 UA。
 *
 * @author majianzheng
 */
class UiEntryFilterTest {
    private static final String IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1";
    private static final String IPAD = "Mozilla/5.0 (iPad; CPU OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1";
    private static final String ANDROID_PHONE = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36";
    private static final String ANDROID_TABLET = "Mozilla/5.0 (Linux; Android 13; SM-X710) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36";
    private static final String HARMONY_PHONE = "Mozilla/5.0 (Phone; OpenHarmony 5.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/114.0.0.0 Safari/537.36 ArkWeb/4.1.6.1 Mobile";
    private static final String WINDOWS_PC = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36";
    private static final String MAC = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15";

    private final UiEntryFilter filter = new UiEntryFilter();

    @Test
    void userAgentClassification() {
        assertEquals(DeviceDetector.PHONE, DeviceDetector.detect(IPHONE));
        assertEquals(DeviceDetector.PHONE, DeviceDetector.detect(ANDROID_PHONE));
        assertEquals(DeviceDetector.PHONE, DeviceDetector.detect(HARMONY_PHONE));
        assertEquals(DeviceDetector.TABLET, DeviceDetector.detect(IPAD));
        assertEquals(DeviceDetector.TABLET, DeviceDetector.detect(ANDROID_TABLET));
        assertEquals(DeviceDetector.PC, DeviceDetector.detect(WINDOWS_PC));
        // iPadOS 13+ Safari 伪装成 Macintosh：服务端只能按电脑版，由前端二次修正
        assertEquals(DeviceDetector.PC, DeviceDetector.detect(MAC));
        assertEquals(DeviceDetector.PC, DeviceDetector.detect(null));
        assertEquals(DeviceDetector.PC, DeviceDetector.detect("  "));
    }

    @Test
    void mobileDeviceIsRedirectedToMobileEntry() throws Exception {
        for (String path : new String[]{"/jarboot", "/jarboot/", "/jarboot/index.html"}) {
            final MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
            request.setRequestURI(path);
            request.addHeader("User-Agent", ANDROID_PHONE);
            final MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertEquals(302, response.getStatus(), path);
            assertEquals("/jarboot/m/", response.getRedirectedUrl(), path);
            assertEquals("no-store", response.getHeader("Cache-Control"));
        }
    }

    @Test
    void pcPassesThroughToStaticHandler() throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/jarboot/index.html");
        request.setRequestURI("/jarboot/index.html");
        request.addHeader("User-Agent", WINDOWS_PC);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertEquals(200, response.getStatus());
        assertNull(response.getRedirectedUrl());
    }

    @Test
    void mobileDirectoryEntryForwardsToIndexHtml() throws Exception {
        for (String path : new String[]{"/jarboot/m", "/jarboot/m/"}) {
            final MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
            request.setRequestURI(path);
            request.addHeader("User-Agent", ANDROID_TABLET);
            final MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertEquals("/jarboot/m/index.html", response.getForwardedUrl(), path);
            assertEquals("no-cache", response.getHeader("Cache-Control"));
        }
    }

    @Test
    void pcBareEntryFallsBackToPcIndex() throws Exception {
        for (String path : new String[]{"/jarboot", "/jarboot/"}) {
            final MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
            request.setRequestURI(path);
            request.addHeader("User-Agent", WINDOWS_PC);
            final MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertEquals(302, response.getStatus(), path);
            assertEquals("/jarboot/index.html", response.getRedirectedUrl(), path);
        }
    }

    @Test
    void nonEntryPathsAndMethodsAreNotTouched() throws Exception {
        // 移动版自己的资源、接口、POST 都直接放行
        for (String path : new String[]{"/jarboot/m/index.html", "/jarboot/assets/index-abc.js", "/api/jarboot/services/groups"}) {
            final MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
            request.setRequestURI(path);
            request.addHeader("User-Agent", IPAD);
            final MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertNull(response.getRedirectedUrl(), path);
        }
        final MockHttpServletRequest post = new MockHttpServletRequest("POST", "/jarboot/index.html");
        post.setRequestURI("/jarboot/index.html");
        post.addHeader("User-Agent", IPAD);
        final MockHttpServletResponse r = new MockHttpServletResponse();
        filter.doFilter(post, r, new MockFilterChain());
        assertNull(r.getRedirectedUrl());
    }

    @Test
    void contextPathIsStripped() {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/jb/jarboot/index.html");
        request.setContextPath("/jb");
        assertEquals("/jarboot/index.html", UiEntryFilter.pathOf(request));
    }
}

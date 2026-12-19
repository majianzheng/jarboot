package io.github.majianzheng.jarboot.common.utils;

import io.github.majianzheng.jarboot.common.JarbootException;
import org.junit.Assert;
import org.junit.Test;

/**
 * HttpUtils.validateUrl：SSRF 入口校验的边界（协议、userinfo、控制字符、IPv6、IDN、大小写、空白、坏端口）。
 */
public class HttpUtilsValidateUrlTest {

    private static void assertRejectedAny(String url) {
        try {
            HttpUtils.validateUrl(url);
            Assert.fail("should reject: " + url);
        } catch (JarbootException expected) {
            // ok
        }
    }

    private static void assertAccepted(String url) {
        Assert.assertEquals("should accept: " + url, url, HttpUtils.validateUrl(url));
    }

    private static void assertRejected(String url, String reasonPart) {
        try {
            HttpUtils.validateUrl(url);
            Assert.fail("should reject: " + url);
        } catch (JarbootException expected) {
            String reason = String.valueOf(expected.getMessage());
            Assert.assertTrue("reason of [" + url + "] should contain [" + reasonPart + "] but was: " + reason,
                    reason.contains(reasonPart));
        }
    }

    @Test
    public void acceptsWellFormedHttpAndHttpsUrls() {
        assertAccepted("http://example.com");
        assertAccepted("https://example.com:8443/api/path?x=1&y=2#frag");
        assertAccepted("HTTP://EXAMPLE.COM/Path");
        assertAccepted("http://127.0.0.1:9899");
        assertAccepted("http://[::1]:9899/");
        assertAccepted("http://[2001:db8::1]/");
        assertAccepted("http://example.com:65535/");
        // 请求 URL 的 path/query 中允许 unicode 与空格
        assertAccepted("https://example.com/路径?q=中文");
    }

    @Test
    public void trimsButRejectsControlCharactersBeforeTrim() {
        Assert.assertEquals("http://example.com/", HttpUtils.validateUrl("  http://example.com/  "));
        // 首尾的制表符属于控制字符，在 trim 之前即被拒绝
        assertRejected(" http://example.com/\t", "control character");
        assertRejected(" http://example.com/\r\nHost: evil", "control character");
        assertRejected("http://exa\tmple.com/", "control character");
        assertRejected("http://example.com/\u0000", "control character");
        assertRejected("http://example.com/\u007f", "control character");
    }

    @Test
    public void rejectsBlankBadPortAndMalformed() {
        assertRejected(null, "empty");
        assertRejected("", "empty");
        assertRejected("   ", "empty");
        assertRejectedAny("http://");
        assertRejected("http:///path", "host is empty");
        // 坏端口使 authority 退化为 registry-based，host 取不到
        assertRejected("http://host:notaport/", "host is empty");
        assertRejected("http://host:99999/", "port is out of range");
        assertRejected("http://exa mple.com/", "syntax error");
        assertRejected("https://evil.com\\@example.com/", "syntax error");
        assertRejected("http://[::1/", "syntax error");
        // 非 ASCII（IDN）主机 URI.getHost() 为 null，需要调用方先转 punycode
        assertRejected("http://例子.测试/", "host is empty");
    }

    @Test
    public void rejectsNonHttpSchemesAndUserInfo() {
        for (String bad : new String[]{"example.com", "//example.com/x", "ftp://example.com/", "file:///etc/passwd",
                "javascript:alert(1)", "gopher://example.com/", "ws://example.com", "jar:file:///x.jar!/", "httpx://example.com"}) {
            assertRejected(bad, "only http/https");
        }
        assertRejected("http://user:pw@example.com/", "userinfo");
        assertRejected("http://user@example.com/", "userinfo");
        // 看似 host 实为 userinfo，真实 host 是 evil.com
        assertRejected("http://example.com@evil.com/", "userinfo");
    }
}

package io.github.majianzheng.jarboot.common.utils;

import io.github.majianzheng.jarboot.common.JarbootException;
import org.junit.Assert;
import org.junit.Test;

/**
 * HttpUtils 地址校验单元测试
 */
public class HttpUtilsTest {
    @Test
    public void testValidUrl() {
        Assert.assertEquals("https://github.com/majianzheng/jarboot/releases", HttpUtils.validateUrl("https://github.com/majianzheng/jarboot/releases"));
        // 内网地址是允许的（管理员可配置内网镜像）
        Assert.assertEquals("http://192.168.1.10:9899/api", HttpUtils.validateUrl("http://192.168.1.10:9899/api"));
        Assert.assertEquals("http://localhost:9899/jarboot", HttpUtils.validateUrl("http://localhost:9899/jarboot"));
        Assert.assertEquals("http://[::1]:9899/x", HttpUtils.validateUrl("http://[::1]:9899/x"));
        // 首尾空白被去除
        Assert.assertEquals("http://a.b/c", HttpUtils.validateUrl("  http://a.b/c "));
        // 大小写协议
        Assert.assertEquals("HTTP://a.b/c", HttpUtils.validateUrl("HTTP://a.b/c"));
    }

    @Test
    public void testInvalidUrl() {
        String[] invalid = {
                null,
                "",
                "   ",
                "file:///etc/passwd",
                "ftp://a.b/c",
                "gopher://a.b/",
                "javascript:alert(1)",
                "http://",
                "http:///path",
                "//a.b/path",
                "/relative/path",
                "http://user:pw@a.b/c",
                "http://user@a.b/c",
                "http://a.b/c\r\nX-Injected: 1",
                "http://a.b/\n",
                "http://a b/c",
                "http://a.b/c\u0000",
        };
        for (String url : invalid) {
            try {
                HttpUtils.validateUrl(url);
                Assert.fail("should be rejected: " + url);
            } catch (JarbootException e) {
                // expected
            }
        }
    }
}

package io.github.majianzheng.jarboot.plugin.ai.tools;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 网页抓取的地址安全限制（SSRF 防护）。
 * 模型可能被网页内容诱导去请求宿主自身或内网接口，这些地址必须在发起连接前拒绝。
 *
 * @author majianzheng
 */
class WebFetchToolTest {

    private static String extract(String html) throws Exception {
        Method m = WebFetchTool.class.getDeclaredMethod("extract", String.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(null, html, "http://example.com/x");
    }

    @Test
    void extractKeepsTitleAndParagraphsAndDropsScripts() throws Exception {
        String html = "<html><head><title>Hello &amp; Welcome</title><style>p{}</style></head><body>"
                + "<p>first</p><script>var x = 1;</script><p>second</p></body></html>";
        String out = extract(html);
        // 标题不做实体解码，与原实现一致
        assertTrue(out.contains("标题：Hello &amp; Welcome\n"), out);
        assertFalse(out.contains("var x"), out);
        assertTrue(out.contains("first\nsecond"), out);
    }

    @Test
    void extractStaysLinearOnUnclosedTags() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 400_000; i++) {
            sb.append("<script");
        }
        sb.append("<title>t");
        long start = System.nanoTime();
        String out = extract(sb.toString());
        long ms = (System.nanoTime() - start) / 1_000_000;
        assertTrue(ms < 2000, "took " + ms + " ms");
        // 没有闭合标签：内容原样保留（随后被长度截断），标题取不到闭合也算空
        assertTrue(out.length() <= 24000 + 64, "length=" + out.length());
    }

    @Test
    void extractHandlesOrphanLessThanSigns() throws Exception {
        String out = extract("a <<<< b <b>bold</b> c");
        // 与原正则 <[^>]+> 的行为一致：<<<< b <b 整体被当成一个标签
        assertEquals("地址：http://example.com/x\n\na bold c", out);
    }

    @Test
    void blocksLoopbackAndLinkLocalAddresses() {
        assertTrue(WebFetchTool.isBlockedHost("127.0.0.1"));
        assertTrue(WebFetchTool.isBlockedHost("127.8.8.8"));
        assertTrue(WebFetchTool.isBlockedHost("0.0.0.0"));
        assertTrue(WebFetchTool.isBlockedHost("::1"));
        assertTrue(WebFetchTool.isBlockedHost("169.254.169.254"));
    }

    @Test
    void blocksPrivateNetworkRanges() {
        assertTrue(WebFetchTool.isBlockedHost("10.0.0.5"));
        assertTrue(WebFetchTool.isBlockedHost("172.16.3.9"));
        assertTrue(WebFetchTool.isBlockedHost("172.31.255.1"));
        assertTrue(WebFetchTool.isBlockedHost("192.168.1.1"));
        assertTrue(WebFetchTool.isBlockedHost("fe80::1"));
        assertTrue(WebFetchTool.isBlockedHost("fd00::1"));
    }

    @Test
    void blocksLocalhostNamesWithoutRelyingOnDns() {
        // 这些按名字直接判定，不依赖当前机器的解析结果
        assertTrue(WebFetchTool.isBlockedHost("localhost"));
        assertTrue(WebFetchTool.isBlockedHost("LOCALHOST"));
        assertTrue(WebFetchTool.isBlockedHost("api.localhost"));
        assertTrue(WebFetchTool.isBlockedHost("printer.local"));
        assertTrue(WebFetchTool.isBlockedHost("db.internal"));
    }

    @Test
    void allowsPublicAddresses() {
        assertFalse(WebFetchTool.isBlockedHost("8.8.8.8"));
        assertFalse(WebFetchTool.isBlockedHost("1.1.1.1"));
        assertFalse(WebFetchTool.isBlockedHost("114.114.114.114"));
        assertFalse(WebFetchTool.isBlockedHost("2606:4700:4700::1111"));
    }

    @Test
    void publicRangeBoundariesAreNotOverBlocked() {
        // 172.15/172.32 不在私有段 172.16~172.31 内
        assertFalse(WebFetchTool.isBlockedHost("172.15.255.255"));
        assertFalse(WebFetchTool.isBlockedHost("172.32.0.1"));
    }

    @Test
    void rejectsNonHttpSchemesBeforeConnecting() {
        assertThrows(IllegalArgumentException.class, () -> WebFetchTool.fetch("file:///C:/Windows/win.ini"));
        assertThrows(IllegalArgumentException.class, () -> WebFetchTool.fetch("ftp://example.com/a.txt"));
        assertThrows(IllegalArgumentException.class, () -> WebFetchTool.fetch("jar:file:///x.jar!/a.class"));
        assertThrows(IllegalArgumentException.class, () -> WebFetchTool.fetch("   "));
    }

    @Test
    void rejectsLoopbackUrlBeforeConnecting() {
        // 宿主自身的接口：绝不能被抓取
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> WebFetchTool.fetch("http://127.0.0.1:9899/api/jarboot/plugin-ai/config"));
        assertTrue(e.getMessage().contains("内网") || e.getMessage().contains("本机"), e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> WebFetchTool.fetch("http://localhost:9899/ai-chat-plugin/index.html"));
    }
}

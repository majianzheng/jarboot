package io.github.majianzheng.jarboot.plugin.ai.tools;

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

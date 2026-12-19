package io.github.majianzheng.jarboot.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 插件页面缓存拦截器的路径解析。
 * 回归：插件页面按固定地址加载且无 Cache-Control，浏览器会缓存旧版 JS，插件升级后界面仍是旧的。
 *
 * @author majianzheng
 */
class JarBootConfigTest {

    @Test
    void firstSegmentOfPluginAssetPath() {
        assertEquals("ai-chat-plugin", JarBootConfig.firstPathSegment("/ai-chat-plugin/assets/app.js", ""));
        assertEquals("mcp-plugin", JarBootConfig.firstPathSegment("/mcp-plugin/index.html", null));
        assertEquals("demo", JarBootConfig.firstPathSegment("/demo", ""));
    }

    @Test
    void contextPathIsStrippedBeforeResolving() {
        assertEquals("ai-chat-plugin", JarBootConfig.firstPathSegment("/jarboot/ai-chat-plugin/index.html", "/jarboot"));
        // contextPath 为空前缀时不能误把路径截掉
        assertEquals("ai-chat-plugin", JarBootConfig.firstPathSegment("/ai-chat-plugin/index.html", ""));
    }

    @Test
    void rootAndEmptyPathsHaveNoSegment() {
        assertNull(JarBootConfig.firstPathSegment("/", ""));
        assertNull(JarBootConfig.firstPathSegment("", ""));
        assertNull(JarBootConfig.firstPathSegment(null, ""));
        assertNull(JarBootConfig.firstPathSegment("///", ""));
    }

    @Test
    void onlyFirstSegmentIsTaken() {
        // fe/jarboot 下的主界面资源：首段是 jarboot（非插件目录），不会被加 no-cache
        assertEquals("jarboot", JarBootConfig.firstPathSegment("/jarboot/assets/index-abc.js", ""));
        assertEquals("api", JarBootConfig.firstPathSegment("/api/jarboot/plugin-ai/config", ""));
    }
}

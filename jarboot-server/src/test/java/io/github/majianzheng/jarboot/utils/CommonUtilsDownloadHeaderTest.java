package io.github.majianzheng.jarboot.utils;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 下载响应头净化测试（防止响应拆分）
 */
class CommonUtilsDownloadHeaderTest {
    @Test
    void normalFilenameIsKept() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        CommonUtils.setDownloadHeader(response, "demo-service-1.0.0.zip");
        assertEquals("attachment; filename=\"demo-service-1.0.0.zip\"", response.getHeader("Content-Disposition"));
        assertEquals("application/octet-stream", response.getContentType());
    }

    @Test
    void crlfIsStrippedFromFilename() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        CommonUtils.setDownloadHeader(response, "svc.zip\r\nSet-Cookie: jt_token=evil");
        String header = response.getHeader("Content-Disposition");
        assertFalse(header.contains("\r"));
        assertFalse(header.contains("\n"));
        assertEquals("attachment; filename=\"svc.zipSet-Cookie: jt_token=evil\"", header);
    }

    @Test
    void quotesAndBackslashesAreReplaced() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        CommonUtils.setDownloadHeader(response, "a\"b\\c.zip");
        assertEquals("attachment; filename=\"a_b_c.zip\"", response.getHeader("Content-Disposition"));
        assertEquals("", CommonUtils.sanitizeFilename("\r\n"));
        assertEquals("ab", CommonUtils.sanitizeFilename("a\u0001b"));
    }

    @Test
    void unicodeAndSpaceFilenameIsQuotedSafely() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        CommonUtils.setDownloadHeader(response, "中文 服务 (1).zip");
        String header = response.getHeader("Content-Disposition");
        assertTrue(header.startsWith("attachment; filename=\""));
        assertTrue(header.endsWith(".zip\""));
        assertFalse(header.contains("\r"));
        assertFalse(header.contains("\n"));
        // 文件名按 gb2312 字节写入响应头（与既有行为一致），中文不被替换成下划线
        assertEquals("中文 服务 (1).zip", CommonUtils.sanitizeFilename("中文 服务 (1).zip"));
        String expected = new String("中文 服务 (1).zip".getBytes(java.nio.charset.Charset.forName("gb2312")),
                java.nio.charset.StandardCharsets.ISO_8859_1);
        assertEquals("attachment; filename=\"" + expected + "\"", header);
    }

    @Test
    void controlCharactersAreRemovedButTabAndDelToo() {
        assertEquals("ab", CommonUtils.sanitizeFilename("a\tb"));
        assertEquals("ab", CommonUtils.sanitizeFilename("a\u007fb"));
        assertEquals("", CommonUtils.sanitizeFilename("\r\n\t\u0000"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        CommonUtils.setDownloadHeader(response, "a\tb\u007f\r\n.zip");
        assertEquals("attachment; filename=\"ab.zip\"", response.getHeader("Content-Disposition"));
    }

    @Test
    void emptyFilenameHasNoDisposition() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        CommonUtils.setDownloadHeader(response, null);
        assertEquals(null, response.getHeader("Content-Disposition"));
        assertEquals("application/octet-stream", response.getContentType());
    }
}

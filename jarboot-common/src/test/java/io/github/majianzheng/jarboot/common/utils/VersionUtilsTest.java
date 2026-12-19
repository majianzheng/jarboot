package io.github.majianzheng.jarboot.common.utils;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VersionUtilsTest {

    @Test
    public void testNormalizeVersion() {
        assertEquals("3.5.1", VersionUtils.normalizeVersion("v3.5.1"));
        assertEquals("3.5.1", VersionUtils.normalizeVersion(" V3.5.1 "));
        assertEquals("3.5.1-beta", VersionUtils.normalizeVersion("v3.5.1-beta"));
        assertEquals(null, VersionUtils.normalizeVersion(null));
        assertEquals("", VersionUtils.normalizeVersion(""));
    }

    @Test
    public void testCompareSemanticNumeric() {
        // 旧实现按字符串比较会把 3.10.0 排在 3.9.0 前面
        assertTrue(VersionUtils.compareSemantic("3.10.0", "3.9.0") > 0);
        assertTrue(VersionUtils.compareSemantic("v3.5.1", "3.4.0") > 0);
        assertTrue(VersionUtils.compareSemantic("3.4.0", "3.5.1") < 0);
        assertEquals(0, VersionUtils.compareSemantic("v3.4.0", "3.4.0"));
        // 缺失段按 0
        assertEquals(0, VersionUtils.compareSemantic("3.4", "3.4.0"));
        assertTrue(VersionUtils.compareSemantic("3.4.1", "3.4") > 0);
    }

    @Test
    public void testCompareSemanticPreRelease() {
        assertTrue(VersionUtils.compareSemantic("3.4.0", "3.4.0-beta") > 0);
        assertTrue(VersionUtils.compareSemantic("3.4.0-alpha", "3.4.0-beta") < 0);
        assertTrue(VersionUtils.compareSemantic("3.4.0-rc1", "3.4.0-beta2") > 0);
        assertTrue(VersionUtils.compareSemantic("3.4.0-rc2", "3.4.0-rc1") > 0);
        assertEquals(0, VersionUtils.compareSemantic("v3.4.0-RC1", "3.4.0-rc1"));
        // 预发布版仍然小于更高的正式版
        assertTrue(VersionUtils.compareSemantic("3.4.1-beta", "3.4.0") > 0);
    }

    @Test
    public void testCompareSemanticNullAndEmpty() {
        assertTrue(VersionUtils.compareSemantic("1.0.0", null) > 0);
        assertTrue(VersionUtils.compareSemantic(null, "1.0.0") < 0);
        assertEquals(0, VersionUtils.compareSemantic(null, null));
        assertEquals(0, VersionUtils.compareSemantic("", ""));
    }
}

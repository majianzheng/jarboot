package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.dao.PluginMetaDao;
import io.github.majianzheng.jarboot.entity.PluginMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 插件文件名、插件安装路径与插件页面资源路径的守卫。
 */
class PluginsServiceGuardTest {
    private GuardTestEnv env;
    private PluginsServiceImpl service;
    private PluginMetaDao dao;

    @BeforeEach
    void setUp() throws Exception {
        env = GuardTestEnv.create();
        service = new PluginsServiceImpl();
        dao = Mockito.mock(PluginMetaDao.class);
        java.lang.reflect.Field f = PluginsServiceImpl.class.getDeclaredField("pluginMetaDao");
        f.setAccessible(true);
        f.set(service, dao);
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    private Object call(String method, Class<?>[] types, Object... args) throws Exception {
        Method m = PluginsServiceImpl.class.getDeclaredMethod(method, types);
        m.setAccessible(true);
        try {
            return m.invoke(service, args);
        } catch (InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }

    private String validateFileName(String name) throws Exception {
        return (String) call("validateFileName", new Class<?>[]{String.class}, name);
    }

    private boolean isSafeResource(String name) throws Exception {
        return (Boolean) call("isSafeResource", new Class<?>[]{String.class}, name);
    }

    private static PluginMeta page(String feDir) {
        PluginMeta meta = new PluginMeta();
        meta.setType("server");
        meta.setFileName("demo.jar");
        meta.setName("demo");
        meta.setHasPage(true);
        meta.setFeDir(feDir);
        return meta;
    }

    @Test
    void validateFileNameAcceptsOnlyPlainJarNames() throws Exception {
        assertEquals("demo.jar", validateFileName(" demo.jar "));
        assertEquals("my_plugin-1.0.jar", validateFileName("my_plugin-1.0.jar"));
        assertEquals("中文插件.jar", validateFileName("中文插件.jar"));
        String[] empty = {null, "", "  "};
        for (String v : empty) {
            JarbootException e = assertThrows(JarbootException.class, () -> validateFileName(v));
            assertEquals(ResultCodeConst.EMPTY_PARAM, e.getErrorCode());
            assertTrue(e.getMessage().contains("插件文件名不能为空"), e.getMessage());
        }
        JarbootException e = assertThrows(JarbootException.class, () -> validateFileName("demo.zip"));
        assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode());
        assertTrue(e.getMessage().contains("只支持 .jar"), e.getMessage());
        assertEquals("..jar", validateFileName("..jar")); // 只是名字以 .. 开头，并非父目录
        for (String bad : new String[]{"../demo.jar", "a/demo.jar", "a\\demo.jar", "./demo.jar", "/demo.jar",
                "C:\\evil.jar", "de\0mo.jar"}) {
            e = assertThrows(JarbootException.class, () -> validateFileName(bad), bad);
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode(), bad);
            assertTrue(e.getMessage().startsWith("非法的插件文件名"), e.getMessage());
        }
    }

    @Test
    void safeResolveKeepsPluginFilesInsideTheirDirectory() throws Exception {
        File plugins = new File(env.home, "plugins/server");
        assertTrue(plugins.mkdirs());
        assertEquals(new File(plugins, "demo.jar").getAbsolutePath(),
                ((File) call("safeResolve", new Class<?>[]{File.class, String.class}, plugins, "demo.jar")).getAbsolutePath());
        assertEquals(new File(plugins, "sub").getAbsolutePath() + File.separator + "x.jar",
                ((File) call("safeResolve", new Class<?>[]{File.class, String.class}, plugins, "sub/x.jar")).getAbsolutePath());
        for (String bad : new String[]{"../demo.jar", "..\\demo.jar", "sub/../../demo.jar", env.home.getAbsolutePath() + "/evil.jar", ""}) {
            JarbootException e = assertThrows(JarbootException.class,
                    () -> call("safeResolve", new Class<?>[]{File.class, String.class}, plugins, bad), bad);
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode());
            assertTrue(e.getMessage().startsWith("非法的插件路径"), e.getMessage());
        }
    }

    @Test
    void isSafeResourceAllowsOnlyUrlSafeRelativePaths() throws Exception {
        assertTrue(isSafeResource("index.js"));
        assertTrue(isSafeResource("static/js/app.abc123.js"));
        assertTrue(isSafeResource("./static/a.js"));
        assertTrue(isSafeResource("assets/@scope/pkg~v1_2-x+y.css"));
        for (String bad : new String[]{null, "", "  ", "../x", "a/../b", "a/..", "/a.js", "\\a.js", "a\\b.js", "a:b", "C:/a.js",
                "a:b.js", "a%20b.js", "a b.js", "a.js\r\nLocation: http://evil", "a\nb", "..", "a/./../b", "//evil.com/x.js"}) {
            assertFalse(isSafeResource(bad), "[" + bad + "]");
        }
    }

    @Test
    void getPluginPageLocationBuildsLocationFromTrustedMetaOnly() {
        Mockito.when(dao.findByTypeAndFileName("server", "demo.jar")).thenReturn(page("demo"));
        assertEquals("/demo/index.js", service.getPluginPageLocation("server", "demo", null));
        assertEquals("/demo/index.js", service.getPluginPageLocation(" server ", "demo.jar", ""));
        assertEquals("/demo/static/js/a.js", service.getPluginPageLocation("server", "demo", "/static/js/a.js"));
        assertEquals("/demo/static/js/a.js", service.getPluginPageLocation("server", "demo", "///static/js/a.js"));

        // 元数据中的页面目录不安全（空格、..、控制字符）→ 拒绝，而不是拼进 Location 头
        for (String badDir : new String[]{"a b", "../x", "a\r\nLocation: x", "/abs", "a\\b", ""}) {
            Mockito.when(dao.findByTypeAndFileName("server", "demo.jar")).thenReturn(page(badDir));
            assertNull(service.getPluginPageLocation("server", "demo", "index.js"), badDir);
        }
        // 资源名不安全 → 拒绝
        Mockito.when(dao.findByTypeAndFileName("server", "demo.jar")).thenReturn(page("demo"));
        for (String badFile : new String[]{"../demo/index.js", "..%2findex.js", "a b.js", "a\r\nX: y", "a\\b.js"}) {
            assertNull(service.getPluginPageLocation("server", "demo", badFile), badFile);
        }
        // 没有 pages 或元数据不存在 → null
        PluginMeta noPage = page("demo");
        noPage.setHasPage(false);
        Mockito.when(dao.findByTypeAndFileName("agent", "demo.jar")).thenReturn(noPage);
        assertNull(service.getPluginPageLocation("agent", "demo", "index.js"));
        Mockito.when(dao.findByTypeAndFileName("server", "other.jar")).thenReturn(null);
        assertNull(service.getPluginPageLocation("server", "other", "index.js"));

        // 非法插件类型 / 非法插件名直接报错，且不查库
        JarbootException e = assertThrows(JarbootException.class, () -> service.getPluginPageLocation("../server", "demo", "index.js"));
        assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode());
        assertTrue(e.getMessage().contains("非法的插件类型"), e.getMessage());
        assertThrows(JarbootException.class, () -> service.getPluginPageLocation("server", "../demo", "index.js"));
        // 名字合法但库里没有记录（含 ".jar"、非 jar 包）→ null，不会抛出也不会拼出 Location
        assertNull(service.getPluginPageLocation("server", "", "index.js"));
        assertNull(service.getPluginPageLocation("server", "demo.zip", "index.js"));
        Mockito.verify(dao).findByTypeAndFileName("server", "demo.zip.jar");
        Mockito.verify(dao, Mockito.never()).findByTypeAndFileName(Mockito.eq("server"), Mockito.contains(".."));
        Mockito.verify(dao, Mockito.never()).findByTypeAndFileName(Mockito.eq("../server"), Mockito.anyString());
    }
}

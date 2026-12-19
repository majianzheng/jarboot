package io.github.majianzheng.jarboot.config;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PluginBeanExcludePostProcessorTest {
    private File home;
    private String oldHome;

    @Before
    public void setUp() throws Exception {
        oldHome = System.getProperty(CommonConst.JARBOOT_HOME);
        home = Files.createTempDirectory("jarboot-plugin-test").toFile();
        System.setProperty(CommonConst.JARBOOT_HOME, home.getAbsolutePath());
    }

    @After
    public void tearDown() throws Exception {
        if (null == oldHome) {
            System.clearProperty(CommonConst.JARBOOT_HOME);
        } else {
            System.setProperty(CommonConst.JARBOOT_HOME, oldHome);
        }
        deleteQuietly(home);
    }

    @Test
    public void disabledServerJarsReadsMarkerFilesOnlyForServer() throws Exception {
        File server = new File(new File(home, "plugins"), "server");
        File agent = new File(new File(home, "plugins"), "agent");
        assertTrue(server.mkdirs());
        assertTrue(agent.mkdirs());
        assertTrue(new File(server, "a.jar").createNewFile());
        assertTrue(new File(server, "a.jar.disabled").createNewFile());
        assertTrue(new File(server, "b.jar").createNewFile());
        // agent 目录下的标记不属于 server 插件
        assertTrue(new File(agent, "c.jar.disabled").createNewFile());

        Set<String> disabled = PluginBeanExcludePostProcessor.disabledServerJars();
        assertEquals(1, disabled.size());
        assertTrue(disabled.contains("a.jar"));

        // 没有标记时返回空集合；目录不存在也返回空集合
        assertTrue(new File(server, "a.jar.disabled").delete());
        assertTrue(PluginBeanExcludePostProcessor.disabledServerJars().isEmpty());
        deleteQuietly(new File(home, "plugins"));
        assertTrue(PluginBeanExcludePostProcessor.disabledServerJars().isEmpty());
    }

    @Test
    public void pluginJarOfRecognizesOnlyJarsUnderPluginsServer() throws Exception {
        // 把一个真实的 class 文件分别放进 plugins/server 与 components/lib 的 jar 里，再用独立类加载器加载
        Class<?> sample = VersionUtilsLike.class;
        String entryName = sample.getName().replace('.', '/') + ".class";
        File serverJar = newJar(new File(new File(home, "plugins"), "server"), "sample-plugin.jar", sample, entryName);
        File libJar = newJar(new File(new File(home, "components"), "lib"), "sample-lib.jar", sample, entryName);

        try (URLClassLoader serverLoader = new URLClassLoader(new java.net.URL[]{serverJar.toURI().toURL()}, ClassLoader.getPlatformClassLoader());
             URLClassLoader libLoader = new URLClassLoader(new java.net.URL[]{libJar.toURI().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Class<?> fromPlugin = serverLoader.loadClass(sample.getName());
            Class<?> fromLib = libLoader.loadClass(sample.getName());
            assertEquals("sample-plugin.jar", PluginBeanExcludePostProcessor.pluginJarOf(fromPlugin));
            assertNull(PluginBeanExcludePostProcessor.pluginJarOf(fromLib));
        }
        // 测试类自身来自 target/classes，不是插件 jar
        assertNull(PluginBeanExcludePostProcessor.pluginJarOf(PluginBeanExcludePostProcessorTest.class));
    }

    private static File newJar(File dir, String name, Class<?> sample, String entryName) throws Exception {
        assertTrue(dir.isDirectory() || dir.mkdirs());
        File jar = new File(dir, name);
        try (OutputStream os = new FileOutputStream(jar); JarOutputStream jos = new JarOutputStream(os)) {
            jos.putNextEntry(new JarEntry(entryName));
            try (InputStream is = sample.getClassLoader().getResourceAsStream(entryName)) {
                byte[] buf = new byte[8192];
                int n;
                while (-1 != (n = is.read(buf))) {
                    jos.write(buf, 0, n);
                }
            }
            jos.closeEntry();
        }
        return jar;
    }

    private static void deleteQuietly(File file) {
        if (null == file || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (null != children) {
            for (File child : children) {
                deleteQuietly(child);
            }
        }
        file.delete();
    }

    /** 只依赖 JDK 的样例类，便于用独立类加载器从临时 jar 加载 */
    static class VersionUtilsLike {
        static int compare(String a, String b) {
            return a.compareTo(b);
        }
    }
}

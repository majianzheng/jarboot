package io.github.majianzheng.jarboot.service.impl;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ServerRuntimeServiceImplTest {

    @Test
    public void classesFromTargetOrIdeDirectoriesAreNotReleasePackage() {
        // 测试类与启动类都来自 target/classes（源码 / IDE 启动的情形）
        assertFalse(ServerRuntimeServiceImpl.isRunningFromReleasePackage(Sample.class));
        assertFalse(ServerRuntimeServiceImpl.isRunningFromReleasePackage());
    }

    @Test
    public void classLoadedFromComponentsJarIsReleasePackage() throws Exception {
        File home = Files.createTempDirectory("jarboot-home").toFile();
        File components = new File(home, "components");
        assertTrue(components.mkdirs());
        File jar = new File(components, "jarboot-server.jar");
        String entryName = Sample.class.getName().replace('.', '/') + ".class";
        try (OutputStream os = new FileOutputStream(jar); JarOutputStream jos = new JarOutputStream(os)) {
            jos.putNextEntry(new JarEntry(entryName));
            try (InputStream is = Sample.class.getClassLoader().getResourceAsStream(entryName)) {
                byte[] buf = new byte[4096];
                int n;
                while (-1 != (n = is.read(buf))) {
                    jos.write(buf, 0, n);
                }
            }
            jos.closeEntry();
        }
        try (URLClassLoader loader = new URLClassLoader(new java.net.URL[]{jar.toURI().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Class<?> fromJar = loader.loadClass(Sample.class.getName());
            assertTrue(ServerRuntimeServiceImpl.isRunningFromReleasePackage(fromJar));
        } finally {
            deleteQuietly(home);
        }
    }

    private static void deleteQuietly(File file) {
        File[] children = file.listFiles();
        if (null != children) {
            for (File child : children) {
                deleteQuietly(child);
            }
        }
        file.delete();
    }

    /** 只依赖 JDK 的样例类，便于从临时 jar 加载 */
    static class Sample {
        static String name() {
            return "sample";
        }
    }
}

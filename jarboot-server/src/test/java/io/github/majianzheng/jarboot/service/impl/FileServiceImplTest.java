package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.utils.SettingUtils;
import org.apache.commons.io.FileUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 文件重命名：同一层级改名（文件、目录），非法名称与冲突保护。
 */
public class FileServiceImplTest {
    private File workspace;
    private FileServiceImpl service;
    private String originalWorkspace;

    @Before
    public void setUp() throws Exception {
        originalWorkspace = currentWorkspace();
        workspace = Files.createTempDirectory("jarboot-file-rename").toFile();
        setWorkspace(workspace.getAbsolutePath());
        service = new FileServiceImpl();
    }

    @After
    public void tearDown() throws Exception {
        setWorkspace(originalWorkspace);
        if (null != workspace && workspace.exists()) {
            FileUtils.deleteDirectory(workspace);
        }
    }

    @Test
    public void renameTextFileKeepsContentAndMovesToNewName() throws Exception {
        File src = new File(workspace, "a.txt");
        FileUtils.writeStringToFile(src, "hello", StandardCharsets.UTF_8);
        String key = service.renameFile("a.txt", "b.txt");
        assertNotNull(key);
        assertFalse("旧文件应不存在", new File(workspace, "a.txt").exists());
        File dest = new File(workspace, "b.txt");
        assertTrue(dest.isFile());
        assertEquals("hello", FileUtils.readFileToString(dest, StandardCharsets.UTF_8));
    }

    @Test
    public void renameDirectoryMovesChildren() throws Exception {
        File dir = new File(workspace, "dir");
        assertTrue(dir.mkdirs());
        File child = new File(dir, "nested.txt");
        FileUtils.writeStringToFile(child, "x", StandardCharsets.UTF_8);
        service.renameFile("dir", "dir2");
        assertFalse(dir.exists());
        assertTrue(new File(workspace, "dir2/nested.txt").isFile());
    }

    @Test
    public void renameTrimsWhitespaceInNewName() throws Exception {
        FileUtils.writeStringToFile(new File(workspace, "x.log"), "x", StandardCharsets.UTF_8);
        service.renameFile("x.log", "  y.log  ");
        assertTrue(new File(workspace, "y.log").isFile());
    }

    @Test
    public void rejectInvalidNamesAndUnsafePaths() throws Exception {
        File src = new File(workspace, "keep.txt");
        FileUtils.writeStringToFile(src, "k", StandardCharsets.UTF_8);
        String[] badNames = {"", "   ", ".", "..", "a/b", "a\\b", "bad:name", "bad*name", "trailing.", "dot.\u0001"};
        for (String bad : badNames) {
            assertRejected("keep.txt", bad);
        }
        assertRejected("../keep.txt", "ok.txt");
        assertRejected("", "ok.txt");
        assertRejected("missing.txt", "ok.txt");
        assertTrue("失败的改名不能影响原文件", src.isFile());
    }

    @Test
    public void rejectExistingTarget() throws Exception {
        FileUtils.writeStringToFile(new File(workspace, "one.txt"), "1", StandardCharsets.UTF_8);
        FileUtils.writeStringToFile(new File(workspace, "two.txt"), "2", StandardCharsets.UTF_8);
        assertRejected("one.txt", "two.txt");
        assertEquals("2", FileUtils.readFileToString(new File(workspace, "two.txt"), StandardCharsets.UTF_8));
        assertTrue(new File(workspace, "one.txt").isFile());
    }

    private void assertRejected(String path, String newName) throws Exception {
        try {
            service.renameFile(path, newName);
            fail("应当拒绝重命名: [" + path + "] -> [" + newName + "]");
        } catch (JarbootException expected) {
            // 预期异常
        }
    }

    private static String currentWorkspace() {
        return SettingUtils.getWorkspace();
    }

    private static void setWorkspace(String path) throws Exception {
        Field field = SettingUtils.class.getDeclaredField("GLOBAL_SETTING");
        field.setAccessible(true);
        Object setting = field.get(null);
        Method setter = setting.getClass().getMethod("setWorkspace", String.class);
        setter.invoke(setting, path);
    }
}

package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.api.pojo.FileNode;
import io.github.majianzheng.jarboot.common.JarbootException;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 文件管理服务的路径守卫：工作空间根目录不可删除、中文/空格文件名可用、越界路径在所有入口被拒绝。
 */
class FileServiceWorkspaceGuardTest {
    private GuardTestEnv env;
    private FileServiceImpl service;

    @BeforeEach
    void setUp() {
        env = GuardTestEnv.create();
        service = new FileServiceImpl();
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    @Test
    void workspaceRootCanNeverBeDeleted() throws Exception {
        File sub = new File(env.workspace, "sub");
        assertTrue(sub.mkdirs());
        File keep = new File(sub, "keep.txt");
        FileUtils.writeStringToFile(keep, "keep", StandardCharsets.UTF_8);
        String[] aliasesOfRoot = {"., ", ".", "sub/..", "sub/../", "sub\\..", "./sub/..", env.workspace.getAbsolutePath(), ""};
        for (String alias : aliasesOfRoot) {
            assertThrows(JarbootException.class, () -> service.deleteFile(alias), "deleteFile(" + alias + ")");
        }
        assertTrue(keep.isFile(), "workspace content must survive root deletion attempts");
        // 工作空间内部的目录可以正常删除
        service.deleteFile("sub");
        assertFalse(sub.exists());
    }

    @Test
    void unicodeAndSpaceNamesWorkAcrossAllCrudOperations() throws Exception {
        String dir = "中文 目录";
        String key = service.addDirectory(dir);
        assertTrue(new File(env.workspace, dir).isDirectory());
        String file = dir + "/配置 文件.txt";
        assertTrue(service.newFile(file, "hello 中文") != null);
        assertEquals("hello 中文", service.getContent(file));
        assertTrue(assertThrows(JarbootException.class, () -> service.newFile(file, "ignored")).getMessage().contains("已存在"));
        service.writeFile(file, "updated");
        assertEquals("updated", service.getContent(file));
        assertEquals("updated", service.getContent(dir + "\\配置 文件.txt"));
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        service.download(file, os);
        assertEquals("updated", os.toString("UTF-8"));
        service.renameFile(file, "重命名.txt");
        assertFalse(new File(env.workspace, file).exists());
        assertEquals("updated", service.getContent(dir + "/重命名.txt"));
        assertTrue(key != null && !key.isEmpty());
        // 不存在的文件读取报错而不是返回空
        assertThrows(JarbootException.class, () -> service.getContent(dir + "/missing.txt"));
    }

    @Test
    void getWorkspaceFilesListsNestedDirectoryAndRejectsEscapes() throws Exception {
        File a = new File(env.workspace, "a");
        assertTrue(a.mkdirs());
        assertTrue(new File(a, "a.txt").createNewFile());
        assertTrue(new File(a, "b").mkdirs());
        List<FileNode> nodes = service.getWorkspaceFiles("a", false);
        assertEquals(2, nodes.size());
        assertEquals("a.txt", nodes.get(0).getName());
        assertEquals("b", nodes.get(1).getName());
        assertTrue(nodes.get(1).getDirectory() && !nodes.get(0).getDirectory());
        assertTrue(service.getWorkspaceFiles("a/b", false).isEmpty());
        // 空白 baseDir 即工作空间根；越界目录被拒绝
        assertEquals(1, service.getWorkspaceFiles("   ", false).size());
        assertEquals("a", service.getWorkspaceFiles(null, false).get(0).getName());
        assertThrows(JarbootException.class, () -> service.getWorkspaceFiles("..", false));
        assertThrows(JarbootException.class, () -> service.getWorkspaceFiles(env.home.getAbsolutePath(), false));
        // 隐藏文件（. 开头）不列出
        assertTrue(new File(a, ".hidden").createNewFile());
        assertEquals(2, service.getWorkspaceFiles("a", false).size());
    }

    @Test
    void newFileAndDirectoryRejectExistingAndEscapingTargets() throws Exception {
        new File(env.workspace, "x.txt").createNewFile();
        assertTrue(assertThrows(JarbootException.class, () -> service.newFile("x.txt", "")).getMessage().contains("已存在"));
        assertTrue(assertThrows(JarbootException.class, () -> service.addDirectory("x.txt")).getMessage().contains("已存在"));
        assertThrows(JarbootException.class, () -> service.newFile("../x.txt", ""));
        assertThrows(JarbootException.class, () -> service.addDirectory("..\\x"));
        assertThrows(JarbootException.class, () -> service.newFile(env.home.getAbsolutePath() + "/evil.txt", ""));
        assertFalse(new File(env.home, "evil.txt").exists());
    }
}

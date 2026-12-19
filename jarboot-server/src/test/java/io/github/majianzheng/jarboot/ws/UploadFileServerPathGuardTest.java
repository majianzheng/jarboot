package io.github.majianzheng.jarboot.ws;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.pojo.UploadFileParam;
import io.github.majianzheng.jarboot.common.utils.AesUtils;
import io.github.majianzheng.jarboot.common.utils.JsonUtils;
import io.github.majianzheng.jarboot.dao.FileUploadProgressDao;
import io.github.majianzheng.jarboot.entity.FileUploadProgress;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import javax.websocket.RemoteEndpoint;
import javax.websocket.Session;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 上传目标路径只能落在基础目录（工作空间/安装目录）之内，加密的基础目录只能解密为工作空间内的路径。
 */
class UploadFileServerPathGuardTest {
    private GuardTestEnv env;
    private UploadFileServer server;
    private FileUploadProgressDao dao;

    @BeforeEach
    void setUp() throws Exception {
        env = GuardTestEnv.create();
        server = new UploadFileServer();
        dao = Mockito.mock(FileUploadProgressDao.class);
        Mockito.when(dao.save(Mockito.any())).thenAnswer(inv -> inv.getArgument(0));
        server.setFileUploadProgressDao(dao);
    }

    @AfterEach
    void tearDown() throws Exception {
        Field out = UploadFileServer.class.getDeclaredField("outputStream");
        out.setAccessible(true);
        FileOutputStream os = (FileOutputStream) out.get(server);
        if (os != null) {
            os.close();
        }
        env.close();
    }

    private String open(String uploadMode, String dstPath, String encryptedBaseDir) throws Exception {
        UploadFileParam p = new UploadFileParam();
        p.setUploadMode(uploadMode);
        p.setDstPath(dstPath);
        p.setFilename(dstPath == null ? "f" : new File(dstPath).getName());
        p.setTotalSize(3L);
        p.setBaseDir(encryptedBaseDir);
        p.setSendCountOnce(1);
        String params = Base64.getUrlEncoder().encodeToString(JsonUtils.toJsonString(p).getBytes(StandardCharsets.UTF_8));
        Session session = Mockito.mock(Session.class);
        Mockito.when(session.getRequestParameterMap())
                .thenReturn(Collections.singletonMap("params", Collections.singletonList(params)));
        RemoteEndpoint.Basic basic = Mockito.mock(RemoteEndpoint.Basic.class);
        Mockito.when(session.getBasicRemote()).thenReturn(basic);
        server.onOpen(session);
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        Mockito.verify(basic, Mockito.atLeastOnce()).sendText(captor.capture());
        return captor.getValue();
    }

    private static File resolveDstFile(String baseDir, String dstPath) throws Exception {
        Method m = UploadFileServer.class.getDeclaredMethod("resolveDstFile", String.class, String.class);
        m.setAccessible(true);
        try {
            return (File) m.invoke(null, baseDir, dstPath);
        } catch (InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }

    @Test
    void resolveDstFileOnlyAcceptsRelativePathsInsideBaseDir() throws Exception {
        File base = new File(env.workspace, "admin");
        assertTrue(base.mkdirs());
        assertEquals(new File(base, "demo/lib/中文 依赖.jar").getAbsolutePath(),
                resolveDstFile(base.getPath(), "demo/lib/中文 依赖.jar").getAbsolutePath());
        assertEquals(new File(base, "demo").getAbsolutePath(), resolveDstFile(base.getPath(), "./demo/").getAbsolutePath());
        for (String bad : new String[]{"..", "../x", "a/../../x", "..\\x", "", "  ", null, "/etc/passwd",
                new File(env.home, "outside").getAbsolutePath(), "C:\\evil", "\\\\server\\share\\x", "a\u0000b",
                "sub/../demo", "sub/..", "./demo/../demo"}) {
            assertThrows(IllegalArgumentException.class, () -> resolveDstFile(base.getPath(), bad), String.valueOf(bad));
        }
        assertThrows(IllegalArgumentException.class, () -> resolveDstFile(base.getPath(), "sub\\..\\..\\x"));
    }

    @Test
    void workspaceUploadRejectsEscapingDstPathAndReportsToClient() throws Exception {
        for (String bad : new String[]{"../evil.txt", "..\\evil.txt", "a/../../evil.txt", "/etc/evil.txt",
                new File(env.home, "evil.txt").getAbsolutePath(), "C:\\evil.txt"}) {
            String msg = open("workspace", bad, null);
            assertTrue(msg.contains("\"errorMsg\""), msg);
            assertTrue(msg.contains("非法的上传路径"), msg);
            assertTrue(msg.contains("\"event\":\"status\""), msg);
        }
        assertFalse(new File(env.home, "evil.txt").exists());
        assertFalse(new File(env.workspace, "evil.txt").exists());
        Mockito.verify(dao, Mockito.never()).save(Mockito.any());
    }

    @Test
    void encryptedBaseDirMustDecryptToAPathInsideWorkspace() throws Exception {
        String outside = new File(env.home, "outside").getAbsolutePath();
        for (String base : new String[]{AesUtils.encrypt(outside), AesUtils.encrypt(env.home.getAbsolutePath()),
                AesUtils.encrypt(".."), "not-a-token", AesUtils.encrypt(new File(env.workspace, "sub/../../..").getPath())}) {
            String msg = open("", "evil.txt", base);
            assertTrue(msg.contains("非法的上传路径"), base + " -> " + msg);
        }
        assertFalse(new File(env.home, "evil.txt").exists());
        assertFalse(new File(outside).exists());
    }

    @Test
    void uploadModeAndEncryptedBaseDirInsideWorkspaceAreAccepted() throws Exception {
        // 自定义模式 + 加密的工作空间子目录
        String sub = AesUtils.encrypt(new File(env.workspace, "admin").getAbsolutePath());
        String msg = open("custom", "demo/中文 文件.jar", sub);
        assertTrue(msg.contains("\"event\":\"progress\""), msg);
        assertFalse(msg.contains("非法的上传路径"), msg);
        assertTrue(new File(env.workspace, "admin/demo/中文 文件.jar").isFile());
        closeStream();
        // workspace 模式
        msg = open("workspace", "./services/app.jar", null);
        assertTrue(msg.contains("\"event\":\"progress\""), msg);
        assertTrue(new File(env.workspace, "services/app.jar").isFile());
        closeStream();
        // service 模式：基础目录为安装目录
        msg = open("service", "plugins/demo.jar", null);
        assertTrue(msg.contains("\"event\":\"progress\""), msg);
        assertTrue(new File(env.home, "plugins/demo.jar").isFile());
        closeStream();
        // 未加密基础目录（空）→ 安装目录，与 service 模式一致
        msg = open("", "demo.jar", "");
        assertTrue(msg.contains("\"event\":\"progress\""), msg);
        assertTrue(new File(env.home, "demo.jar").isFile());
        closeStream();
        // 同一文件再次上传：进度记录已存在且已上传大小与文件一致 → 追加
        FileUploadProgress progress = new FileUploadProgress();
        progress.setUploadSize(new File(env.home, "demo.jar").length());
        Mockito.when(dao.getByClusterHostAndAbsolutePath(Mockito.any(), Mockito.any())).thenReturn(progress);
        msg = open("", "demo.jar", "");
        assertTrue(msg.contains("\"event\":\"progress\""), msg);
        Mockito.verify(dao, Mockito.times(4)).save(Mockito.any()); // 前四次各新建进度记录，追加时不再保存
        closeStream();
    }

    private void closeStream() throws Exception {
        Field out = UploadFileServer.class.getDeclaredField("outputStream");
        out.setAccessible(true);
        FileOutputStream os = (FileOutputStream) out.get(server);
        if (os != null) {
            os.close();
            out.set(server, null);
        }
    }
}

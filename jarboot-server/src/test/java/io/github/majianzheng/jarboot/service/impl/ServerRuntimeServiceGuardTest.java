package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.common.utils.AesUtils;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 服务导入/导出与 heap dump 下载的路径守卫。
 */
class ServerRuntimeServiceGuardTest {
    private GuardTestEnv env;
    private ServerRuntimeServiceImpl service;

    @BeforeEach
    void setUp() {
        env = GuardTestEnv.create();
        env.loginAs("admin");
        service = new ServerRuntimeServiceImpl();
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    @Test
    void exportServiceRejectsBadOrMissingNamesBeforeReadingDisk() {
        for (String empty : new String[]{"", null}) {
            JarbootException e = assertThrows(JarbootException.class, () -> service.exportService(empty, new ByteArrayOutputStream()));
            assertEquals(ResultCodeConst.EMPTY_PARAM, e.getErrorCode());
        }
        for (String bad : new String[]{"..", "../jarboot", "a/b", "a\\b", ".", "C:\\evil", "/etc", "  "}) {
            JarbootException ex = assertThrows(JarbootException.class, () -> service.exportService(bad, new ByteArrayOutputStream()), String.valueOf(bad));
            assertEquals(ResultCodeConst.VALIDATE_FAILED, ex.getErrorCode(), String.valueOf(bad));
            assertTrue(ex.getMessage().startsWith("非法的名称："), ex.getMessage());
        }
        JarbootException e = assertThrows(JarbootException.class, () -> service.exportService("missing", new ByteArrayOutputStream()));
        assertEquals(ResultCodeConst.NOT_EXIST, e.getErrorCode());
        assertTrue(e.getMessage().contains("服务不存在"));
    }

    @Test
    void exportServiceZipsOnlyTheServiceDirectoryWithSlashEntryNames() throws Exception {
        File svc = env.service("admin", "demo");
        FileUtils.writeStringToFile(new File(svc, "demo.jar"), "jar", StandardCharsets.UTF_8);
        assertTrue(new File(svc, "lib").mkdirs());
        FileUtils.writeStringToFile(new File(svc, "lib/中文 依赖.jar"), "lib", StandardCharsets.UTF_8);
        assertTrue(new File(svc, "empty").mkdirs());
        FileUtils.writeStringToFile(new File(env.workspace, "secret.txt"), "outside", StandardCharsets.UTF_8);

        ByteArrayOutputStream os = new ByteArrayOutputStream();
        service.exportService("demo", os);
        List<String> entries = new ArrayList<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(os.toByteArray()))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.add(entry.getName());
                assertFalse(entry.getName().contains("\\"), "zip entry names must use '/': " + entry.getName());
                assertFalse(entry.getName().contains(".."), entry.getName());
            }
        }
        assertEquals(3, entries.size());
        assertTrue(entries.contains("demo/demo.jar") && entries.contains("demo/lib/中文 依赖.jar")
                && entries.contains("demo/empty/"), entries.toString());
        assertFalse(entries.contains("secret.txt"));
    }

    @Test
    void downloadAnyFileOnlyServesHeapDumpsInsideLogDir() throws Exception {
        File dump = new File(env.logs, "java_pid123.hprof");
        FileUtils.writeStringToFile(dump, "dump-bytes", StandardCharsets.UTF_8);
        File nested = new File(env.logs, "2024-01-01");
        assertTrue(nested.mkdirs());
        FileUtils.writeStringToFile(new File(nested, "x.hprof"), "nested", StandardCharsets.UTF_8);
        //扩展名大小写不敏感：JVM 默认 heap dump 文件名之外，人工指定的大写扩展名也要能下载
        FileUtils.writeStringToFile(new File(env.logs, "manual-dump.HPROF"), "upper", StandardCharsets.UTF_8);

        ByteArrayOutputStream os = new ByteArrayOutputStream();
        service.downloadAnyFile(AesUtils.encrypt("java_pid123.hprof"), os);
        assertEquals("dump-bytes", os.toString("UTF-8"));
        os = new ByteArrayOutputStream();
        service.downloadAnyFile(AesUtils.encrypt("2024-01-01/x.hprof"), os);
        assertEquals("nested", os.toString("UTF-8"));
        os = new ByteArrayOutputStream();
        service.downloadAnyFile(AesUtils.encrypt("manual-dump.HPROF"), os);
        assertEquals("upper", os.toString("UTF-8"));
        // 规范化后仍落在日志目录内的路径（../logs/xxx）是安全的，可以接受
        os = new ByteArrayOutputStream();
        service.downloadAnyFile(AesUtils.encrypt("../logs/java_pid123.hprof"), os);
        assertEquals("dump-bytes", os.toString("UTF-8"));
        if (File.separatorChar == '\\') {
            os = new ByteArrayOutputStream();
            service.downloadAnyFile(AesUtils.encrypt("2024-01-01\\x.hprof"), os); // Windows 风格分隔符也可解析
            assertEquals("nested", os.toString("UTF-8"));
        }

        File secret = new File(env.home, "secret.txt");
        FileUtils.writeStringToFile(secret, "secret", StandardCharsets.UTF_8);
        String[] rejected = {"../secret.txt", "..\\secret.txt", secret.getAbsolutePath(),
                "sub/../../secret.txt", "notes.txt", "x.hprof.txt", "java_pid123.hprof.", "", "  "};
        for (String bad : rejected) {
            JarbootException e = assertThrows(JarbootException.class,
                    () -> service.downloadAnyFile(AesUtils.encrypt(bad), new ByteArrayOutputStream()), "[" + bad + "]");
            assertEquals(ResultCodeConst.VALIDATE_FAILED, e.getErrorCode(), "[" + bad + "] " + e.getMessage());
        }
        // 合法路径但不存在的文件 → 404
        JarbootException e = assertThrows(JarbootException.class,
                () -> service.downloadAnyFile(AesUtils.encrypt("missing.hprof"), new ByteArrayOutputStream()));
        assertEquals(404, e.getErrorCode());
        // 不是合法的加密串 / 空串
        assertThrows(RuntimeException.class, () -> service.downloadAnyFile("not-encrypted", new ByteArrayOutputStream()));
        assertThrows(RuntimeException.class, () -> service.downloadAnyFile(null, new ByteArrayOutputStream()));
    }

    @Test
    void importServiceRejectsBadFileNamesAndDuplicateImports() {
        for (String bad : new String[]{"../demo.zip", "a/b.zip", "a\\b.zip", "..zip", "de\u0000mo.zip", ".zip"}) {
            assertThrows(JarbootException.class, () -> service.importService(bad, new ByteArrayInputStream(new byte[0])), bad);
        }
        // 同名导入正在处理中（临时目录已存在）
        File temp = io.github.majianzheng.jarboot.common.CacheDirHelper.getTempDir("demo");
        assertTrue(temp.mkdirs());
        JarbootException e = assertThrows(JarbootException.class,
                () -> service.importService("demo.zip", new ByteArrayInputStream(new byte[0])));
        assertTrue(e.getMessage().contains("正在处理中"), e.getMessage());
    }
}

package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.utils.AesUtils;
import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.utils.SettingUtils;
import org.apache.commons.io.FileUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 接口参数进入服务端文件路径前的越界校验：文件管理、头像、heap dump 下载、服务导出。
 */
public class PathInjectionGuardTest {
    private File workspace;
    private File home;
    private String originalWorkspace;
    private String originalHomePath;
    private String originalLogDir;
    private String originalJarbootHome;

    @Before
    public void setUp() throws Exception {
        originalWorkspace = SettingUtils.getWorkspace();
        originalHomePath = getStatic("homePath");
        originalLogDir = getStatic("logDir");
        originalJarbootHome = System.getProperty(CommonConst.JARBOOT_HOME);
        home = Files.createTempDirectory("jarboot-guard-home").toFile();
        // AesUtils 初始化时需要从 JARBOOT_HOME/.cache 读取密钥文件
        System.setProperty(CommonConst.JARBOOT_HOME, home.getAbsolutePath());
        workspace = new File(home, "workspace");
        assertTrue(workspace.mkdirs());
        setWorkspace(workspace.getAbsolutePath());
        setStatic("homePath", home.getAbsolutePath());
        setStatic("logDir", new File(home, "logs").getAbsolutePath());
    }

    @After
    public void tearDown() throws Exception {
        setWorkspace(originalWorkspace);
        setStatic("homePath", originalHomePath);
        setStatic("logDir", originalLogDir);
        if (null == originalJarbootHome) {
            System.clearProperty(CommonConst.JARBOOT_HOME);
        } else {
            System.setProperty(CommonConst.JARBOOT_HOME, originalJarbootHome);
        }
        if (null != home && home.exists()) {
            FileUtils.deleteDirectory(home);
        }
    }

    @Test
    public void fileServiceRejectsPathsEscapingWorkspace() throws Exception {
        FileServiceImpl service = new FileServiceImpl();
        File secret = new File(home, "secret.txt");
        FileUtils.writeStringToFile(secret, "s", StandardCharsets.UTF_8);
        String[] badPaths = {
                "../secret.txt",
                "a/../../secret.txt",
                secret.getAbsolutePath(),
                "",
                "   ",
                null,
        };
        for (String bad : badPaths) {
            assertRejected(() -> service.getContent(bad), "getContent(" + bad + ")");
            assertRejected(() -> service.deleteFile(bad), "deleteFile(" + bad + ")");
        }
        // 空路径不能被当成工作空间根目录删掉
        assertTrue("工作空间目录必须仍然存在", workspace.isDirectory());
    }

    @Test
    public void fileServiceAcceptsNestedRelativePath() throws Exception {
        FileServiceImpl service = new FileServiceImpl();
        String path = "userDir/demo-service/boot.vmoptions";
        service.writeFile(path, "-Xmx1g");
        File written = new File(workspace, "userDir/demo-service/boot.vmoptions");
        assertTrue(written.isFile());
        assertEquals("-Xmx1g", service.getContent(path));
        assertEquals("-Xmx1g", service.getContent("userDir/../userDir/demo-service/boot.vmoptions"));
        // 空的 baseDir 仍然表示工作空间根目录
        assertEquals(1, service.getWorkspaceFiles("", false).size());
        assertEquals("userDir", service.getWorkspaceFiles(null, false).get(0).getName());
    }

    @Test
    public void avatarUserNameMustBePlainFileName() throws Exception {
        UserServiceImpl userService = new UserServiceImpl();
        File secret = new File(home, "secret.txt");
        FileUtils.writeStringToFile(secret, "s", StandardCharsets.UTF_8);
        assertRejected(() -> userService.getAvatar("../secret.txt"), "getAvatar(../secret.txt)");
        assertRejected(() -> userService.getAvatar(secret.getAbsolutePath()), "getAvatar(absolute)");
        assertRejected(() -> userService.getAvatar(".."), "getAvatar(..)");
        // 合法用户名：不存在时返回空串而不是报错
        assertEquals("", userService.getAvatar("jarboot"));
    }

    @Test
    public void downloadAnyFileOnlyAllowsHeapDumpInsideLogDir() throws Exception {
        File dumpDir = new File(home, "logs/dump");
        assertTrue(dumpDir.mkdirs());
        File dump = new File(dumpDir, "heapdump2024-01-01-10-00.hprof");
        FileUtils.writeStringToFile(dump, "dump-body", StandardCharsets.UTF_8);
        File secret = new File(home, "secret.txt");
        FileUtils.writeStringToFile(secret, "s", StandardCharsets.UTF_8);
        File notDump = new File(home, "logs/other.txt");
        FileUtils.writeStringToFile(notDump, "n", StandardCharsets.UTF_8);
        ServerRuntimeServiceImpl service = new ServerRuntimeServiceImpl();

        ByteArrayOutputStream os = new ByteArrayOutputStream();
        service.downloadAnyFile(AesUtils.encrypt(dump.getAbsolutePath()), os);
        assertEquals("dump-body", os.toString("UTF-8"));

        assertRejected(() -> service.downloadAnyFile(AesUtils.encrypt(secret.getAbsolutePath()), new ByteArrayOutputStream()),
                "downloadAnyFile(outside log dir)");
        assertRejected(() -> service.downloadAnyFile(AesUtils.encrypt(notDump.getAbsolutePath()), new ByteArrayOutputStream()),
                "downloadAnyFile(non hprof)");
        assertRejected(() -> service.downloadAnyFile(AesUtils.encrypt(home.getAbsolutePath()), new ByteArrayOutputStream()),
                "downloadAnyFile(directory)");
        assertRejected(() -> service.downloadAnyFile("not-an-aes-token", new ByteArrayOutputStream()),
                "downloadAnyFile(invalid token)");
    }

    @Test
    public void exportServiceRejectsServiceNameThatIsNotAPlainDirName() throws Exception {
        ServerRuntimeServiceImpl service = new ServerRuntimeServiceImpl();
        String[] badNames = {"..", "../jarboot", "a/b", "a\\b", ".", ""};
        for (String bad : badNames) {
            assertRejected(() -> service.exportService(bad, new ByteArrayOutputStream()), "exportService(" + bad + ")");
        }
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void assertRejected(Action action, String what) throws Exception {
        try {
            action.run();
            fail("应当拒绝: " + what);
        } catch (JarbootException expected) {
            // 预期异常
        }
    }

    private static String getStatic(String name) throws Exception {
        Field field = SettingUtils.class.getDeclaredField(name);
        field.setAccessible(true);
        return (String) field.get(null);
    }

    private static void setStatic(String name, String value) throws Exception {
        Field field = SettingUtils.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static void setWorkspace(String path) throws Exception {
        Field field = SettingUtils.class.getDeclaredField("GLOBAL_SETTING");
        field.setAccessible(true);
        Object setting = field.get(null);
        Method setter = setting.getClass().getMethod("setWorkspace", String.class);
        setter.invoke(setting, path);
    }
}

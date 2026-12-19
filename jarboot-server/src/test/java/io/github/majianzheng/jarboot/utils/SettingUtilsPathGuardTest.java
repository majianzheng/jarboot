package io.github.majianzheng.jarboot.utils;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.api.pojo.SystemSetting;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SettingUtils 中所有接收外部路径的入口：服务路径、VM 选项文件、管理员配置的绝对路径、系统设置。
 */
class SettingUtilsPathGuardTest {
    private GuardTestEnv env;
    private String originConf;

    @BeforeEach
    void setUp() throws Exception {
        env = GuardTestEnv.create();
        // updateSystemSetting 会写 jarboot.properties，必须指到临时目录，不能写进开发机的真实 home
        Field conf = SettingUtils.class.getDeclaredField("jarbootConf");
        conf.setAccessible(true);
        originConf = (String) conf.get(null);
        conf.set(null, new File(env.home, "jarboot.properties").getAbsolutePath());
        // 配置文件需要已存在（writeProperty 不负责创建）
        Files.write(new File(env.home, "jarboot.properties").toPath(), new byte[0]);
    }

    @AfterEach
    void tearDown() throws Exception {
        Field conf = SettingUtils.class.getDeclaredField("jarbootConf");
        conf.setAccessible(true);
        conf.set(null, originConf);
        env.close();
    }

    @Test
    void getServicePathAcceptsPlainNamesAndRejectsAnythingElse() {
        File expected = new File(env.workspace, "demo");
        assertEquals(new File(expected, "demo").getAbsolutePath(), SettingUtils.getServicePath("demo", "demo"));
        // 服务名含中文、空格也是合法的目录名
        assertEquals(new File(new File(env.workspace, "demo"), "中文 服务").getAbsolutePath(),
                SettingUtils.getServicePath("demo", "中文 服务"));
        String[] bad = {"..", "a/b", "a\\b", "C:\\evil", "/tmp", ".", "", "   ", null};
        for (String name : bad) {
            JarbootException e = assertThrows(JarbootException.class, () -> SettingUtils.getServicePath(name, "demo"), "userDir=" + name);
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode());
            assertTrue(e.getMessage().contains("非法的服务路径"), e.getMessage());
            JarbootException e2 = assertThrows(JarbootException.class, () -> SettingUtils.getServicePath("demo", name), "service=" + name);
            assertTrue(e2.getMessage().contains("非法的服务路径"), e2.getMessage());
        }
    }

    @Test
    void getServiceDirAcceptsRelativeAndAbsoluteInsideWorkspaceOnly() {
        env.service("demo", "svc");
        File viaRelative = SettingUtils.getServiceDir("demo/svc");
        File viaAbsolute = SettingUtils.getServiceDir(new File(env.workspace, "demo/svc").getAbsolutePath());
        assertEquals(viaRelative.toPath().toAbsolutePath().normalize(), viaAbsolute.toPath().toAbsolutePath().normalize());
        assertTrue(viaRelative.isDirectory());
        assertEquals(env.workspace.toPath().toAbsolutePath().normalize(),
                SettingUtils.getServiceDir(".").toPath().toAbsolutePath().normalize());
        // 工作空间之外的绝对路径、.. 越界、空字符串一律拒绝
        String outside = env.home.getAbsolutePath();
        assertThrows(JarbootException.class, () -> SettingUtils.getServiceDir(outside));
        assertThrows(JarbootException.class, () -> SettingUtils.getServiceDir("demo/../.."));
        assertThrows(JarbootException.class, () -> SettingUtils.getServiceDir(""));
        assertThrows(JarbootException.class, () -> SettingUtils.getServiceDir("   "));
        assertThrows(JarbootException.class, () -> SettingUtils.getServiceDir(null));
    }

    @Test
    void getJvmResolvesVmFileRelativeToServiceDirOrInsideWorkspace() throws Exception {
        File svc = env.service("demo", "svc");
        File vmFile = new File(svc, "vm.options");
        FileUtils.writeStringToFile(vmFile, "# comment\n -Xmx512m \n-Xss1m\n\n", StandardCharsets.UTF_8);
        assertEquals("-Xmx512m -Xss1m", SettingUtils.getJvm(svc.getAbsolutePath(), "vm.options"));
        // 子目录下的相对路径
        File sub = new File(svc, "conf");
        assertTrue(sub.mkdirs());
        FileUtils.writeStringToFile(new File(sub, "x.vm"), "-Da=1", StandardCharsets.UTF_8);
        assertEquals("-Da=1", SettingUtils.getJvm(svc.getAbsolutePath(), "conf/x.vm"));
        assertEquals("-Da=1", SettingUtils.getJvm(svc.getAbsolutePath(), "conf\\x.vm"));
        // 绝对路径：工作空间内允许，工作空间外拒绝
        assertEquals("-Da=1", SettingUtils.getJvm(svc.getAbsolutePath(), new File(sub, "x.vm").getAbsolutePath()));
        File outside = new File(env.home, "outside.vm");
        FileUtils.writeStringToFile(outside, "-Xmx1g", StandardCharsets.UTF_8);
        JarbootException e = assertThrows(JarbootException.class, () -> SettingUtils.getJvm(svc.getAbsolutePath(), outside.getAbsolutePath()));
        assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode());
        assertTrue(e.getMessage().contains("非法的VM选项文件路径"), e.getMessage());
        // 相对路径越界服务目录也拒绝
        assertThrows(JarbootException.class, () -> SettingUtils.getJvm(svc.getAbsolutePath(), "../outside.vm"));
        assertThrows(JarbootException.class, () -> SettingUtils.getJvm(svc.getAbsolutePath(), "..\\demo"));
        // 空文件名或文件不存在时回落到默认 VM 参数
        assertEquals(SettingUtils.getDefaultJvmArg().trim(), SettingUtils.getJvm(svc.getAbsolutePath(), null));
        assertEquals(SettingUtils.getDefaultJvmArg().trim(), SettingUtils.getJvm(svc.getAbsolutePath(), "not-exist.vm"));
    }

    @Test
    void checkConfiguredAbsolutePathRequiresCleanAbsolutePath() {
        File dir = env.workspace.toPath().toAbsolutePath().normalize().toFile();
        assertEquals(dir.getAbsolutePath(), SettingUtils.checkConfiguredAbsolutePath(dir.getAbsolutePath()));
        // 允许尾部分隔符，返回规范化结果
        assertEquals(dir.getAbsolutePath(),
                SettingUtils.checkConfiguredAbsolutePath(dir.getAbsolutePath() + File.separator));
        assertIllegal("  ", "路径不能为空");
        assertIllegal(null, "路径不能为空");
        assertIllegal("relative/dir", "必须是绝对路径");
        assertIllegal(dir.getAbsolutePath() + File.separator + ".." + File.separator + "workspace", "路径不能包含 . 或 .. 段");
        assertIllegal(dir.getAbsolutePath() + File.separator + ".", "路径不能包含 . 或 .. 段");
        // 首尾空白被 trim 掉（返回的也是 trim 后的路径），中间的控制字符一律拒绝
        assertEquals(dir.getAbsolutePath(), SettingUtils.checkConfiguredAbsolutePath("  " + dir.getAbsolutePath() + "\n"));
        assertIllegal(dir.getAbsolutePath() + File.separator + "\n" + "x", "控制字符");
        assertIllegal(dir.getAbsolutePath() + File.separator + "\u0000" + "x", "控制字符");
        assertIllegal(dir.getAbsolutePath() + File.separator + "\u007f" + "x", "控制字符");
    }

    @Test
    void updateSystemSettingValidatesWorkspaceAndJdkBeforeWriting() throws Exception {
        // GLOBAL_SETTING 是单例，先快照其全部属性，用例结束后恢复，避免污染其它用例
        Field global = SettingUtils.class.getDeclaredField("GLOBAL_SETTING");
        global.setAccessible(true);
        SystemSetting fresh = (SystemSetting) global.get(null);
        java.util.Map<java.lang.reflect.Method, Object> snapshot = new java.util.HashMap<>();
        for (java.lang.reflect.Method setter : SystemSetting.class.getMethods()) {
            if (setter.getName().startsWith("set") && setter.getParameterCount() == 1) {
                java.lang.reflect.Method getter = SystemSetting.class.getMethod("get" + setter.getName().substring(3));
                snapshot.put(setter, getter.invoke(fresh));
            }
        }
        try {
            SystemSetting s = new SystemSetting();
            s.setWorkspace("relative/ws");
            assertEquals(ResultCodeConst.INVALID_PARAM,
                    assertThrows(JarbootException.class, () -> SettingUtils.updateSystemSetting(s)).getErrorCode());
            s.setWorkspace(new File(env.home, "missing").getAbsolutePath());
            assertEquals(ResultCodeConst.NOT_EXIST,
                    assertThrows(JarbootException.class, () -> SettingUtils.updateSystemSetting(s)).getErrorCode());
            s.setWorkspace(env.workspace.getAbsolutePath());
            s.setJdkPath(new File(env.home, "jdk").getAbsolutePath());
            // 其余必填项给合法值，确保失败原因只会来自路径校验
            s.setMaxStartTime(10000);
            s.setMaxExitTime(10000);
            s.setFileChangeShakeTime(10);
            JarbootException e = assertThrows(JarbootException.class, () -> SettingUtils.updateSystemSetting(s));
            assertEquals(ResultCodeConst.NOT_EXIST, e.getErrorCode());
            assertTrue(e.getMessage().contains("java"), e.getMessage());

            // 正常：临时 jdk 目录里放一个假的 java 可执行文件
            File jdk = new File(env.home, "jdk");
            File bin = new File(jdk, "bin");
            assertTrue(bin.mkdirs());
            String exe = System.getProperty("os.name", "").toLowerCase().startsWith("windows") ? "java.exe" : "java";
            assertTrue(new File(bin, exe).createNewFile());
            s.setJdkPath(jdk.getAbsolutePath() + File.separator); // 尾部分隔符合法，会被规范化
            SettingUtils.updateSystemSetting(s);
            String props = FileUtils.readFileToString(new File(env.home, "jarboot.properties"), StandardCharsets.UTF_8);
            assertTrue(props.contains("jdk"), props);
            assertEquals(jdk.getAbsolutePath(), fresh.getJdkPath());
            assertEquals(env.workspace.getAbsolutePath(), fresh.getWorkspace());
        } finally {
            for (java.util.Map.Entry<java.lang.reflect.Method, Object> e : snapshot.entrySet()) {
                e.getKey().invoke(fresh, e.getValue());
            }
        }
    }

    private static void assertIllegal(String path, String reasonPart) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> SettingUtils.checkConfiguredAbsolutePath(path), "path=" + path);
        assertTrue(e.getMessage().contains(reasonPart), e.getMessage());
    }
}

package io.github.majianzheng.jarboot.utils;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.pojo.ServiceSetting;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.common.utils.AesUtils;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 启动脚本相关路径守卫：sid 只能是 [A-Za-z0-9_-]{1,64}，脚本只能生成在服务目录内，
 * JDK/工作目录等绝对路径必须由管理员规范配置，相对路径不能越出服务目录。
 */
class TaskUtilsPathGuardTest {
    private GuardTestEnv env;
    private File serverPath;
    private Method startBashFile;
    private Method absolutePath;
    private Method initServiceEnv;

    @BeforeEach
    void setUp() throws Exception {
        env = GuardTestEnv.create();
        serverPath = env.service("admin", "demo");
        startBashFile = TaskUtils.class.getDeclaredMethod("getStartBashFile", String.class, String.class);
        startBashFile.setAccessible(true);
        absolutePath = TaskUtils.class.getDeclaredMethod("getAbsolutePath", String.class, String.class);
        absolutePath.setAccessible(true);
        initServiceEnv = TaskUtils.class.getDeclaredMethod("initServiceEnv", ServiceSetting.class, File.class);
        initServiceEnv.setAccessible(true);
    }

    @AfterEach
    void tearDown() {
        env.close();
    }

    private static Object invoke(Method m, Object... args) throws Exception {
        try {
            return m.invoke(null, args);
        } catch (InvocationTargetException e) {
            throw (Exception) e.getCause();
        }
    }

    @Test
    void startScriptIsAlwaysGeneratedInsideTheServiceDirectory() throws Exception {
        File f = (File) invoke(startBashFile, "demo-1_abc", serverPath.getPath());
        assertEquals(new File(serverPath, "shell_demo-1_abc" + ext()).getAbsolutePath(), f.getPath());
        assertEquals(new File(serverPath, "shell_" + "a".repeat(64) + ext()), invoke(startBashFile, "a".repeat(64), serverPath.getPath()));
        assertEquals(new File(serverPath, "shell_x" + ext()), invoke(startBashFile, "x", serverPath.getAbsolutePath() + File.separator));
    }

    private static String ext() {
        return isWindows() ? ".cmd" : ".sh";
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    /** 脚本中一行 KEY=value 的写法：Windows 为 set "K=V"，类 Unix 为 export K="V" */
    private static String kv(String key, String value) {
        return isWindows() ? "set \"" + key + "=" + value + "\"" : "export " + key + "=\"" + value + "\"";
    }

    /** 加密环境变量行（原密文）在脚本中的写法 */
    private static String scriptEnvLine(String cipher) {
        return isWindows() ? "set \"" + cipher + "\"" : "export " + cipher;
    }

    @Test
    void startupLogPathIsInsideJarbootLogsAndRejectsIllegalSid() {
        // 正常 sid：位于 $JARBOOT_HOME/logs 下，且目录会被自动创建
        String path = TaskUtils.getStartupLogPath("demo-1_abc");
        assertEquals(new File(env.home, "logs" + File.separator + "demo-1_abc.startup.log").getPath(), path);
        assertTrue(Files.isDirectory(new File(path).toPath().getParent()));

        // 非法 sid 不能拼进重定向目标
        for (String bad : new String[]{"../x", "a/b", "a\nx", "a\"x", "a b"}) {
            JarbootException e = assertThrows(JarbootException.class, () -> TaskUtils.getStartupLogPath(bad), bad);
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode(), bad);
        }
    }

    @Test
    void startScriptRejectsIllegalSidEvenWhenServerPathIsSafe() {
        for (String bad : new String[]{"../x", "a/b", "a\\b", "..", "", "a b", "x.y", "中", "a".repeat(65), "\u0000"}) {
            JarbootException e = assertThrows(JarbootException.class, () -> invoke(startBashFile, bad, serverPath.getPath()), bad);
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode(), bad);
            assertTrue(e.getMessage().startsWith("非法的服务sid"), e.getMessage());
        }
        assertThrows(JarbootException.class, () -> invoke(startBashFile, null, serverPath.getPath()));
        assertEquals(0, serverPath.list().length);
    }

    @Test
    void absolutePathResolvesRelativeInsideServiceDirAndRequiresCleanAbsolute() throws Exception {
        File lib = new File(serverPath, "lib");
        assertTrue(lib.mkdirs());
        assertEquals(lib.getPath(), invoke(absolutePath, "lib", serverPath.getPath()));
        assertEquals(lib.getPath(), invoke(absolutePath, "./lib/", serverPath.getPath()));
        assertEquals(serverPath.getPath(), invoke(absolutePath, "missing-dir", serverPath.getPath())); // 不存在 → 服务目录本身
        assertEquals(serverPath.getPath(), invoke(absolutePath, "demo.jar", serverPath.getPath())); // 文件而非目录 → 服务目录本身
        assertEquals(serverPath.toPath().toAbsolutePath().normalize().toString(),
                invoke(absolutePath, serverPath.getAbsolutePath(), serverPath.getPath()));
        assertEquals(serverPath.toPath().toAbsolutePath().normalize().toString(),
                invoke(absolutePath, serverPath.getAbsolutePath() + File.separator, serverPath.getPath()));
        for (String bad : new String[]{"../x", "..", "a/../../x", "..\\x", ""}) {
            JarbootException e = assertThrows(JarbootException.class, () -> invoke(absolutePath, bad, serverPath.getPath()), bad);
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode(), bad);
            assertTrue(e.getMessage().startsWith("非法的路径"), e.getMessage());
        }
        for (String bad : new String[]{serverPath.getAbsolutePath() + "/..", new File(env.home, "work/./x").getAbsolutePath(),
                "   "}) {
            JarbootException e = assertThrows(JarbootException.class, () -> invoke(absolutePath, bad, serverPath.getPath()), bad);
            assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode(), bad);
        }
    }

    @Test
    void initServiceEnvWritesScriptAndRefusesControlCharactersInValues() throws Exception {
        ServiceSetting setting = new ServiceSetting();
        setting.setSid("demo_sid");
        setting.setName("demo 服务");
        setting.setUserDir("admin");
        setting.setApplicationType(CommonConst.JAVA_CMD);
        setting.setPriority(1);
        setting.setDaemon(true);
        setting.setScheduleType("once");
        File bashFile = new File(serverPath, "shell_demo_sid" + ext());
        invoke(initServiceEnv, setting, bashFile);
        assertTrue(bashFile.isFile());
        String content = FileUtils.readFileToString(bashFile, isWindows() ? "GBK" : "UTF-8");
        assertTrue(content.contains(kv("SID", "demo_sid")), content);
        assertTrue(content.contains(kv("SERVICE_NAME", "demo 服务")), content);
        assertTrue(content.contains(kv("SERVICE_APP_TYPE", "java")), content);
        assertTrue(content.contains(kv("SERVICE_DAEMON", "true")), content);
        // 加密环境变量会被追加到脚本中（原密文行）
        String cipher = AesUtils.encrypt("JAVA_OPTS=-Xmx512m");
        Files.write(new File(serverPath, ".boot.env").toPath(), Arrays.asList(cipher, "", AesUtils.encrypt("NO_EQUAL")), StandardCharsets.UTF_8);
        assertEquals(1, SecurityEnvUtils.getEnv(serverPath.getPath()).size());
        assertEquals(1, SecurityEnvUtils.getEnv(bashFile.getParent()).size());
        invoke(initServiceEnv, setting, bashFile);
        content = FileUtils.readFileToString(bashFile, isWindows() ? "GBK" : "UTF-8");
        assertTrue(content.contains(scriptEnvLine(cipher)), content);
        assertFalse(content.contains("NO_EQUAL"), content);

        // 任意一个写入 export/set 行的值含控制字符都必须拒绝，且不写脚本
        setting.setName("demo\nSERVICE_NAME=evil");
        JarbootException e = assertThrows(JarbootException.class, () -> invoke(initServiceEnv, setting, bashFile));
        assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode());
        assertTrue(e.getMessage().contains("服务名不能包含"), e.getMessage());
        setting.setName("demo");
        setting.setUserDir("admin\u0000");
        e = assertThrows(JarbootException.class, () -> invoke(initServiceEnv, setting, bashFile));
        assertTrue(e.getMessage().contains("用户目录不能包含"), e.getMessage());
        setting.setUserDir("admin");
        setting.setScheduleType("once\r\nX: y");
        e = assertThrows(JarbootException.class, () -> invoke(initServiceEnv, setting, bashFile));
        assertTrue(e.getMessage().contains("调度类型不能包含"), e.getMessage());
        setting.setScheduleType("once");
        invoke(initServiceEnv, setting, bashFile); // 恢复合法值后可再次生成
    }
}

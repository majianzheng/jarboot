package io.github.majianzheng.jarboot.service.impl;

import io.github.majianzheng.jarboot.GuardTestEnv;
import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.constant.SettingPropConst;
import io.github.majianzheng.jarboot.api.exception.JarbootRunException;
import io.github.majianzheng.jarboot.api.pojo.ServiceSetting;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.service.UserService;
import io.github.majianzheng.jarboot.utils.SettingUtils;
import io.github.majianzheng.jarboot.task.TaskRunCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 服务配置保存前的输入校验：服务名只能是目录名，启动命令/VM 参数/程序参数/VM 选项文件不得含控制字符，
 * VM 参数文件只能落在服务目录内。
 */
class SettingServiceImplGuardTest {
    private GuardTestEnv env;
    private SettingServiceImpl service;
    private TaskRunCache taskRunCache;
    private Object originUserService;
    private UserService userService;

    @BeforeEach
    void setUp() throws Exception {
        env = GuardTestEnv.create();
        service = new SettingServiceImpl();
        taskRunCache = Mockito.mock(TaskRunCache.class);
        Mockito.when(taskRunCache.isScheduling(Mockito.anyString())).thenReturn(false);
        java.lang.reflect.Field f = SettingServiceImpl.class.getDeclaredField("taskRunCache");
        f.setAccessible(true);
        f.set(service, taskRunCache);
        // SettingUtils.getServicePath(serviceName) 依赖当前登录用户（无登录时用户名 "jarboot"）
        io.github.majianzheng.jarboot.entity.User user = new io.github.majianzheng.jarboot.entity.User();
        user.setUsername("admin");
        user.setUserDir("admin");
        userService = Mockito.mock(UserService.class);
        Mockito.when(userService.findUserByUsername(Mockito.anyString())).thenReturn(user);
        java.lang.reflect.Field uf = SettingUtils.class.getDeclaredField("userService");
        uf.setAccessible(true);
        originUserService = uf.get(null);
        uf.set(null, userService);
    }

    @AfterEach
    void tearDown() {
        try {
            java.lang.reflect.Field uf = SettingUtils.class.getDeclaredField("userService");
            uf.setAccessible(true);
            uf.set(null, originUserService);
        } catch (Exception ignored) {
            // ignore
        }
        env.close();
    }

    private static ServiceSetting valid(String type) {
        ServiceSetting s = new ServiceSetting();
        s.setName("demo");
        s.setApplicationType(type);
        s.setScheduleType(SettingPropConst.SCHEDULE_ONCE);
        if (CommonConst.SHELL_TYPE.equals(type)) {
            s.setCommand("java -jar demo.jar");
        }
        return s;
    }

    /** 反射调用 private checkSetting，把 InvocationTargetException 解包成真正的业务异常 */
    private Throwable check(ServiceSetting s) throws Exception {
        Method m = SettingServiceImpl.class.getDeclaredMethod("checkSetting", ServiceSetting.class);
        m.setAccessible(true);
        try {
            m.invoke(service, s);
            return null;
        } catch (InvocationTargetException e) {
            return e.getCause();
        }
    }

    private static String message(Throwable t) {
        return t == null ? null : t.getMessage();
    }

    @Test
    void checkSettingAcceptsJavaAndShellServices() throws Exception {
        ServiceSetting java = valid(CommonConst.JAVA_CMD);
        java.setVm("-Xmx512m");
        java.setArgs("--spring.profiles.active=prod");
        java.setVmContent("-Xms64m\n-Xmx512m\r\n-Dfile.encoding=UTF-8"); // VM 选项文件天然是多行
        assertEquals(null, check(java));

        ServiceSetting shell = valid(CommonConst.SHELL_TYPE);
        shell.setScheduleType(SettingPropConst.RESTART_CRON);
        shell.setCron("0 0 2 * * ?");
        shell.setCommand("cd bin\njava -jar app.jar"); // 启动命令是 textarea，允许多行
        assertEquals(null, check(shell));
        Mockito.verify(taskRunCache, Mockito.times(2)).isScheduling(Mockito.any());
    }

    @Test
    void checkSettingRejectsMissingOrInvalidBasicFields() throws Exception {
        ServiceSetting s = valid(CommonConst.JAVA_CMD);
        s.setApplicationType("  ");
        assertEquals("应用类型不可为空！", message(check(s)));
        s.setApplicationType("python");
        assertEquals("应用类型仅支持java与shell！", message(check(s)));

        s = valid(CommonConst.JAVA_CMD);
        s.setName("");
        assertEquals("名称不可为空！", message(check(s)));

        for (String bad : new String[]{"../demo", "a/b", "a\\b", ".", "C:\\evil", "de\u0000mo"}) {
            s = valid(CommonConst.JAVA_CMD);
            s.setName(bad);
            Throwable t = check(s);
            assertTrue(t instanceof JarbootRunException, bad + " -> " + t);
            assertTrue(t.getMessage().startsWith("非法的服务名称："), bad + " -> " + t.getMessage().replace("\0", "<NUL>"));
        }

        s = valid(CommonConst.SHELL_TYPE);
        s.setCommand("");
        assertEquals("启动命令不可为空！", message(check(s)));
    }

    @Test
    void checkSettingRejectsControlCharactersInEveryScriptField() throws Exception {
        String[] fields = {"command", "vm", "args", "vmContent"};
        String[] labels = {"启动命令", "VM 参数", "程序参数", "VM 选项文件"};
        boolean[] multiLineAllowed = {true, false, false, true};
        for (int i = 0; i < fields.length; i++) {
            for (String poison : new String[]{"a\u0000b", "a\u007fb", "a\u0008b", "a\u001bb", "a\nb", "a\rb"}) {
                if (multiLineAllowed[i] && (poison.contains("\n") || poison.contains("\r"))) {
                    ServiceSetting ok = valid(CommonConst.SHELL_TYPE);
                    ServiceSetting.class.getMethod("set" + Character.toUpperCase(fields[i].charAt(0)) + fields[i].substring(1), String.class)
                            .invoke(ok, poison);
                    assertEquals(null, check(ok), fields[i] + " 多行合法: " + poison);
                    continue;
                }
                ServiceSetting s = valid(CommonConst.SHELL_TYPE);
                ServiceSetting.class.getMethod("set" + Character.toUpperCase(fields[i].charAt(0)) + fields[i].substring(1), String.class)
                        .invoke(s, poison);
                Throwable t = check(s);
                assertTrue(t instanceof JarbootException, fields[i] + " " + poison + " -> " + t);
                JarbootException e = (JarbootException) t;
                assertEquals(ResultCodeConst.INVALID_PARAM, e.getErrorCode(), fields[i]);
                assertTrue(e.getMessage().contains(labels[i]) && e.getMessage().contains("控制字符"), e.getMessage());
            }
        }
        // 普通空格、中文、引号、分号是合法的脚本参数
        ServiceSetting s = valid(CommonConst.SHELL_TYPE);
        s.setCommand("java -jar \"my app.jar\" --name=中文");
        s.setArgs("a b\tc");
        assertEquals(null, check(s));
    }

    @Test
    void checkSettingRejectsUnknownScheduleTypeAndBrokenCron() throws Exception {
        ServiceSetting s = valid(CommonConst.JAVA_CMD);
        s.setScheduleType("every-day");
        assertEquals("执行计划类型错误！", message(check(s)));
        s.setScheduleType(null);
        assertEquals("执行计划类型错误！", message(check(s)));

        s = valid(CommonConst.JAVA_CMD);
        s.setScheduleType(SettingPropConst.SCHEDULE_CRON);
        s.setCron("");
        assertEquals("cron配置为空！", message(check(s)));
        s.setCron("not a cron");
        assertTrue(check(s) instanceof JarbootRunException);

        s.setCron("0 0/5 * * * ?");
        assertEquals(null, check(s));
    }

    @Test
    void vmOptionFileMustStayInsideServiceDirectory() throws Exception {
        File svc = env.service("admin", "demo");
        assertTrue(svc.toPath().resolve("conf").toFile().mkdirs());
        // 相对路径基于服务目录解析；中文与空格文件名可用；分隔符 / 与 \ 均可
        service.saveVmOptions("demo", "conf/中文 选项.vm", "-Xmx1g");
        assertEquals("-Xmx1g", new String(java.nio.file.Files.readAllBytes(new File(svc, "conf").toPath().resolve("中文 选项.vm")), java.nio.charset.StandardCharsets.UTF_8));
        assertEquals("-Xmx1g", service.getVmOptions("demo", "conf\\中文 选项.vm"));
        service.saveVmOptions("demo", "empty.vm", "");
        assertTrue(!new File(svc, "empty.vm").exists(), "empty content for a new file creates nothing");
        assertEquals("", service.getVmOptions("demo", "missing.vm"));

        // 绝对路径只有落在服务目录内才被接受
        String inside = new File(svc, "abs.vm").getAbsolutePath();
        service.saveVmOptions("demo", inside, "-Dos=true");
        assertEquals("-Dos=true", service.getVmOptions("demo", inside));

        for (String bad : new String[]{"../../outside.vm", "..\\outside.vm", "sub/../../outside.vm",
                new File(env.workspace, "outside.vm").getAbsolutePath(), env.home.getAbsolutePath() + "/outside.vm"}) {
            JarbootException e = assertThrows(JarbootException.class, () -> service.saveVmOptions("demo", bad, "x"), bad);
            assertEquals(ResultCodeConst.VALIDATE_FAILED, e.getErrorCode());
            assertTrue(e.getMessage().contains("非法的VM参数文件路径"), e.getMessage());
            assertThrows(JarbootException.class, () -> service.getVmOptions("demo", bad), bad);
        }
        assertTrue(!new File(env.workspace, "outside.vm").exists() && !new File(env.home, "outside.vm").exists());

        // 服务名本身非法、参数为空
        JarbootRunException e = assertThrows(JarbootRunException.class, () -> service.getVmOptions("../demo", "x.vm"));
        assertTrue(e.getMessage().startsWith("非法的服务名称："));
        assertThrows(JarbootRunException.class, () -> service.saveVmOptions("a/b", "x.vm", "x"));
        assertThrows(JarbootException.class, () -> service.saveVmOptions("", "x.vm", "x"));
        assertThrows(JarbootException.class, () -> service.saveVmOptions("demo", "", "x"));
        // 服务目录不存在时不会自动创建到工作空间之外
        assertThrows(JarbootException.class, () -> service.saveVmOptions("demo", "deep/dir/x.vm", "x"));
    }

    @Test
    void getServiceSettingRejectsBadServiceNameBeforeTouchingDisk() {
        for (String bad : new String[]{"..", "../jarboot", "a/b", "a\\b", ".", "", null}) {
            JarbootRunException e = assertThrows(JarbootRunException.class, () -> service.getServiceSetting(bad), String.valueOf(bad));
            assertTrue(e.getMessage().startsWith("非法的服务名称："), e.getMessage());
        }
    }
}

package io.github.majianzheng.jarboot;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.utils.SettingUtils;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;

/**
 * 服务端路径守卫测试共用的环境：把 workspace/homePath/logDir 都指向临时目录，JARBOOT_HOME 指向临时 home，
 * 用完后 {@link #close()} 恢复原始值。每个字段都单独记录原始值，不会因为用例执行顺序而互相污染。
 */
public final class GuardTestEnv implements AutoCloseable {
    public final File home;
    public final File workspace;
    public final File logs;
    private final String originWorkspace;
    private final String originHomePath;
    private final String originLogDir;
    private final String originJarbootHome;
    private Object originUserService;

    private GuardTestEnv(File home, File workspace, File logs) {
        this.home = home;
        this.workspace = workspace;
        this.logs = logs;
        this.originWorkspace = SettingUtils.getWorkspace();
        this.originHomePath = getStatic("homePath");
        this.originLogDir = getStatic("logDir");
        this.originJarbootHome = System.getProperty(CommonConst.JARBOOT_HOME);
    }

    public static GuardTestEnv create() {
        try {
            File home = Files.createTempDirectory("jarboot-guard-env").toFile();
            File workspace = new File(home, "workspace");
            File logs = new File(home, "logs");
            checkState(workspace.mkdirs(), "mkdir workspace");
            checkState(logs.mkdirs(), "mkdir logs");
            GuardTestEnv env = new GuardTestEnv(home, workspace, logs);
            // AesUtils 启动时从 JARBOOT_HOME/.cache 读取密钥文件
            System.setProperty(CommonConst.JARBOOT_HOME, home.getAbsolutePath());
            env.setStatic("homePath", home.getAbsolutePath());
            env.setStatic("logDir", logs.getAbsolutePath());
            env.setWorkspace(workspace.getAbsolutePath());
            return env;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public File service(String userDir, String serviceName) {
        File dir = new File(new File(workspace, userDir), serviceName);
        checkState(dir.mkdirs(), "mkdir service");
        return dir;
    }

    /**
     * 模拟当前登录用户（SettingUtils.getServicePath(serviceName) 等会用到当前用户目录）
     */
    public void loginAs(String userDir) {
        try {
            io.github.majianzheng.jarboot.entity.User user = new io.github.majianzheng.jarboot.entity.User();
            user.setUsername(userDir);
            user.setUserDir(userDir);
            io.github.majianzheng.jarboot.service.UserService userService =
                    org.mockito.Mockito.mock(io.github.majianzheng.jarboot.service.UserService.class);
            org.mockito.Mockito.when(userService.findUserByUsername(org.mockito.Mockito.anyString())).thenReturn(user);
            Field field = SettingUtils.class.getDeclaredField("userService");
            field.setAccessible(true);
            if (originUserService == null) {
                originUserService = field.get(null);
            }
            field.set(null, userService);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void checkState(boolean ok, String msg) {
        if (!ok) {
            throw new IllegalStateException(msg);
        }
    }

    @Override
    public void close() {
        if (originUserService != null) {
            try {
                Field field = SettingUtils.class.getDeclaredField("userService");
                field.setAccessible(true);
                field.set(null, originUserService);
            } catch (Exception ignored) {
                // ignore
            }
        }
        setWorkspace(originWorkspace);
        setStatic("homePath", originHomePath);
        setStatic("logDir", originLogDir);
        if (null == originJarbootHome) {
            System.clearProperty(CommonConst.JARBOOT_HOME);
        } else {
            System.setProperty(CommonConst.JARBOOT_HOME, originJarbootHome);
        }
        try {
            FileUtils.deleteDirectory(home);
        } catch (Exception ignored) {
            // Windows 下文件可能被占用，忽略
        }
    }

    private void setWorkspace(String path) {
        try {
            Field field = SettingUtils.class.getDeclaredField("GLOBAL_SETTING");
            field.setAccessible(true);
            Object setting = field.get(null);
            setting.getClass().getMethod("setWorkspace", String.class).invoke(setting, path);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String getStatic(String name) {
        try {
            Field field = SettingUtils.class.getDeclaredField(name);
            field.setAccessible(true);
            return (String) field.get(null);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void setStatic(String name, String value) {
        try {
            Field field = SettingUtils.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

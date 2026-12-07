package io.github.majianzheng.jarboot.tools.common;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.common.AnsiLog;
import io.github.majianzheng.jarboot.common.CacheDirHelper;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.PidFileHelper;
import io.github.majianzheng.jarboot.common.utils.HttpUtils;
import io.github.majianzheng.jarboot.common.utils.OSUtils;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.common.utils.VMUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.InputStream;
import java.security.CodeSource;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * @author majianzheng
 */
@Slf4j
public class Utils {
    public static String getJarbootHome() {
        String jarbootHome = System.getenv(CommonConst.JARBOOT_HOME);
        if (StringUtils.isEmpty(jarbootHome)) {
            CodeSource codeSource = Utils.class.getProtectionDomain().getCodeSource();
            try {
                File agentJarFile = new File(codeSource.getLocation().toURI().getSchemeSpecificPart());
                jarbootHome = agentJarFile.getParentFile().getParentFile().getPath();
            } catch (Exception e) {
                throw new JarbootException("Get current path failed!" + e.getMessage(), e);
            }
        }
        if (StringUtils.isEmpty(jarbootHome)) {
            throw new JarbootException(CommonConst.JARBOOT_HOME + " env is not set!");
        }
        File home = FileUtils.getFile(jarbootHome);
        if (home.isDirectory()) {
            String homePath = home.getAbsolutePath();
            String cache = homePath + File.separator + ".cache";
            System.setProperty("pty4j.tmpdir", cache);
            System.setProperty("java.io.tmpdir", cache);
            System.setProperty("java.tmp.dir", cache);
            jarbootHome = homePath;
            System.setProperty(CommonConst.JARBOOT_HOME, jarbootHome);
        }
        return jarbootHome;
    }

    /**
     * 从server信息文件中获取服务地址，不存在或异常时回退本地默认端口
     * @return 类似 http://127.0.0.1:9899
     */
    public static String resolveServerHost() {
        String host = getServerInfoHost();
        if (StringUtils.isEmpty(host)) {
            host = CommonConst.HTTP + "127.0.0.1:" + CommonConst.DEFAULT_PORT;
        } else {
            if (!host.startsWith(CommonConst.HTTP) && !host.startsWith(CommonConst.HTTPS)) {
                host = CommonConst.HTTP + host;
            }
        }
        return host;
    }

    /**
     * 读取server信息文件中的host
     * @return host or null
     */
    public static String getServerInfoHost() {
        File info = CacheDirHelper.getServerInfoFile();
        if (!info.exists()) {
            return null;
        }
        Properties properties = new Properties();
        try (InputStream is = FileUtils.openInputStream(info)) {
            properties.load(is);
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            return null;
        }
        String host = properties.getProperty(CommonConst.HOST_KEY);
        return StringUtils.isEmpty(host) ? null : host;
    }

    /**
     * 探测Jarboot服务是否可用（HTTP）
     * @param host 类似 http://127.0.0.1:9899
     * @return 运行时信息，失败返回null
     */
    public static ServerRuntimeInfo getRuntimeInfo(String host) {
        if (StringUtils.isEmpty(host)) {
            return null;
        }
        try {
            String url = host + CommonConst.SERVER_RUNTIME_CONTEXT;
            ServerRuntimeInfo runtimeInfo = HttpUtils.getObj(url, ServerRuntimeInfo.class, null);
            if (null != runtimeInfo && StringUtils.isNotEmpty(runtimeInfo.getVersion())) {
                return runtimeInfo;
            }
        } catch (Exception e) {
            log.trace("probe jarboot server {} failed: {}", host, e.getMessage());
        }
        return null;
    }

    /**
     * 服务是否运行中（HTTP探活成功且版本非空）
     * @param host 服务地址
     * @return 是否运行
     */
    public static boolean isServerRunning(String host) {
        return null != getRuntimeInfo(host);
    }

    /**
     * 兼容旧实现：探活服务并打印版本/OS/PID信息
     * @return 是否运行
     */
    public static boolean isStarted() {
        String host = resolveServerHost();
        ServerRuntimeInfo runtimeInfo = getRuntimeInfo(host);
        if (null == runtimeInfo) {
            return false;
        }
        AnsiLog.println("Jarboot version：{}", runtimeInfo.getVersion());
        AnsiLog.println("OS: {} {}", runtimeInfo.getOs(), Boolean.TRUE.equals(runtimeInfo.getInDocker()) ? "Docker" : "");
        AnsiLog.println("Pid: {}", runtimeInfo.getPid());
        return true;
    }

    /**
     * 进程终止（Windows: taskkill 进程树; Linux: kill -> kill -9）
     * @param pid 进程PID
     * @param force 是否强制
     * @return 执行是否成功
     */
    public static boolean killProcess(String pid, boolean force) {
        if (StringUtils.isEmpty(pid) || !VMUtils.isAlive(pid)) {
            return false;
        }
        try {
            String[] command;
            if (OSUtils.isWindows()) {
                command = force ? new String[]{"taskkill", "/F", "/T", "/PID", pid} : new String[]{ "taskkill", "/T", "/PID", pid};
            } else {
                command = new String[]{"kill", force ? "-9" : "-TERM", pid};
            }
            Process process = new ProcessBuilder().command(command).start();
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            log.error("kill process {} failed: {}", pid, e.getMessage());
            return false;
        }
    }

    /**
     * 根据命令行关键字查找真实PID（优先ProcessHandle，不依赖Attach）
     * @param keyword 关键字
     * @return PID or null
     */
    public static String findPidByCommand(String keyword) {
        return VMUtils.findPidByCommand(keyword);
    }

    private Utils() {}
}

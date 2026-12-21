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
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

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
     * 进程终止。
     * <p>Windows：终止目标及其后代（进程树），但<b>保留当前进程及其全部祖先</b>。
     * 在线升级时本工具由服务端派生（server -> 升级助手 -> cmd -> 本进程），不能用 taskkill /T，
     * 否则升级脚本会在"关闭系统"这一步被连带杀掉，系统再也起不来。
     * <p>Linux：kill -TERM / kill -9（仅目标进程，子进程会被 init 接管，升级脚本得以继续）。
     *
     * @param pid 进程PID
     * @param force 是否强制
     * @return 执行是否成功
     */
    public static boolean killProcess(String pid, boolean force) {
        if (StringUtils.isEmpty(pid) || !VMUtils.isAlive(pid)) {
            return false;
        }
        try {
            if (OSUtils.isWindows()) {
                return killTreeExceptSelf(pid.trim(), force);
            }
            return runCommand(new String[]{"kill", force ? "-9" : "-TERM", pid.trim()});
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            log.error("kill process {} failed: {}", pid, e.getMessage());
            return false;
        }
    }

    /**
     * Windows：终止进程树，但跳过当前进程及其祖先链（即本工具所在的进程链）。
     * 不使用 taskkill /T，因为它会把整棵树（含正在执行的本进程及其 cmd 包装层）一起杀掉。
     *
     * @param pid   根进程PID
     * @param force 是否强制
     * @return 根进程是否已终止
     */
    private static boolean killTreeExceptSelf(String pid, boolean force) throws Exception {
        ProcessHandle root = null;
        try {
            root = ProcessHandle.of(Long.parseLong(pid)).orElse(null);
        } catch (NumberFormatException e) {
            // 非数字PID，走 taskkill 兜底（不带 /T）
        }
        if (null == root) {
            String[] command = force ? new String[]{"taskkill", "/F", "/PID", pid} : new String[]{"taskkill", "/PID", pid};
            return runCommand(command);
        }
        // 当前进程及其全部祖先：升级链（server -> 升级助手 -> cmd -> 本进程）必须存活
        Set<Long> keep = new HashSet<>();
        ProcessHandle cur = ProcessHandle.current();
        while (null != cur && keep.add(cur.pid())) {
            cur = cur.parent().orElse(null);
        }
        // 先快照后代：根进程终止后父子关系可能无法再获取
        List<ProcessHandle> descendants = root.descendants().collect(Collectors.toList());
        boolean stopped = root.destroyForcibly() || !root.isAlive();
        for (ProcessHandle child : descendants) {
            if (keep.contains(child.pid()) || !child.isAlive()) {
                continue;
            }
            if (force) {
                child.destroyForcibly();
            } else {
                child.destroy();
            }
        }
        return stopped;
    }

    private static boolean runCommand(String[] command) throws Exception {
        Process process = new ProcessBuilder().command(command).start();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly();
        }
        return true;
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

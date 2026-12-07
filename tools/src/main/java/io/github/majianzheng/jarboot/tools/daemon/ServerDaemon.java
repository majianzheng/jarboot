package io.github.majianzheng.jarboot.tools.daemon;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.common.CacheDirHelper;
import io.github.majianzheng.jarboot.common.PidFileHelper;
import io.github.majianzheng.jarboot.common.utils.OSUtils;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.common.utils.VMUtils;
import io.github.majianzheng.jarboot.tools.common.Utils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.nio.channels.FileLock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 进程守护：检测jarboot服务存活状态，异常退出后自动拉起
 * @author mazheng
 */
@Slf4j
public class ServerDaemon {
    /** 状态检测间隔(ms) */
    private static final long CHECK_INTERVAL_MS = 10_000L;
    /** 自动重启的最小间隔(ms)，防止频繁重启 */
    private static final long RESTART_INTERVAL_MS = 30_000L;
    /** 等待服务启动完成的最大时间(ms) */
    private static final long WAIT_STARTUP_MAX_MS = 180_000L;

    public static void main(String[] args) {
        if (StringUtils.isEmpty(Utils.getJarbootHome())) {
            log.error("JARBOOT_HOME is not set!");
            return;
        }
        log.info("Jarboot守护进程启动...");
        FileLock daemonLock = null;
        try {
            daemonLock = CacheDirHelper.singleDaemonTryLock();
            if (null == daemonLock) {
                log.error("守护进程(PID: {})已在运行中!", PidFileHelper.getDaemonPid());
                return;
            }
            // 清理可能残留的pid文件后写入当前pid
            PidFileHelper.deleteDaemonPidFile();
            PidFileHelper.writeDaemonPid();
            daemonLoop();
        } catch (Exception e) {
            log.error("守护进程异常退出", e);
        } finally {
            if (null != daemonLock) {
                try {
                    daemonLock.release();
                } catch (Exception e) {
                    // ignore
                }
                PidFileHelper.deleteDaemonPidFile();
            }
        }
    }

    private static void daemonLoop() {
        if (CacheDirHelper.hasShutdownFlag()) {
            log.info("停止标志已存在，守护进程直接退出");
            return;
        }
        // 启动初期先等待现有服务就绪（若正在启动中则等待，不重复拉起）
        boolean serverUp = awaitServerUp(WAIT_STARTUP_MAX_MS);
        if (serverUp) {
            log.info("检测到Jarboot服务已启动，进入守护模式(PID: {})", PidFileHelper.getServerPid());
        }
        long lastRestart = 0L;
        while (!CacheDirHelper.hasShutdownFlag()) {
            safeSleep(CHECK_INTERVAL_MS);
            if (CacheDirHelper.hasShutdownFlag()) {
                break;
            }
            serverUp = isServerUp();
            if (serverUp) {
                continue;
            }
            // 服务进程存在（启动中/卡死），等待
            if (isServerProcessAlive()) {
                log.info("Jarboot服务进程存在但尚未就绪(PID: {})，等待中...", PidFileHelper.getServerPid());
                continue;
            }
            long now = System.currentTimeMillis();
            if (now - lastRestart < RESTART_INTERVAL_MS) {
                continue;
            }
            lastRestart = now;
            if (CacheDirHelper.hasShutdownFlag()) {
                break;
            }
            log.warn("Jarboot服务未运行，尝试自动启动...");
            boolean started = startServer();
            if (started) {
                serverUp = awaitServerUp(WAIT_STARTUP_MAX_MS);
                log.info("Jarboot服务自动启动{}", serverUp ? "成功" : "失败，等待下轮重试");
                lastRestart = now;
            }
        }
        log.info("收到停止标志，守护进程退出");
    }

    /**
     * 服务是否可用（HTTP探活）
     * @return 是否可用
     */
    private static boolean isServerUp() {
        String host = Utils.resolveServerHost();
        ServerRuntimeInfo runtimeInfo = Utils.getRuntimeInfo(host);
        if (null != runtimeInfo) {
            return true;
        }
        // server信息文件中的host可能不可达，再尝试本地回环地址
        String localHost = CommonConst.HTTP + "127.0.0.1:" + extractPort(host);
        return Utils.isServerRunning(localHost);
    }

    /**
     * 服务进程是否存活（依据pid文件）
     * @return 是否存活
     */
    private static boolean isServerProcessAlive() {
        return VMUtils.isAlive(PidFileHelper.getServerPid());
    }

    /**
     * 等待服务启动完成
     * @param maxWaitMs 最大等待时间
     * @return 是否就绪
     */
    private static boolean awaitServerUp(long maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        while (System.currentTimeMillis() < deadline) {
            safeSleep(3_000L);
            if (CacheDirHelper.hasShutdownFlag()) {
                return false;
            }
            if (isServerUp()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 启动jarboot服务（独立进程，不阻塞）
     * @return 是否成功拉起进程
     */
    private static boolean startServer() {
        String home = Utils.getJarbootHome();
        List<String> cmd = buildServerCommand(home);
        try {
            ProcessBuilder builder = new ProcessBuilder(cmd);
            builder.directory(FileUtils.getFile(home));
            // 将启动输出重定向到日志文件，便于排查启动失败原因
            File out = FileUtils.getFile(home, "logs", "daemon-server.out.log");
            if (!out.getParentFile().exists()) {
                FileUtils.forceMkdir(out.getParentFile());
            }
            builder.redirectErrorStream(true);
            builder.redirectOutput(ProcessBuilder.Redirect.appendTo(out));
            builder.start();
            log.info("Jarboot服务启动进程已发起，等待就绪...");
            return true;
        } catch (Exception e) {
            log.error("Jarboot服务启动失败", e);
            return false;
        }
    }

    private static List<String> buildServerCommand(String home) {
        List<String> cmd = new ArrayList<>();
        String javaBin = OSUtils.isWindows() ? "javaw" : "java";
        String javaHome = System.getenv("JAVA_HOME");
        if (StringUtils.isNotEmpty(javaHome)) {
            cmd.add(FileUtils.getFile(javaHome, "bin", javaBin).getAbsolutePath());
        } else {
            cmd.add(javaBin);
        }
        cmd.addAll(Arrays.asList(
                "-Xms512m", "-Xmx1g", "-XX:+UseG1GC", "-XX:MaxGCPauseMillis=5000",
                "-XX:-OmitStackTraceInFastThrow",
                "-Djdk.attach.allowAttachSelf=true",
                "-Dloader.path=" + FileUtils.getFile(home, "components", "lib") + "," + FileUtils.getFile(home, "plugins", "server"),
                "-Dfile.encoding=UTF-8",
                "-Djava.io.tmpdir=.cache",
                "-jar", FileUtils.getFile(home, "components", "jarboot-server.jar").getAbsolutePath(),
                "jarboot.jarboot"));
        return cmd;
    }

    /**
     * 从host中提取端口
     * @param host 类似 http://127.0.0.1:9899
     * @return 端口
     */
    private static int extractPort(String host) {
        try {
            // IPv6 字面量的端口在 "]:" 之后，不能用 lastIndexOf(':')（会落在 ::1 内部）
            int index = host.lastIndexOf("]:");
            if (index >= 0) {
                return Integer.parseInt(host.substring(index + 2).trim());
            }
            index = host.lastIndexOf(':');
            if (index > 0 && index < host.length() - 1) {
                return Integer.parseInt(host.substring(index + 1));
            }
        } catch (Exception e) {
            // ignore
        }
        return CommonConst.DEFAULT_PORT;
    }

    private static void safeSleep(long millis) {
        try {
            TimeUnit.MILLISECONDS.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

package io.github.majianzheng.jarboot.tools.shell;

import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.common.AnsiLog;
import io.github.majianzheng.jarboot.common.CacheDirHelper;
import io.github.majianzheng.jarboot.common.PidFileHelper;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.common.utils.VMUtils;
import io.github.majianzheng.jarboot.tools.common.Utils;
import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.TimeUnit;

/**
 * 终止服务：先通知守护进程停止拉起服务，再终止daemon与server进程
 * @author mazheng
 */
@Slf4j
public class Shutdown {
    private static final String SERVER_KEYWORD = "jarboot.jarboot";
    /** 等待进程退出的最大时间(ms) */
    private static final long MAX_WAIT_EXIT = 30_000L;

    public static void main(String[] args) {
        Utils.getJarbootHome();
        AnsiLog.println("Stopping jarboot...");
        // 先写停止标志，防止守护进程在停止期间拉起服务
        CacheDirHelper.createShutdownFlag();
        String daemonPid = stopDaemon();
        String serverPid = stopServer();
        // 清理
        PidFileHelper.deleteDaemonPidFile();
        PidFileHelper.deleteServerPidFile();
        CacheDirHelper.clearShutdownFlag();
        int exitCode = 0;
        if (null == daemonPid) {
            AnsiLog.info("daemon is not running.");
        } else if (VMUtils.isAlive(daemonPid)) {
            AnsiLog.error("daemon (PID: {}) is still running, stop failed!", daemonPid);
            exitCode = 1;
        } else {
            AnsiLog.info("daemon stopped.");
        }
        if (null == serverPid) {
            AnsiLog.info("server is not running.");
        } else if (VMUtils.isAlive(serverPid)) {
            AnsiLog.error("server (PID: {}) is still running, stop failed!", serverPid);
            exitCode = 1;
        } else {
            AnsiLog.info("server stopped.");
        }
        AnsiLog.println("Jarboot stopped.");
        if (0 != exitCode) {
            // 非零退出码告知调用方（如 upgrade 脚本）：服务未真正停止，不得继续替换文件
            System.exit(exitCode);
        }
    }

    /**
     * 停止守护进程
     * @return 尝试停止的守护进程PID，未运行返回null
     */
    private static String stopDaemon() {
        // 通过文件锁判定守护是否运行
        if (!daemonRunning()) {
            return null;
        }
        String pid = PidFileHelper.getDaemonPid();
        if (!VMUtils.isAlive(pid)) {
            pid = VMUtils.findPidByCommand("ServerDaemon");
        }
        if (StringUtils.isEmpty(pid)) {
            return null;
        }
        AnsiLog.info("Killing jarboot daemon (PID: {})...", pid);
        killAndWait(pid, true);
        return pid;
    }

    /**
     * 守护进程是否在运行（daemon.lock 是否被持有）
     * @return true 运行中
     */
    private static boolean daemonRunning() {
        java.nio.channels.FileLock lock = null;
        try {
            lock = CacheDirHelper.singleDaemonTryLock();
            // tryLock成功说明无人持有
            return null == lock;
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            return false;
        } finally {
            if (null != lock) {
                try {
                    lock.release();
                } catch (Exception e) {
                    // ignore
                }
            }
        }
    }

    /**
     * 停止服务端进程
     * @return 尝试停止的服务端PID，未运行返回null
     */
    private static String stopServer() {
        String host = Utils.resolveServerHost();
        ServerRuntimeInfo runtimeInfo = Utils.getRuntimeInfo(host);
        String pid = null;
        if (null != runtimeInfo && StringUtils.isNotEmpty(runtimeInfo.getPid())) {
            pid = runtimeInfo.getPid();
        } else {
            pid = PidFileHelper.getServerPid();
            if (!VMUtils.isAlive(pid)) {
                pid = VMUtils.findPidByCommand(SERVER_KEYWORD);
            }
        }
        if (!VMUtils.isAlive(pid)) {
            pid = findServerFromAncestors();
        }
        if (StringUtils.isEmpty(pid) || !VMUtils.isAlive(pid)) {
            return null;
        }
        AnsiLog.info("Killing jarboot server (PID: {})...", pid);
        killAndWait(pid, true);
        return pid;
    }

    /**
     * 兜底：在线升级时服务端就是本进程的祖先（server -> 升级助手 -> cmd -> 本进程），
     * HTTP/pid 文件/全量扫描都找不到时沿祖先链按命令行关键字查找，避免误判"未运行"后在服务仍在运行时替换文件。
     * @return 服务端PID or null
     */
    private static String findServerFromAncestors() {
        // 在线升级时服务端通过环境变量显式告知自身 PID（仅当它确实是本进程的祖先时才采信）
        String hinted = System.getenv(CommonConst.JARBOOT_SERVER_PID);
        ProcessHandle cur = ProcessHandle.current().parent().orElse(null);
        while (null != cur) {
            String pid = String.valueOf(cur.pid());
            String commandLine = cur.info().commandLine().orElse(StringUtils.EMPTY);
            if (pid.equals(hinted) || commandLine.contains(SERVER_KEYWORD) || commandLine.contains("jarboot-server.jar")) {
                return String.valueOf(cur.pid());
            }
            cur = cur.parent().orElse(null);
        }
        return null;
    }

    /**
     * 终止进程并等待退出，超时强制
     * @param pid 进程PID
     * @param force 是否强制
     */
    private static void killAndWait(String pid, boolean force) {
        if (!Utils.killProcess(pid, force)) {
            log.warn("Kill process {} failed.", pid);
        }
        long deadline = System.currentTimeMillis() + MAX_WAIT_EXIT;
        while (VMUtils.isAlive(pid) && System.currentTimeMillis() < deadline) {
            try {
                TimeUnit.SECONDS.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }
}

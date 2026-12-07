package io.github.majianzheng.jarboot.tools.shell;

import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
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
        boolean daemonStopped = stopDaemon();
        boolean serverStopped = stopServer();
        // 清理
        PidFileHelper.deleteDaemonPidFile();
        PidFileHelper.deleteServerPidFile();
        CacheDirHelper.clearShutdownFlag();
        if (daemonStopped) {
            AnsiLog.info("daemon stopped.");
        } else {
            AnsiLog.info("daemon is not running.");
        }
        if (serverStopped) {
            AnsiLog.info("server stopped.");
        } else {
            AnsiLog.info("server is not running.");
        }
        AnsiLog.println("Jarboot stopped.");
    }

    private static boolean stopDaemon() {
        // 通过文件锁判定守护是否运行
        if (!daemonRunning()) {
            return false;
        }
        String pid = PidFileHelper.getDaemonPid();
        if (!VMUtils.isAlive(pid)) {
            pid = VMUtils.findPidByCommand("ServerDaemon");
        }
        if (StringUtils.isEmpty(pid)) {
            return false;
        }
        AnsiLog.info("Killing jarboot daemon (PID: {})...", pid);
        killAndWait(pid, true);
        return true;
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

    private static boolean stopServer() {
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
        if (StringUtils.isEmpty(pid) || !VMUtils.isAlive(pid)) {
            return false;
        }
        AnsiLog.info("Killing jarboot server (PID: {})...", pid);
        killAndWait(pid, true);
        return true;
    }

    /**
     * 终止进程并等待退出，超时强制
     * @param pid 进程PID
     * @param force 是否强制
     */
    private static void killAndWait(String pid, boolean force) {
        Utils.killProcess(pid, force);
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

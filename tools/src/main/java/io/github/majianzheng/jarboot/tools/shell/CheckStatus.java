package io.github.majianzheng.jarboot.tools.shell;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.pojo.ServerRuntimeInfo;
import io.github.majianzheng.jarboot.common.AnsiLog;
import io.github.majianzheng.jarboot.common.CacheDirHelper;
import io.github.majianzheng.jarboot.common.PidFileHelper;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.common.utils.VMUtils;
import io.github.majianzheng.jarboot.tools.common.Utils;
import lombok.extern.slf4j.Slf4j;

import java.nio.channels.FileLock;

/**
 * 检查服务状态
 * 判定依据：
 *  - daemon: 文件锁是否被持有 + pid 存活 + 命令行关键字
 *  - server: HTTP探活优先，其次pid文件进程存活
 * @author mazheng
 */
@Slf4j
public class CheckStatus {
    private static final String DAEMON_KEYWORD = "ServerDaemon";

    public static void main(String[] args) {
        Utils.getJarbootHome();
        String daemonStatus = checkDaemon();
        String serverStatus = checkServer();
        AnsiLog.println("Status:");
        AnsiLog.println("  [daemon]    {}", daemonStatus);
        AnsiLog.println("  [server]    {}", serverStatus);
    }

    private static String checkDaemon() {
        // 依据 daemon.lock 是否被持有判定守护是否存活，重名文件锁最可靠
        FileLock lock = null;
        try {
            lock = CacheDirHelper.singleDaemonTryLock();
            if (null == lock) {
                // 锁被持有，守护运行中，取真实pid（pid文件优先，命令行兜底）
                String pid = PidFileHelper.getDaemonPid();
                if (!VMUtils.isAlive(pid)) {
                    pid = VMUtils.findPidByCommand(DAEMON_KEYWORD);
                }
                if (StringUtils.isEmpty(pid)) {
                    return AnsiLog.green("running") + " (PID: unknown)";
                }
                return AnsiLog.green("running") + " (PID: " + pid + ")";
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            return AnsiLog.red("dead") + " (check failed)";
        } finally {
            if (null != lock) {
                try {
                    lock.release();
                } catch (Exception e) {
                    // ignore
                }
            }
        }
        return AnsiLog.red("dead");
    }

    private static String checkServer() {
        String host = Utils.resolveServerHost();
        ServerRuntimeInfo runtimeInfo = Utils.getRuntimeInfo(host);
        if (null != runtimeInfo) {
            String pid = StringUtils.isNotEmpty(runtimeInfo.getPid()) ? runtimeInfo.getPid() : "unknown";
            return String.format("%s (PID: %s, version: %s, host: %s)",
                    AnsiLog.green("running"), pid, runtimeInfo.getVersion(), extractHost(host));
        }
        // HTTP不可达，再看进程
        String pid = PidFileHelper.getServerPid();
        if (VMUtils.isAlive(pid)) {
            return String.format("%s (PID: %s, wait for ready...)", AnsiLog.yellow("starting"), pid);
        }
        // 兜底：按命令行查找
        pid = VMUtils.findPidByCommand("jarboot.jarboot");
        if (StringUtils.isNotEmpty(pid)) {
            return String.format("%s (PID: %s)", AnsiLog.yellow("starting"), pid);
        }
        return AnsiLog.red("dead");
    }

    private static String extractHost(String host) {
        if (host.startsWith(CommonConst.HTTP)) {
            return host.substring(CommonConst.HTTP.length());
        }
        if (host.startsWith(CommonConst.HTTPS)) {
            return host.substring(CommonConst.HTTPS.length());
        }
        return host;
    }
}

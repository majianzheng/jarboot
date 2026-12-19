package io.github.majianzheng.jarboot.common;

import io.github.majianzheng.jarboot.api.exception.JarbootRunException;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.ArrayList;
import java.util.List;

/**
 * @author majianzheng
 */
public class PidFileHelper {
    private static final String PID_EXT = ".pid";
    /**
     * sid 只能是 createSid 生成的 "service-<hex>" 之类的普通标识符，
     * 绝不允许含路径分隔符或 ..，防止拼进 pid 文件名后越界写到 pid 目录之外。
     */
    private static final Pattern SID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    public static final String PID;
    public static final String INSTANCE_NAME;
    static {
        INSTANCE_NAME = java.lang.management.ManagementFactory.getRuntimeMXBean().getName();
        int index = INSTANCE_NAME.indexOf('@');
        PID = INSTANCE_NAME.substring(0, index);
    }

    /**
     * 校验 sid 合法后得到 pid 目录下的 pid 文件；sid 非法时返回 null（调用方跳过处理）。
     */
    private static File getPidFile(String sid) {
        if (null == sid || !SID_PATTERN.matcher(sid).matches()) {
            AnsiLog.warn("Illegal sid, ignore operating pid file: {}", String.valueOf(sid));
            return null;
        }
        File dir = CacheDirHelper.getPidDir();
        return dir.toPath().resolve(sid + PID_EXT).normalize().toFile();
    }

    public static void writePidFile(String sid) {
        //写入pid
        File pidFile = getPidFile(sid);
        if (null == pidFile) {
            return;
        }
        File dir = pidFile.getParentFile();
        try {
            if (!dir.exists()) {
                FileUtils.forceMkdir(dir);
            }
            FileUtils.writeStringToFile(pidFile, PID, StandardCharsets.UTF_8);
            pidFile.deleteOnExit();
        } catch (IOException e) {
            //ignore
        }
    }

    public static List<String> getAllSid() {
        File dir = CacheDirHelper.getPidDir();
        String[] pidFileNames = dir.list();
        List<String> sidList = new ArrayList<>();
        if (null == pidFileNames) {
            return sidList;
        }
        for (String name : pidFileNames) {
            if (name.endsWith(PID_EXT)) {
                String sid = name.replace(PID_EXT, StringUtils.EMPTY);
                sidList.add(sid);
            }
        }
        return sidList;
    }

    public static String getServerPidString(String sid) {
        File pidFile = getPidFile(sid);
        String pid = StringUtils.EMPTY;
        if (null == pidFile) {
            return pid;
        }
        if (!pidFile.exists()) {
            return pid;
        }
        if (!pidFile.isFile()) {
            //若不是文件类型，则清除该不合法的文件夹
            try {
                FileUtils.forceDelete(pidFile);
            } catch (Exception exception) {
                //ignore
                return pid;
            }
        }
        try {
            return FileUtils.readFileToString(pidFile, StandardCharsets.UTF_8);
        } catch (Exception exception) {
            //ignore
        }
        return pid;
    }

    public static void deletePidFile(String sid) {
        File pid = getPidFile(sid);
        if (null == pid) {
            return;
        }
        if (!pid.exists()) {
            return;
        }
        try {
            FileUtils.forceDelete(pid);
        } catch (Exception exception) {
            //ignore
        }
    }

    public static void writeServerPid() {
        try {
            FileUtils.writeStringToFile(CacheDirHelper.getServerPidFile(), PID, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new JarbootRunException(e);
        }
    }

    public static void writeDaemonPid() {
        try {
            FileUtils.writeStringToFile(CacheDirHelper.getDaemonPidFile(), PID, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new JarbootRunException(e);
        }
    }

    public static String getServerPid() {
        try {
            return FileUtils.readFileToString(CacheDirHelper.getServerPidFile(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            // ignore
        }
        return StringUtils.EMPTY;
    }

    public static String getDaemonPid() {
        try {
            return FileUtils.readFileToString(CacheDirHelper.getDaemonPidFile(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            // ignore
        }
        return StringUtils.EMPTY;
    }

    public static void deleteServerPidFile() {
        FileUtils.deleteQuietly(CacheDirHelper.getServerPidFile());
    }

    public static void deleteDaemonPidFile() {
        FileUtils.deleteQuietly(CacheDirHelper.getDaemonPidFile());
    }

    private PidFileHelper() {}
}

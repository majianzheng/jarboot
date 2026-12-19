package io.github.majianzheng.jarboot.tools.client;

import io.github.majianzheng.jarboot.common.AnsiLog;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.JarbootThreadFactory;
import io.github.majianzheng.jarboot.common.utils.OSUtils;
import io.github.majianzheng.jarboot.common.utils.StringUtils;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.util.concurrent.TimeUnit;

/**
 * 控制台终端：执行shell命令并回显输出（Windows: cmd /d，Linux: bash）
 * 完成后通过随机标记判定，避免固定等待时机不准造成的乱串行
 * @author mazheng
 */
@SuppressWarnings({"java:S106", "java:S2274", "java:S3776", "java:S1170"})
public class InnerConsole {
    private static final InnerConsole CONSOLE = new InnerConsole();
    private static final String DONE_PREFIX = "JB_DONE_";
    private static final String DIR_PREFIX = "JB_DIR_";
    /** 等待命令完成的最大时间(ms)，超时后认为命令可能在后台运行，不再阻塞 */
    private static final long EXEC_TIMEOUT_MS = 600_000L;
    private Process process;
    private Thread readerThread;
    private Thread errorThread;
    private OutputStream outputStream;
    private volatile boolean running;
    private volatile boolean getWorkDirRunning;
    private volatile String workDir;
    private final Object monitor = new Object();

    public static InnerConsole getInstance() {
        return CONSOLE;
    }

    public synchronized void init() {
        try {
            String[] cmd = {"/bin/bash", "-l"};
            if (OSUtils.isWindows()) {
                // /q 静默，/d 跳过AutoRun，保持shell稳定
                cmd = new String[]{"cmd", "/d", "/q"};
            }
            process = new ProcessBuilder().command(cmd).start();
            outputStream = process.getOutputStream();
            readerThread = JarbootThreadFactory
                    .createThreadFactory("terminal-", true)
                    .newThread(this::run);
            readerThread.start();
            errorThread = JarbootThreadFactory
                    .createThreadFactory("terminal-error-", true)
                    .newThread(this::runError);
            errorThread.start();
        } catch (Exception e) {
            throw new JarbootException(e.getMessage(), e);
        }
    }

    public boolean isAlive() {
        return null != process && process.isAlive();
    }

    public String getWordDir() {
        getWorkDirRunning = true;
        workDir = "";
        exec(OSUtils.isWindows() ? "cd" : "pwd");
        getWorkDirRunning = false;
        return StringUtils.isEmpty(workDir) ? System.getProperty("user.dir") : workDir;
    }

    public synchronized void exec(String cmd) {
        if (null == process || !process.isAlive()) {
            return;
        }
        if (StringUtils.isEmpty(cmd)) {
            return;
        }
        if (running) {
            AnsiLog.println("Command is still running, will be interrupted...");
            destroy();
            init();
        }
        final String token = DONE_PREFIX + System.nanoTime() + "_" + Long.toHexString(System.nanoTime());
        final String dirToken = DIR_PREFIX + token.substring(DONE_PREFIX.length());
        StringBuilder sb = new StringBuilder();
        if (OSUtils.isWindows()) {
            sb.append(cmd).append("\r\n");
            sb.append("echo ").append(dirToken).append(" %CD%\r\n");
            sb.append("echo ").append(token).append(" %ERRORLEVEL%\r\n");
        } else {
            sb.append(cmd).append("\n");
            sb.append("echo ").append(dirToken).append(" $PWD\n");
            sb.append("echo ").append(token).append(" $?\n");
        }
        try {
            running = true;
            Charset charset = OSUtils.isWindows() ? Charset.forName("GBK") : Charset.forName("UTF-8");
            outputStream.write(sb.toString().getBytes(charset));
            outputStream.flush();
        } catch (Exception e) {
            running = false;
            AnsiLog.error(e.getMessage(), e);
            return;
        }
        // 等待完成标记或超时
        synchronized (monitor) {
            long deadline = System.currentTimeMillis() + EXEC_TIMEOUT_MS;
            while (running && System.currentTimeMillis() < deadline) {
                try {
                    monitor.wait(500L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        // 超时未完成：终止子进程，恢复正常交互
        if (running) {
            AnsiLog.println("Command timeout, terminal reset.");
            destroy();
            init();
        }
    }

    public synchronized void destroy() {
        if (null == process) {
            return;
        }
        try {
            process.destroyForcibly();
            process.waitFor(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            // ignore
        } finally {
            process = null;
        }
        if (null != readerThread) {
            try {
                readerThread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        readerThread = null;
        errorThread = null;
        synchronized (monitor) {
            running = false;
            monitor.notifyAll();
        }
    }

    private void runError() {
        Charset charset = OSUtils.isWindows() ? Charset.forName("GBK") : Charset.forName("UTF-8");
        PrintWriter writer = new PrintWriter(System.out, true);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getErrorStream(), charset))) {
            String line;
            while (null != (line = reader.readLine())) {
                if (line.contains(DIR_PREFIX) || line.contains(DONE_PREFIX)) {
                    continue;
                }
                writer.println(line);
                writer.flush();
            }
        } catch (Exception e) {
            // ignore: process destroyed
        }
    }

    private void run() {
        Charset charset = OSUtils.isWindows() ? Charset.forName("GBK") : Charset.forName("UTF-8");
        PrintWriter writer = new PrintWriter(System.out, true);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), charset))) {
            String line;
            while (null != (line = reader.readLine())) {
                int dirIndex = line.indexOf(DIR_PREFIX);
                if (dirIndex >= 0) {
                    // 格式: <prompt>JB_DIR_<token> <working dir>
                    String rest = line.substring(dirIndex + DIR_PREFIX.length()).trim();
                    int p = rest.indexOf(' ');
                    workDir = p > 0 ? rest.substring(p + 1).trim() : StringUtils.EMPTY;
                    getWorkDirRunning = false;
                    continue;
                }
                if (line.contains(DONE_PREFIX)) {
                    synchronized (monitor) {
                        running = false;
                        monitor.notifyAll();
                    }
                    continue;
                }
                if (null != writer) {
                    writer.println(line);
                    writer.flush();
                } else {
                    AnsiLog.println(line);
                }
            }
        } catch (Exception e) {
            // ignore: process destroyed
        } finally {
            synchronized (monitor) {
                running = false;
                monitor.notifyAll();
            }
        }
    }
}

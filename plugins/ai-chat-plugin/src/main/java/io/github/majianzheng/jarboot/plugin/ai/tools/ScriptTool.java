package io.github.majianzheng.jarboot.plugin.ai.tools;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 脚本执行工具：支持 Windows（PowerShell / Git Bash / WSL）与 Linux/macOS（bash）。
 *
 * <p>脚本类型可由用户在「AI 设置」里配置默认值，也可在调用时通过 {@code shell} 参数覆盖。
 * 工作目录限制在 Jarboot 工作空间内；输出超长会截断；超时自动终止进程。</p>
 *
 * @author majianzheng
 */
public class ScriptTool {
    /** 输出上限（字符） */
    private static final int MAX_OUTPUT_CHARS = 20000;
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private final File workspaceRoot;
    /** Jarboot 自己的数据目录（非系统临时目录），用于存放临时脚本 */
    private final File tmpRoot;

    public ScriptTool(File workspaceRoot, File tmpRoot) {
        this.workspaceRoot = canonical(workspaceRoot);
        this.tmpRoot = tmpRoot;
    }

    /**
     * 执行脚本。
     *
     * @param script         脚本内容
     * @param shell          脚本类型：powershell / gitbash / wsl / bash / auto（空则用默认）
     * @param defaultShell   默认脚本类型
     * @param workdir        工作目录（相对工作空间，空为根目录）
     * @param timeoutSeconds 超时秒数
     * @return 执行结果
     */
    public String run(String script, String shell, String defaultShell, String workdir, int timeoutSeconds) {
        if (null == script || script.isBlank()) {
            return "脚本内容不能为空";
        }
        String type = resolveShell(shell, defaultShell);
        File dir = resolveWorkdir(workdir);
        if (null == dir) {
            return "工作目录不存在或超出工作空间: " + workdir;
        }
        int timeout = timeoutSeconds <= 0 ? 60 : Math.min(timeoutSeconds, 600);
        List<String> cmd = new ArrayList<>();
        File tempScript = null;
        File tempDir = null;
        try {
            switch (type) {
                case "powershell": {
                    // 不把可执行脚本放在公共可写的系统临时目录里（防止被其他用户替换/抢先创建），
                    // 而是放在 Jarboot 自己的数据目录下每次调用独立的新建子目录里
                    tempDir = new File(tmpRoot, "ps-" + UUID.randomUUID());
                    tempScript = new File(tempDir, "script.ps1");
                    Files.write(tempScript.toPath(), script.getBytes(StandardCharsets.UTF_8));
                    cmd.add("powershell.exe");
                    cmd.add("-NoProfile");
                    cmd.add("-NonInteractive");
                    cmd.add("-ExecutionPolicy");
                    cmd.add("Bypass");
                    cmd.add("-File");
                    cmd.add(tempScript.getAbsolutePath());
                    break;
                }
                case "gitbash": {
                    String bash = findGitBash();
                    if (null == bash) {
                        return "未找到 Git Bash，请确认已安装 Git for Windows";
                    }
                    cmd.add(bash);
                    cmd.add("-c");
                    cmd.add(script);
                    break;
                }
                case "wsl": {
                    cmd.add("wsl.exe");
                    cmd.add("bash");
                    cmd.add("-c");
                    cmd.add(script);
                    break;
                }
                case "bash": {
                    cmd.add(WINDOWS ? findGitBashOrBash() : "bash");
                    cmd.add("-c");
                    cmd.add(script);
                    break;
                }
                default:
                    return "不支持的脚本类型: " + type + "（可用：powershell / gitbash / wsl / bash）";
            }
        } catch (IOException e) {
            return "准备脚本失败: " + e.getMessage();
        }

        StringBuilder out = new StringBuilder();
        StringBuilder err = new StringBuilder();
        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(dir);
            pb.environment().putIfAbsent("PYTHONIOENCODING", "utf-8");
            process = pb.start();
            final Process p = process;
            Thread outT = pump(p.getInputStream(), out);
            Thread errT = pump(p.getErrorStream(), err);
            boolean finished = p.waitFor(timeout, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                p.waitFor(5, TimeUnit.SECONDS);
                return "脚本执行超时（" + timeout + " 秒），已终止。\n"
                        + "【stdout】\n" + truncate(out.toString())
                        + "\n【stderr】\n" + truncate(err.toString());
            }
            outT.join(2000);
            errT.join(2000);
            int code = p.exitValue();
            StringBuilder sb = new StringBuilder();
            sb.append("退出码：").append(code).append('\n');
            sb.append("【stdout】\n").append(out.length() == 0 ? "（无输出）\n" : truncate(out.toString()));
            if (err.length() > 0) {
                sb.append("\n【stderr】\n").append(truncate(err.toString()));
            }
            return sb.toString();
        } catch (IOException e) {
            return "启动脚本失败: " + e.getMessage();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (null != process) {
                process.destroyForcibly();
            }
            return "脚本执行被中断";
        } finally {
            if (null != tempScript && tempScript.isFile() && !tempScript.delete()) {
                tempScript.deleteOnExit();
            }
            if (null != tempDir && tempDir.isDirectory() && !tempDir.delete()) {
                tempDir.deleteOnExit();
            }
        }
    }

    private static Thread pump(InputStream is, StringBuilder sb) {
        Thread t = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                char[] buf = new char[4096];
                int n;
                while (-1 != (n = reader.read(buf))) {
                    if (sb.length() < MAX_OUTPUT_CHARS * 2) {
                        sb.append(buf, 0, n);
                    }
                }
            } catch (IOException ignore) {
                // 进程结束后流关闭属正常
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    private String resolveShell(String shell, String defaultShell) {
        String s = null == shell ? "" : shell.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            s = null == defaultShell ? "" : defaultShell.trim().toLowerCase(Locale.ROOT);
        }
        if (s.isEmpty() || "auto".equals(s)) {
            return WINDOWS ? "powershell" : "bash";
        }
        return s;
    }

    private File resolveWorkdir(String workdir) {
        File f = null == workdir || workdir.isBlank() || ".".equals(workdir.trim())
                ? workspaceRoot : new File(workspaceRoot, workdir.trim().replace('\\', '/'));
        File c = canonical(f);
        if (null == c || !c.exists() || !c.isDirectory()) {
            return null;
        }
        if (!c.toPath().startsWith(workspaceRoot.toPath())) {
            return null;
        }
        return c;
    }

    private static String findGitBashOrBash() {
        String bash = findGitBash();
        return null != bash ? bash : "bash";
    }

    private static String findGitBash() {
        String[] candidates = {
                "C:\\Program Files\\Git\\bin\\bash.exe",
                "C:\\Program Files (x86)\\Git\\bin\\bash.exe",
                System.getenv("LOCALAPPDATA") + "\\Programs\\Git\\bin\\bash.exe"
        };
        for (String c : candidates) {
            if (null != c && new File(c).isFile()) {
                return c;
            }
        }
        return null;
    }

    private static File canonical(File f) {
        try {
            return f.getCanonicalFile();
        } catch (IOException e) {
            return f.getAbsoluteFile();
        }
    }

    private static String truncate(String s) {
        return s.length() > MAX_OUTPUT_CHARS ? s.substring(0, MAX_OUTPUT_CHARS) + "\n…（输出过长，已截断）" : s;
    }
}

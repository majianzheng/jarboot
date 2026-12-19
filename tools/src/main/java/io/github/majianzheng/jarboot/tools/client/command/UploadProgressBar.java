package io.github.majianzheng.jarboot.tools.client.command;

import java.io.PrintStream;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 手搓的上传进度条，替代 me.tongfei.progressbar（后者传递依赖 JLine）。
 * <p>
 * 原理：单行覆盖刷新——输出回车符 {@code \r} 后重写同一行，显示百分比、已传/总量与速度，
 * 关闭时换行。线程模型：{@link #stepTo} 由读取线程调用，刷新由守护线程定时执行，避免高频写标准输出。
 * @author majianzheng
 */
final class UploadProgressBar {
    private static final long REFRESH_INTERVAL_MS = 200;
    private static final int BAR_WIDTH = 28;

    private final PrintStream out;
    private final String name;
    private final long total;
    private final AtomicLong current = new AtomicLong();
    private final long startedAt = System.currentTimeMillis();
    private volatile Thread refresher;
    private volatile boolean closed;

    UploadProgressBar(String name, long total, PrintStream out) {
        this.name = name;
        this.total = total;
        this.out = out;
    }

    /** 开始定时刷新。 */
    void start() {
        refresher = new Thread(this::refreshLoop, "progressbar-");
        refresher.setDaemon(true);
        refresher.start();
        render();
    }

    /**
     * 设置当前进度（字节）。
     * @param value 已上传字节数
     */
    void stepTo(long value) {
        current.set(Math.max(0, Math.min(value, total)));
    }

    /** 停止刷新并换行，保证后续输出从新行开始。重复调用无副作用。 */
    void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (null != refresher) {
            refresher.interrupt();
        }
        render();
        out.println();
    }

    private void refreshLoop() {
        while (!closed) {
            try {
                Thread.sleep(REFRESH_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            render();
        }
    }

    private synchronized void render() {
        final long elapsedSec = Math.max(1, (System.currentTimeMillis() - startedAt) / 1000);
        final long done = current.get();
        final double fraction = total <= 0 ? 1.0 : (double) done / total;
        final int filled = (int) (fraction * BAR_WIDTH);

        final StringBuilder bar = new StringBuilder(BAR_WIDTH + 64);
        bar.append('\r');
        bar.append(trim(name, 20)).append(" [");
        for (int i = 0; i < BAR_WIDTH; i++) {
            bar.append(i < filled ? '=' : (i == filled ? '>' : ' '));
        }
        bar.append("] ").append(String.format(Locale.ROOT, "%3d%%", (int) (fraction * 100)));
        bar.append("  ").append(human(done)).append('/').append(human(total));
        bar.append("  ").append(human(done / elapsedSec)).append("/s");
        out.print(bar);
        out.flush();
    }

    /** 字节数的人类可读表示 */
    private static String human(long bytes) {
        if (bytes < 1024) {
            return bytes + "B";
        }
        final double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.ROOT, "%.0fKB", kb);
        }
        final double mb = kb / 1024.0;
        if (mb < 1024) {
            return String.format(Locale.ROOT, "%.1fMB", mb);
        }
        return String.format(Locale.ROOT, "%.1fGB", mb / 1024.0);
    }

    private static String trim(String s, int max) {
        if (null == s) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}

package io.github.majianzheng.jarboot.tools.client;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;

/**
 * 手搓的终端输入层，替代 JLine。
 * <p>
 * <b>设计</b>：按调用环境提供两种读取路径，能力如实声明，不做降级伪装：
 * <ul>
 *   <li><b>真终端</b>（标准流未重定向，{@link System#console()} 非 null）：经 {@code Console} 读取，
 *       行编辑由操作系统终端自身提供（退格、光标移动、粘贴均可用），密码用
 *       {@link Console#readPassword()} 输入不回显。全程不加载任何原生库，
 *       不存在 JDK 24+ 的受限方法警告问题。</li>
 *   <li><b>非交互</b>（标准输入被重定向或管道，程序与 AI 的调用形态）：经 {@code BufferedReader}
 *       读标准输入，输入结束返回 null，不等待、不伪装成交互。</li>
 * </ul>
 * <b>历史记录</b>：JDK 没有读取单个按键的公开 API，终端自身的 ↑↓ 按键由终端就地消费、程序无法拦截，
 * 因此不做按键级历史翻阅；改为提供会话历史能力（见 {@link #historyList}）。
 * <b>终端宽度</b>：查询需要往标准输入写入控制序列并读回应答，会与用户输入争夺标准输入，
 * 弊大于利，故固定使用 {@link #FALLBACK_WIDTH}，仅影响表格排版宽度。
 * @author majianzheng
 */
public final class TerminalSession {
    /** 无法确定终端宽度时的默认值（列数） */
    public static final int FALLBACK_WIDTH = 120;

    private final boolean realConsole;
    private final Console console;
    private final BufferedReader pipe;
    private final CommandHistory history = new CommandHistory();

    TerminalSession(boolean realConsole) {
        this.realConsole = realConsole;
        this.console = realConsole ? System.console() : null;
        this.pipe = realConsole ? null : new BufferedReader(new InputStreamReader(System.in));
    }

    /**
     * 创建会话。
     * @return 标准流未重定向（真终端）时返回基于 Console 的会话；否则返回基于标准输入的非交互会话
     */
    public static TerminalSession open() {
        return new TerminalSession(null != System.console());
    }

    /**
     * 是否真终端。
     * @return 标准流未重定向时为 true
     */
    public boolean isRealConsole() {
        return realConsole;
    }

    /**
     * 读取一行输入（记入历史，不掩码）。
     * @param prompt 提示符
     * @return 一行内容（已去除首尾空白）；输入结束（EOF）返回 null
     */
    public String readLine(String prompt) {
        return readLine(prompt, false, true);
    }

    /**
     * 读取一行输入。
     * @param prompt         提示符
     * @param maskInput      是否掩码输入（用于密码；仅真终端有效）
     * @param recordHistory  是否记入历史（用户名、密码、历史引用不应记录）
     * @return 一行内容（已去除首尾空白）；输入结束（EOF）返回 null
     */
    public String readLine(String prompt, boolean maskInput, boolean recordHistory) {
        final String line = readRaw(prompt, maskInput);
        if (null == line) {
            return null;
        }
        final String trimmed = line.trim();
        if (recordHistory && !trimmed.isEmpty()) {
            history.add(trimmed);
        }
        return trimmed;
    }

    private String readRaw(String prompt, boolean maskInput) {
        try {
            if (realConsole) {
                if (null != prompt) {
                    System.out.print(prompt);
                    System.out.flush();
                }
                if (maskInput) {
                    final char[] chars = console.readPassword();
                    // 密码输入结束后终端不会自动换行，补上，保证后续输出从新行开始
                    System.out.println();
                    return null == chars ? null : new String(chars);
                }
                return console.readLine();
            }
            if (null != prompt) {
                System.out.print(prompt);
                System.out.flush();
            }
            return pipe.readLine();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 会话历史，旧→新的快照。
     * @return 历史列表
     */
    public List<String> historyList() {
        return history.list();
    }

    /**
     * 取历史中第 n 条（1 起算；负数从最新往回数，-1 即最后一条）。
     * @param n 序号
     * @return 命令；不存在返回 null
     */
    public String historyAt(int n) {
        return history.at(n);
    }

    /**
     * 清空历史。
     */
    public void clearHistory() {
        history.clear();
    }

    /**
     * 历史是否为空。
     * @return 是否为空
     */
    public boolean isHistoryEmpty() {
        return history.isEmpty();
    }

    /**
     * 删除最后一条历史（用于移除 !n / !! 这类引用本身，避免历史里堆积引用）。
     */
    public void removeLastHistory() {
        history.removeLast();
    }
}

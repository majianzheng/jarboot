package io.github.majianzheng.jarboot.tools.client;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.Console;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 手搓终端会话（非交互读取路径）。
 * <p>真终端路径直接委托 JDK {@link Console#readLine()}/{@link Console#readPassword()}，
 * 无法在单元测试中替换（JDK 不允许构造 Console），其正确性由端到端测试覆盖。
 * @author majianzheng
 */
public class TerminalSessionTest {
    private final InputStream originalIn = System.in;

    @After
    public void restoreStdIn() {
        System.setIn(originalIn);
    }

    /** 以指定文本作为标准输入，创建非交互会话 */
    private TerminalSession sessionWithInput(String input) {
        System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
        return new TerminalSession(false);
    }

    @Test
    public void testNonInteractiveSessionIsNotRealConsole() {
        final TerminalSession session = sessionWithInput("list\n");
        Assert.assertFalse(session.isRealConsole());
    }

    @Test
    public void testReadsLinesAndTrims() {
        final TerminalSession session = sessionWithInput("  list  \nservice status\n\n");
        Assert.assertEquals("list", session.readLine(null));
        Assert.assertEquals("service status", session.readLine(null));
        Assert.assertEquals("", session.readLine(null));
        Assert.assertNull(session.readLine(null)); // EOF
    }

    @Test
    public void testReadLineRecordsHistoryButSensitiveInputDoesNot() {
        final TerminalSession session = sessionWithInput("list\njarboot\nsecret\n");
        Assert.assertEquals("list", session.readLine(null));
        // 用户名：不掩码、不记历史
        Assert.assertEquals("jarboot", session.readLine("username:", false, false));
        // 密码：掩码、不记历史
        Assert.assertEquals("secret", session.readLine("password:", true, false));
        Assert.assertEquals(List.of("list"), session.historyList());
    }

    @Test
    public void testHistoryAtAndClearAndRemoveLast() {
        final TerminalSession session = sessionWithInput("a\nb\n!!\n");
        Assert.assertEquals("a", session.readLine(null));
        Assert.assertEquals("b", session.readLine(null));
        Assert.assertEquals("!!", session.readLine(null));
        Assert.assertEquals("b", session.historyAt(-2));  // 移除引用前的倒数第二条
        session.removeLastHistory();
        Assert.assertEquals(List.of("a", "b"), session.historyList());
        Assert.assertEquals("b", session.historyAt(-1));
        Assert.assertEquals("a", session.historyAt(1));
        session.clearHistory();
        Assert.assertTrue(session.isHistoryEmpty());
    }

    @Test
    public void testEmptyInputLineIsNotRecorded() {
        final TerminalSession session = sessionWithInput("   \nlist\n");
        Assert.assertEquals("", session.readLine(null));
        Assert.assertTrue(session.isHistoryEmpty());
        Assert.assertEquals("list", session.readLine(null));
        Assert.assertEquals(List.of("list"), session.historyList());
    }

}

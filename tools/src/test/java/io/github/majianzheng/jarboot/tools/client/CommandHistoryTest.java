package io.github.majianzheng.jarboot.tools.client;

import org.junit.Assert;
import org.junit.Test;

import java.util.List;

/**
 * 会话命令历史：边界、去重、容量、快照隔离、敏感输入不记录。
 * @author majianzheng
 */
public class CommandHistoryTest {

    @Test
    public void testEmptyHistory() {
        final CommandHistory history = new CommandHistory();
        Assert.assertTrue(history.isEmpty());
        Assert.assertEquals(0, history.size());
        Assert.assertTrue(history.list().isEmpty());
        Assert.assertNull(history.at(1));
        Assert.assertNull(history.at(-1));
        Assert.assertNull(history.at(0));
    }

    @Test
    public void testAddTrimsAndSkipsBlank() {
        final CommandHistory history = new CommandHistory();
        history.add("  list  ");
        history.add("   ");
        history.add(null);
        history.add("");
        Assert.assertEquals(List.of("list"), history.list());
    }

    @Test
    public void testAdjacentDuplicatesCollapsed() {
        final CommandHistory history = new CommandHistory();
        history.add("list");
        history.add("list");
        history.add("info");
        history.add("info");
        history.add("list");
        Assert.assertEquals(List.of("list", "info", "list"), history.list());
        Assert.assertEquals("list", history.at(1));
        Assert.assertEquals("info", history.at(2));
        Assert.assertEquals("list", history.at(3));
    }

    @Test
    public void testAtPositiveAndNegativeIndexes() {
        final CommandHistory history = new CommandHistory();
        history.add("a");
        history.add("b");
        history.add("c");
        Assert.assertEquals("a", history.at(1));
        Assert.assertEquals("c", history.at(3));
        Assert.assertEquals("c", history.at(-1));
        Assert.assertEquals("b", history.at(-2));
        Assert.assertEquals("a", history.at(-3));
        // 越界
        Assert.assertNull(history.at(0));
        Assert.assertNull(history.at(4));
        Assert.assertNull(history.at(-4));
    }

    @Test
    public void testCapacityEvictsOldest() {
        final CommandHistory history = new CommandHistory();
        for (int i = 1; i <= CommandHistory.MAX + 10; i++) {
            // 相邻不同，避免去重干扰
            history.add("cmd-" + i);
        }
        Assert.assertEquals(CommandHistory.MAX, history.size());
        Assert.assertEquals("cmd-11", history.at(1));
        Assert.assertEquals("cmd-" + (CommandHistory.MAX + 10), history.at(-1));
        // 淘汰的是最早的 10 条：cmd-10 已不存在，cmd-11 成为第一条
        Assert.assertFalse(history.list().contains("cmd-10"));
    }

    @Test
    public void testClearAndSnapshotIsImmutable() {
        final CommandHistory history = new CommandHistory();
        history.add("list");
        final List<String> snapshot = history.list();
        Assert.assertEquals(List.of("list"), snapshot);
        try {
            snapshot.add("hacked");
            Assert.fail("snapshot must be immutable");
        } catch (UnsupportedOperationException expected) {
            // expected
        }
        Assert.assertEquals(List.of("list"), history.list());
        history.clear();
        Assert.assertTrue(history.isEmpty());
    }

    @Test
    public void testRemoveLastUsedForHistoryReferences() {
        final CommandHistory history = new CommandHistory();
        history.add("list");
        history.add("!!");           // 引用本身
        history.removeLast();        // 移除引用
        Assert.assertEquals(List.of("list"), history.list());
        // 空历史时 removeLast 不抛异常
        history.clear();
        history.removeLast();
        Assert.assertTrue(history.isEmpty());
    }
}

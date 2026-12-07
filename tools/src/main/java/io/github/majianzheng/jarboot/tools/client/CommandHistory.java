package io.github.majianzheng.jarboot.tools.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * CLI 会话命令历史，与命令输入完全解耦，便于独立测试。
 * <p>
 * 只保存"用户想重复执行的命令"；认证输入（用户名、密码）不应进入历史，
 * 否则 {@code history} 会泄露密码。
 * @author majianzheng
 */
public final class CommandHistory {
    /** 最多保留的条数 */
    public static final int MAX = 500;

    private final Deque<String> entries = new ArrayDeque<>(64);

    /**
     * 记录一条命令；与上一条相同则不重复记录。
     * @param command 命令
     */
    public void add(String command) {
        if (null == command || command.trim().isEmpty()) {
            return;
        }
        final String line = command.trim();
        if (line.equals(entries.peekLast())) {
            return;
        }
        entries.addLast(line);
        while (entries.size() > MAX) {
            entries.removeFirst();
        }
    }

    /**
     * 历史快照，旧→新。
     * @return 不可修改的列表（防御性拷贝）
     */
    public List<String> list() {
        return List.copyOf(new ArrayList<>(entries));
    }

    /**
     * 取历史中的命令。
     * <ul>
     *   <li>{@code n > 0}：第 n 条（从 1 起算）</li>
     *   <li>{@code n < 0}：倒数第 |n| 条（{@code -1} 为最后一条）</li>
     * </ul>
     * @param n 序号
     * @return 命令；越界返回 null
     */
    public String at(int n) {
        final List<String> snapshot = list();
        final int index = n < 0 ? snapshot.size() + n : n - 1;
        if (index < 0 || index >= snapshot.size()) {
            return null;
        }
        return snapshot.get(index);
    }

    /** 删除最后一条记录（用于移除 !n / !! 这类引用本身） */
    void removeLast() {
        if (!entries.isEmpty()) {
            entries.removeLast();
        }
    }

    /** 清空历史 */
    public void clear() {
        entries.clear();
    }

    /**
     * 是否为空。
     * @return 是否为空
     */
    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /**
     * 条数。
     * @return 条数
     */
    public int size() {
        return entries.size();
    }
}

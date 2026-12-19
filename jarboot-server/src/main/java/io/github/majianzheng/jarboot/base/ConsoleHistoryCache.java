package io.github.majianzheng.jarboot.base;

import io.github.majianzheng.jarboot.common.utils.StringUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务控制台历史缓存
 * <p>
 * 由于 xterm 终端 buffer 只存在于浏览器内存，刷新页面后历史输出会丢失。
 * 本类在宿主 server 侧为每个服务 sid 缓存最近一段控制台输出（原始的协议串），
 * 当浏览器刷新后重新打开某服务的窗口时，由 {@link io.github.majianzheng.jarboot.ws.WebSocketMainServer#replayConsole}
 * 将缓存历史原样回放给新会话，从而实现「刷新网页后保留终端信息」。
 * </p>
 *
 * @author majianzheng
 */
public class ConsoleHistoryCache {
    /** 每个 sid 最多缓存的消息条数 */
    private static final int MAX_MESSAGES = 3000;
    /** 每个 sid 最多缓存的字符总数 */
    private static final int MAX_CHARS = 512 * 1024;

    private final Map<String, ArrayDeque<String>> history = new ConcurrentHashMap<>(16);
    private final Map<String, Integer> charCount = new ConcurrentHashMap<>(16);

    private static final ConsoleHistoryCache INSTANCE = new ConsoleHistoryCache();

    private ConsoleHistoryCache() {}

    public static ConsoleHistoryCache getInstance() {
        return INSTANCE;
    }

    /**
     * 记录一条控制台输出（协议串：sid\rtype\rbody）
     * @param sid 服务唯一id
     * @param raw 原始协议消息
     */
    public void add(String sid, String raw) {
        if (StringUtils.isEmpty(sid) || StringUtils.isEmpty(raw)) {
            return;
        }
        ArrayDeque<String> deque = history.computeIfAbsent(sid, k -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(raw);
            int total = charCount.merge(sid, raw.length(), Integer::sum);
            while (deque.size() > MAX_MESSAGES || total > MAX_CHARS) {
                String head = deque.pollFirst();
                if (null == head) {
                    break;
                }
                total -= head.length();
            }
            charCount.put(sid, Math.max(total, 0));
        }
    }

    /**
     * 获取某服务最近缓存的控制台历史
     * @param sid 服务唯一id
     * @return 历史协议串列表
     */
    public List<String> getHistory(String sid) {
        if (StringUtils.isEmpty(sid)) {
            return Collections.emptyList();
        }
        ArrayDeque<String> deque = history.get(sid);
        if (null == deque || deque.isEmpty()) {
            return Collections.emptyList();
        }
        synchronized (deque) {
            return new ArrayList<>(deque);
        }
    }
}

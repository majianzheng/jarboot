package io.github.majianzheng.jarboot.mcp.spi;

import io.github.majianzheng.jarboot.api.event.JarbootEvent;
import io.github.majianzheng.jarboot.api.event.Subscriber;
import io.github.majianzheng.jarboot.common.notify.NotifyReactor;
import io.github.majianzheng.jarboot.common.protocol.CommandResponse;
import io.github.majianzheng.jarboot.common.protocol.NotifyType;
import io.github.majianzheng.jarboot.common.protocol.ResponseType;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.event.AgentResponseEvent;
import io.github.majianzheng.jarboot.event.FuncReceivedEvent;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 宿主（server）内部诊断命令执行器，供 MCP 诊断 SPI 复用。
 * <p>
 * 不依赖 jarboot-client、不经过服务端自身 HTTP/前端 WebSocket 端口：
 * 直接向 {@link NotifyReactor} 发布 {@link FuncReceivedEvent}，由 AgentManager 经已有的
 * agent WebSocket 把命令推给目标进程；同时订阅 {@link AgentResponseEvent}，按本次会话的
 * sessionId 收集输出，并以 {@link NotifyType#COMMAND_END} 判定完成。
 *
 * @author majianzheng
 */
final class LocalCommandExecutor {
    private final String sid;
    private final String sessionId;
    private final StringBuffer output = new StringBuffer(8192);    private final CountDownLatch done = new CountDownLatch(1);
    private final Subscriber<AgentResponseEvent> subscriber;
    private volatile boolean success;
    private volatile String endMessage;

    LocalCommandExecutor(String sid, String command) {
        this.sid = sid;
        this.sessionId = UUID.randomUUID().toString();
        this.subscriber = new Subscriber<AgentResponseEvent>() {
            @Override
            public void onEvent(AgentResponseEvent event) {
                collect(event);
            }

            @Override
            public Class<? extends JarbootEvent> subscribeType() {
                return AgentResponseEvent.class;
            }
        };
        NotifyReactor.getInstance().registerSubscriber(subscriber);
        final FuncReceivedEvent event = new FuncReceivedEvent(FuncReceivedEvent.FuncCode.CMD_FUNC, sessionId);
        event.setSid(sid);
        event.setBody(command);
        // 终端窗口尺寸只影响输出排版，给一个足够宽的值避免命令输出被折行
        event.setCols(200);
        event.setRows(1000);
        NotifyReactor.getInstance().publishEvent(event);
    }

    /** 按 sessionId 过滤并收集一次响应 */
    private void collect(AgentResponseEvent event) {
        final CommandResponse resp = event.getResponse();
        if (null == resp) {
            return;
        }
        if (!sessionId.equals(resp.getSessionId())) {
            return;
        }
        final ResponseType type = resp.getResponseType();
        final String body = resp.getBody();
        if (ResponseType.STD_PRINT == type) {
            append(body);
            return;
        }
        if (ResponseType.NOTIFY != type || null == body) {
            return;
        }
        if (body.startsWith(NotifyType.COMMAND_END.ordinal() + ",")) {
            // 跳过 "4," 前缀（2 字符）取结束消息；空消息时为空串
            int prefix = NotifyType.COMMAND_END.ordinal() + 1;
            endMessage = body.length() > prefix ? body.substring(prefix) : StringUtils.EMPTY;
            success = Boolean.TRUE.equals(resp.getSuccess());
            done.countDown();
            return;
        }
        if (body.startsWith(NotifyType.CONSOLE.ordinal() + ",")
                || body.startsWith(NotifyType.ERROR.ordinal() + ",")
                || body.startsWith(NotifyType.WARN.ordinal() + ",")) {
            append(body.substring(body.indexOf(',') + 1));
        }
    }

    private synchronized void append(String text) {
        if (null != text && !text.isEmpty()) {
            output.append(text);
        }
    }

    /**
     * 等待命令结束并返回完整输出。
     * <p>注意：本方法【不持有实例锁】等待——事件回调（collect/append）由事件发布线程执行，
     * 若持锁等待会导致回调全部阻塞在锁上，输出永远无法写入。
     * <p>部分命令在目标进程的会话结束信号可能不回传，因此在收到输出后追加静默期观察窗：
     * 输出已产生且静默期内无新响应，视为命令已完成，不再死等结束信号。
     * @param timeoutMillis 超时毫秒
     * @return 命令输出（超时时附加提示，并自动取消）
     * @throws InterruptedException 等待被中断
     */
    String await(long timeoutMillis) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + timeoutMillis;
        // 静默期：输出已产生且 3 秒无新响应即认为完成
        final long quietWindow = 3000L;
        long quietStart = -1;
        long lastLen = 0;
        while (true) {
            if (done.getCount() == 0) {
                break;
            }
            final long now = System.currentTimeMillis();
            final long len = output.length();
            if (len > 0 && len != lastLen) {
                // 有新输出，重置静默计时
                quietStart = now;
                lastLen = len;
            }
            if (now >= deadline) {
                cancel();
                append(System.lineSeparator() + "[MCP] 命令执行超时(" + timeoutMillis + "ms)，已取消");
                break;
            }
            if (len > 0 && quietStart > 0 && now - quietStart >= quietWindow) {
                // 输出已稳定，结束信号未回传：按完成收割
                break;
            }
            if (done.await(200, TimeUnit.MILLISECONDS)) {
                // 收到结束信号，无需再等静默窗口
                break;
            }
        }
        if (done.getCount() == 0 && !success && null != endMessage && !endMessage.isEmpty()) {
            append(System.lineSeparator() + endMessage);
        }
        return output.toString();
    }

    /** 取消正在执行的命令 */
    void cancel() {
        final FuncReceivedEvent event = new FuncReceivedEvent(FuncReceivedEvent.FuncCode.CANCEL_FUNC, sessionId);
        event.setSid(sid);
        NotifyReactor.getInstance().publishEvent(event);
    }

    /** 注销结果订阅，必须调用，避免订阅者泄漏 */
    void close() {
        NotifyReactor.getInstance().deregisterSubscriber(subscriber);
    }
}

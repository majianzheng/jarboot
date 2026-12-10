package io.github.majianzheng.jarboot.mcp.spi;

import io.github.majianzheng.jarboot.api.event.JarbootEvent;
import io.github.majianzheng.jarboot.api.mcp.McpDiagnoseExecutor;
import io.github.majianzheng.jarboot.base.AgentManager;
import io.github.majianzheng.jarboot.common.notify.NotifyReactor;
import io.github.majianzheng.jarboot.common.utils.StringUtils;
import io.github.majianzheng.jarboot.event.FuncReceivedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * MCP 在线诊断命令执行器实现（host/SPI）。
 * <p>把原本 {@code JarbootTools} 里直连 agent 的"执行诊断命令"能力收敛到这里：
 * 检查在线、执行前信任、下发命令并等待输出。插件只依赖 {@link McpDiagnoseExecutor} 接口，
 * 不接触 {@link AgentManager} 与事件类。</p>
 *
 * @author majianzheng
 */
@Component
public class McpCommandServiceImpl implements McpDiagnoseExecutor {
    private static final Logger logger = LoggerFactory.getLogger(McpCommandServiceImpl.class);

    @Value("${jarboot.mcp.command-timeout-ms:60000}")
    private long commandTimeoutMillis;

    @Override
    public void trust(String sid) {
        if (StringUtils.isEmpty(sid)) {
            return;
        }
        try {
            final FuncReceivedEvent event =
                    new FuncReceivedEvent(FuncReceivedEvent.FuncCode.TRUST_ONCE_FUNC, UUID.randomUUID().toString());
            event.setSid(sid);
            NotifyReactor.getInstance().publishEvent(event);
            // 信任事件经 NotifyReactor 异步分发，稍等其生效
            TimeUnit.MILLISECONDS.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            logger.warn("trust process {} failed: {}", sid, e.getMessage());
        }
    }

    @Override
    public String execute(String sid, String command, long timeoutMillis) throws InterruptedException {
        final long timeout = timeoutMillis > 0 ? timeoutMillis : commandTimeoutMillis;
        if (!AgentManager.getInstance().isOnline(sid)) {
            return "进程 " + sid + " 未在线，请先通过 attach_process 附加，或确认服务已启动";
        }
        // 未信任的进程（外部 attach）命令不会下发，失败原因走前端通道、不经过命令结果订阅，
        // 因此先执行信任（幂等，与前端「信任并执行」一致），稍等生效后再下发命令
        trust(sid);

        LocalCommandExecutor executor = new LocalCommandExecutor(sid, command);
        try {
            return executor.await(timeout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.cancel();
            return "命令执行被中断";
        } finally {
            executor.close();
        }
    }
}

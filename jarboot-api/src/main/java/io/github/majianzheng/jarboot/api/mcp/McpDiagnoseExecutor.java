package io.github.majianzheng.jarboot.api.mcp;

/**
 * MCP 在线诊断命令执行器 SPI。
 * <p>宿主（server）实现：向目标 agent 进程下发诊断命令并返回完整输出，
 * 同时负责执行前的"信任"处理。mcp 插件只依赖此接口，不接触 server 的事件与 agent 内部类。</p>
 *
 * @author majianzheng
 */
public interface McpDiagnoseExecutor {
    /**
     * 执行前对目标进程做"信任"处理（幂等）。
     * <p>外部 attach 的进程首次执行命令前必须信任，否则命令不会下发。</p>
     * @param sid 目标服务/进程的唯一 id
     */
    void trust(String sid);

    /**
     * 向目标进程执行诊断命令并返回输出。
     * @param sid 目标服务/进程的唯一 id
     * @param command 诊断命令，如 thread -n 10、heapdump、jad 类名
     * @param timeoutMillis 超时毫秒数
     * @return 命令输出；超时/失败时返回带提示的文本
     * @throws InterruptedException 等待被中断
     */
    String execute(String sid, String command, long timeoutMillis) throws InterruptedException;
}
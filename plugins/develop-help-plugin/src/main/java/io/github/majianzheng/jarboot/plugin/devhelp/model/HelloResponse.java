package io.github.majianzheng.jarboot.plugin.devhelp.model;

/**
 * 示例接口的响应体（ResponseVo 的 data 部分）。
 *
 * @param message    拼装好的问候语
 * @param serverTime 服务器当前时间
 * @param callCount  从 Server 启动到现在的调用次数，用于演示有状态服务
 * @author majianzheng
 */
public record HelloResponse(String message, String serverTime, long callCount) {
}
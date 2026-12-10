package io.github.majianzheng.jarboot.api.mcp;

import java.util.List;

/**
 * MCP 工具提供者 SPI。
 * <p>宿主（server）实现并注册为 Spring Bean；mcp 插件通过 {@code McpToolProvider}
 * 拿到宿主暴露的全部 MCP 工具（服务生命周期、诊断命令等），组装成 MCP over HTTP 服务。
 * 这样插件无需在编译期依赖 server 内部类，只依赖 api 层的接口。</p>
 *
 * @author majianzheng
 */
public interface McpToolProvider {
    /**
     * 构建全部 MCP 工具。
     * @return 工具列表（可为空，表示无工具）
     */
    List<McpTool> buildTools();

    /**
     * 当前 server 版本号，用于 initialize 应答里的 serverInfo.version。
     * @return 版本号；未知时返回 null
     */
    String version();
}
package io.github.majianzheng.jarboot.plugin.devhelp.model;

/**
 * 插件信息，页面「接口在线调试」和「插件信息」展示用。
 *
 * @param name        插件名称，来自 META-INF/jarboot-plugin.properties
 * @param version     插件版本
 * @param author      作者
 * @param description 插件描述
 * @param type        插件类型，server 类型固定为 server
 * @param javaVersion 当前 Server 进程的 Java 版本
 * @param workspace   Jarboot 工作空间目录（演示如何通过 SettingService 复用 Server 能力）
 * @param serverTime  服务器当前时间
 * @param apiBase     本插件接口前缀
 * @author majianzheng
 */
public record PluginDevInfo(String name,
                            String version,
                            String author,
                            String description,
                            String type,
                            String javaVersion,
                            String workspace,
                            String serverTime,
                            String apiBase) {
}
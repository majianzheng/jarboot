package io.github.majianzheng.jarboot.plugin.demo.model;

/**
 * 插件信息，直接返回给插件页面展示。
 *
 * <p>Java 17 的 record 可以被 Jackson 直接序列化/反序列化，适合只做数据载体的场景；
 * 如果字段需要参与复杂计算，再改成普通 POJO。</p>
 *
 * @param name        插件名称，来自 META-INF/jarboot-plugin.properties
 * @param version     插件版本
 * @param author      作者
 * @param description 插件描述
 * @param type        插件类型，server 类型固定为 server
 * @param javaVersion 当前 Server 进程的 Java 版本
 * @param workspace   Jarboot 工作空间目录，演示如何调用 jarboot-api 里的服务
 * @param serverTime  服务器当前时间
 * @author majianzheng
 */
public record DemoPluginInfo(String name,
                             String version,
                             String author,
                             String description,
                             String type,
                             String javaVersion,
                             String workspace,
                             String serverTime) {
}
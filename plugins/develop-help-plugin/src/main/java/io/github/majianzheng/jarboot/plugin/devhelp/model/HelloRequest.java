package io.github.majianzheng.jarboot.plugin.devhelp.model;

/**
 * 示例接口的请求体：POST /api/jarboot/plugin-dev-help/hello
 *
 * @param name 需要问候的名称，为空时接口返回参数错误（演示 JarbootException + 全局异常处理）
 * @author majianzheng
 */
public record HelloRequest(String name) {
}
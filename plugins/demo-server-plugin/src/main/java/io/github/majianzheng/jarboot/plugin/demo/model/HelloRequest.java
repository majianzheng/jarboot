package io.github.majianzheng.jarboot.plugin.demo.model;

/**
 * 示例接口的请求体：POST /api/jarboot/plugin-demo/hello
 *
 * @param name 需要问候的名称，为空时接口会返回参数错误
 * @author majianzheng
 */
public record HelloRequest(String name) {
}
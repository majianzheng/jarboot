package io.github.majianzheng.jarboot.plugin.devhelp.controller;

import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResponseVo;
import io.github.majianzheng.jarboot.common.utils.HttpResponseUtils;
import io.github.majianzheng.jarboot.plugin.devhelp.DevelopHelpPlugin;
import io.github.majianzheng.jarboot.plugin.devhelp.model.HelloRequest;
import io.github.majianzheng.jarboot.plugin.devhelp.model.HelloResponse;
import io.github.majianzheng.jarboot.plugin.devhelp.model.PluginDevInfo;
import io.github.majianzheng.jarboot.plugin.devhelp.server.DevelopHelpService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 插件对外的 HTTP 接口。
 *
 * <p>接口路径统一放在 {@code /api/jarboot/plugin-{插件名}} 下，避免和 Jarboot 自身的接口冲突。
 * {@code /api/**} 默认需要登录（JWT Cookie），插件页面与 Server 同源，浏览器会自动带上 Cookie；
 * 只有确实需要匿名访问的接口才放到 {@code /public/} 路径下。</p>
 *
 * <p>返回值统一使用 {@link HttpResponseUtils#success(Object)} 包装成 {@code {code, msg, success, data}}，
 * 前端按 code 判断成功与否，和主工程保持一致；抛出的 {@link JarbootException} 由全局异常处理器统一包装。</p>
 *
 * @author majianzheng
 */
@RestController
@RequestMapping(DevelopHelpPlugin.API_BASE)
public class DevelopHelpController {

    private final DevelopHelpService developHelpService;

    public DevelopHelpController(DevelopHelpService developHelpService) {
        this.developHelpService = developHelpService;
    }

    /**
     * 插件基本信息，页面加载时调用
     * @return 插件信息
     */
    @GetMapping("/info")
    public ResponseVo<PluginDevInfo> info() {
        return HttpResponseUtils.success(developHelpService.info());
    }

    /**
     * 示例业务接口：POST /api/jarboot/plugin-dev-help/hello
     * <p>请求体 {@code {"name": "Jarboot"}}，返回一句问候语；name 为空时抛 JarbootException，演示统一错误响应</p>
     * @param request 请求体
     * @return 问候结果
     */
    @PostMapping("/hello")
    public ResponseVo<HelloResponse> hello(@RequestBody(required = false) HelloRequest request) {
        if (null == request || !StringUtils.hasText(request.name())) {
            throw new JarbootException("name 不能为空");
        }
        return HttpResponseUtils.success(developHelpService.hello(request.name()));
    }

    /**
     * 回显接口：POST /api/jarboot/plugin-dev-help/echo，把任意 JSON 请求体原样返回，供接口在线调试演示
     * @param body 任意 JSON 对象
     * @return 回显结果
     */
    @PostMapping("/echo")
    public ResponseVo<Map<String, Object>> echo(@RequestBody(required = false) Map<String, Object> body) {
        return HttpResponseUtils.success(developHelpService.echo(body));
    }
}
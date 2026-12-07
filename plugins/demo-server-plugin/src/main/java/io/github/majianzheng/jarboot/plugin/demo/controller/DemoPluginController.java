package io.github.majianzheng.jarboot.plugin.demo.controller;

import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResponseVo;
import io.github.majianzheng.jarboot.common.utils.HttpResponseUtils;
import io.github.majianzheng.jarboot.plugin.demo.model.DemoPluginInfo;
import io.github.majianzheng.jarboot.plugin.demo.model.HelloRequest;
import io.github.majianzheng.jarboot.plugin.demo.model.HelloResponse;
import io.github.majianzheng.jarboot.plugin.demo.server.DemoPluginService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 插件对外的 HTTP 接口。
 *
 * <p>接口路径建议统一放在 {@code /api/jarboot/plugin-{插件名}} 下，避免和 Jarboot
 * 自身的接口冲突。注意 {@code /api/**} 默认需要登录（JWT Cookie），插件页面与
 * Server 同源，浏览器会自动带上 Cookie；只有确实需要匿名访问的接口才放到
 * {@code /public/} 路径下。</p>
 *
 * <p>返回值统一使用 {@link HttpResponseUtils#success(Object)} 包装成
 * {@code {code, msg, success, data}}，前端按 code 判断成功与否，和主工程保持一致。</p>
 *
 * @author majianzheng
 */
@RestController
@RequestMapping("/api/jarboot/plugin-demo")
public class DemoPluginController {

    private final DemoPluginService demoPluginService;

    public DemoPluginController(DemoPluginService demoPluginService) {
        this.demoPluginService = demoPluginService;
    }

    /**
     * 插件基本信息，页面加载时调用。
     *
     * @return 插件信息
     */
    @GetMapping("/info")
    public ResponseVo<DemoPluginInfo> info() {
        return HttpResponseUtils.success(demoPluginService.info());
    }

    /**
     * 示例业务接口：POST /api/jarboot/plugin-demo/hello
     *
     * <p>请求体：{@code {"name": "Jarboot"}}，返回一句问候语。</p>
     *
     * @param request 请求体
     * @return 问候结果
     */
    @PostMapping("/hello")
    public ResponseVo<HelloResponse> hello(@RequestBody(required = false) HelloRequest request) {
        if (null == request || !StringUtils.hasText(request.name())) {
            // 抛出 JarbootException 后由全局异常处理器包装成统一的错误响应
            throw new JarbootException("name 不能为空");
        }
        return HttpResponseUtils.success(demoPluginService.hello(request.name()));
    }
}
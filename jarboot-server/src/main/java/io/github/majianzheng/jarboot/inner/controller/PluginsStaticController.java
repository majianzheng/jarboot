package io.github.majianzheng.jarboot.inner.controller;

import io.github.majianzheng.jarboot.service.PluginsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 插件界面旧地址迁移：插件前端资源已解包到 fe/ 下，由静态资源处理器直接提供
 * @author majianzheng
 */
@RequestMapping(value = "/jarboot/plugins")
@Controller
public class PluginsStaticController {
    private static final Logger logger = LoggerFactory.getLogger(PluginsStaticController.class);

    @Resource
    private PluginsService pluginsService;

    /**
     * 旧地址跳转到 /{feDir}/{file}
     * @param type 类型
     * @param plugin 插件
     * @param file 文件，多级路径时使用{*file}捕获剩余部分
     * @param request 请求
     * @param response 响应
     */
    @GetMapping("/page/{type}/{plugin}/{*file}")
    public void page(@PathVariable("type") String type,
                     @PathVariable("plugin") String plugin,
                     @PathVariable("file") String file,
                     HttpServletRequest request,
                     HttpServletResponse response) {
        String location = null;
        try {
            location = pluginsService.getPluginPageLocation(type, plugin, file);
        } catch (Exception e) {
            logger.warn(e.getMessage(), e);
        }
        if (null == location) {
            try {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Plugin page not found!");
            } catch (IOException e) {
                logger.warn(e.getMessage(), e);
            }
            return;
        }
        response.setStatus(HttpServletResponse.SC_MOVED_PERMANENTLY);
        response.setHeader("Location", request.getContextPath() + location);
    }
}
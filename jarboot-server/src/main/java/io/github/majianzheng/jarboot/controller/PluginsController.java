package io.github.majianzheng.jarboot.controller;

import io.github.majianzheng.jarboot.api.constant.CommonConst;
import io.github.majianzheng.jarboot.api.pojo.PluginDetail;
import io.github.majianzheng.jarboot.api.pojo.PluginInfo;
import io.github.majianzheng.jarboot.common.annotation.EnableAuditLog;
import io.github.majianzheng.jarboot.common.JarbootException;
import io.github.majianzheng.jarboot.common.pojo.ResultCodeConst;
import io.github.majianzheng.jarboot.common.pojo.ResponseVo;
import io.github.majianzheng.jarboot.common.utils.HttpResponseUtils;
import io.github.majianzheng.jarboot.controller.param.PluginEnableParam;
import io.github.majianzheng.jarboot.controller.param.PluginRenameParam;
import io.github.majianzheng.jarboot.service.PluginsService;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import java.util.List;

/**
 * 插件管理
 * @author majianzheng
 */
@RequestMapping(value = CommonConst.PLUGINS_CONTEXT)
@RestController
public class PluginsController {
    @Resource
    private PluginsService pluginsService;

    /**
     * 上传插件文件
     * @param file 文件
     * @param type 类型
     * @return 执行结果
     */
    @PostMapping
    @EnableAuditLog("上传插件")
    public ResponseVo<String> uploadPlugin(@RequestParam("file") MultipartFile file,
                                           @RequestParam("type") String type) {
        pluginsService.uploadPlugin(file, type);
        return HttpResponseUtils.success();
    }

    /**
     * 获取插件列表
     * @return 执行结果
     */
    @GetMapping
    public ResponseVo<List<PluginInfo>> getAgentPlugins() {
        return HttpResponseUtils.success(pluginsService.getAgentPlugins());
    }

    /**
     * 获取插件详情
     * @param type 类型，server或agent
     * @param filename jar文件名
     * @return 插件详情
     */
    @GetMapping("/detail")
    public ResponseVo<PluginDetail> getPluginDetail(@RequestParam("type") String type,
                                                    @RequestParam("filename") String filename) {
        return HttpResponseUtils.success(pluginsService.getPluginDetail(type, filename));
    }

    /**
     * 修改插件显示名称
     * @param param 类型、文件名与新名称
     * @return 执行结果
     */
    @PostMapping("/rename")
    @EnableAuditLog("修改插件名称")
    public ResponseVo<String> renamePlugin(@RequestBody PluginRenameParam param) {
        pluginsService.renamePlugin(param.getType(), param.getFilename(), param.getShowName());
        return HttpResponseUtils.success();
    }

    /**
     * 启用或禁用插件
     * @param param 类型、文件名与目标状态
     * @return 执行结果
     */
    @PostMapping("/enable")
    @EnableAuditLog("启用/禁用插件")
    public ResponseVo<String> setPluginEnabled(@RequestBody PluginEnableParam param) {
        if (null == param.getEnabled()) {
            throw new JarbootException(ResultCodeConst.EMPTY_PARAM, "enabled 不能为空");
        }
        pluginsService.setPluginEnabled(param.getType(), param.getFilename(), param.getEnabled());
        return HttpResponseUtils.success();
    }

    /**
     * 移除插件
     * @param type 插件路径
     * @param filename 文件名
     * @return 执行结果
     */
    @DeleteMapping
    @EnableAuditLog("移除插件")
    public ResponseVo<String> removePlugin(@RequestParam("type") String type,
                                           @RequestParam("filename") String filename) {
        pluginsService.removePlugin(type, filename);
        return HttpResponseUtils.success();
    }
}

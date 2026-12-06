package io.github.majianzheng.jarboot.service;

import io.github.majianzheng.jarboot.api.pojo.PluginDetail;
import io.github.majianzheng.jarboot.api.pojo.PluginInfo;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 插件管理
 * @author majianzheng
 */
public interface PluginsService {
    /**
     * 获取Agent插件列表
     * @return 插件列表
     */
    List<PluginInfo> getAgentPlugins();

    /**
     * 获取插件详情
     * @param type 类型，server或agent
     * @param filename jar文件名
     * @return 插件详情
     */
    PluginDetail getPluginDetail(String type, String filename);

    /**
     * 修改插件显示名称
     * @param type 类型，server或agent
     * @param filename jar文件名
     * @param showName 新的显示名称
     */
    void renamePlugin(String type, String filename, String showName);

    /**
     * 更新或新增Agent插件
     * @param file 插件
     * @param type 类型
     */
    void uploadPlugin(MultipartFile file, String type);

    /**
     * 移除插件
     * @param type 类型，agent或server
     * @param filename 文件名
     */
    void removePlugin(String type, String filename);

    /**
     * 获取插件页面在静态资源根下的跳转地址，旧地址迁移用
     * @param type 类型，agent或server
     * @param plugin 插件名，可带或不带 .jar
     * @param file 资源文件名
     * @return 形如 /{feDir}/index.html，插件不存在或未提供页面时返回 null
     */
    String getPluginPageLocation(String type, String plugin, String file);
}
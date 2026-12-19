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
     * 启用或禁用插件。
     * 禁用 = 在 jar 旁写一个 {jar}.disabled 标记文件（jar 保留在原位）：
     * 控制台不再为其注册菜单与页面路由；Server / Agent 下次启动时按标记跳过该插件。
     * @param type 类型，server或agent
     * @param filename jar文件名
     * @param enabled true 启用（删除标记），false 禁用（写入标记）
     */
    void setPluginEnabled(String type, String filename, boolean enabled);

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
     * 获取插件 jar 内 page/ 静态资源（图标、多语言）在静态资源根下的地址，旧地址迁移用
     * @param type 类型，agent或server
     * @param plugin 插件名，可带或不带 .jar
     * @param file 资源文件名
     * @return 形如 /{feDir}/{file}，插件不存在或 jar 内没有 page/ 资源时返回 null
     */
    String getPluginPageLocation(String type, String plugin, String file);
}

import Request from '../common/Request';
import type { AxiosProgressEvent } from 'axios';
import type { PluginDetail, PluginInfo } from '@/types';

const baseUrl = '/api/jarboot/plugins';

/**
 * 插件管理
 */
export default class PluginsService {
  /**
   * 获取插件列表
   */
  public static getAgentPlugins() {
    return Request.get<PluginInfo[]>(baseUrl, {});
  }

  /**
   * 获取插件详情，抽屉打开时按需请求
   * @param type 插件类型 agent / server
   * @param filename jar 文件名
   */
  public static getPluginDetail(type: string, filename: string) {
    return Request.get<PluginDetail>(`${baseUrl}/detail`, { type, filename });
  }

  /**
   * 修改插件展示名称
   * @param type 插件类型 agent / server
   * @param filename jar 文件名
   * @param showName 新的展示名称
   */
  public static renamePlugin(type: string, filename: string, showName: string) {
    return Request.post<string>(`${baseUrl}/rename`, { type, filename, showName });
  }

  /**
   * 启用或禁用插件
   * 禁用后不注册菜单与页面路由；jar 保留在原位，重启 Jarboot 后后端也不再加载该插件
   * @param type 插件类型 agent / server
   * @param filename jar 文件名
   * @param enabled true 启用，false 禁用
   */
  public static setPluginEnabled(type: string, filename: string, enabled: boolean) {
    return Request.post<string>(`${baseUrl}/enable`, { type, filename, enabled });
  }

  /**
   * 上传插件
   * @param file jar 文件
   * @param type 插件类型 agent / server
   * @param onUploadProgress 上传进度
   */
  public static uploadPlugin(file: File, type: string, onUploadProgress?: (progressEvent: AxiosProgressEvent) => void) {
    const params = new Map<string, string>();
    params.set('type', type);
    return Request.upload<unknown>(baseUrl, file, onUploadProgress, params);
  }

  /**
   * 移除插件
   * @param type
   * @param filename
   */
  public static removePlugin(type: string, filename: string) {
    // DELETE 的请求体不会参与 Spring 的参数绑定，参数必须走 query
    const query = `type=${encodeURIComponent(type)}&filename=${encodeURIComponent(filename)}`;
    return Request.delete<string>(`${baseUrl}?${query}`, {});
  }
}

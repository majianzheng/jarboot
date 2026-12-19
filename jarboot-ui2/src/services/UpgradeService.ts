import Request from '../common/Request';
import type { ReleaseInfo } from '@/types';

const baseUrl = '/api/jarboot/upgrade';

/**
 * 升级：检查新版本与在线升级
 */
export default class UpgradeService {
  /**
   * 检查新版本（后端同时查询 Gitee 与 GitHub，结果缓存 5 分钟）
   * @param force 跳过缓存强制刷新
   */
  public static checkLatest(force = false) {
    return Request.get<ReleaseInfo>(`${baseUrl}/check`, force ? { force: true } : {});
  }

  /**
   * 在线升级：后端从所选下载源的最新发布解析安装包地址，下载并安装（进度走 WebSocket）
   * @param source auto（Gitee 优先）/ gitee / github
   * @param version 目标版本，为空取最新
   */
  public static upgradeOnline(source: string, version?: string) {
    // 后端是 @RequestParam，用表单编码（与 /upgrade/url 一致）
    const params = new URLSearchParams();
    params.append('source', source);
    if (version) {
      params.append('version', version);
    }
    return Request.post<string>(`${baseUrl}/online`, params);
  }
}

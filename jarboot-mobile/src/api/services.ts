import { get, post } from './request';
import type { AxiosRequestConfig } from 'axios';
import type { ClusterHost, PluginInfo, ServiceInstance } from '@/types';

// 与 PC 端 ClusterManager 同源：集群接口按 host+name 定位服务，单机/多机通用
const urlBase = '/api/jarboot/cluster/manager';
const pluginUrl = '/api/jarboot/plugins';
/** 下载接口失败时服务端返回 JSON 而非文件流，由调用方自行识别提示 */
const quiet: AxiosRequestConfig = { silent: true };

/** 服务配置（与 PC 端 ServerSetting / 后端 ServerSetting pojo 对齐） */
export interface ServerSetting {
  host: string | null;
  userDir?: string;
  name: string;
  group: string | null;
  sid: string;
  lastModified: number;
  applicationType: 'java' | 'shell' | 'executable';
  /** 启动命令 */
  command: string;
  /** VM 参数文件名（服务目录下，默认 boot.vmoptions） */
  vm: string;
  /** VM 参数文件内容 */
  vmContent: string;
  /** 程序传入参数 */
  args: string;
  /** JDK home 路径 */
  jdkPath: string;
  workDirectory: string | null;
  /** 环境变量，形如 K=V */
  envs: string[];
  /** -1 跟随系统配置（保存为 null）/ false 不自动启动 / true 自动启动 */
  autoStart: boolean | number | null;
  /** 1–9999 */
  priority: number;
  /** once 单次执行 / long-times 长期运行 / cron 定时任务 / restart-cron 定时重启 */
  scheduleType: 'once' | 'long-times' | 'cron' | 'restart-cron' | string;
  cron: string | null;
  /** 进程守护 */
  daemon: boolean;
  /** 文件路径监控 */
  fileUpdateWatch: boolean;
  workspace?: string;
  serviceDir?: { name?: string; key?: string; parent?: string } | null;
}

/** 按 host+name 去重，展开分组节点的子节点（与 PC 端 ClusterManager.parseParam 一致） */
function withServices(services: ServiceInstance[]): ServiceInstance[] {
  const out: ServiceInstance[] = [];
  const seen = new Set<string>();
  const push = (s: ServiceInstance) => {
    const key = `${s.host || ''}-${s.name}`;
    if (s.name && !seen.has(key)) {
      seen.add(key);
      out.push(s);
    }
  };
  for (const s of services) {
    if (s.children?.length) s.children.forEach(push);
    else push(s);
  }
  return out;
}

export const ServiceApi = {
  /** 服务树：顶层为主机/分组节点（nodeType 1），children 为服务 */
  getServices() {
    return get<ServiceInstance[]>(`${urlBase}/services`);
  },
  start(services: ServiceInstance[]) {
    return post<void>(`${urlBase}/startServices`, withServices(services));
  },
  stop(services: ServiceInstance[]) {
    return post<void>(`${urlBase}/stopServices`, withServices(services));
  },
  restart(services: ServiceInstance[]) {
    return post<void>(`${urlBase}/restartServices`, withServices(services));
  },
  getPlugins() {
    return get<PluginInfo[]>(pluginUrl);
  },
  /** 在线的集群实例（终端 / 文件管理可选择目标主机），单机部署返回空数组 */
  getClusterHosts() {
    return get<ClusterHost[]>(`${urlBase}/onlineClusterHosts`, {}, { silent: true });
  },

  // ---------- 在线诊断（JVM 进程） ----------
  /** 主机上未被服务管理的 JVM 进程树（根为主机节点 nodeType=1，children 为进程，带 pid） */
  getJvmGroups() {
    return get<ServiceInstance[]>(`${urlBase}/jvmGroups`);
  },
  /** Attach 一个 JVM 进程；状态经 WS JVM_PROCESS_CHANGE 推送 ATTACHING → ATTACHED */
  attach(host: string | null | undefined, pid: string) {
    const form = new FormData();
    form.append('host', host ?? '');
    form.append('pid', pid);
    return post<void>(`${urlBase}/attach`, form);
  },

  // ---------- 服务配置 / 导入导出 / 删除 ----------
  /** 读取服务配置（body 为单个服务叶子） */
  serviceSetting(instance: ServiceInstance) {
    return post<ServerSetting>(`${urlBase}/serviceSetting`, instance);
  },
  /** 保存服务配置，返回 string key */
  saveServiceSetting(setting: ServerSetting) {
    return post<string>(`${urlBase}/saveServiceSetting`, setting);
  },
  /** 读取 VM 参数文件内容（仅 java 类型） */
  getVmOptions(setting: ServerSetting) {
    return post<string>(`${urlBase}/getVmOptions`, setting);
  },
  /** 删除服务（任一服务非 STOPPED 时服务端会拒绝） */
  deleteService(instances: ServiceInstance[]) {
    return post<void>(`${urlBase}/deleteService`, withServices(instances));
  },
  /** 导出服务为 zip（服务端返回 application/octet-stream） */
  async exportService(name: string, clusterHost?: string): Promise<Blob> {
    const blob = await get<Blob>(
      `${urlBase}/exportService/${encodeURIComponent(name)}.zip`,
      { clusterHost: clusterHost || '' },
      { ...quiet, responseType: 'blob' },
    );
    if (!(blob instanceof Blob)) throw new Error('export failed');
    // 失败时服务端返回 JSON（{code,msg}）
    if ((blob.type || '').includes('application/json') && blob.size < 8192) {
      let msg = 'export failed';
      try {
        const j = JSON.parse(await blob.text());
        if (typeof j?.code === 'number' && j.code !== 0) msg = j.msg || msg;
      } catch {
        /* 非 JSON，继续按文件处理 */
      }
      throw new Error(msg);
    }
    return blob;
  },
};

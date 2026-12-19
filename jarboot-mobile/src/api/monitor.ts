import { get } from './request';

/** 与 PC 端 /api/jarboot/monitor/server 返回结构一致 */
export interface ServerInfo {
  cpu: { cpuNum: number; total: number; sys: number; used: number; wait: number; free: number };
  mem: { total: number; used: number; free: number };
  jvm: {
    total: number;
    free: number;
    max: number;
    name?: string;
    version?: string;
    home?: string;
    startTime?: number;
    runTime?: number;
    inputArgs?: string;
  };
  sys: { computerName?: string; osName?: string; osArch?: string; userDir?: string };
  sysFiles?: DiskInfo[];
}

export interface DiskInfo {
  dirName: string;
  sysTypeName?: string;
  typeName?: string;
  total: string;
  free: string;
  used: string;
  usage?: number;
}

/** 历史采样点（GET /api/jarboot/monitor/history）：cpu* 为百分比，mem/jvm 为字节 */
export interface MonitorHistory {
  sampleTime: number;
  cpuUsed: number;
  cpuSys: number;
  cpuFree: number;
  memTotal: number;
  memUsed: number;
  jvmTotal: number;
  jvmUsed: number;
  id?: string;
  clusterNode?: string;
  hostName?: string;
  cpuNum?: number;
  createTime?: number;
  updateTime?: number;
}

export function getServerInfo(clusterNode?: string) {
  const params: Record<string, string> = {};
  if (clusterNode) params.clusterNode = clusterNode;
  return get<ServerInfo>('/api/jarboot/monitor/server', params, { silent: true });
}

/** [start, end] 毫秒时间戳区间内的历史采样，按采样时间升序 */
export function getMonitorHistory(start: number, end: number, clusterNode?: string) {
  const params: Record<string, string | number> = { start, end };
  if (clusterNode) params.clusterNode = clusterNode;
  return get<MonitorHistory[]>('/api/jarboot/monitor/history', params, { silent: true });
}

export function pct(part?: number, total?: number) {
  if (!total || !Number.isFinite(part) || !Number.isFinite(total)) return 0;
  return Math.max(0, Math.min(100, ((part as number) / (total as number)) * 100));
}

export function formatBytes(n?: number) {
  if (!n || !Number.isFinite(n) || n <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let v = n;
  let i = 0;
  while (v >= 1024 && i < units.length - 1) {
    v /= 1024;
    i++;
  }
  return `${v >= 100 || i === 0 ? v.toFixed(i === 0 ? 0 : 1) : v.toFixed(2)} ${units[i]}`;
}

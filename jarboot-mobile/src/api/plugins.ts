import http, { get, post, del } from './request';
import type { PluginInfo } from '@/types';

export type PluginType = 'server' | 'agent';

export interface PluginDetail extends PluginInfo {
  pageFiles?: number;
  loadState?: 'LOADED' | 'PENDING_RESTART' | 'DISABLED' | 'UNKNOWN';
  loadStateText?: string;
  metaError?: string | null;
  pageEntry?: string;
}

export interface ReleaseSource {
  source: string;
  ok: boolean;
  error?: string;
  tagName?: string;
  version?: string;
  releaseName?: string;
  publishedAt?: string;
  releaseNotesUrl?: string;
  releaseNotes?: string;
  assetName?: string;
  assetSize?: number;
  downloadUrl?: string;
}

export interface ReleaseInfo {
  currentVersion: string;
  latestVersion: string | null;
  hasNewVersion: boolean;
  source: 'gitee' | 'github' | null;
  sources: ReleaseSource[];
  checkedAt?: string;
}

export interface ServerRuntime {
  version: string;
  uuid: string;
  host: string;
  workspace: string;
  masterHost: string;
  inDocker: boolean;
  dev: boolean;
  os: string;
  jdk: string;
  machineCode: string;
}

const progress = (onProgress?: (pct: number) => void) => ({
  onUploadProgress: (e: any) => onProgress?.(e.total ? Math.round((e.loaded / e.total) * 100) : 0),
});

export const PluginApi = {
  list: () => get<PluginInfo[]>('/api/jarboot/plugins'),
  detail: (type: string, filename: string) =>
    get<PluginDetail>('/api/jarboot/plugins/detail', { type, filename }, { silent: true }),
  rename: (type: string, filename: string, showName: string) =>
    post('/api/jarboot/plugins/rename', { type, filename, showName }),
  enable: (type: string, filename: string, enabled: boolean) =>
    post('/api/jarboot/plugins/enable', { type, filename, enabled }),
  /** 参数必须走 query（DELETE body 不参与绑定） */
  remove: (type: string, filename: string) => del('/api/jarboot/plugins', { type, filename }),
  upload: (file: File, type: PluginType, onProgress?: (pct: number) => void) => {
    const fd = new FormData();
    fd.append('file', file);
    fd.append('type', type);
    return http.post('/api/jarboot/plugins', fd, {
      headers: { 'Content-Type': 'multipart/form-data' },
      ...progress(onProgress),
    });
  },
};

export const UpgradeApi = {
  runtime: () => get<ServerRuntime>('/api/jarboot/public/serverRuntime', undefined, { silent: true }),
  check: (force = false) => get<ReleaseInfo>('/api/jarboot/upgrade/check', { force }, { silent: true }),
  online: (source: string, version?: string) =>
    http.post('/api/jarboot/upgrade/online', new URLSearchParams({ source, version: version || '' })),
  byUrl: (url: string) => {
    const fd = new FormData();
    fd.append('url', url);
    return http.post('/api/jarboot/upgrade/url', fd);
  },
  byFile: (file: File, onProgress?: (pct: number) => void) => {
    const fd = new FormData();
    fd.append('file', file);
    return http.post('/api/jarboot/upgrade/upload', fd, {
      headers: { 'Content-Type': 'multipart/form-data' },
      ...progress(onProgress),
    });
  },
};

/** 服务端真实版本号（/api/jarboot/public/serverRuntime），只请求一次 */
let versionCache: Promise<string> | null = null;
export function getServerVersion(): Promise<string> {
  if (!versionCache) {
    versionCache = UpgradeApi.runtime()
      .then(r => (r && typeof r.version === 'string' ? r.version : '') || '')
      .catch(() => {
        versionCache = null;
        return '';
      });
  }
  return versionCache;
}

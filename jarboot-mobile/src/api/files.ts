import type { AxiosRequestConfig } from 'axios';
import { del, get, post } from './request';
import type { FileNode } from '@/types';

// 与 PC 端 FileService 同源
const urlBase = '/api/jarboot/file-manager';

/** 写操作由页面统一展示错误，避免全局提示与页面提示重复弹出 */
const quiet: AxiosRequestConfig = { silent: true };

function fields(obj: Record<string, string | undefined>): FormData {
  const f = new FormData();
  Object.entries(obj).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== '') f.append(k, v);
  });
  return f;
}

/** 拼接路径段（丢弃空段）；各段之间用 / 连接，与 PC 端一致 */
export function joinPath(...parts: Array<string | undefined | null>): string {
  return parts
    .map(p => (p ?? '').replace(/^\/+|\/+$/g, ''))
    .filter(Boolean)
    .join('/');
}

export const FileApi = {
  /** 列出某一目录的直接子项（withRoot=false） */
  list(baseDir: string, clusterHost?: string) {
    return post<FileNode[]>(`${urlBase}/list`, fields({ baseDir, clusterHost, withRoot: 'false' }));
  },
  async dirs(baseDir: string, clusterHost?: string): Promise<FileNode[]> {
    const r = await this.list(baseDir, clusterHost);
    return (Array.isArray(r) ? r : []).filter(n => n.directory);
  },
  /** 读取文本类文件内容（UTF-8 文本） */
  text(path: string, clusterHost?: string) {
    return post<string>(`${urlBase}/file/text`, fields({ path, clusterHost }));
  },
  /** 上传单个文件到指定目录；上传较大的文件不设超时，按浏览器上传进度回调百分比 */
  upload(file: File, dir: string, clusterHost?: string, onProgress?: (percent: number) => void) {
    const form = fields({ clusterHost });
    // 根目录时 dir 为空字符串，服务端仍要求携带 path 参数
    form.append('path', dir ?? '');
    form.append('file', file, file.name);
    const cfg: AxiosRequestConfig = { ...quiet, timeout: 0 };
    if (onProgress) {
      cfg.onUploadProgress = e => {
        const total = e.total ?? 0;
        if (total > 0) {
          // 服务器落盘确认前不显示 100%，完成由页面在请求返回后设置
          onProgress(Math.min(99, Math.round((e.loaded / total) * 100)));
        }
      };
    }
    return post<unknown>(`${urlBase}/file`, form, cfg);
  },
  /** 在指定路径新建文件夹 */
  mkdir(path: string, clusterHost?: string) {
    return post<string>(`${urlBase}/directory`, fields({ path, clusterHost }), quiet);
  },
  /** 新建文本文件（路径必须不存在） */
  createFile(path: string, clusterHost?: string, content = '') {
    const form = fields({ path, clusterHost });
    // content 可以为空字符串，不能像可选字段那样被过滤掉
    form.append('content', content);
    return post<string>(`${urlBase}/text/create`, form, quiet);
  },
  /** 覆盖保存文本文件内容 */
  writeText(path: string, content: string, clusterHost?: string) {
    const form = fields({ path, clusterHost });
    form.append('content', content);
    return post<string>(`${urlBase}/text`, form, quiet);
  },
  /** 同目录重命名文件或文件夹（仅传新名称） */
  rename(path: string, newName: string, clusterHost?: string) {
    return post<string>(`${urlBase}/file/rename`, fields({ path, newName, clusterHost }), quiet);
  },
  /** 删除文件或文件夹（文件夹递归删除） */
  remove(path: string, clusterHost?: string) {
    return del<string>(`${urlBase}/file/delete`, { path, clusterHost: clusterHost || undefined }, quiet);
  },
  /** 下载任意文件：POST 返回二进制流，前端走同源 fetch 拿 blob 再触发保存 */
  async download(path: string, fileName: string, clusterHost?: string) {
    const resp = await fetch(`${urlBase}/file/download`, {
      method: 'POST',
      credentials: 'same-origin',
      body: fields({ path, clusterHost }),
    });
    if (!resp.ok) throw new Error('HTTP ' + resp.status);
    const blob = await resp.blob();
    // 下载接口失败时服务端会返回 JSON（{code,msg}）而不是文件流，单独识别给出提示
    const ct = resp.headers.get('content-type') || '';
    if (ct.includes('application/json') && blob.size < 8192) {
      try {
        const j = JSON.parse(await blob.text());
        if (typeof j?.code === 'number' && j.code !== 0) throw new Error(j.msg || '下载失败');
      } catch (e: any) {
        if (e?.message && e.message !== 'Unexpected end of JSON input') throw e;
      }
    }
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = fileName;
    a.rel = 'noopener';
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 30000);
  },
  get,
};

import axios, { type AxiosRequestConfig } from 'axios';
import { showToast } from 'vant';
import { i18n } from '@/i18n';

declare module 'axios' {
  export interface AxiosRequestConfig {
    /** 为 true 时失败不弹全局提示，由调用方自行处理 */
    silent?: boolean;
  }
}

/** 未登录时的跳转回调，由 router 注入，避免 request ↔ router 循环依赖 */
let onUnauthorized: (() => void) | null = null;
export function setUnauthorizedHandler(fn: () => void) {
  onUnauthorized = fn;
}

export function gotoLogin() {
  onUnauthorized?.();
}

const http = axios.create({
  baseURL: '',
  timeout: 30000,
  // 登录态由服务端 Cookie（jt_token）维持，必须同源携带
  withCredentials: true,
});

const t = (key: string) => i18n.global.t(key);

http.interceptors.response.use(
  response => {
    if (response.status === 401) return gotoLogin();
    let data: any = response.data;
    if (typeof data === 'string' && (data.startsWith('{') || data.startsWith('['))) {
      try {
        data = JSON.parse(data);
      } catch {
        // 保持字符串
      }
    }
    if (typeof data === 'string') return data;
    const code = data?.code ?? 0;
    if (code === 401) {
      if (!response.config.silent) showToast(t('common.notLoggedIn'));
      gotoLogin();
      return;
    }
    if (code !== 0) {
      if (!response.config.silent) showToast(data?.msg || t('common.requestFailed'));
      return Promise.reject(data);
    }
    return data?.data ?? data;
  },
  error => {
    if (error.response?.status === 401) {
      gotoLogin();
      return;
    }
    if (!error.config?.silent) showToast(t('common.requestFailed'));
    return Promise.reject(error);
  },
);

export async function get<T = any>(url: string, params?: Record<string, any>, cfg?: AxiosRequestConfig) {
  return (await http.get(url, { ...cfg, params })) as Promise<T>;
}

export async function post<T = any>(url: string, body?: any, cfg?: AxiosRequestConfig) {
  const isForm = body instanceof FormData;
  return (await http.post(url, body, { ...cfg, headers: isForm ? { 'Content-Type': 'multipart/form-data' } : undefined })) as Promise<T>;
}

export async function put<T = any>(url: string, body?: any, cfg?: AxiosRequestConfig) {
  return (await http.put(url, body, cfg)) as Promise<T>;
}

/** DELETE（del 而非 delete：delete 是保留字，避免调用方写出歧义） */
export async function del<T = any>(url: string, params?: Record<string, any>, cfg?: AxiosRequestConfig) {
  return (await http.delete(url, { ...cfg, params })) as Promise<T>;
}

export default http;

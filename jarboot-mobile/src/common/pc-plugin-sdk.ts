/**
 * PC 插件兼容 SDK：在移动端宿主里提供与控制台一致的 `window.Jarboot`，
 * 让没有移动端页面（page/mobile/index.js）的 PC 插件也能直接在手机/Pad 上打开。
 *
 *  - vue：与宿主同一份 Vue（完整构建，支持 template 字符串）
 *  - elementPlus / icons：首次打开 PC 插件时按需加载并全局注册（el-* 组件、Element Plus 图标）
 *  - request：与 PC Request 同签名（get/post/put/delete/upload），按 code/msg/data 解包
 *  - router / stores：复用宿主的路由与 Pinia store
 *  - usePluginMessages(dir)：读取 /{dir}/i18n/<locale>.json，t(key, fallback) 先扁平 key 再按点路径
 *  - registerPlugin(name, component)：插件脚本注册页面组件，宿主按目录名取出渲染
 */
import type { App, Component } from 'vue';
import * as Vue from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { shallowRef } from 'vue';
import http, { del, get, post, put } from '@/api/request';
import { useAppStore } from '@/stores/app';
import { useUserStore } from '@/stores/user';
import { i18n } from '@/i18n';

/* eslint-disable @typescript-eslint/no-explicit-any */
type AnyRec = Record<string, any>;

declare global {
  interface Window {
    Jarboot: any;
  }
}

const registry = new Map<string, Component>();
let app: App | null = null;
let ep: AnyRec | null = null;
let epLoading: Promise<void> | null = null;

export function setHostApp(a: App) {
  app = a;
}

async function ensureElementPlus() {
  if (epLoading) return epLoading;
  epLoading = (async () => {
    const mod = (await import('element-plus')) as unknown as AnyRec;
    await import('element-plus/dist/index.css');
    const icons = (await import('@element-plus/icons-vue')) as unknown as AnyRec;
    if (app) {
      for (const [name, c] of Object.entries(mod)) {
        if (name.startsWith('El') && c && typeof c === 'object') app.component(name, c as Component);
      }
      for (const [name, c] of Object.entries(icons)) {
        if (c && (c as AnyRec).name) app.component((c as AnyRec).name as string, c as Component);
      }
    }
    ep = mod;
  })();
  return epLoading;
}

/** elementPlus 命名空间：加载完成后才可见，调用方（插件脚本）总是在 ensurePcSdk 之后执行 */
const elementPlus = new Proxy<AnyRec>({}, {
  get: (_, key) => ep?.[key as string],
  has: (_, key) => !!ep && key in ep,
});

export function takePcPlugin(name: string): Component | null {
  return registry.get(name) || null;
}

function lookup(obj: unknown, path: string): unknown {
  if (!obj || typeof obj !== 'object') return undefined;
  const rec = obj as AnyRec;
  if (path in rec) return rec[path];
  let cur: unknown = obj;
  for (const part of path.split('.')) {
    if (!cur || typeof cur !== 'object') return undefined;
    cur = (cur as AnyRec)[part];
  }
  return cur;
}

function usePluginMessages(dir: string) {
  const dict = shallowRef<Record<string, unknown>>({});
  const locale = i18n.global.locale as unknown as { value: string };
  const candidates = [locale.value, 'zh-CN', 'en-US'];
  (async () => {
    for (const lc of candidates) {
      try {
        const r = await fetch(`/${encodeURIComponent(dir)}/i18n/${lc}.json`, { credentials: 'same-origin' });
        if (!r.ok) continue;
        const j = await r.json();
        if (j && typeof j === 'object') {
          dict.value = j;
          return;
        }
      } catch {
        /* 下一种语言 */
      }
    }
  })();
  function t(key: string, fallback = ''): string {
    const v = lookup(dict.value, key);
    return typeof v === 'string' ? v : fallback;
  }
  return { t, locale, dict };
}

const request = {
  get: (url: string, params?: AnyRec) => get(url, params),
  post: (url: string, params?: any) => post(url, params),
  put: (url: string, params?: any) => put(url, params),
  delete: (url: string, params?: AnyRec) => del(url, params),
  upload(url: string, file: File, onUploadProgress?: (e: AnyRec) => void, params?: Map<string, string>) {
    const form = new FormData();
    if (!file) return Promise.reject(new Error('file is null'));
    form.append('file', file);
    params?.forEach((v, k) => form.append(k, v));
    return http.post(url, form, {
      headers: { 'Content-Type': 'multipart/form-data' },
      onUploadProgress,
    });
  },
};

let installed = false;

/** 安装 window.Jarboot（幂等），并确保 Element Plus 已全局注册后再加载 PC 插件脚本 */
export async function ensurePcSdk() {
  if (!installed) {
    installed = true;
    window.Jarboot = {
      vue: Vue,
      router: { useRoute, useRouter },
      elementPlus,
      icons: new Proxy<AnyRec>({}, {
        get: (_, key) => app?.component(key as string) || undefined,
      }),
      request,
      stores: { useAppStore, useUserStore },
      usePluginMessages,
      registerPlugin(name: string, component: Component) {
        if (name && component) registry.set(name, component);
      },
    };
  }
  await ensureElementPlus();
}

export default { ensurePcSdk, takePcPlugin };

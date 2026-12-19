/**
 * 移动端插件 SDK：控制台在运行期暴露给移动端插件页面的能力（`window.JarbootMobile`）。
 *
 * 与 PC 端 `window.Jarboot` 对应，但面向触屏/Vant：
 *  - vue：控制台的完整构建（含运行时模板编译器），插件与其共享同一个 Vue 实例
 *  - vant：完整的 Vant 4 组件/函数命名空间（showToast、showDialog、组件对象等）
 *  - router / request / stores / i18n：与控制台同源的路由、请求、状态与国际化
 *  - registerPlugin(dir, component)：插件入口把页面组件注册到宿主目录名下，
 *    宿主路由 `/plugins/page/:dir` 加载 `/{dir}/mobile/index.js` 后按目录名取出渲染。
 *
 * 插件工程化做法：独立 Vite lib（IIFE）构建，external `vue` → `JarbootMobile.vue`、
 * `vant` → `JarbootMobile.vant`，产物放插件 jar 的 `page/mobile/index.js`（可选 `index.css`）；
 * 服务端 PluginMetaReader 探测到该入口即标记 hasMobilePage=true，手机/Pad 端插件列表就会出现「移动版」入口。
 */
import type { Component } from 'vue';
import * as Vue from 'vue';
import { useRoute, useRouter } from 'vue-router';
import * as Vant from 'vant';
import { del, get, post, put } from '@/api/request';
import { useAppStore } from '@/stores/app';
import { useUserStore } from '@/stores/user';
import { i18n } from '@/i18n';

export interface JarbootMobileSdk {
  /** 控制台 Vue（完整构建） */
  vue: typeof Vue;
  /** Vant 4 完整命名空间（组件对象 + showToast/showDialog/showConfirmDialog 等函数） */
  vant: typeof Vant;
  /** 控制台路由钩子（必须在 setup 内调用） */
  router: { useRoute: typeof useRoute; useRouter: typeof useRouter };
  /** 控制台请求封装：同源、带登录 Cookie、按 code/msg/data 解包 */
  request: { get: typeof get; post: typeof post; put: typeof put; del: typeof del };
  /** 控制台 Pinia store 定义（在 setup 内调用） */
  stores: { useAppStore: typeof useAppStore; useUserStore: typeof useUserStore };
  /** 控制台的 vue-i18n 实例（读取当前语言等） */
  i18n: typeof i18n;
  /** 注册移动端页面组件（按插件目录名） */
  registerPlugin(dir: string, component: Component): void;
}

declare global {
  interface Window {
    JarbootMobile: JarbootMobileSdk;
    /** Vite lib（IIFE，name=JarbootMobilePlugin）产物的默认导出 */
    JarbootMobilePlugin?: { default?: Component } | Component;
  }
}

const registry = new Map<string, Component>();

const sdk: JarbootMobileSdk = {
  vue: Vue,
  vant: Vant,
  router: { useRoute, useRouter },
  request: { get, post, put, del },
  stores: { useAppStore, useUserStore },
  i18n,
  registerPlugin(dir: string, component: Component) {
    if (dir && component) registry.set(dir, component);
  },
};

export function installMobileSdk() {
  window.JarbootMobile = sdk;
}

/** 按插件目录名取已注册的移动端页面组件 */
export function getMobilePluginComponent(dir: string): Component | null {
  return registry.get(dir) || null;
}

export default sdk;

import type { Component } from 'vue';
import * as Vue from 'vue';
import { useRoute, useRouter } from 'vue-router';
import * as ElementPlus from 'element-plus';
import * as ElementPlusIcons from '@element-plus/icons-vue';
import Request from '@/common/Request';
import * as stores from '@/stores';
import { usePluginMessages } from '@/common/plugin-messages';

/**
 * 插件 SDK：控制台在运行期暴露给插件页面的能力（`window.Jarboot`）。
 *
 * 插件页面随插件 jar 发布（`page/index.js` + `page/index.css`），由控制台在运行期直接加载并渲染，
 * 不使用 iframe、也不把插件代码打进控制台包：卸载插件后 `fe/{dir}` 随之删除，菜单与页面一起消失。
 * 页面脚本里通过本 SDK 拿到与控制台**同一份** Vue / Router / Element Plus / Pinia / Request，
 * 因此 inject、响应式、路由、登录态都能正常工作：
 *
 * ```js
 * (function () {
 *   const { ref, onMounted } = Jarboot.vue;                  // 与控制台同一个 Vue 实例
 *   const { t } = Jarboot.usePluginMessages('develop-help-plugin');  // 读取 page/i18n/<locale>.json
 *   Jarboot.registerPlugin('develop-help-plugin', {       // 注册页面组件（可用 template 字符串）
 *     template: '<div class="page"><h1>{{ t("title") }}</h1></div>',
 *     setup() { return { t }; },
 *   });
 * })();
 * ```
 *
 * 工程化的插件（如 ai-chat-plugin）也可以用 Vite lib 模式把 SFC 预编译成 IIFE 包，
 * 把 `vue` 设为 external 并映射到 `Jarboot.vue`，入口 `export default Component` 即可（宿主读取 `window.JarbootPlugin`）。
 */
export interface JarbootPluginSdk {
  /** 控制台的 Vue（完整构建，含运行时模板编译器，可直接用 template 字符串） */
  vue: typeof Vue;
  /** 控制台的路由钩子（必须在 setup 内调用） */
  router: { useRoute: typeof useRoute; useRouter: typeof useRouter };
  /** Element Plus（ElMessage / ElMessageBox 等） */
  elementPlus: typeof ElementPlus;
  /** Element Plus 图标集（控制台已全局注册为组件，模板里可直接 `<Edit />`） */
  icons: typeof ElementPlusIcons;
  /** 控制台的请求封装：同源、自动带登录态，按 code/msg/data 解包 */
  request: typeof Request;
  /** 控制台的 Pinia store 定义 */
  stores: typeof stores;
  /** 读取插件 jar 内 page/i18n/<locale>.json 的文案（必须在 setup 内调用） */
  usePluginMessages: typeof usePluginMessages;
  /** 插件页面脚本注册自己的页面组件 */
  registerPlugin(name: string, component: Component): void;
}

declare global {
  interface Window {
    Jarboot: JarbootPluginSdk;
    /** Vite lib（IIFE，name=JarbootPlugin）产物的默认导出：`{ default: Component }` */
    JarbootPlugin?: { default: Component } | Component;
  }
}

/** 已注册的插件页面：目录名 → 组件 */
const registry = new Map<string, Component>();

/** 安装 SDK（在 app.mount 之后调用一次） */
export function installPluginSdk() {
  window.Jarboot = {
    vue: Vue,
    router: { useRoute, useRouter },
    elementPlus: ElementPlus,
    icons: ElementPlusIcons,
    request: Request,
    stores,
    usePluginMessages,
    registerPlugin(name: string, component: Component) {
      registry.set(name, component);
    },
  };
}

/**
 * 取出插件页面脚本注册的组件（宿主 plugin-page.vue 使用）
 * @param name 插件目录名
 */
export function takePlugin(name: string): Component | undefined {
  return registry.get(name);
}

/// <reference types="vite/client" />

export {};

declare global {
  interface ImportMetaEnv {
    /** 插件页面所在的服务端源；开发态指向后端，生产态留空表示同源 */
    readonly VITE_PLUGIN_PAGE_ORIGIN?: string;
  }
}

declare module '@vue/runtime-core' {
  interface ComponentCustomProperties {
    $t(key: string, ...args: any[]): string;
  }
}
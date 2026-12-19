/**
 * 移动端插件运行期全局声明：插件由移动端控制台（jarboot-mobile）的 SDK 宿主加载，
 * 这里只声明插件实际用到的部分（完整接口见 jarboot-mobile/src/common/plugin-sdk.ts）。
 */
export {};

declare global {
  interface Window {
    JarbootMobile: {
      vue: any;
      vant: any;
      router: { useRoute: () => any; useRouter: () => any };
      request: {
        get<T = any>(url: string, params?: Record<string, any>, cfg?: any): Promise<T>;
        post<T = any>(url: string, body?: any, cfg?: any): Promise<T>;
        put<T = any>(url: string, body?: any, cfg?: any): Promise<T>;
        del<T = any>(url: string, params?: Record<string, any>, cfg?: any): Promise<T>;
      };
      registers?: unknown;
      registerPlugin(dir: string, component: any): void;
    };
    JarbootMobilePlugin?: { default?: any } | any;
  }
}

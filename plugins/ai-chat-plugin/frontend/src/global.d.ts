/** 控制台在运行期注入的插件 SDK，结构见 jarboot-ui2/src/common/plugin-sdk.ts */
export {};

declare global {
  interface Window {
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    Jarboot: any;
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    JarbootPlugin?: any;
  }
}

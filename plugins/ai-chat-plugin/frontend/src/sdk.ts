/**
 * 控制台 SDK（`window.Jarboot`）。
 *
 * 本插件的前端用 Vite lib 模式预编译成 IIFE 包（`page/index.js` + `page/index.css`）随插件 jar 发布，
 * 运行期由控制台直接加载渲染（不使用 iframe，也不打进控制台包：卸载插件即移除）。
 * 所有与控制台共享的能力都从这里取，保证拿到的是控制台**同一份**实例（Vue / Router / Element Plus / Request）。
 * 构建配置见 jarboot-ui2/vite.ai-plugin.config.ts。
 */
const sdk = window.Jarboot;

export const ElMessage = sdk.elementPlus.ElMessage;
export const ElMessageBox = sdk.elementPlus.ElMessageBox;
/** 必须在 setup() 内调用（依赖控制台提供的 inject） */
export const useRoute = sdk.router.useRoute;
export const useRouter = sdk.router.useRouter;
/** 控制台的请求封装：同源、自动带登录态，按 code/msg/data 解包 */
export const Request = sdk.request;

/**
 * ai-chat-plugin 移动端页面入口。
 * 由 Vite lib（IIFE，name=JarbootMobilePlugin）打包到插件 jar 的 page/mobile/index.js，
 * 移动端宿主路由 `/plugins/page/ai-chat-plugin` 加载脚本后按目录名从 SDK 注册表取出并渲染。
 */
import AiChatMobile from './ai-chat-mobile.vue';

const sdk = window.JarbootMobile;
if (sdk && typeof sdk.registerPlugin === 'function') {
  sdk.registerPlugin('ai-chat-plugin', AiChatMobile);
}

export default AiChatMobile;

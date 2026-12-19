import { createApp } from 'vue';
import { createPinia } from 'pinia';
import App from './App.vue';
import router from './router';
import { i18n } from './i18n';
import 'vant/lib/index.css';
import '@xterm/xterm/css/xterm.css';
import './styles/index.css';
import { installMobileSdk } from './common/plugin-sdk';
import { setHostApp } from './common/pc-plugin-sdk';

// 插件页面 SDK 必须在挂载前就绪：插件的 IIFE 脚本会直接读取 window.JarbootMobile
installMobileSdk();

const app = createApp(App).use(createPinia()).use(router).use(i18n);
// PC 插件兼容层需要宿主 app 实例来全局注册 Element Plus 组件
setHostApp(app);
app.mount('#app');

// 空闲时预加载各页面分包：手机上首次点开页面不用等网络
(window.requestIdleCallback || ((fn: () => void) => setTimeout(fn, 800)))(() => {
  router.getRoutes().forEach(r => {
    const c = (r as unknown as { component?: unknown }).component;
    if (typeof c === 'function') (c as () => Promise<unknown>)().catch(() => undefined);
  });
});

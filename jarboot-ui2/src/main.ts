import { createApp } from 'vue';
import { createPinia } from 'pinia';
import ElementPlus from 'element-plus';
import * as ElementPlusIconsVue from '@element-plus/icons-vue';
import IconLoading from '@/components/icon-loading.vue';
import 'element-plus/dist/index.css';
import 'element-plus/theme-chalk/dark/css-vars.css';
import '@/styles/index.scss';
import '@/styles/theme.scss';
import 'uno.css';

import App from './App.vue';
import router from './router';
import { i18n } from './common/i18n-instance';
import { installPluginSdk } from './common/plugin-sdk';
import './assets/iconfont/iconfont.css';
import './assets/iconfont/iconfont.js';
import './assets/main.less';

const app = createApp(App, { i18n });

app.use(createPinia());
app.use(router);
app.use(ElementPlus);
app.use(i18n);
app.component('IconLoading', IconLoading);
for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(key, component);
}

app.mount('#app');
// 插件 SDK：插件页面脚本（随插件 jar 发布，运行期加载）通过 window.Jarboot 使用控制台的 Vue/Router/Request 等
installPluginSdk();

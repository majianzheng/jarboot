import path from 'path';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';

/**
 * 构建 ai-chat-plugin 的移动端页面（npm run build:plugin-ai-mobile）。
 *
 * 产物写入插件 jar 资源目录：
 *   plugins/ai-chat-plugin/src/main/resources/page/mobile/index.js   IIFE，window.JarbootMobilePlugin = { default: Component }
 *   plugins/ai-chat-plugin/src/main/resources/page/mobile/index.css  页面样式
 *
 * 服务端 PluginMetaReader 探测到 page/mobile/index.js 即把插件标记为 hasMobilePage=true；
 * 移动端插件列表据此展示「移动版」入口，路由 /plugins/page/ai-chat-plugin 加载并渲染。
 *
 * vue / vant 设为 external 并映射到 window.JarbootMobile.vue / window.JarbootMobile.vant（移动端控制台注入的 SDK），
 * 保证插件与宿主共享同一个 Vue 实例与 Vant 组件/样式；因此工具链版本与 jarboot-mobile 保持一致（在 jarboot-ui2 下构建）。
 */
const rootDir = path.dirname(fileURLToPath(import.meta.url));
const pluginSrc = path.resolve(rootDir, '../plugins/ai-chat-plugin/frontend/src');
const pluginRoot = path.resolve(rootDir, '../plugins/ai-chat-plugin/frontend');
const outDir = path.resolve(rootDir, '../plugins/ai-chat-plugin/src/main/resources/page/mobile');

export default defineConfig({
  plugins: [vue()],
  root: pluginRoot,
  cacheDir: path.resolve(rootDir, 'node_modules/.vite-ai-mobile-plugin'),
  resolve: {
    alias: { '@': pluginSrc },
  },
  build: {
    outDir,
    emptyOutDir: true,
    copyPublicDir: false,
    cssCodeSplit: false,
    lib: {
      entry: path.resolve(pluginSrc, 'mobile/index.ts'),
      name: 'JarbootMobilePlugin',
      formats: ['iife'],
      fileName: 'index',
      cssFileName: 'index',
    },
    rollupOptions: {
      external: ['vue', 'vant'],
      output: {
        globals: { vue: 'JarbootMobile.vue', vant: 'JarbootMobile.vant' },
        entryFileNames: 'index.js',
      },
    },
  },
});

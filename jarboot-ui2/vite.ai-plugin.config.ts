import path from 'path';
import { fileURLToPath } from 'node:url';
/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';

/**
 * 构建 ai-chat-plugin 的前端页面（npm run build:plugin-ai）。
 *
 * 产物直接写进插件 jar 的资源目录：
 *   plugins/ai-chat-plugin/src/main/resources/page/index.js   IIFE 包，window.JarbootPlugin = { default: Component }
 *   plugins/ai-chat-plugin/src/main/resources/page/index.css  页面样式（含 scoped）
 *
 * 页面随插件 jar 发布，由控制台在运行期直接加载渲染（不使用 iframe，也不打进控制台包）。
 * vue 设为 external 并映射到 window.Jarboot.vue（控制台注入的 SDK），
 * 保证插件和控制台用的是同一份 Vue 实例；因此必须用与控制台相同的工具链/版本编译，这就是配置放在 jarboot-ui2 的原因。
 */
const rootDir = path.dirname(fileURLToPath(import.meta.url));
const pluginSrc = path.resolve(rootDir, '../plugins/ai-chat-plugin/frontend/src');
// root 指向插件前端目录：SFC 必须在 root 之内才会被 @vitejs/plugin-vue 处理；依赖/预处理器仍从 jarboot-ui2 解析
const pluginRoot = path.resolve(rootDir, '../plugins/ai-chat-plugin/frontend');
const pluginPage = path.resolve(rootDir, '../plugins/ai-chat-plugin/src/main/resources/page');

export default defineConfig({
  plugins: [vue()],
  root: pluginRoot,
  cacheDir: path.resolve(rootDir, 'node_modules/.vite-ai-plugin'),
  resolve: {
    alias: {
      // 插件前端内部的 @/ 指向自己的 src
      '@': pluginSrc,
    },
  },
  css: {
    preprocessorOptions: {
      scss: { api: 'modern-compiler', silenceDeprecations: ['legacy-js-api'] },
    },
  },
  build: {
    outDir: pluginPage,
    // page/ 下还有 icon.svg 与 i18n/，不能清空；也不要把 jarboot-ui2/public 拷进来
    emptyOutDir: false,
    copyPublicDir: false,
    lib: {
      entry: path.resolve(pluginSrc, 'index.ts'),
      name: 'JarbootPlugin',
      formats: ['iife'],
      // 产物固定为 page/index.js + page/index.css（宿主按约定加载）
      fileName: 'index',
      cssFileName: 'index',
    },
    rollupOptions: {
      external: ['vue'],
      output: {
        globals: { vue: 'Jarboot.vue' },
        // Vite 对 iife 默认输出 .iife.js，这里固定成宿主约定的 index.js
        entryFileNames: 'index.js',
      },
    },
  },
});

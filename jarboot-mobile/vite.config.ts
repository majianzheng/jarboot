import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import Components from 'unplugin-vue-components/vite';
import { VantResolver } from '@vant/auto-import-resolver';

const rootDir = path.dirname(fileURLToPath(import.meta.url));
const pkg = JSON.parse(fs.readFileSync(path.join(rootDir, 'package.json'), 'utf-8'));
// 本地调试：后端（VS Code 调试启动的 JarBootServerApplication）地址
const server = process.env.VITE_DEV_SERVER || 'http://localhost:9899';

// https://vitejs.dev/config/
export default defineConfig({
  base: '/jarboot/m/',
  define: { __APP_VERSION__: JSON.stringify(pkg.version) },
  resolve: {
    alias: {
      '@': path.join(rootDir, 'src'),
      // 完整构建：带运行时模板编译器，PC 插件脚本通过 Jarboot.vue 用 template 字符串写页面
      vue: 'vue/dist/vue.esm-bundler.js',
    },
  },
  server: {
    port: 5174,
    host: true,
    proxy: {
      '/api': server,
      // 切换 UI 偏好接口（服务端下发 Cookie 后 302 回入口页）
      '/jarboot/ui': server,
      // 偏好设置（产品名 / LOGO / ICON / 登录背景）接口与图片，不在 /api 下
      '/jarboot/preferences': server,
      // 插件页面（/{pluginDir}/mobile/index.js|css、PC 页面 /{pluginDir}/index.js|css 与 i18n/*.json）
      // 由后端 fe 目录提供，路径取决于已安装插件目录名，统一按 /<dir>/... 规则转发到后端。
      '^/(?!api/|jarboot/|@|node_modules/|assets/|favicon\\.svg)[^/]+/(mobile/|index\\.(js|css)$|i18n/)': server,
    },
  },
  build: {
    outDir: 'dist',
    emptyOutDir: true,
    sourcemap: false,
    chunkSizeWarningLimit: 1500,
  },
  plugins: [
    vue(),
    Components({
      extensions: ['vue'],
      // 已在 main.ts 引入完整的 vant/lib/index.css；关闭按需样式注入，避免后加载的重复样式
      // （如 .van-popup 的背景）覆盖 Toast 等复用 popup 基类的组件
      resolvers: [VantResolver({ importStyle: false })],
      dts: 'src/components.d.ts',
    }),
  ],
});

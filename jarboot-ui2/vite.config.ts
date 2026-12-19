import path from 'path';
import { fileURLToPath } from 'node:url';
/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import vueJsx from '@vitejs/plugin-vue-jsx';

import Components from 'unplugin-vue-components/vite';
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers';
import { createSvgIconsPlugin } from 'vite-plugin-svg-icons';

import Unocss from 'unocss/vite';
import { presetAttributify, presetIcons, presetUno, transformerDirectives, transformerVariantGroup } from 'unocss';

const host = 'http://localhost:9899';
const rootDir = path.dirname(fileURLToPath(import.meta.url));
// https://vitejs.dev/config/
export default defineConfig({
  base: '/jarboot/',
  resolve: {
    alias: {
      '@': path.join(rootDir, './src'),
      // 完整构建（含运行时模板编译器）：插件页面以 template 字符串随 jar 发布，由控制台在运行期编译
      vue: 'vue/dist/vue.esm-bundler.js',
    },
  },
  server: {
    proxy: {
      '/api': host,
      '/jarboot/plugins': host,
      '/jarboot/preferences': host,
      // 桌面 / 移动端切换入口（后端下发 Cookie 后 302 到对应控制台）
      '/jarboot/ui': host,
    },
  },
  css: {
    preprocessorOptions: {
      scss: { api: 'modern-compiler', silenceDeprecations: ['legacy-js-api'] },
    },
  },
  optimizeDeps: {
    include: [
      'element-plus/es',
      '@vueuse/core',
      'echarts',
      'codemirror',
      // CodeMirror 6：按需加载的语言包（避免开发期首次打开文件时触发依赖预构建刷新）
      '@codemirror/language-data',
      '@codemirror/merge',
      '@xterm/xterm',
      '@xterm/addon-attach',
      '@xterm/addon-canvas',
      '@xterm/addon-fit',
      '@xterm/addon-search',
      '@xterm/addon-serialize',
      '@xterm/addon-unicode11',
      '@xterm/addon-web-links',
    ],
  },
  plugins: [
    vue(),
    vueJsx(),
    Components({
      extensions: ['vue', 'md'],
      // allow auto import and register components used in markdown
      include: [/\.vue$/, /\.vue\?vue/, /\.ts$/, /\.md$/],
      resolvers: [
        ElementPlusResolver({
          importStyle: false,
        }),
      ],
      dts: 'src/components.d.ts',
    }),

    Unocss({
      presets: [
        presetUno(),
        presetAttributify(),
        presetIcons({
          scale: 1.2,
          warn: true,
        }),
      ],
      transformers: [transformerDirectives(), transformerVariantGroup()],
    }),
    createSvgIconsPlugin({
      iconDirs: [path.resolve(rootDir, 'src/assets')],
      symbolId: 'icon-[dir]-[name]',
      customDomId: '__svg__icons__dom__',
    }),
  ],
  test: {
    server: {
      deps: {
        inline: ['element-plus'],
      },
    },
  },
});

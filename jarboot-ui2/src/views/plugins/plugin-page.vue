<script setup lang="ts">
import { computed, markRaw, onErrorCaptured, onBeforeUnmount, shallowRef, ref, watch, type Component } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRoute, useRouter } from 'vue-router';
import { PAGE_PLUGINS } from '@/common/route-name-constants';
import { menuLabelOf } from '@/common/menu-label';
import { useBasicStore } from '@/stores';
import { PLUGIN_PAGE_ENTRY, PLUGIN_PAGE_STYLE, pluginAssetUrl } from '@/common/plugin-assets';
import { takePlugin } from '@/common/plugin-sdk';

/**
 * 插件界面宿主：插件页面随插件 jar 发布（page/index.js + page/index.css），在运行期直接加载并渲染，
 * 不使用 iframe，也不把插件代码打进控制台包——卸载插件后 fe/{dir} 随之删除，菜单与页面一起消失。
 *
 * 加载流程：注入 `<script src=/{dir}/index.js>` → 脚本内调用 `Jarboot.registerPlugin(dir, Component)`
 * （或 Vite lib 产物的 `window.JarbootPlugin`）→ 取出组件渲染；再按需挂上 `index.css`。
 * 主题（--jb-* 变量）、语言（vue-i18n）、登录态（Request）由 window.Jarboot SDK 与控制台共享。
 */
const { t, te } = useI18n();
const route = useRoute();
const router = useRouter();
const basic = useBasicStore();
/**
 * 本实例所属的路由（名 + 路径）：页面被 keep-alive 缓存期间路由会切到别的页面，
 * 那些路由的 meta/params 不属于本实例，必须忽略，否则缓存的页面会去加载别的插件。
 */
const ownRouteKey = `${String(route.name ?? '')}|${route.path}`;
const mine = computed(() => `${String(route.name ?? '')}|${route.path}` === ownRouteKey);

// 插件前端目录名（fe/{dir}）：
// - 插件管理页跳转：来自路由参数 name
// - 菜单进入（动态路由 plugin:<name>）：来自路由名，后端落盘目录优先用 meta 透传的 feDir
const name = computed(() => {
  if (!mine.value) {
    return '';
  }
  const fromParams = String(route.params.name ?? '');
  if (fromParams) {
    return fromParams;
  }
  const fromMeta = route.meta.pluginDir;
  if (typeof fromMeta === 'string' && fromMeta) {
    return fromMeta;
  }
  const routeName = String(route.name ?? '');
  return routeName.startsWith('plugin:') ? routeName.slice('plugin:'.length) : '';
});
/** 目录名即页面注册键 */
const dir = computed(() => name.value);
/** jar 内是否提供了页面入口（后端按 page/index.js 判定） */
const provided = computed(() => {
  if (!mine.value) {
    return false;
  }
  const declared = route.meta.pluginHasPage;
  return typeof declared === 'boolean' ? declared : !!dir.value;
});

/** 当前插件的菜单文案（i18n 优先），用于页面标题 */
const pluginLabel = computed(() => {
  const item = basic.menus.flatMap(m => m.children || []).find(c => c.name === route.name);
  return item ? menuLabelOf(item, t, te) : dir.value;
});

type State = 'loading' | 'ready' | 'missing' | 'error';
const state = ref<State>('loading');
const page = shallowRef<Component | null>(null);
const errorText = ref('');
let loadSeq = 0;
/** 当前已加载的插件目录名：同一路由回来（页面被 keep-alive 缓存）时不重新加载，避免重建组件丢状态 */
let loadedDir = '';
/** 本实例挂上的样式所属目录：卸载时只移除自己的，不碰其它（含被 keep-alive 缓存的）插件页面的样式 */
/** 本实例持有的样式引用（按目录计引用数，见 styleRefs） */
let ownStyleDir = '';
/**
 * 已挂载的插件样式表：目录名 → { link, refs }。
 * 同一插件的样式只挂一份，多个页面实例（路由切换时可能短暂并存）按引用计数共享；
 * 被 keep-alive 缓存的页面不释放引用，样式一直保留，最后一个引用释放时才移除 <link>。
 */
const styleRefs = new Map<string, { link: HTMLLinkElement; refs: number }>();

/** 注入插件脚本：普通 <script>（非 module），跨源/同源都能加载，插件脚本通过 Jarboot.registerPlugin 注册页面 */
function loadScript(src: string): Promise<void> {
  return new Promise((resolve, reject) => {
    const script = document.createElement('script');
    script.src = src;
    script.async = true;
    script.onload = () => {
      // 脚本已执行完毕，节点可以移除（卸载插件后 DOM 里也不残留）
      script.remove();
      resolve();
    };
    script.onerror = () => {
      script.remove();
      reject(new Error(`加载失败 ${src}`));
    };
    document.head.appendChild(script);
  });
}

/** 挂上插件样式：同一插件只挂一份 <link>，引用计数 +1（没有 index.css 时由 onerror 自行移除） */
function attachStyle(dir: string, src: string) {
  const existing = styleRefs.get(dir);
  if (existing) {
    existing.refs += 1;
    return;
  }
  const link = document.createElement('link');
  link.rel = 'stylesheet';
  link.href = src;
  link.dataset.jarbootPluginCss = dir;
  const entry = { link, refs: 1 };
  link.onerror = () => {
    link.remove();
    styleRefs.delete(dir);
  };
  document.head.appendChild(link);
  styleRefs.set(dir, entry);
}

/** 释放一次样式引用：归零时移除 <link>（页面真正卸载时调用；keep-alive 缓存中的页面不释放，样式保留） */
function detachStyle(dir: string) {
  const entry = styleRefs.get(dir);
  if (!entry) {
    return;
  }
  entry.refs -= 1;
  if (entry.refs <= 0) {
    entry.link.remove();
    styleRefs.delete(dir);
  }
}

async function load(force = false) {
  const seq = ++loadSeq;
  const current = dir.value;
  if (!current) {
    // 路由解析过程中的瞬时空值：保持当前状态，等目录名就位后再加载
    return;
  }
  if (!force && loadedDir === current && page.value) {
    return;
  }
  page.value = null;
  loadedDir = '';
  errorText.value = '';
  if (!provided.value) {
    state.value = 'missing';
    return;
  }
  state.value = 'loading';
  try {
    await loadScript(pluginAssetUrl(current, PLUGIN_PAGE_ENTRY));
    if (seq !== loadSeq) return;
    // 两种入口约定：Jarboot.registerPlugin(dir, Component) 或 Vite lib 产物 window.JarbootPlugin
    const fromLib = window.JarbootPlugin;
    // 顶层 var 声明的全局属性不可 delete（严格模式下会抛错），只能置空
    window.JarbootPlugin = undefined;
    const component = takePlugin(current) || (fromLib && ((fromLib as any).default ?? fromLib));
    if (!component) {
      throw new Error(t('PLUGIN_PAGE_NOT_REGISTERED'));
    }
    if (ownStyleDir) {
      // 本实例重新加载（重试/路由解析抖动）：先释放自己上一次的引用，再挂新的一份
      detachStyle(ownStyleDir);
      ownStyleDir = '';
    }
    attachStyle(current, pluginAssetUrl(current, PLUGIN_PAGE_STYLE));
    ownStyleDir = current;
    page.value = markRaw(component as Component);
    loadedDir = current;
    state.value = 'ready';
  } catch (e: any) {
    if (seq !== loadSeq) return;
    errorText.value = e?.message || String(e || '');
    state.value = 'error';
  }
}

// 页面组件内部的运行时错误只记录，不把整页替换成错误态（避免一次事件处理异常把界面打没）
onErrorCaptured(err => {
  console.error(`[plugin-page] ${dir.value} 运行时错误`, err);
  return false;
});

watch(dir, () => load(), { immediate: true });

onBeforeUnmount(() => {
  if (ownStyleDir) {
    detachStyle(ownStyleDir);
  }
});

/** 回插件管理页：仅在插件未提供界面脚本时作为出口 */
function back() {
  router.push({ name: PAGE_PLUGINS });
}
</script>

<template>
  <div class="jp-page_detail">
    <div v-if="state === 'ready' && page" class="jp-plugin-page">
      <component :is="page" />
    </div>

    <div v-else class="jp-plugin-state">
      <template v-if="state === 'loading'">
        <span class="jp-plugin-spin" />
        <span>{{ t('LOADING') }}</span>
      </template>

      <template v-else-if="state === 'missing'">
        <b>{{ pluginLabel }}</b>
        <span>{{ t('PLUGIN_PAGE_MISSING') }}</span>
        <code>plugins/{{ dir || '{插件名}' }}/src/main/resources/page/index.js</code>
        <div class="jp-acts">
          <button class="jp-btn jp-sm" type="button" @click="back">{{ t('PLUGINS') }}</button>
        </div>
      </template>

      <template v-else>
        <span
          >{{ t('PLUGIN_PAGE_FAILED') }}<template v-if="errorText">：{{ errorText }}</template></span
        >
        <div class="jp-acts">
          <button class="jp-btn jp-sm jp-primary" type="button" @click="load(true)">{{ t('PLUGIN_RELOAD') }}</button>
          <button class="jp-btn jp-sm jp-ghost" type="button" @click="back">{{ t('PLUGINS') }}</button>
        </div>
      </template>
    </div>
  </div>
</template>

<style lang="less">
@import './plugin-ui.less';
</style>

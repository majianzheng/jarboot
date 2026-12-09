<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRoute, useRouter } from 'vue-router';
import { PAGE_PLUGINS } from '@/common/route-name-constants';
import { pluginPageUrlByDir } from './plugin-utils';
import { isPluginRoute } from '@/common/plugin-menu';
import { menuLabelOf } from '@/common/menu-label';
import { useBasicStore } from '@/stores';

const { t, te } = useI18n();
const route = useRoute();
const router = useRouter();
const basic = useBasicStore();

const type = computed(() => String(route.params.type ?? route.meta.pluginType ?? ''));
// 插件前端目录名（fe/{dir}）：
// - 插件管理页跳转：来自路由参数 name
// - 菜单进入（动态路由 plugin:<name>）：来自路由名，后端落盘目录优先用 meta 透传的 feDir
const name = computed(() => {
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
const valid = computed(() => !!name.value);

/** 面包屑：所属主菜单（插件菜单取 i18n/title，内置取 i18n）。直接从 store 解析，不依赖 subNameMap */
const parentLabel = computed(() => {
  const module = route.meta.module as string | undefined;
  const menu = basic.menus.find(m => m.module === module);
  return menu ? menuLabelOf(menu, t, te) : '';
});

/** 当前插件的菜单文案（i18n 优先），用于面包屑末级 */
const pluginLabel = computed(() => {
  const item = basic.menus.flatMap(m => m.children || []).find(c => c.name === route.name);
  return item ? menuLabelOf(item, t, te) : name.value;
});

/** 控制台主题，透传给插件页面，插件可按 ?theme= 适配配色 */
const isDark = ref(document.documentElement.classList.contains('dark'));
/** 控制台语言：变化时重建 iframe，让插件页面按 ?locale= 重新加载文案 */
const { locale } = useI18n();
const src = computed(() => pluginPageUrlByDir(name.value, isDark.value ? 'dark' : 'light', locale.value));

let themeObserver: MutationObserver | undefined;

const frameKey = ref(0);
const loaded = ref(false);
const failed = ref(false);
let timer: ReturnType<typeof setTimeout> | undefined;

function clearTimer() {
  if (timer) {
    clearTimeout(timer);
    timer = undefined;
  }
}

function startTimer() {
  clearTimer();
  timer = setTimeout(() => {
    if (!loaded.value) {
      failed.value = true;
    }
  }, 10000);
}

function reset() {
  loaded.value = false;
  failed.value = false;
  startTimer();
}

function onLoad(event: Event) {
  clearTimer();
  // 插件 jar 内无 page/index.html 时，后端会返回空白/404 文档，这里视为未提供界面
  const frame = event.target as HTMLIFrameElement;
  try {
    const doc = frame.contentDocument;
    const body = doc?.body;
    if (body && !body.textContent?.trim() && body.children.length === 0) {
      failed.value = true;
      loaded.value = false;
      return;
    }
  } catch {
    // 跨域时不校验内容，直接按加载成功处理
  }
  loaded.value = true;
  failed.value = false;
}

function reload() {
  frameKey.value += 1;
  reset();
}

/**
 * 返回：回到所属主菜单的默认子页（第一个非插件子项），没有则回插件管理。
 * 直接从 store 的菜单数据解析，不依赖 subNameMap（其对象引用可能因菜单重建而失效）。
 */
function back() {
  const module = route.meta.module as string | undefined;
  const menu = basic.menus.find(m => m.module === module);
  const fallback = menu?.children?.find(c => !isPluginRoute(c.name))?.name;
  router.push({ name: fallback ?? PAGE_PLUGINS });
}

function openNewWindow() {
  window.open(src.value, '_blank');
}

watch([type, name, isDark, locale], reset);
onMounted(() => {
  startTimer();
  // 控制台切换主题时同步刷新插件页面，保证深浅色一致
  themeObserver = new MutationObserver(() => {
    isDark.value = document.documentElement.classList.contains('dark');
  });
  themeObserver.observe(document.documentElement, { attributes: true, attributeFilter: ['class'] });
});
onBeforeUnmount(() => {
  clearTimer();
  themeObserver?.disconnect();
});
</script>

<template>
  <div class="jp-page_detail">
    <!-- 页头：面包屑 + 操作，保证进入插件页后可返回、可刷新 -->
    <div class="jp-pp-head">
      <div class="jp-crumbs">
        <button type="button" @click="back">{{ parentLabel || t('PLUGINS') }}</button>
        <span class="jp-sep">/</span>
        <span class="jp-cur">{{ pluginLabel }}</span>
      </div>
      <div class="jp-acts">
        <button class="jp-btn" type="button" @click="back">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <path d="M10 5l-7 7 7 7" />
            <path d="M3 12h18" />
          </svg>
          <span>{{ t('PLUGIN_BACK') }}</span>
        </button>
        <button class="jp-btn" type="button" @click="reload">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <path d="M20 11a8 8 0 1 0-2.3 5.7" />
            <path d="M20 5v6h-6" />
          </svg>
          <span>{{ t('PLUGIN_RELOAD') }}</span>
        </button>
        <button class="jp-btn jp-ghost" type="button" @click="openNewWindow">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <path d="M14 4h6v6" />
            <path d="M20 4l-8 8" />
            <path d="M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5" />
          </svg>
          <span>{{ t('PLUGIN_NEW_WINDOW') }}</span>
        </button>
      </div>
    </div>

    <div class="jp-frame">
      <div class="jp-frame-body">
        <iframe v-if="valid" :key="frameKey" :src="src" :title="name" @load="onLoad"></iframe>

        <div v-if="!loaded" class="jp-frame-state">
          <template v-if="failed">
            <span>{{ t('PLUGIN_PAGE_FAILED') }}</span>
            <button class="jp-btn jp-sm" type="button" @click="reload">{{ t('PLUGIN_RELOAD') }}</button>
          </template>
          <span v-else>{{ t('LOADING') }}</span>
        </div>

        <div v-if="!valid" class="jp-frame-state">
          <span>{{ t('PLUGIN_PAGE_FAILED') }}</span>
          <button class="jp-btn jp-sm" type="button" @click="back">{{ t('PLUGIN_BACK') }}</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style lang="less">
@import './plugin-ui.less';
</style>

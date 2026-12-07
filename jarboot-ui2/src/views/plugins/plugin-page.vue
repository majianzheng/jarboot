<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRoute, useRouter } from 'vue-router';
import { PAGE_PLUGINS } from '@/common/route-name-constants';
import { pluginPageUrlByDir } from './plugin-utils';

const { t } = useI18n();
const route = useRoute();
const router = useRouter();

const type = computed(() => String(route.params.type ?? ''));
// 路由参数 name 承载的是插件前端目录名（fe/{dir}），后端落盘目录可能带 -agent 后缀
const name = computed(() => String(route.params.name ?? ''));
const valid = computed(() => (type.value === 'agent' || type.value === 'server') && !!name.value);

/** 控制台主题，透传给插件页面，插件可按 ?theme= 适配配色 */
const isDark = ref(document.documentElement.classList.contains('dark'));
const src = computed(() => pluginPageUrlByDir(name.value, isDark.value ? 'dark' : 'light'));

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

function back() {
  router.push({ name: PAGE_PLUGINS });
}

watch([type, name, isDark], reset);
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
    <!--    <div class="jp-crumbs">-->
    <!--      <button type="button" @click="back">{{ t('PLUGINS') }}</button>-->
    <!--      <span class="jp-sep">/</span>-->
    <!--      <span>{{ name }}</span>-->
    <!--      <span class="jp-sep">/</span>-->
    <!--      <span class="jp-cur">{{ t('PLUGIN_UI_NAME') }}</span>-->
    <!--    </div>-->

    <!--    <div class="jp-pp-head">-->
    <!--      <h1>{{ t('PLUGIN_PAGE_PREVIEW') }}</h1>-->
    <!--      <div class="jp-acts">-->
    <!--        <button class="jp-btn" type="button" @click="back">-->
    <!--          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">-->
    <!--            <path d="M10 5l-7 7 7 7" />-->
    <!--            <path d="M3 12h18" />-->
    <!--          </svg>-->
    <!--          <span>{{ t('PLUGIN_BACK') }}</span>-->
    <!--        </button>-->
    <!--        <button class="jp-btn" type="button" @click="reload">-->
    <!--          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">-->
    <!--            <path d="M20 11a8 8 0 1 0-2.3 5.7" />-->
    <!--            <path d="M20 5v6h-6" />-->
    <!--          </svg>-->
    <!--          <span>{{ t('PLUGIN_RELOAD') }}</span>-->
    <!--        </button>-->
    <!--        <button class="jp-btn jp-ghost" type="button" @click="openNewWindow">-->
    <!--          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">-->
    <!--            <path d="M14 4h6v6" />-->
    <!--            <path d="M20 4l-8 8" />-->
    <!--            <path d="M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5" />-->
    <!--          </svg>-->
    <!--          <span>{{ t('PLUGIN_NEW_WINDOW') }}</span>-->
    <!--        </button>-->
    <!--      </div>-->
    <!--    </div>-->
    <!--    <div class="jp-frame">-->
    <!--      <div class="jp-frame-bar">-->
    <!--        <span class="jp-d jp-d1"></span>-->
    <!--        <span class="jp-d jp-d2"></span>-->
    <!--        <span class="jp-d jp-d3"></span>-->
    <!--        <span class="jp-url">-->
    <!--          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">-->
    <!--            <rect x="5" y="10.5" width="14" height="9" rx="2" />-->
    <!--            <path d="M8.5 10.5V8a3.5 3.5 0 1 1 7 0v2.5" />-->
    <!--          </svg>-->
    <!--          <span>{{ src }}</span>-->
    <!--        </span>-->
    <!--      </div>-->
    <!--      <div class="jp-frame-body">-->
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
  <!--    </div>-->

  <!--    <div class="jp-footnote">-->
  <!--      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">-->
  <!--        <circle cx="12" cy="12" r="9" />-->
  <!--        <path d="M12 8h.01" />-->
  <!--        <path d="M11 12h1v4h1" />-->
  <!--      </svg>-->
  <!--      <span>这是插件自带的页面，运行在 Jarboot 主框架的内容区内，与宿主共用登录态；也可复制入口地址在新窗口独立打开。</span>-->
  <!--    </div>-->
  <!--  </div>-->
</template>

<style lang="less">
@import './plugin-ui.less';
</style>

<template>
  <div class="plugin-host" :class="{ 'jb-pc-compat': mode === 'compat' }">
    <div class="plugin-host__body" :class="{ 'plugin-host__body--scroll': isScroll, 'plugin-host__body--compat': mode === 'compat' }">
      <div v-if="state === 'loading'" class="plugin-host__center">
        <van-loading size="26" vertical>{{ t('common.loading') }}</van-loading>
      </div>
      <div v-else-if="state === 'error'" class="plugin-host__center">
        <van-empty image="error" :description="errorText || t('plugins.openFailed')">
          <van-button size="small" type="primary" round @click="load()">{{ t('plugins.reload') }}</van-button>
        </van-empty>
      </div>
      <div v-else-if="state === 'missing'" class="plugin-host__center">
        <van-empty image="search" :description="t('plugins.pageMissing')">
          <van-button v-if="mode !== 'compat'" size="small" type="primary" round @click="switchToCompat">{{ t('plugins.tryCompat') }}</van-button>
        </van-empty>
      </div>
      <component :is="comp" v-else-if="comp" :key="mode + dir" class="plugin-host__comp" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onErrorCaptured, ref, shallowRef, watch, type Component } from 'vue';
import { useI18n } from 'vue-i18n';
import { getMobilePluginComponent } from '@/common/plugin-sdk';
import { ensurePcSdk, takePcPlugin } from '@/common/pc-plugin-sdk';

/**
 * 插件页面宿主：加载插件脚本与样式并渲染。
 *  - mobile：加载 /{dir}/mobile/index.js（JarbootMobile SDK）
 *  - compat：加载 PC 页面 /{dir}/index.js（window.Jarboot 兼容层）
 * 宿主只负责加载与异常兜底，标题栏/返回由外层页面负责。
 */
const props = withDefaults(defineProps<{ dir: string; mode?: 'mobile' | 'compat'; scroll?: boolean }>(), {
  mode: 'mobile',
  scroll: false,
});
const emit = defineEmits<{ (e: 'update:mode', m: 'mobile' | 'compat'): void; (e: 'ready', ok: boolean): void }>();

const { t } = useI18n();
const dir = computed(() => props.dir);
const mode = computed(() => props.mode);

type HostState = 'loading' | 'ready' | 'missing' | 'error';
const state = ref<HostState>('loading');
const errorText = ref('');
const comp = shallowRef<Component | null>(null);
let seq = 0;
/** 兼容页面按文档流排版，由外层滚动；原生移动页自己管理滚动 */
const isScroll = computed(() => mode.value === 'compat' || state.value !== 'ready' || props.scroll);

const scriptPromises = new Map<string, Promise<void>>();
const cssLoaded = new Set<string>();

function loadScript(url: string, key: string): Promise<void> {
  const exist = scriptPromises.get(key);
  if (exist) return exist;
  const p = new Promise<void>((resolve, reject) => {
    const script = document.createElement('script');
    script.src = url;
    script.async = true;
    script.dataset.jbPlugin = key;
    script.onload = () => resolve();
    script.onerror = () => {
      scriptPromises.delete(key);
      script.remove();
      reject(new Error(url));
    };
    document.head.appendChild(script);
  });
  scriptPromises.set(key, p);
  return p;
}

function attachCss(url: string, id: string) {
  if (cssLoaded.has(id) || document.getElementById(id)) return;
  cssLoaded.add(id);
  const link = document.createElement('link');
  link.id = id;
  link.rel = 'stylesheet';
  link.href = url;
  link.onerror = () => {
    link.remove();
    cssLoaded.delete(id);
  };
  document.head.appendChild(link);
}

const pluginGlobal = () => (window as unknown as { JarbootMobilePlugin?: { default?: Component } }).JarbootMobilePlugin;

async function loadMobile(d: string): Promise<Component | null> {
  if (!getMobilePluginComponent(d)) {
    await loadScript(`/${encodeURIComponent(d)}/mobile/index.js`, `m:${d}`);
  }
  attachCss(`/${encodeURIComponent(d)}/mobile/index.css`, `jb-mobile-plugin-css-${d}`);
  return getMobilePluginComponent(d) || (pluginGlobal()?.default as Component | undefined) || null;
}

async function loadCompat(d: string): Promise<Component | null> {
  await ensurePcSdk();
  await loadScript(`/${encodeURIComponent(d)}/index.js`, `pc:${d}`);
  attachCss(`/${encodeURIComponent(d)}/index.css`, `jb-pc-plugin-css-${d}`);
  return takePcPlugin(d);
}

async function load() {
  const d = dir.value;
  const my = ++seq;
  comp.value = null;
  errorText.value = '';
  state.value = 'loading';
  emit('ready', false);
  if (!d) {
    state.value = 'missing';
    return;
  }
  try {
    const c = mode.value === 'compat' ? await loadCompat(d) : await loadMobile(d);
    if (my !== seq) return;
    if (!c) {
      state.value = 'missing';
      return;
    }
    comp.value = c;
    state.value = 'ready';
    emit('ready', true);
  } catch (e: any) {
    if (my !== seq) return;
    errorText.value = (e as Error)?.message ? `${t('plugins.openFailed')}: ${(e as Error).message}` : t('plugins.openFailed');
    state.value = 'error';
  }
}

function switchToCompat() {
  emit('update:mode', 'compat');
}

watch([dir, mode], () => load(), { immediate: true });

onErrorCaptured(err => {
  errorText.value = (err as any)?.message ? `${t('plugins.openFailed')}: ${(err as any).message}` : t('plugins.openFailed');
  state.value = 'error';
  return false;
});
</script>

<style scoped>
.plugin-host {
  display: flex;
  flex-direction: column;
  min-height: 0;
  flex: 1;
}
.plugin-host__body {
  flex: 1;
  min-height: 0;
  position: relative;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--van-background);
}
.plugin-host__body--scroll {
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
}
.plugin-host__comp {
  flex: 1;
  min-height: 0;
}
.plugin-host__center {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}
/* 兼容模式：PC 页面按普通块级文档流排版（与 PC 宿主 .jp-plugin-page 一致），交给外层滚动 */
.plugin-host__body--compat {
  display: block;
}
.plugin-host__body--compat .plugin-host__comp {
  min-height: auto;
}
.plugin-host__body--compat .plugin-host__center {
  height: 100%;
}
</style>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import PluginsService from '@/services/PluginsService';
import type { PluginInfo } from '@/types';
import { PLUGIN_PAGE } from '@/common/route-name-constants';
import { isPluginEnabled, parseMenuDecl, pluginRouteName, registerPluginMenus } from '@/common/plugin-menu';
import PluginCard from './components/plugin-card.vue';
import PluginDrawer from './components/plugin-drawer.vue';
import PluginUpload from './components/plugin-upload.vue';
import PluginRemoveDialog from './components/plugin-remove-dialog.vue';
import { DEMO_PLUGINS, MAX_SHOW_NAME_LENGTH, normalizePlugin, pluginCodeName, pluginKey, pluginName, pluginPageDir } from './plugin-utils';

type TypeFilter = 'all' | 'server' | 'agent';

const { t, tm } = useI18n();
/** 脚注含 <code> 标记：用 tm 取原始文案再 v-html，避免 vue-i18n 把 HTML/花括号当消息语法编译 */
const nativePageNote = computed(() => {
  const value = tm('PLUGIN_NATIVE_PAGE_NOTE');
  return typeof value === 'string' ? value : '';
});
const route = useRoute();
const router = useRouter();

const state = reactive({
  loading: false,
  keyword: '',
  type: 'all' as TypeFilter,
  view: (localStorage.getItem('jarboot-plugin-view') as 'card' | 'list') || 'card',
});

const plugins = ref<PluginInfo[]>([]);
const drawerVisible = ref(false);
const uploadVisible = ref(false);
const removeVisible = ref(false);
const current = ref<PluginInfo | null>(null);
const removing = ref<PluginInfo | null>(null);
const mockMode = computed(() => route.query.mock === '1');
const bars = [10, 17, 13, 22, 16, 26];

const stats = computed(() => ({
  total: plugins.value.length,
  server: plugins.value.filter(item => item.type === 'server').length,
  agent: plugins.value.filter(item => item.type === 'agent').length,
  withPage: plugins.value.filter(item => item.hasPage !== false).length,
}));

const filtered = computed(() => {
  const keyword = state.keyword.trim().toLowerCase();
  return plugins.value.filter(item => {
    const matchType = state.type === 'all' || item.type === state.type;
    const matchKeyword =
      !keyword ||
      pluginName(item).toLowerCase().includes(keyword) ||
      pluginCodeName(item).toLowerCase().includes(keyword) ||
      item.fileName.toLowerCase().includes(keyword);
    return matchType && matchKeyword;
  });
});

async function load() {
  state.loading = true;
  try {
    if (mockMode.value) {
      plugins.value = DEMO_PLUGINS.map(p => normalizePlugin(p));
    } else {
      const list = await PluginsService.getAgentPlugins();
      plugins.value = (list ?? []).map(p => normalizePlugin(p));
    }
  } catch {
    plugins.value = [];
  } finally {
    state.loading = false;
  }
}

function refresh() {
  load().then(() => {
    ElMessage.success(t('PLUGIN_REFRESH_DONE'));
  });
}

function setView(view: 'card' | 'list') {
  state.view = view;
  localStorage.setItem('jarboot-plugin-view', view);
}

function openPage(plugin: PluginInfo) {
  drawerVisible.value = false;
  if (!isPluginEnabled(plugin)) {
    ElMessage.warning(t('PLUGIN_DISABLED_OPEN_TIP'));
    return;
  }
  // 注册了菜单的插件走其动态路由（保持所属主菜单高亮、可返回）；否则走独立的插件页路由
  const decl = parseMenuDecl(plugin);
  if (decl && router.hasRoute(pluginRouteName(plugin))) {
    router.push({ name: pluginRouteName(plugin) });
    return;
  }
  router.push({
    name: PLUGIN_PAGE,
    params: { type: plugin.type, name: pluginPageDir(plugin) },
  });
}

function openDetail(plugin: PluginInfo) {
  current.value = plugin;
  drawerVisible.value = true;
}

function askRemove(plugin: PluginInfo) {
  drawerVisible.value = false;
  removing.value = plugin;
  removeVisible.value = true;
}

async function renamePlugin(plugin: PluginInfo, input: string) {
  const name = input.trim();
  if (!name) {
    ElMessage.warning(t('PLUGIN_RENAME_EMPTY'));
    return;
  }
  if (Array.from(name).length > MAX_SHOW_NAME_LENGTH) {
    ElMessage.warning(t('PLUGIN_RENAME_TOO_LONG', { max: MAX_SHOW_NAME_LENGTH }));
    return;
  }
  if (name === pluginName(plugin)) {
    return;
  }
  if (!mockMode.value) {
    try {
      await PluginsService.renamePlugin(plugin.type, plugin.fileName, name);
    } catch {
      // 失败提示由请求拦截器统一下发
      return;
    }
  }
  plugin.showName = name;
  ElMessage.success(t('PLUGIN_RENAME_SUCCESS', { name }));
}

async function confirmRemove(plugin: PluginInfo) {
  removeVisible.value = false;
  try {
    await PluginsService.removePlugin(plugin.type, plugin.fileName);
    plugins.value = plugins.value.filter(item => pluginKey(item) !== pluginKey(plugin));
    if (current.value && pluginKey(current.value) === pluginKey(plugin)) {
      drawerVisible.value = false;
      current.value = null;
    }
    ElMessage.success(t('PLUGIN_REMOVE_SUCCESS', { name: pluginName(plugin) }));
  } catch {
    // 失败提示由请求拦截器统一下发
  }
}

/**
 * 启用/禁用：禁用时确认一次（jar 保留，随时可再启用），成功后立刻重算菜单与页面路由；
 * 后端 Bean / agent 命令要等 Jarboot（server 插件）或目标进程（agent 插件）重启后才真正加载或卸载
 */
async function toggleEnabled(plugin: PluginInfo, enabled: boolean) {
  if (enabled === isPluginEnabled(plugin)) {
    return;
  }
  if (!enabled) {
    try {
      await ElMessageBox.confirm(t('PLUGIN_DISABLE_CONFIRM', { name: pluginName(plugin) }), t('PLUGIN_DISABLE'), {
        type: 'warning',
        confirmButtonText: t('PLUGIN_DISABLE_OK'),
        cancelButtonText: t('CANCEL'),
      });
    } catch {
      return;
    }
  }
  if (!mockMode.value) {
    try {
      await PluginsService.setPluginEnabled(plugin.type, plugin.fileName, enabled);
    } catch {
      // 失败提示由请求拦截器统一下发
      return;
    }
  }
  plugin.enabled = enabled;
  if (current.value && pluginKey(current.value) === pluginKey(plugin)) {
    current.value.enabled = enabled;
  }
  ElMessage.success(
    enabled ? t('PLUGIN_ENABLE_SUCCESS', { name: pluginName(plugin) }) : t('PLUGIN_DISABLE_SUCCESS', { name: pluginName(plugin) })
  );
  // 菜单与页面路由立即跟随：禁用的插件从菜单消失、路由移除；启用的插件重新注册
  try {
    await registerPluginMenus(router);
  } catch (e) {
    console.warn('[plugins] re-register plugin menus failed', e);
  }
}

onMounted(load);
</script>

<template>
  <div class="jp-page">
    <div class="jp-head">
      <div>
        <h1>
          <span>{{ t('PLUGINS') }}</span>
          <span class="jp-tag-soft">Plugin</span>
        </h1>
        <p>
          {{ t('PLUGIN_INTRO_1') }}<code>plugins/{agent|server}</code>{{ t('PLUGIN_INTRO_2') }}<code>page/index.js</code
          >{{ t('PLUGIN_INTRO_3') }}
        </p>
      </div>
      <div class="jp-head-actions">
        <button class="jp-btn" type="button" :disabled="state.loading" @click="refresh">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <path d="M20 11a8 8 0 1 0-2.3 5.7" />
            <path d="M20 5v6h-6" />
          </svg>
          <span>{{ t('PLUGIN_REFRESH') }}</span>
        </button>
        <button class="jp-btn jp-primary" type="button" @click="uploadVisible = true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 16V4" />
            <path d="M7 9l5-5 5 5" />
            <path d="M4 16v3a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3" />
          </svg>
          <span>{{ t('PLUGIN_UPLOAD') }}</span>
        </button>
      </div>
    </div>

    <section class="jp-stats">
      <div class="jp-stat jp-s1">
        <div class="jp-k">
          <i></i><span>{{ t('PLUGIN_TOTAL') }}</span>
        </div>
        <div class="jp-v">
          {{ stats.total }}<em>{{ t('PLUGIN_UNIT') }}</em>
        </div>
        <div class="jp-bar">
          <b v-for="(height, index) in bars" :key="index" :style="{ height: `${height}px` }"></b>
        </div>
      </div>
      <div class="jp-stat jp-s2">
        <div class="jp-k">
          <i :style="{ background: 'var(--jb-server)' }"></i><span>{{ t('PLUGIN_SERVER') }}</span>
        </div>
        <div class="jp-v">
          {{ stats.server }}<em>{{ t('PLUGIN_UNIT') }}</em>
        </div>
      </div>
      <div class="jp-stat jp-s3">
        <div class="jp-k">
          <i :style="{ background: 'var(--jb-agent)' }"></i><span>{{ t('PLUGIN_AGENT') }}</span>
        </div>
        <div class="jp-v">
          {{ stats.agent }}<em>{{ t('PLUGIN_UNIT') }}</em>
        </div>
      </div>
      <div class="jp-stat jp-s4">
        <div class="jp-k">
          <i :style="{ background: 'var(--jb-text-3)' }"></i><span>{{ t('PLUGIN_HAS_PAGE') }}</span>
        </div>
        <div class="jp-v">
          {{ stats.withPage }}<em>/ {{ stats.total }}</em>
        </div>
      </div>
    </section>

    <div class="jp-toolbar">
      <div class="jp-search">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round">
          <circle cx="11" cy="11" r="7" />
          <path d="M20 20l-4.2-4.2" />
        </svg>
        <input v-model="state.keyword" type="text" :placeholder="t('PLUGIN_SEARCH')" />
      </div>

      <div class="jp-seg">
        <button type="button" :class="{ 'jp-on': state.type === 'all' }" @click="state.type = 'all'">
          <span>{{ t('PLUGIN_ALL') }}</span><span class="jp-n">{{ stats.total }}</span>
        </button>
        <button type="button" :class="{ 'jp-on': state.type === 'server' }" @click="state.type = 'server'">
          <span>Server</span><span class="jp-n">{{ stats.server }}</span>
        </button>
        <button type="button" :class="{ 'jp-on': state.type === 'agent' }" @click="state.type = 'agent'">
          <span>Agent</span><span class="jp-n">{{ stats.agent }}</span>
        </button>
      </div>

      <div class="jp-spacer"></div>

      <div class="jp-view">
        <button type="button" :class="{ 'jp-on': state.view === 'card' }" :title="t('PLUGIN_VIEW_CARD')" @click="setView('card')">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
            <rect x="3.5" y="3.5" width="7" height="7" rx="1.4" />
            <rect x="13.5" y="3.5" width="7" height="7" rx="1.4" />
            <rect x="3.5" y="13.5" width="7" height="7" rx="1.4" />
            <rect x="13.5" y="13.5" width="7" height="7" rx="1.4" />
          </svg>
        </button>
        <button type="button" :class="{ 'jp-on': state.view === 'list' }" :title="t('PLUGIN_VIEW_LIST')" @click="setView('list')">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <path d="M8 6h12M8 12h12M8 18h12" />
            <circle cx="4.2" cy="6" r="1" />
            <circle cx="4.2" cy="12" r="1" />
            <circle cx="4.2" cy="18" r="1" />
          </svg>
        </button>
      </div>
    </div>

    <template v-if="filtered.length">
      <div v-if="state.view === 'card'" class="jp-grid">
        <PluginCard
          v-for="(plugin, index) in filtered"
          :key="pluginKey(plugin)"
          :plugin="plugin"
          :index="index"
          mode="card"
          @open="openPage"
          @detail="openDetail"
          @remove="askRemove"
          @rename="renamePlugin"
          @toggle="toggleEnabled" />
      </div>
      <div v-else class="jp-list">
        <PluginCard
          v-for="plugin in filtered"
          :key="pluginKey(plugin)"
          :plugin="plugin"
          mode="row"
          @open="openPage"
          @detail="openDetail"
          @remove="askRemove"
          @rename="renamePlugin"
          @toggle="toggleEnabled" />
      </div>
    </template>

    <div v-else class="jp-empty">
      <b>{{ t('PLUGIN_EMPTY') }}</b>
      <span>{{ t('PLUGIN_EMPTY_TIP') }}</span>
    </div>

    <div class="jp-footnote">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
        <circle cx="12" cy="12" r="9" />
        <path d="M12 8h.01" />
        <path d="M11 12h1v4h1" />
      </svg>
      <span v-html="nativePageNote" />
    </div>

    <PluginDrawer
      v-model="drawerVisible"
      :plugin="current"
      @open="openPage"
      @remove="askRemove"
      @rename="renamePlugin"
      @toggle="toggleEnabled" />
    <PluginUpload v-model="uploadVisible" @uploaded="load" />
    <PluginRemoveDialog v-model="removeVisible" :plugin="removing" @confirm="confirmRemove" />
  </div>
</template>

<style lang="less">
@import './plugin-ui.less';
</style>

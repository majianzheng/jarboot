<template>
  <div class="jb-page">
    <van-nav-bar :title="t('plugins.title')" fixed placeholder :border="false">
      <template #right>
        <van-icon name="plus" size="20" class="plugins__add" @click="openUpload" />
      </template>
    </van-nav-bar>
    <div class="jb-page__body jb-page__body--with-tabbar">
      <van-pull-refresh v-model="loading" @refresh="load">
        <van-search v-model="keyword" shape="round" :placeholder="t('plugins.search')" class="plugins__search" />
        <div class="plugins__filter">
          <div v-for="f in filters" :key="f.key" class="plugins__seg" :class="{ 'plugins__seg--on': typeFilter === f.key }" @click="typeFilter = f.key">
            {{ f.label }}<span class="plugins__count">{{ countOf(f.key) }}</span>
          </div>
        </div>
        <div class="plugins">
          <van-empty v-if="!loading && !filtered.length" :description="t('plugins.empty')" />
          <div
            v-for="p in filtered"
            :key="`${p.type}:${p.fileName}`"
            class="jb-card plug"
            :class="{ 'plug--off': p.enabled === false }"
            @click="openDetail(p)"
          >
            <div class="plug__icon" :class="`plug__icon--${tone(p)}`">
              <van-icon :name="iconOf(p)" size="24" />
            </div>
            <div class="plug__main">
              <div class="plug__title">
                <span class="plug__name">{{ p.showName || p.name }}</span>
                <span v-if="p.version" class="plug__ver">v{{ p.version }}</span>
              </div>
              <div class="plug__meta">
                <span class="plug__type">{{ p.type === 'agent' ? 'Agent' : 'Server' }}</span>
                <span v-if="p.author" class="plug__author">{{ p.author }}</span>
              </div>
              <div class="plug__desc">{{ p.description || p.fileName }}</div>
            </div>
            <van-icon name="arrow" size="14" class="plug__arrow" />
          </div>
        </div>
      </van-pull-refresh>
    </div>
    <app-tabbar />

    <!-- 详情 -->
    <van-popup :show="detailOpen" position="bottom" round closeable :style="{ maxHeight: '86%' }" @update:show="detailOpen = $event">
      <div v-if="detail" class="sheet">
        <div class="sheet__title">{{ t('plugins.detail') }}</div>
        <div class="plug-head">
          <div class="plug__icon" :class="`plug__icon--${tone(detail)}`"><van-icon :name="iconOf(detail)" size="26" /></div>
          <div class="plug-head__main">
            <div v-if="!renaming" class="plug-head__name" @click="renaming = true">{{ detail.showName || detail.name }}</div>
            <input v-else v-model="newName" class="jb-input plug-head__input" maxlength="32" @keyup.enter="doRename" @blur="renaming = false" />
            <div class="plug__meta">
              <span class="plug__type">{{ detail.type === 'agent' ? 'Agent' : 'Server' }}</span>
              <span v-if="detail.version">v{{ detail.version }}</span>
              <span v-if="detail.author">{{ detail.author }}</span>
            </div>
          </div>
          <van-switch :model-value="detail.enabled !== false" size="22" :disabled="detailBusy" @update:model-value="v => toggle(v)" />
        </div>
        <div v-if="detail.description" class="plug-head__desc">{{ detail.description }}</div>
        <van-cell-group inset>
          <van-cell :title="t('plugins.file')" :value="detail.fileName" />
          <van-cell :title="t('plugins.size')" :value="formatSize(detail.size)" />
          <van-cell :title="t('plugins.updated')" :value="formatTime(detail.lastModified)" />
          <van-cell v-if="detail.loadStateText" :title="t('plugins.loadState')" :value="detail.loadStateText" />
          <van-cell v-if="detail.hasPage" :title="t('plugins.page')" :value="`fe/${detail.feDir || detail.name}/` + (detail.hasMobilePage ? 'mobile/' : '')" />
        </van-cell-group>
        <div v-if="detail.metaError" class="plug-head__err">{{ detail.metaError }}</div>
        <div class="sheet__actions">
          <button v-if="detail.hasPage && detail.enabled !== false" class="jb-btn jb-btn--block" @click="openPlugin(detail)">{{ t('plugins.open') }}</button>
          <div v-if="detail.hasPage && detail.enabled === false" class="plug-head__hint">{{ t('plugins.disabledHint') }}</div>
          <button class="jb-btn jb-btn--block jb-btn--ghost jb-btn--danger" :disabled="detailBusy" @click="remove">{{ t('plugins.remove') }}</button>
        </div>
      </div>
    </van-popup>

    <!-- 上传 -->
    <van-popup :show="uploadOpen" position="bottom" round closeable @update:show="uploadOpen = $event">
      <div class="sheet">
        <div class="sheet__title">{{ t('plugins.upload') }}</div>
        <div class="up-types">
          <div v-for="tp in uploadTypes" :key="tp.key" class="up-type" :class="{ 'up-type--on': uploadType === tp.key }" @click="uploadType = tp.key">
            <div class="up-type__name">{{ tp.name }}</div>
            <div class="up-type__desc">{{ tp.desc }}</div>
          </div>
        </div>
        <div class="up-drop" @click="pickFile">
          <template v-if="!uploadFile">
            <van-icon name="cloud-upload-o" size="36" />
            <div>{{ t('plugins.pickJar') }}</div>
            <div class="up-drop__sub">{{ t('plugins.jarLimit') }}</div>
          </template>
          <template v-else>
            <van-icon name="description" size="36" />
            <div class="up-drop__name">{{ uploadFile.name }}</div>
            <div class="up-drop__sub">{{ formatSize(uploadFile.size) }}</div>
          </template>
        </div>
        <input ref="fileInput" type="file" accept=".jar,application/java-archive" hidden @change="onFile" />
        <van-progress v-if="uploading" :percentage="uploadPct" :show-pivot="true" />
        <div class="up-tip">{{ t('plugins.uploadTip') }}</div>
        <button class="jb-btn jb-btn--block" :disabled="!uploadFile || uploading" @click="doUpload">{{ uploading ? t('plugins.uploading') : t('plugins.install') }}</button>
      </div>
    </van-popup>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog, showSuccessToast } from 'vant';
import AppTabbar from '@/components/AppTabbar.vue';
import { PluginApi, type PluginDetail, type PluginType } from '@/api/plugins';
import { ServiceApi } from '@/api/services';
import type { PluginInfo } from '@/types';

defineOptions({ name: 'PluginsPage' });
const { t } = useI18n();
const router = useRouter();
const list = ref<PluginInfo[]>([]);
const loading = ref(false);
const keyword = ref('');
const typeFilter = ref<'all' | PluginType>('all');
const filters = computed(() => [
  { key: 'all' as const, label: t('plugins.all') },
  { key: 'server' as const, label: 'Server' },
  { key: 'agent' as const, label: 'Agent' },
]);
const countOf = (k: 'all' | PluginType) => (k === 'all' ? list.value.length : list.value.filter(p => p.type === k).length);

const filtered = computed(() => {
  const k = keyword.value.trim().toLowerCase();
  return list.value.filter(
    p => (typeFilter.value === 'all' || p.type === typeFilter.value) && (!k || `${p.name} ${p.showName || ''} ${p.description || ''}`.toLowerCase().includes(k)),
  );
});

/* ---------- 打开 ---------- */
/** 插件注册了顶级菜单（如 AI 助手）时，打开的就是那个菜单页，和 PC 一致 */
function menuRoute(p: PluginInfo): string | null {
  let menu = p.menu as { new?: string } | string | undefined;
  // 服务端返回的 menu 是 JSON 字符串
  if (typeof menu === 'string') {
    try { menu = JSON.parse(menu); } catch { menu = undefined; }
  }
  if (!menu || typeof menu !== 'object' || !menu.new) return null;
  return /ai|chat|llm|assistant/i.test(`${menu.new} ${p.name} ${p.showName || ''}`) ? '/assistant' : null;
}
/** 有页面的插件都能打开：有菜单走菜单，否则优先移动端页面，没有则用兼容层加载 PC 页面 */
function openPlugin(p: PluginInfo) {
  if (p.enabled === false) return;
  if (!p.hasPage) return openDetail(p);
  const menu = menuRoute(p);
  if (menu) {
    detailOpen.value = false;
    return router.push(menu);
  }
  const dir = p.feDir || p.name;
  if (!dir) return;
  detailOpen.value = false;
  router.push({ name: 'PluginPage', params: { dir }, query: { title: p.showName || p.name, mode: p.hasMobilePage ? 'mobile' : 'compat' } });
}

/* ---------- 详情 / 重命名 / 启停 / 卸载 ---------- */
const detailOpen = ref(false);
const detail = ref<PluginDetail | null>(null);
const detailBusy = ref(false);
const renaming = ref(false);
const newName = ref('');

async function openDetail(p: PluginInfo) {
  detail.value = { ...p };
  detailOpen.value = true;
  try {
    const d = await PluginApi.detail(p.type, p.fileName);
    // 详情接口不带 menu（为 null），保留列表里的菜单信息
    if (d) detail.value = { ...p, ...d, menu: p.menu };
  } catch {
    /* 回落到列表数据 */
  }
}
async function doRename() {
  const d = detail.value;
  renaming.value = false;
  if (!d) return;
  const name = newName.value.trim();
  if (!name || name === (d.showName || d.name)) return;
  if (name.length > 32) return;
  await PluginApi.rename(d.type, d.fileName, name);
  d.showName = name;
  const row = list.value.find(p => p.type === d.type && p.fileName === d.fileName);
  if (row) row.showName = name;
  showSuccessToast(t('plugins.renamed', { name }));
}
async function toggle(v: boolean) {
  const d = detail.value;
  if (!d) return;
  if (!v) {
    try {
      await showConfirmDialog({ title: t('plugins.disable'), message: t('plugins.disableConfirm') });
    } catch {
      return;
    }
  }
  detailBusy.value = true;
  try {
    await PluginApi.enable(d.type, d.fileName, v);
    d.enabled = v;
    const row = list.value.find(p => p.type === d.type && p.fileName === d.fileName);
    if (row) row.enabled = v;
    showSuccessToast(t(v ? 'plugins.enabled' : 'plugins.disabled', { name: d.showName || d.name }));
  } finally {
    detailBusy.value = false;
  }
}
async function remove() {
  const d = detail.value;
  if (!d) return;
  const name = d.showName || d.name;
  try {
    await showConfirmDialog({
      title: t('plugins.remove'),
      message: t('plugins.removeConfirm', { name }),
      confirmButtonText: t('plugins.removeOk'),
      confirmButtonColor: '#ef4444',
    });
  } catch {
    return;
  }
  detailBusy.value = true;
  try {
    await PluginApi.remove(d.type, d.fileName);
    list.value = list.value.filter(p => !(p.type === d.type && p.fileName === d.fileName));
    detailOpen.value = false;
    showSuccessToast(t('plugins.removed', { name }));
  } finally {
    detailBusy.value = false;
  }
}

/* ---------- 上传安装 ---------- */
const uploadOpen = ref(false);
const uploadType = ref<PluginType>('agent');
const uploadTypes = computed(() => [
  { key: 'agent' as const, name: 'Agent', desc: t('plugins.agentDesc') },
  { key: 'server' as const, name: 'Server', desc: t('plugins.serverDesc') },
]);
const uploadFile = ref<File | null>(null);
const uploading = ref(false);
const uploadPct = ref(0);
const fileInput = ref<HTMLInputElement | null>(null);

function openUpload() {
  uploadFile.value = null;
  uploading.value = false;
  uploadPct.value = 0;
  uploadOpen.value = true;
}
function pickFile() {
  if (!uploading.value) fileInput.value?.click();
}
function onFile(e: Event) {
  const f = (e.target as HTMLInputElement).files?.[0];
  (e.target as HTMLInputElement).value = '';
  if (!f) return;
  if (!/\.jar$/i.test(f.name) || f.size > 50 * 1024 * 1024) return;
  uploadFile.value = f;
}
async function doUpload() {
  const f = uploadFile.value;
  if (!f) return;
  uploading.value = true;
  uploadPct.value = 0;
  try {
    await PluginApi.upload(f, uploadType.value, p => (uploadPct.value = p));
    showSuccessToast(t('plugins.uploaded', { name: f.name }));
    uploadOpen.value = false;
    await load();
  } finally {
    uploading.value = false;
  }
}

/* ---------- 工具 ---------- */
function iconOf(p: PluginInfo) {
  const n = `${p.name} ${p.showName} ${p.description}`.toLowerCase();
  if (/ai|chat|llm|assistant|mcp/.test(n)) return 'chat-o';
  if (/shell|terminal|cmd|exec/.test(n)) return 'code';
  if (/file|doc|help|develop/.test(n)) return 'description';
  return p.type === 'agent' ? 'service-o' : 'apps-o';
}
function tone(p: PluginInfo) {
  const n = `${p.name} ${p.showName}`.toLowerCase();
  if (/ai|chat|llm|assistant|mcp/.test(n)) return 'rose';
  if (/shell|terminal|cmd|exec/.test(n)) return 'violet';
  if (p.type === 'agent') return 'amber';
  return 'brand';
}
function formatSize(n?: number) {
  if (!n) return '—';
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  return `${(n / 1024 / 1024).toFixed(2)} MB`;
}
function formatTime(ms?: number | string) {
  if (!ms) return '—';
  const d = new Date(ms);
  const p = (x: number) => String(x).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`;
}

async function load() {
  try {
    const r = await ServiceApi.getPlugins();
    list.value = Array.isArray(r) ? r : [];
  } finally {
    loading.value = false;
  }
}
onMounted(load);
</script>

<style scoped>
.plugins__add {
  color: var(--jb-text);
}
.plugins__search {
  background: transparent;
  padding: 4px 16px 4px;
}
.plugins__filter {
  display: flex;
  gap: 8px;
  padding: 4px 16px 10px;
}
.plugins__seg {
  padding: 5px 12px;
  border-radius: 999px;
  font-size: 12px;
  color: var(--jb-text-2);
  background: var(--jb-card-bg);
  border: 1px solid var(--jb-line);
}
.plugins__seg--on {
  color: #fff;
  background: var(--jb-gradient);
  border-color: transparent;
}
.plugins__count {
  margin-left: 4px;
  opacity: 0.75;
}
.plugins {
  padding: 0 16px 16px;
  min-height: 60vh;
}
.plug {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 14px 14px 16px;
  margin-bottom: 10px;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
  transition: transform 0.12s ease, opacity 0.2s;
}
.plug:active {
  transform: scale(0.985);
}
.plug--off {
  opacity: 0.55;
}
.plug__icon {
  width: 48px;
  height: 48px;
  flex-shrink: 0;
  border-radius: 15px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: var(--plug-grad, var(--jb-gradient));
  box-shadow: 0 6px 14px var(--plug-shadow, rgba(79, 110, 247, 0.25));
}
.plug__icon--rose {
  --plug-grad: linear-gradient(135deg, #fb7185, #f43f5e);
  --plug-shadow: rgba(244, 63, 94, 0.25);
}
.plug__icon--violet {
  --plug-grad: linear-gradient(135deg, #8b5cf6, #6d28d9);
  --plug-shadow: rgba(139, 92, 246, 0.25);
}
.plug__icon--amber {
  --plug-grad: linear-gradient(135deg, #fbbf24, #f97316);
  --plug-shadow: rgba(245, 158, 11, 0.25);
}
.plug__main {
  flex: 1;
  min-width: 0;
}
.plug__title {
  display: flex;
  gap: 6px;
  align-items: baseline;
}
.plug__name {
  font-size: 15px;
  font-weight: 600;
  color: var(--jb-text);
}
.plug__ver {
  font-size: 11px;
  color: var(--jb-text-3);
}
.plug__meta {
  display: flex;
  gap: 8px;
  margin-top: 3px;
  font-size: 11px;
  color: var(--jb-text-3);
}
.plug__type {
  padding: 0 6px;
  border-radius: 999px;
  background: var(--jb-fill);
  color: var(--jb-text-2);
}
.plug__desc {
  margin-top: 5px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--jb-text-3);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.plug__arrow {
  color: var(--jb-text-3);
  margin-top: 16px;
  padding: 4px;
}

/* 底部弹层 */
.sheet {
  padding: 20px 16px calc(20px + env(safe-area-inset-bottom));
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.sheet__title {
  font-size: 17px;
  font-weight: 700;
  color: var(--jb-text);
}
.sheet__actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 4px;
}
.plug-head__hint {
  margin-top: 8px;
  font-size: 12px;
  color: var(--jb-warn);
}
.plug-head {
  display: flex;
  align-items: center;
  gap: 12px;
}
.plug-head__main {
  flex: 1;
  min-width: 0;
}
.plug-head__name {
  font-size: 17px;
  font-weight: 700;
  color: var(--jb-text);
}
.plug-head__input {
  padding: 4px 10px;
  font-size: 15px;
}
.plug-head__desc {
  font-size: 13px;
  line-height: 1.6;
  color: var(--jb-text-2);
}
.plug-head__err {
  font-size: 12px;
  color: var(--jb-danger);
}
.up-types {
  display: flex;
  gap: 10px;
}
.up-type {
  flex: 1;
  padding: 12px;
  border-radius: 14px;
  border: 1.5px solid var(--jb-line);
  background: var(--jb-card-bg-2);
}
.up-type--on {
  border-color: var(--jb-brand);
  background: var(--jb-brand-soft);
}
.up-type__name {
  font-weight: 700;
  color: var(--jb-text);
}
.up-type__desc {
  margin-top: 2px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.up-drop {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 22px 12px;
  border-radius: 16px;
  border: 1.5px dashed var(--jb-line);
  background: var(--jb-card-bg-2);
  color: var(--jb-text);
  font-size: 14px;
}
.up-drop__sub {
  font-size: 12px;
  color: var(--jb-text-3);
}
.up-drop__name {
  word-break: break-all;
  text-align: center;
}
.up-tip {
  font-size: 12px;
  line-height: 1.5;
  color: var(--jb-text-3);
}
</style>

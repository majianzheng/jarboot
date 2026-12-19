<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import type { PluginDetail, PluginInfo } from '@/types';
import PluginsService from '@/services/PluginsService';
import { PLUGIN_PLACEHOLDER, formatSize, formatTime, pluginEnabled, pluginHasPage, pluginName, pluginPageDir } from '../plugin-utils';

const props = defineProps<{
  modelValue: boolean;
  plugin: PluginInfo | null;
}>();

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void;
  (e: 'open', plugin: PluginInfo): void;
  (e: 'remove', plugin: PluginInfo): void;
  (e: 'rename', plugin: PluginInfo, showName: string): void;
  (e: 'toggle', plugin: PluginInfo, enabled: boolean): void;
}>();

const { t } = useI18n();

const visible = computed(() => props.modelValue);
const isServer = computed(() => props.plugin?.type === 'server');
const displayName = computed(() => (props.plugin ? pluginName(props.plugin) : ''));

/** 抽屉打开时按需拉取的详情，失败则回落到列表字段 */
const detail = ref<PluginDetail | null>(null);
const detailLoading = ref(false);
let requestSeq = 0;

const sizeText = computed(() => formatSize(detail.value?.size ?? props.plugin?.size));
const timeText = computed(() => formatTime(detail.value?.lastModified ?? props.plugin?.lastModified));
const descriptionText = computed(() => detail.value?.description || props.plugin?.description || PLUGIN_PLACEHOLDER);
const authorText = computed(() => detail.value?.author || props.plugin?.author || PLUGIN_PLACEHOLDER);
/** 有无界面以插件包为准：jar 内存在 page/index.js（见 plugin-utils.pluginHasPage） */
const hasPage = computed(() => !!props.plugin && pluginHasPage(props.plugin));
/** 启用状态以列表项为准（切换后由父组件同步），详情接口的 enabled 仅作兜底 */
const enabled = computed(() => {
  if (!props.plugin) {
    return true;
  }
  return pluginEnabled({ ...props.plugin, enabled: props.plugin.enabled ?? detail.value?.enabled });
});
const pageFiles = computed(() => detail.value?.pageFiles ?? 0);
const loadStateText = computed(() => (detailLoading.value ? t('PLUGIN_LOADING') : detail.value?.loadStateText || PLUGIN_PLACEHOLDER));
const loadOk = computed(() => detail.value?.loadState === 'LOADED' && enabled.value);
const loadDisabled = computed(() => detail.value?.loadState === 'DISABLED' || !enabled.value);
/** 页面脚本随插件包发布：fe/{dir}/index.js（jar 内 page/index.js 解包而来） */
const pagePath = computed(() => `fe/${props.plugin ? pluginPageDir(props.plugin) : '{dir}'}/index.js`);
const versionText = computed(() => {
  const version = detail.value?.version || props.plugin?.version;
  return version && version !== PLUGIN_PLACEHOLDER ? `v${version}` : PLUGIN_PLACEHOLDER;
});

const rows = computed(() => {
  const plugin = props.plugin;
  if (!plugin) {
    return [];
  }
  const list = [
    { label: t('FILE'), value: plugin.fileName, ok: false, off: false },
    { label: t('PLUGIN_TYPE'), value: isServer.value ? t('PLUGIN_TYPE_SERVER_FULL') : t('PLUGIN_TYPE_AGENT_FULL'), ok: false, off: false },
    { label: t('PLUGIN_SIZE'), value: sizeText.value, ok: false, off: false },
    { label: t('PLUGIN_UPDATED'), value: timeText.value, ok: false, off: false },
    { label: t('PLUGIN_STATUS'), value: loadStateText.value, ok: loadOk.value, off: loadDisabled.value },
    { label: t('PLUGIN_PERMISSION'), value: isServer.value ? t('PLUGIN_PERM_SERVER') : t('PLUGIN_PERM_AGENT'), ok: false, off: false },
  ];
  if (hasPage.value && pageFiles.value > 0) {
    list.push({ label: t('PLUGIN_PAGE_FILES'), value: t('PLUGIN_PAGE_FILES_VALUE', { count: pageFiles.value }), ok: false, off: false });
  }
  return list;
});

const editingName = ref(false);
const nameDraft = ref('');
const nameInput = ref<HTMLInputElement | null>(null);

function startRename() {
  if (!props.plugin) {
    return;
  }
  editingName.value = true;
  nameDraft.value = displayName.value;
  nextTick(() => {
    nameInput.value?.focus();
    nameInput.value?.select();
  });
}

function cancelRename() {
  editingName.value = false;
  nameDraft.value = '';
}

function commitRename() {
  if (!editingName.value || !props.plugin) {
    return;
  }
  const value = nameDraft.value.trim();
  editingName.value = false;
  nameDraft.value = '';
  if (value && value !== displayName.value) {
    emit('rename', props.plugin, value);
  }
}

async function loadDetail() {
  const plugin = props.plugin;
  const seq = ++requestSeq;
  detail.value = null;
  if (!plugin) {
    detailLoading.value = false;
    return;
  }
  detailLoading.value = true;
  try {
    const data = await PluginsService.getPluginDetail(plugin.type, plugin.fileName);
    if (seq === requestSeq) {
      detail.value = data ?? null;
    }
  } catch {
    // 详情请求失败时保持列表字段展示，错误提示由请求拦截器下发
  } finally {
    if (seq === requestSeq) {
      detailLoading.value = false;
    }
  }
}

function close() {
  emit('update:modelValue', false);
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && visible.value && !editingName.value) {
    close();
  }
}

watch(
  visible,
  value => {
    if (value) {
      window.addEventListener('keydown', onKeydown);
    } else {
      window.removeEventListener('keydown', onKeydown);
      cancelRename();
    }
  },
  { immediate: true }
);

watch(
  () => [props.modelValue, props.plugin?.type, props.plugin?.fileName] as const,
  ([open]) => {
    if (open) {
      loadDetail();
    }
  },
  { immediate: true }
);

onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown));
</script>

<template>
  <Teleport to="body">
    <div class="jp-mask" :class="{ 'jp-on': visible }" @click="close"></div>
    <aside class="jp-drawer" :class="{ 'jp-on': visible }" :aria-hidden="!visible">
      <div class="jp-drawer-head">
        <h3>{{ t('PLUGIN_DETAIL') }}</h3>
        <button class="jp-x" type="button" :aria-label="t('CLOSE')" @click="close">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
            <path d="M6 6l12 12M18 6L6 18" />
          </svg>
        </button>
      </div>

      <div v-if="plugin" class="jp-drawer-body">
        <div class="jp-dp-top">
          <div class="jp-plogo" :class="isServer ? 'jp-srv' : 'jp-agt'">
            <svg
              v-if="isServer"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round">
              <rect x="3.5" y="4" width="17" height="7" rx="1.6" />
              <rect x="3.5" y="13" width="17" height="7" rx="1.6" />
              <path d="M7 7.5h.01M7 16.5h.01" />
            </svg>
            <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <path d="M4 7l4.5 5L4 17" />
              <path d="M12 17h8" />
            </svg>
          </div>
          <div class="jp-dp-main">
            <div class="jp-dp-name">
              <input
                v-if="editingName"
                ref="nameInput"
                v-model="nameDraft"
                class="jp-rename-input"
                type="text"
                maxlength="32"
                :placeholder="t('PLUGIN_RENAME_PLACEHOLDER')"
                @keydown.enter.prevent="commitRename"
                @keydown.esc.prevent.stop="cancelRename"
                @blur="cancelRename" />
              <h2 v-else>{{ displayName }}</h2>
              <button v-if="!editingName" class="jp-icon-act" type="button" :title="t('PLUGIN_RENAME')" @click="startRename">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                  <path d="M4 20h4l10-10a2.1 2.1 0 0 0-3-3L5 17v3z" />
                  <path d="M13.5 6.5l4 4" />
                </svg>
              </button>
            </div>
            <div class="jp-sub">
              <span class="jp-tag" :class="isServer ? 'jp-srv' : 'jp-agt'">{{ isServer ? 'Server' : 'Agent' }}</span>
              <span>{{ versionText }}</span>
              <span>·</span>
              <span>{{ authorText }}</span>
            </div>
          </div>
        </div>

        <p class="jp-dp-desc">{{ descriptionText }}</p>

        <p v-if="detail?.metaError" class="jp-dp-note">{{ detail.metaError }}</p>

        <div class="jp-dp-sec">
          <div class="jp-st">
            <span>{{ t('PLUGIN_BASIC_INFO') }}</span>
          </div>
          <dl class="jp-kv">
            <template v-for="row in rows" :key="row.label">
              <dt>{{ row.label }}</dt>
              <dd>
                <span v-if="row.off" class="jp-off-text">{{ row.value }}</span>
                <span v-else-if="row.ok" :style="{ color: 'var(--jb-ok)' }">{{ row.value }}</span>
                <span v-else>{{ row.value }}</span>
              </dd>
            </template>
          </dl>
        </div>

        <div class="jp-dp-sec">
          <div class="jp-st">
            <span>{{ t('PLUGIN_PAGE_SEC') }}</span>
          </div>
          <template v-if="hasPage">
            <div class="jp-mini-frame">
              <div class="jp-mini-body">
                <h4>{{ displayName }} · {{ t('PLUGIN_NATIVE_PAGE_TITLE') }}</h4>
                <p>{{ t('PLUGIN_SELF_UI_HINT') }}</p>
              </div>
            </div>
            <div class="jp-entry-line">
              {{ t('PLUGIN_PAGE_PATH') }}<code>{{ pagePath }}</code>
            </div>
          </template>
          <div v-else class="jp-mini-frame">
            <div class="jp-mini-body">
              <h4>{{ t('PLUGIN_NO_PAGE_TITLE') }}</h4>
              <p>{{ t('PLUGIN_NO_PAGE_BODY') }}</p>
            </div>
          </div>
        </div>
      </div>

      <div class="jp-drawer-foot">
        <button
          v-if="plugin"
          class="jp-btn"
          :class="enabled ? 'jp-ghost' : 'jp-primary'"
          type="button"
          @click="emit('toggle', plugin, !enabled)">
          {{ enabled ? t('PLUGIN_DISABLE') : t('PLUGIN_ENABLE') }}
        </button>
        <button v-if="plugin" class="jp-btn jp-danger" type="button" @click="emit('remove', plugin)">
          {{ t('PLUGIN_REMOVE') }}
        </button>
        <button class="jp-btn jp-ghost" type="button" style="margin-left: auto" @click="close">
          {{ t('CLOSE') }}
        </button>
        <button v-if="plugin && hasPage && enabled" class="jp-btn jp-primary" type="button" @click="emit('open', plugin)">
          {{ t('PLUGIN_OPEN_PAGE') }}
        </button>
      </div>
    </aside>
  </Teleport>
</template>

<script setup lang="ts">
import { computed, nextTick, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import type { PluginInfo } from '@/types';
import { formatSize, formatTime, pluginEnabled, pluginName } from '../plugin-utils';

const props = withDefaults(
  defineProps<{
    plugin: PluginInfo;
    mode?: 'card' | 'row';
    index?: number;
  }>(),
  { mode: 'card', index: 0 }
);

const emit = defineEmits<{
  (e: 'open', plugin: PluginInfo): void;
  (e: 'detail', plugin: PluginInfo): void;
  (e: 'remove', plugin: PluginInfo): void;
  (e: 'rename', plugin: PluginInfo, showName: string): void;
  (e: 'toggle', plugin: PluginInfo, enabled: boolean): void;
}>();

const { t } = useI18n();

const isServer = computed(() => props.plugin.type === 'server');
const hasPage = computed(() => props.plugin.hasPage !== false);
const enabled = computed(() => pluginEnabled(props.plugin));
const displayName = computed(() => pluginName(props.plugin));
const sizeText = computed(() => formatSize(props.plugin.size));
const timeText = computed(() => formatTime(props.plugin.lastModified));

const editing = ref(false);
const draft = ref('');
const inputRef = ref<HTMLInputElement | null>(null);
const toggling = ref(false);

/** 防止连点；实际请求由父组件处理 */
function onToggle() {
  if (toggling.value) {
    return;
  }
  toggling.value = true;
  emit('toggle', props.plugin, !enabled.value);
  setTimeout(() => (toggling.value = false), 500);
}

function startRename() {
  editing.value = true;
  draft.value = displayName.value;
  nextTick(() => {
    inputRef.value?.focus();
    inputRef.value?.select();
  });
}

function cancelRename() {
  editing.value = false;
  draft.value = '';
}

function commitRename() {
  if (!editing.value) {
    return;
  }
  const value = draft.value.trim();
  editing.value = false;
  draft.value = '';
  if (value && value !== displayName.value) {
    emit('rename', props.plugin, value);
  }
}
</script>

<template>
  <article v-if="mode === 'card'" class="jp-card" :style="{ animationDelay: `${index * 30}ms` }" @click="emit('detail', plugin)">
    <div class="jp-card-top">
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
      <div class="jp-ident">
        <div class="jp-name-row">
          <input
            v-if="editing"
            ref="inputRef"
            v-model="draft"
            class="jp-rename-input"
            type="text"
            maxlength="32"
            :placeholder="t('PLUGIN_RENAME_PLACEHOLDER')"
            @click.stop
            @keydown.enter.prevent="commitRename"
            @keydown.esc.prevent="cancelRename"
            @blur="cancelRename" />
          <span v-else class="jp-name" :class="{ 'jp-off-name': !enabled }">{{ displayName }}</span>
          <span class="jp-tag" :class="isServer ? 'jp-srv' : 'jp-agt'">{{ isServer ? 'Server' : 'Agent' }}</span>
          <span v-if="!enabled" class="jp-tag jp-off">{{ t('PLUGIN_DISABLED_STATE') }}</span>
        </div>
        <div class="jp-fileline">
          <span>{{ plugin.fileName }}</span>
          <span class="jp-dot">·</span>
          <span>{{ sizeText }}</span>
        </div>
      </div>
    </div>

    <p class="jp-desc">{{ plugin.description }}</p>

    <div class="jp-card-foot">
      <span class="jp-time">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
          <circle cx="12" cy="12" r="8.5" />
          <path d="M12 7.5V12l3 1.8" />
        </svg>
        <span>{{ timeText }}</span>
      </span>
      <div class="jp-acts">
        <button
          class="jp-switch"
          :class="{ 'jp-on': enabled }"
          type="button"
          role="switch"
          :aria-checked="enabled"
          :disabled="toggling"
          :title="enabled ? t('PLUGIN_DISABLE_TIP') : t('PLUGIN_ENABLE_TIP')"
          @click.stop="onToggle">
          <i></i>
        </button>
        <button class="jp-icon-act" type="button" :title="t('PLUGIN_RENAME')" @click.stop="startRename">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <path d="M4 20h4l10-10a2.1 2.1 0 0 0-3-3L5 17v3z" />
            <path d="M13.5 6.5l4 4" />
          </svg>
        </button>
        <button class="jp-icon-act" type="button" :title="t('PLUGIN_DETAIL')" @click.stop="emit('detail', plugin)">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <circle cx="12" cy="12" r="9" />
            <path d="M12 8h.01M11.5 11.5h1v4.5" />
          </svg>
        </button>
        <button class="jp-icon-act jp-danger" type="button" :title="t('PLUGIN_REMOVE')" @click.stop="emit('remove', plugin)">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
            <path d="M4 7h16" />
            <path d="M9 7V5h6v2" />
            <path d="M6.5 7l.9 12a1 1 0 0 0 1 1h7.2a1 1 0 0 0 1-1l.9-12" />
          </svg>
        </button>
        <button v-if="hasPage && enabled" class="jp-btn jp-sm jp-primary" type="button" @click.stop="emit('open', plugin)">
          {{ t('PLUGIN_OPEN') }}
        </button>
        <button v-else-if="hasPage" class="jp-btn jp-sm" type="button" disabled :title="t('PLUGIN_DISABLED_OPEN_TIP')">
          {{ t('PLUGIN_OPEN') }}
        </button>
        <button v-else class="jp-btn jp-sm" type="button" disabled :title="t('PLUGIN_NO_PAGE_TIP')">
          {{ t('PLUGIN_NO_PAGE') }}
        </button>
      </div>
    </div>
  </article>

  <div v-else class="jp-lrow" @click="emit('detail', plugin)">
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

    <div class="jp-lname">
      <input
        v-if="editing"
        ref="inputRef"
        v-model="draft"
        class="jp-rename-input"
        type="text"
        maxlength="32"
        :placeholder="t('PLUGIN_RENAME_PLACEHOLDER')"
        @click.stop
        @keydown.enter.prevent="commitRename"
        @keydown.esc.prevent="cancelRename"
        @blur="cancelRename" />
      <b v-else :class="{ 'jp-off-name': !enabled }">{{ displayName }}</b>
      <span>{{ plugin.fileName }} · {{ sizeText }}</span>
    </div>

    <div class="jp-ldesc">{{ plugin.description }}</div>

    <div class="jp-lmeta">
      <span class="jp-tag" :class="isServer ? 'jp-srv' : 'jp-agt'">{{ isServer ? 'Server' : 'Agent' }}</span>
      <span v-if="!enabled" class="jp-tag jp-off">{{ t('PLUGIN_DISABLED_STATE') }}</span>
      <span>{{ timeText }}</span>
    </div>

    <div class="jp-acts">
      <button
        class="jp-switch"
        :class="{ 'jp-on': enabled }"
        type="button"
        role="switch"
        :aria-checked="enabled"
        :disabled="toggling"
        :title="enabled ? t('PLUGIN_DISABLE_TIP') : t('PLUGIN_ENABLE_TIP')"
        @click.stop="onToggle">
        <i></i>
      </button>
      <button class="jp-icon-act" type="button" :title="t('PLUGIN_RENAME')" @click.stop="startRename">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4 20h4l10-10a2.1 2.1 0 0 0-3-3L5 17v3z" />
          <path d="M13.5 6.5l4 4" />
        </svg>
      </button>
      <button class="jp-icon-act" type="button" :title="t('PLUGIN_DETAIL')" @click.stop="emit('detail', plugin)">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
          <circle cx="12" cy="12" r="9" />
          <path d="M12 8h.01M11.5 11.5h1v4.5" />
        </svg>
      </button>
      <button class="jp-icon-act jp-danger" type="button" :title="t('PLUGIN_REMOVE')" @click.stop="emit('remove', plugin)">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4 7h16" />
          <path d="M9 7V5h6v2" />
          <path d="M6.5 7l.9 12a1 1 0 0 0 1 1h7.2a1 1 0 0 0 1-1l.9-12" />
        </svg>
      </button>
      <button
        class="jp-btn jp-sm"
        :class="{ 'jp-primary': hasPage }"
        type="button"
        :disabled="!hasPage || !enabled"
        :title="hasPage && !enabled ? t('PLUGIN_DISABLED_OPEN_TIP') : undefined"
        @click.stop="hasPage && enabled && emit('open', plugin)">
        {{ t('PLUGIN_UI_SHORT') }}
      </button>
    </div>
  </div>
</template>

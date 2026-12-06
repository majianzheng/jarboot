<script setup lang="ts">
import { computed, onBeforeUnmount, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import type { PluginInfo } from '@/types';
import { pluginName, pluginPageDir } from '../plugin-utils';

const props = defineProps<{
  modelValue: boolean;
  plugin: PluginInfo | null;
}>();

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void;
  (e: 'confirm', plugin: PluginInfo): void;
}>();

const { t } = useI18n();

const visible = computed(() => props.modelValue);
const displayName = computed(() => (props.plugin ? pluginName(props.plugin) : ''));
const removeDir = computed(() => (props.plugin ? pluginPageDir(props.plugin) : ''));

function close() {
  emit('update:modelValue', false);
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && visible.value) {
    close();
  }
}

watch(
  () => props.modelValue,
  value => {
    if (value) {
      window.addEventListener('keydown', onKeydown);
    } else {
      window.removeEventListener('keydown', onKeydown);
    }
  },
  { immediate: true }
);

onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown));
</script>

<template>
  <Teleport to="body">
    <div class="jp-mask" :class="{ 'jp-on': visible }" @click="close"></div>
    <div class="jp-dialog" :class="{ 'jp-on': visible }" role="alertdialog" aria-modal="true" style="width: min(420px, 92vw)">
      <div class="jp-dialog-head">
        <h3>{{ t('PLUGIN_REMOVE_TITLE') }}</h3>
        <button class="jp-x" type="button" :aria-label="t('CLOSE')" @click="close">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
            <path d="M6 6l12 12M18 6L6 18" />
          </svg>
        </button>
      </div>

      <div class="jp-dialog-body">
        <p style="margin: 10px 0 4px; color: var(--jb-text-2); font-size: 12.8px; line-height: 1.9">
          确认删除 <b style="color: var(--jb-text)">{{ displayName }}</b>？{{ t('PLUGIN_REMOVE_TIP', { dir: removeDir }) }}
        </p>
      </div>

      <div class="jp-dialog-foot">
        <button class="jp-btn jp-ghost" type="button" @click="close">{{ t('CANCEL') }}</button>
        <button class="jp-btn jp-danger" type="button" @click="plugin && emit('confirm', plugin)">
          {{ t('PLUGIN_REMOVE_OK') }}
        </button>
      </div>
    </div>
  </Teleport>
</template>

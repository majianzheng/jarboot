<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { ElMessage } from 'element-plus';
import PluginsService from '@/services/PluginsService';
import { MAX_PLUGIN_SIZE, formatSize } from '../plugin-utils';

const props = defineProps<{
  modelValue: boolean;
  defaultType?: 'agent' | 'server';
}>();

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void;
  (e: 'uploaded', payload: { fileName: string; type: 'agent' | 'server' }): void;
}>();

const { t } = useI18n();

const file = ref<File | null>(null);
const type = ref<'agent' | 'server'>(props.defaultType ?? 'agent');
const dragging = ref(false);
const uploading = ref(false);
const percent = ref(0);
const inputRef = ref<HTMLInputElement>();

const visible = computed(() => props.modelValue);

watch(
  () => props.modelValue,
  value => {
    if (value) {
      type.value = props.defaultType ?? 'agent';
      percent.value = 0;
      window.addEventListener('keydown', onKeydown);
    } else {
      window.removeEventListener('keydown', onKeydown);
    }
  },
  { immediate: true }
);

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && visible.value && !uploading.value) {
    close();
  }
}

onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown));

function reset() {
  file.value = null;
  percent.value = 0;
}

function pick() {
  if (uploading.value) {
    return;
  }
  inputRef.value?.click();
}

function applyFile(raw: File | undefined | null) {
  if (!raw) {
    return;
  }
  if (!/\.jar$/i.test(raw.name)) {
    ElMessage.warning(t('PLUGIN_JAR_ONLY'));
    return;
  }
  if (raw.size > MAX_PLUGIN_SIZE) {
    ElMessage.warning(t('PLUGIN_TOO_LARGE'));
    return;
  }
  file.value = raw;
  percent.value = 0;
}

function onInputChange(event: Event) {
  const input = event.target as HTMLInputElement;
  applyFile(input.files?.[0]);
  input.value = '';
}

function onDrop(event: DragEvent) {
  dragging.value = false;
  if (uploading.value) {
    return;
  }
  applyFile(event.dataTransfer?.files?.[0]);
}

function close() {
  if (uploading.value) {
    return;
  }
  emit('update:modelValue', false);
}

async function submit() {
  if (!file.value || uploading.value) {
    return;
  }
  uploading.value = true;
  percent.value = 0;
  try {
    await PluginsService.uploadPlugin(file.value, type.value, event => {
      if (event.total) {
        percent.value = Math.min(99, Math.round((event.loaded / event.total) * 100));
      }
    });
    percent.value = 100;
    const name = file.value.name;
    const uploadedType = type.value;
    ElMessage.success(t('PLUGIN_UPLOAD_SUCCESS', { name }));
    emit('uploaded', { fileName: name, type: uploadedType });
    emit('update:modelValue', false);
    reset();
  } catch {
    percent.value = 0;
  } finally {
    uploading.value = false;
  }
}
</script>

<template>
  <Teleport to="body">
    <div class="jp-mask" :class="{ 'jp-on': visible }" @click="close"></div>
    <div class="jp-dialog" :class="{ 'jp-on': visible }" role="dialog" aria-modal="true">
      <div class="jp-dialog-head">
        <h3>{{ t('PLUGIN_UPLOAD') }}</h3>
        <button class="jp-x" type="button" :aria-label="t('CLOSE')" @click="close">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
            <path d="M6 6l12 12M18 6L6 18" />
          </svg>
        </button>
      </div>

      <div class="jp-dialog-body">
        <div
          class="jp-drop"
          :class="{ 'jp-over': dragging }"
          @click="pick"
          @dragover.prevent="dragging = true"
          @dragleave.prevent="dragging = false"
          @drop.prevent="onDrop">
          <div class="jp-ico">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <path d="M12 16V4" />
              <path d="M7 9l5-5 5 5" />
              <path d="M4 16v3a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-3" />
            </svg>
          </div>
          <b>{{ t('PLUGIN_DROP') }}</b>
          <p>{{ t('PLUGIN_DROP_TIP') }}</p>
        </div>
        <input ref="inputRef" type="file" accept=".jar" style="display: none" @change="onInputChange" />

        <div v-if="file" class="jp-picked">
          <div class="jp-fico">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
              <path d="M6 3h8l4 4v14a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z" />
              <path d="M14 3v4h4" />
            </svg>
          </div>
          <div class="jp-pinfo">
            <b>{{ file.name }}</b>
            <span>{{ formatSize(file.size) }}</span>
          </div>
          <button class="jp-x" type="button" :aria-label="t('CANCEL')" @click="reset">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
              <path d="M6 6l12 12M18 6L6 18" />
            </svg>
          </button>
        </div>

        <span class="jp-field-label">{{ t('PLUGIN_TYPE') }}</span>
        <div class="jp-type-pick">
          <button class="jp-type-opt" :class="{ 'jp-on': type === 'agent' }" type="button" @click="type = 'agent'">
            <span class="jp-radio"></span>
            <span class="jp-t">
              <b
                >Agent <span class="jp-tag jp-agt">{{ t('PLUGIN_TAG_COMMAND') }}</span></b
              >
              <span>{{ t('PLUGIN_AGENT_DESC') }}</span>
            </span>
          </button>
          <button class="jp-type-opt" :class="{ 'jp-on': type === 'server' }" type="button" @click="type = 'server'">
            <span class="jp-radio"></span>
            <span class="jp-t">
              <b
                >Server <span class="jp-tag jp-srv">{{ t('PLUGIN_TAG_SERVICE') }}</span></b
              >
              <span>{{ t('PLUGIN_SERVER_DESC') }}</span>
            </span>
          </button>
        </div>

        <div class="jp-hint">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <path d="M12 9v4" />
            <path d="M12 17h.01" />
            <path d="M10.3 3.9L2.6 17.4A1.6 1.6 0 0 0 4 20h16a1.6 1.6 0 0 0 1.4-2.6L13.7 3.9a1.6 1.6 0 0 0-2.8 0z" />
          </svg>
          <span> {{ t('PLUGIN_UPLOAD_TIP_1') }}<code>${JARBOOT_HOME}/plugins/{type}/</code>{{ t('PLUGIN_UPLOAD_TIP_2') }} </span>
        </div>

        <div v-if="uploading || percent > 0" class="jp-progress">
          <i :style="{ width: `${percent}%` }"></i>
        </div>
      </div>

      <div class="jp-dialog-foot">
        <button class="jp-btn jp-ghost" type="button" :disabled="uploading" @click="close">
          {{ t('CANCEL') }}
        </button>
        <button class="jp-btn jp-primary" type="button" :disabled="!file || uploading" @click="submit">
          {{ t('PLUGIN_UPLOAD_BTN') }}
        </button>
      </div>
    </div>
  </Teleport>
</template>

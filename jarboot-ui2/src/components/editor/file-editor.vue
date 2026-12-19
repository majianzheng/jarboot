<template>
  <div class="jb-file-editor" :class="{ 'is-fullscreen': isFullScreen }" :style="isFullScreen ? undefined : { height: editorHeight }">
    <code-mirror
      v-if="content.visible"
      :value="content.value"
      :options="options"
      @focus="emit('focus')"
      @contentChanged="onChange"
      @keydown.stop="onKey"
      :height="isFullScreen ? '100%' : editorHeight"
      @ready="emit('ready')"></code-mirror>
    <button
      v-if="!readonly"
      class="jb-file-editor__fullscreen"
      type="button"
      :title="isFullScreen ? '退出全屏' : '全屏'"
      @click="toggleFullScreen">
      <icon-pro :icon="isFullScreen ? 'Close' : 'FullScreen'" :size="14"></icon-pro>
    </button>
  </div>
</template>

<script lang="ts" setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';

import { parseModeByFilename, preloadLanguages } from '@/components/editor/LangUtils';

const props = defineProps<{
  /** 文件名 */
  name: string;
  /** 内容 */
  modelValue?: string;
  readonly?: boolean;
  fullScreen?: boolean;
  height?: string | number;
  /** 自定义显示模式，默认根据文件名推测 */
  mode?: string | { name: string };
}>();

const content = reactive({
  visible: false,
  value: '',
});
const isFullScreen = ref(false);
const editorHeight = computed(() => {
  if (!props.height) {
    return '400px';
  }
  return 'string' === typeof props.height ? props.height : `${props.height}px`;
});

const options = reactive({
  tabSize: 4,
  mode: { name: 'java' } as any,
  theme: 'material',
  lineNumbers: true,
  readOnly: false,
  styleActiveLine: true,
  lineWrapping: true,
  foldGutter: true,
  fullScreen: false,
});

const emit = defineEmits<{
  (e: 'change', content: string): void;
  (e: 'save'): void;
  (e: 'search'): void;
  (e: 'focus'): void;
  (e: 'ready'): void;
  (e: 'update:modelValue', value: string): void;
}>();
const onChange = (value: string) => {
  emit('change', value);
  emit('update:modelValue', value);
};

function onKey(event: KeyboardEvent) {
  const ctl = window.navigator.userAgent.includes('Mac OS') ? event.metaKey : event.ctrlKey;
  if (ctl) {
    if ('KeyF' === event.code) {
      // 搜索：CodeMirror 6 自带搜索面板，这里仅通知外层
      emit('search');
      return;
    }
    if ('KeyS' === event.code) {
      // 保存
      emit('save');
      event.preventDefault();
      return;
    }
  }
}

const toggleFullScreen = () => {
  isFullScreen.value = !isFullScreen.value;
  options.fullScreen = isFullScreen.value;
};

function init() {
  content.visible = false;
  options.readOnly = props.readonly || false;
  if (props.fullScreen) {
    isFullScreen.value = true;
  }
  options.fullScreen = isFullScreen.value;
  if (props.mode) {
    options.mode = props.mode;
  } else {
    options.mode = parseModeByFilename(props.name);
  }
  content.value = props.modelValue || '';
  nextTick(() => (content.visible = true));
}

watch(() => [props.name, props.mode], init);

onMounted(() => {
  // 预加载常用语言，避免首次打开文件时的闪动
  preloadLanguages([
    'java',
    'yaml',
    'json',
    'xml',
    'html',
    'javascript',
    'typescript',
    'sql',
    'shell',
    'markdown',
    'properties',
    'dockerfile',
    'python',
    'groovy',
    'kotlin',
  ]);
  init();
});
</script>

<style lang="scss" scoped>
.jb-file-editor {
  position: relative;
  width: 100%;

  &.is-fullscreen {
    position: fixed;
    top: 0;
    right: 0;
    bottom: 0;
    left: 0;
    z-index: 2500;

    // 内部 .vue-codemirror.is-fullscreen 也是 fixed/2500，按钮需压在其上
    .jb-file-editor__fullscreen {
      z-index: 2501;
    }
  }

  &__fullscreen {
    position: absolute;
    top: 6px;
    right: 10px;
    z-index: 2;
    display: inline-flex;
    align-items: center;
    padding: 2px;
    border: none;
    background: transparent;
    color: var(--jb-text-3);
    cursor: pointer;
    opacity: 0.55;
    transition: opacity 0.2s;

    &:hover {
      opacity: 1;
      color: var(--jb-brand-1);
    }
  }
}
</style>

<template>
  <div ref="el" class="jb-terminal" />
</template>

<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, watch } from 'vue';
import { Terminal } from '@xterm/xterm';
import { FitAddon } from '@xterm/addon-fit';
import { termTheme } from '@/common/term-theme';

/**
 * 移动端终端渲染组件（xterm.js + 触屏滚动）。
 * - 就绪后触发 `ready`，由父组件发送 ACTIVE_WINDOW 以让服务端回放历史
 * - 尺寸变化时触发 `resize` {cols, rows}
 * - 父组件通过 expose 的 write/clear 推送输出
 */
const props = defineProps<{ dark?: boolean }>();
const emit = defineEmits<{
  (e: 'ready', size: { cols: number; rows: number }): void;
  (e: 'resize', size: { cols: number; rows: number }): void;
  (e: 'output'): void;
}>();

/** 手机屏幕窄：控制台用 11px 等宽字 + 0 字距，尽量多放下列数，避免 80 列表格折行 */
const FONT_SIZE = 11;

const el = ref<HTMLElement | null>(null);
let term: Terminal | null = null;
let fit: FitAddon | null = null;
let ro: ResizeObserver | null = null;
let orientationTimer: number | undefined;

function doFit() {
  if (!term || !fit || !el.value?.clientHeight) return;
  try {
    fit.fit();
    // 暴露当前列数到 DOM，便于真机/无头测试读取（xterm 实例不挂在 window 上）
    el.value.dataset.cols = String(term.cols);
    el.value.dataset.rows = String(term.rows);
  } catch {
    // 容器不可见时忽略
  }
  emit('resize', { cols: term.cols, rows: term.rows });
}

/** 横竖屏切换时容器尺寸分帧变化，等布局稳定后再量一次 */
function onOrientation() {
  window.clearTimeout(orientationTimer);
  orientationTimer = window.setTimeout(() => doFit(), 250);
}

onMounted(() => {
  term = new Terminal({
    fontSize: FONT_SIZE,
    lineHeight: 1.25,
    letterSpacing: 0,
    fontFamily: 'Menlo, Consolas, "DejaVu Sans Mono", "Courier New", monospace',
    scrollback: 5000,
    disableStdin: true,
    cursorStyle: 'underline',
    cursorBlink: false,
    // 服务端表格/日志按 "\n" 换行且每行恰好 cols 宽；xterm 默认 LF 不回到行首，
    // 会把下一行首字符挤到上一行末尾（表现为 help 表格“断成两行”），与 PC 端保持一致开启 convertEol
    convertEol: true,
    theme: termTheme(!!props.dark),
  });
  fit = new FitAddon();
  term.loadAddon(fit);
  term.open(el.value!);
  doFit();
  ro = new ResizeObserver(() => doFit());
  ro.observe(el.value!);
  window.addEventListener('orientationchange', onOrientation);
  window.addEventListener('resize', onOrientation);
  requestAnimationFrame(() => emit('ready', { cols: term!.cols, rows: term!.rows }));
});

onBeforeUnmount(() => {
  ro?.disconnect();
  window.clearTimeout(orientationTimer);
  window.removeEventListener('orientationchange', onOrientation);
  window.removeEventListener('resize', onOrientation);
  term?.dispose();
  term = fit = null;
});

watch(
  () => props.dark,
  d => term && (term.options.theme = termTheme(!!d)),
);

defineExpose({
  write(data: string) {
    term?.write(data);
    emit('output');
  },
  writeln(data: string) {
    term?.writeln(data);
    emit('output');
  },
  clear() {
    term?.clear();
  },
  fit: doFit,
  scrollToBottom() {
    term?.scrollToBottom();
  },
  get size() {
    return term ? { cols: term.cols, rows: term.rows } : { cols: 80, rows: 24 };
  },
});
</script>

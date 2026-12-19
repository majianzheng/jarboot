<template>
  <div class="tool-panel" :class="{ 'tool-panel--inline': timeline }">
    <div class="tool-head" @click="expanded = !expanded">
      <span v-if="!timeline" class="tool-node-icon" :class="statusClass" v-html="icon" />
      <span class="tool-name">{{ label }}</span>
      <span class="tool-arg-preview">{{ friendlyLine }}</span>
      <span class="tool-state-icon">
        <span v-if="statusClass === 'ok'" class="state-mark ok">✓</span>
        <span v-else-if="statusClass === 'err'" class="state-mark err">✕</span>
        <span v-else class="running-spinner" />
      </span>
      <span class="tool-status" :class="statusClass">{{ statusText }}</span>
      <span class="tool-chevron" :class="{ open: expanded }">▸</span>
    </div>
    <div v-if="expanded" class="tool-body" :class="{ 'tool-body--inline': timeline }">
      <div v-if="argsText" class="tool-block">
        <div class="tool-block-label">参数</div>
        <pre class="tool-pre">{{ argsText }}</pre>
      </div>
      <div v-if="tool.result" class="tool-block">
        <div class="tool-block-label">结果</div>
        <markdown-render v-if="tool.tool === 'web_search'" :content="tool.result" class="tool-md" />
        <pre v-else class="tool-pre">{{ tool.result }}</pre>
      </div>
      <div v-else-if="tool.status === 'running'" class="tool-waiting">等待执行…</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import MarkdownRender from './markdown-render.vue';
import type { AiToolCall } from '@/api/ai-chat';

const props = defineProps<{ tool: AiToolCall; timeline?: boolean }>();
const expanded = ref(false);

const ICONS: Record<string, string> = {
  clock:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>',
  search:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>',
  list: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"/></svg>',
  info: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 8h.01M11 12h1v4h1"/></svg>',
  play: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M7 5v14l12-7z"/></svg>',
  stop: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="6" y="6" width="12" height="12" rx="2"/></svg>',
  refresh:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a9 9 0 1 1-2.6-6.4"/><path d="M21 3v6h-6"/></svg>',
  terminal:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 17l6-5-6-5"/><path d="M12 19h8"/></svg>',
  code: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M16 18l6-6-6-6"/><path d="M8 6l-6 6 6 6"/></svg>',
  folder:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/></svg>',
  file: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/></svg>',
  ask: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/><path d="M9.1 9a3 3 0 0 1 5.8 1c0 2-3 2-3 4"/><path d="M12 17h.01"/></svg>',
  tool: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.7 6.3a4 4 0 0 0-5.4 5.4L4 17v3h3l5.3-5.3a4 4 0 0 0 5.4-5.4l-2.4 2.4-2.3-2.3z"/></svg>',
};

const META: Record<string, { label: string; icon: string }> = {
  get_current_time: { label: '获取当前时间', icon: 'clock' },
  web_search: { label: '联网搜索', icon: 'search' },
  list_services: { label: '服务列表', icon: 'list' },
  get_service: { label: '查询服务', icon: 'info' },
  start_service: { label: '启动服务', icon: 'play' },
  stop_service: { label: '停止服务', icon: 'stop' },
  restart_service: { label: '重启服务', icon: 'refresh' },
  execute_command: { label: '执行诊断命令', icon: 'terminal' },
  run_script: { label: '执行脚本', icon: 'code' },
  list_files: { label: '列出文件', icon: 'folder' },
  read_file: { label: '读取文件', icon: 'file' },
  search_text: { label: '全局搜索', icon: 'search' },
  ask_user: { label: '询问用户', icon: 'ask' },
};

const label = computed(() => META[props.tool.tool]?.label ?? props.tool.tool ?? '工具');
const icon = computed(() => ICONS[META[props.tool.tool]?.icon ?? 'tool'] ?? ICONS.tool);

const statusClass = computed(() => {
  const s = props.tool.status;
  if (s === 'success' || s === 'finished') return 'ok';
  if (s === 'error' || s === 'failed') return 'err';
  return 'run';
});

const statusText = computed(() => {
  const map: Record<string, string> = {
    running: '执行中',
    success: '执行成功',
    finished: '执行成功',
    error: '执行失败',
    failed: '执行失败',
    waiting: '等待执行',
  };
  return map[props.tool.status] ?? props.tool.status ?? '';
});

function parseArgs(args: any) {
  if (!args) return {};
  if (typeof args === 'object') return args;
  try {
    return JSON.parse(args);
  } catch {
    return {};
  }
}

const friendlyLine = computed(() => {
  const a = parseArgs(props.tool.args) || {};
  switch (props.tool.tool) {
    case 'get_current_time':
      return '时区：' + (a.tz || 'Asia/Shanghai');
    case 'web_search':
      return '搜索：' + (a.query || '');
    case 'list_services':
      return a.keyword ? '关键字：' + a.keyword : '全部服务';
    case 'get_service':
      return '服务：' + (a.name || '');
    case 'start_service':
      return '启动：' + (a.services || []).join(', ');
    case 'stop_service':
      return '停止：' + (a.services || []).join(', ');
    case 'restart_service':
      return '重启：' + (a.services || []).join(', ');
    case 'execute_command':
      return '服务：' + (a.service_id || '') + '  命令：' + (a.command || '');
    case 'run_script':
      return (
        (a.shell ? a.shell + '：' : '') +
        String(a.script || '')
          .replace(/\s+/g, ' ')
          .slice(0, 50)
      );
    case 'list_files':
      return a.path ? '目录：' + a.path : '工作空间根目录';
    case 'read_file':
      return '文件：' + (a.path || '');
    case 'search_text':
      return '搜索：' + (a.pattern || '');
    case 'ask_user':
      return '提问：' + (a.question || '');
    default: {
      const keys = Object.keys(a);
      if (!keys.length) return '';
      return keys
        .slice(0, 3)
        .map(k => k + '=' + a[k])
        .join(', ');
    }
  }
});

const argsText = computed(() => {
  const a = parseArgs(props.tool.args) || {};
  const keys = Object.keys(a);
  if (!keys.length) return '';
  return keys
    .map(k => {
      let v = a[k];
      if (Array.isArray(v)) v = v.join(', ');
      else if (v != null && typeof v === 'object') v = JSON.stringify(v);
      return k + '：' + v;
    })
    .join('\n');
});
</script>

<style scoped lang="scss">
.tool-panel {
  margin: 1px 0;
  border-radius: 8px;
  overflow: hidden;
}
.tool-panel--inline {
  margin: 0;
}
/* 时间轴内联模式：首行固定 22px 行高，与 chat-main 里 22px 的工具图标等高，
   图标中心与标题/状态/箭头全部在同一水平线上 */
.tool-panel--inline .tool-head {
  min-height: 22px;
  padding: 0 6px 0 0;
}
.tool-panel--inline .tool-head > * {
  line-height: 22px;
}
.tool-panel--inline .tool-status {
  line-height: 18px;
  padding: 0 8px;
}
.tool-panel--inline .tool-state-icon {
  height: 22px;
}
.tool-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 5px 8px 5px 2px;
  border-radius: 8px;
  cursor: pointer;
  user-select: none;
}
.tool-head:hover {
  background: var(--el-fill-color-light);
}
.tool-node-icon {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-regular);
  border: 1px solid var(--el-border-color-lighter);
}
.tool-node-icon :deep(svg) {
  width: 12px;
  height: 12px;
}
.tool-node-icon.ok {
  color: var(--el-color-success);
  border-color: var(--el-color-success-light-5);
  background: var(--el-color-success-light-9);
}
.tool-node-icon.err {
  color: var(--el-color-danger);
  border-color: var(--el-color-danger-light-5);
  background: var(--el-color-danger-light-9);
}
.tool-node-icon.run {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}
.tool-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  flex: none;
}
.tool-arg-preview {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  font-family: ui-monospace, Consolas, monospace;
}
.tool-state-icon {
  flex: none;
  width: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.state-mark.ok {
  color: var(--el-color-success);
  font-size: 12px;
  font-weight: 700;
}
.state-mark.err {
  color: var(--el-color-danger);
  font-size: 12px;
  font-weight: 700;
}
.running-spinner {
  width: 11px;
  height: 11px;
  border-radius: 50%;
  border: 2px solid var(--el-color-primary-light-7);
  border-top-color: var(--el-color-primary);
  animation: tool-spin 0.9s linear infinite;
}
@keyframes tool-spin {
  to {
    transform: rotate(360deg);
  }
}
.tool-status {
  flex: none;
  font-size: 11px;
  font-weight: 600;
  padding: 1px 8px;
  border-radius: 6px;
}
.tool-status.ok {
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
}
.tool-status.err {
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
}
.tool-status.run {
  color: var(--el-color-warning);
  background: var(--el-color-warning-light-9);
}
.tool-chevron {
  flex: none;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  transition: transform 0.15s;
}
.tool-chevron.open {
  transform: rotate(90deg);
}
.tool-body {
  margin: 2px 0 8px 26px;
  padding: 11px 14px 12px;
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
  border: 1px solid var(--el-border-color-lighter);
}
.tool-body--inline {
  margin: 4px 0 6px 0;
}
.tool-block + .tool-block {
  margin-top: 9px;
  padding-top: 9px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.tool-block-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--el-text-color-placeholder);
  margin-bottom: 4px;
  letter-spacing: 0.03em;
}
.tool-pre {
  margin: 0;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--el-text-color-regular);
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 320px;
  overflow: auto;
}
.tool-waiting {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
.tool-md {
  font-size: 12.5px;
}
</style>

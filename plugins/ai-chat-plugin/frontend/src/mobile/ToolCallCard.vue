<template>
  <div class="tc" :class="[statusClass, { open: expanded }]">
    <button class="tc__head" type="button" :aria-expanded="expanded" @click="expanded = !expanded">
      <span class="tc__ico" v-html="icon" />
      <span class="tc__name">{{ label }}</span>
      <span class="tc__preview">{{ friendlyLine }}</span>
      <span class="tc__state">
        <span v-if="statusClass === 'ok'" class="tc__mark">✓</span>
        <span v-else-if="statusClass === 'err'" class="tc__mark">✕</span>
        <span v-else class="tc__spin" />
      </span>
      <span class="tc__status">{{ statusText }}</span>
      <svg class="tc__caret" :class="{ open: expanded }" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
        <path d="M9 6l6 6-6 6" />
      </svg>
    </button>
    <div v-if="expanded" class="tc__body">
      <div v-if="argRows.length" class="tc__part">
        <div class="tc__label">参数</div>
        <div class="tc__kv">
          <div v-for="r in argRows" :key="r.k" class="tc__row">
            <span class="tc__k">{{ r.k }}</span>
            <span class="tc__v">{{ r.v }}</span>
          </div>
        </div>
      </div>
      <div v-if="hasResult" class="tc__part">
        <div class="tc__label">结果</div>
        <div v-if="resultRows.length" class="tc__kv">
          <div v-for="r in resultRows" :key="r.k" class="tc__row">
            <span class="tc__k">{{ r.k }}</span>
            <span class="tc__v">{{ r.v }}</span>
          </div>
        </div>
        <pre v-else class="tc__pre">{{ resultText }}</pre>
      </div>
      <div v-else-if="statusClass === 'run'" class="tc__waiting">等待执行…</div>
    </div>
  </div>
</template>

<script setup lang="ts">
/**
 * 移动端工具调用卡片：与 PC 版 tool-call-panel.vue 同一套结构与视觉语言
 * （图标 + 工具名 + 参数摘要 + 状态标记 + 状态文字 + 箭头；展开后「参数」「结果」分区，键值对形式可读展示，不再输出原始 JSON）。
 */
import { computed, ref } from 'vue';
import type { AiToolCall } from './api';

const props = defineProps<{ tool: AiToolCall }>();
const expanded = ref(false);

const ICONS: Record<string, string> = {
  clock: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>',
  search: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>',
  list: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"/></svg>',
  info: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 8h.01M11 12h1v4h1"/></svg>',
  play: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M7 5v14l12-7z"/></svg>',
  stop: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="6" y="6" width="12" height="12" rx="2"/></svg>',
  refresh: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a9 9 0 1 1-2.6-6.4"/><path d="M21 3v6h-6"/></svg>',
  terminal: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 17l6-5-6-5"/><path d="M12 19h8"/></svg>',
  code: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M16 18l6-6-6-6"/><path d="M8 6l-6 6 6 6"/></svg>',
  folder: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/></svg>',
  file: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/></svg>',
  ask: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/><path d="M9.1 9a3 3 0 0 1 5.8 1c0 2-3 2-3 4"/><path d="M12 17h.01"/></svg>',
  tool: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.7 6.3a4 4 0 0 0-5.4 5.4L4 17v3h3l5.3-5.3a4 4 0 0 0 5.4-5.4l-2.4 2.4-2.3-2.3z"/></svg>',
};

/** 工具名 → 中文名 + 图标（与 PC 版一致；未知工具显示原名 + 通用扳手图标） */
const META: Record<string, { label: string; icon: string }> = {
  get_current_time: { label: '获取当前时间', icon: 'clock' },
  current_time: { label: '获取当前时间', icon: 'clock' },
  web_search: { label: '联网搜索', icon: 'search' },
  search_web: { label: '联网搜索', icon: 'search' },
  list_services: { label: '服务列表', icon: 'list' },
  get_service: { label: '查询服务', icon: 'info' },
  get_service_status: { label: '查询服务', icon: 'info' },
  start_service: { label: '启动服务', icon: 'play' },
  stop_service: { label: '停止服务', icon: 'stop' },
  restart_service: { label: '重启服务', icon: 'refresh' },
  execute_command: { label: '执行诊断命令', icon: 'terminal' },
  execute_shell: { label: '执行诊断命令', icon: 'terminal' },
  run_command: { label: '执行诊断命令', icon: 'terminal' },
  run_script: { label: '执行脚本', icon: 'code' },
  list_files: { label: '列出文件', icon: 'folder' },
  read_file: { label: '读取文件', icon: 'file' },
  write_file: { label: '写入文件', icon: 'file' },
  search_text: { label: '全局搜索', icon: 'search' },
  ask_user: { label: '询问用户', icon: 'ask' },
};

const label = computed(() => META[props.tool.tool]?.label ?? props.tool.tool ?? '工具调用');
const icon = computed(() => ICONS[META[props.tool.tool]?.icon ?? 'tool'] ?? ICONS.tool);

const statusClass = computed(() => {
  const s = String(props.tool.status || '').toLowerCase();
  if (['done', 'completed', 'success', 'succeeded', 'finished'].includes(s)) return 'ok';
  if (['error', 'failed', 'failure'].includes(s)) return 'err';
  return 'run';
});

const statusText = computed(() => {
  const map: Record<string, string> = {
    running: '执行中',
    done: '执行成功',
    completed: '执行成功',
    success: '执行成功',
    succeeded: '执行成功',
    finished: '执行成功',
    error: '执行失败',
    failed: '执行失败',
    failure: '执行失败',
    waiting: '等待执行',
  };
  const s = String(props.tool.status || '').toLowerCase();
  return map[s] ?? (statusClass.value === 'ok' ? '执行成功' : statusClass.value === 'err' ? '执行失败' : '执行中');
});

function parseJson(v: any): any {
  if (v === undefined || v === null) return undefined;
  if (typeof v === 'object') return v;
  const s = String(v).trim();
  if (!s || (s[0] !== '{' && s[0] !== '[')) return undefined;
  try {
    return JSON.parse(s);
  } catch {
    return undefined;
  }
}

function isPlainObject(v: any): v is Record<string, any> {
  return !!v && typeof v === 'object' && !Array.isArray(v);
}

/** 键值对里的值：数组拼成一行、对象压成紧凑 JSON、长字符串截断 */
function fmtVal(v: any): string {
  if (v === undefined || v === null) return '';
  if (typeof v === 'string') return v.length > 240 ? v.slice(0, 240) + '…' : v;
  if (Array.isArray(v)) {
    const parts = v.map(x => (x != null && typeof x === 'object' ? JSON.stringify(x) : String(x)));
    const s = parts.join(', ');
    return s.length > 240 ? s.slice(0, 240) + '…' : s;
  }
  if (typeof v === 'object') {
    const s = JSON.stringify(v);
    return s.length > 240 ? s.slice(0, 240) + '…' : s;
  }
  return String(v);
}

const parsedArgs = computed(() => {
  const a = parseJson(props.tool.args);
  return isPlainObject(a) ? a : {};
});

/** 标题行右侧的一句摘要（与 PC 版 friendlyLine 一致） */
const friendlyLine = computed(() => {
  const a = parsedArgs.value;
  switch (props.tool.tool) {
    case 'get_current_time':
    case 'current_time':
      return '时区：' + (a.tz || a.timezone || 'Asia/Shanghai');
    case 'web_search':
    case 'search_web':
      return '搜索：' + (a.query || '');
    case 'list_services':
      return a.keyword ? '关键字：' + a.keyword : '全部服务';
    case 'get_service':
    case 'get_service_status':
      return '服务：' + (a.name || a.service_id || '');
    case 'start_service':
      return '启动：' + (a.services || []).join(', ');
    case 'stop_service':
      return '停止：' + (a.services || []).join(', ');
    case 'restart_service':
      return '重启：' + (a.services || []).join(', ');
    case 'execute_command':
    case 'execute_shell':
    case 'run_command':
      return '服务：' + (a.service_id || '') + '  命令：' + (a.command || '');
    case 'run_script':
      return (a.shell ? a.shell + '：' : '') + String(a.script || '').replace(/\s+/g, ' ').slice(0, 50);
    case 'list_files':
      return a.path ? '目录：' + a.path : '工作空间根目录';
    case 'read_file':
      return '文件：' + (a.path || '');
    case 'write_file':
      return '文件：' + (a.path || '');
    case 'search_text':
      return '搜索：' + (a.pattern || '');
    case 'ask_user':
      return '提问：' + (a.question || '');
    default: {
      const keys = Object.keys(a);
      if (!keys.length) return '';
      return keys.slice(0, 3).map(k => k + '=' + fmtVal(a[k])).join(', ');
    }
  }
});

/** 参数：键值对行（无参数时不显示「参数」分区，不再出现空 {}） */
const argRows = computed(() => Object.keys(parsedArgs.value).map(k => ({ k, v: fmtVal(parsedArgs.value[k]) })));

const hasResult = computed(() => {
  const r = props.tool.result;
  return r !== undefined && r !== null && String(r).trim() !== '';
});

/** 结果：JSON 对象 → 键值对；其它（纯文本 / 数组 / 大段内容）→ 原文 */
const resultRows = computed(() => {
  const p = parseJson(props.tool.result);
  if (!isPlainObject(p)) return [];
  const keys = Object.keys(p);
  if (!keys.length) return [];
  // 内容很长的对象（如整份文件）按键值对展示反而难读，交给 pre 原样输出
  if (String(props.tool.result).length > 1200) return [];
  return keys.map(k => ({ k, v: fmtVal(p[k]) }));
});

const resultText = computed(() => {
  const r = props.tool.result;
  if (r === undefined || r === null) return '';
  if (typeof r === 'string') {
    const s = r.trim();
    if (s && (s[0] === '{' || s[0] === '[')) {
      try {
        return JSON.stringify(JSON.parse(s), null, 2);
      } catch {
        return r;
      }
    }
    return r;
  }
  try {
    return JSON.stringify(r, null, 2);
  } catch {
    return String(r);
  }
});
</script>

<style scoped lang="scss">
.tc {
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
  border-radius: 8px;
  overflow: hidden;
}
.tc__head {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  min-width: 0;
  min-height: 30px;
  padding: 4px 8px 4px 2px;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: inherit;
  font-family: inherit;
  text-align: left;
  cursor: pointer;
  user-select: none;
  -webkit-tap-highlight-color: transparent;
  touch-action: manipulation;
}
.tc__head:active {
  background: rgba(61, 123, 255, 0.08);
}
.tc__ico {
  flex: none;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--acm-fill, #f1f4f9);
  color: var(--acm-text-2, #5b6475);
  border: 1px solid var(--acm-border, #e5ebf3);
}
.tc__ico :deep(svg) {
  width: 12px;
  height: 12px;
}
.tc.ok .tc__ico {
  color: #07c160;
  border-color: rgba(7, 193, 96, 0.35);
  background: rgba(7, 193, 96, 0.12);
}
.tc.err .tc__ico {
  color: #ee0a24;
  border-color: rgba(238, 10, 36, 0.35);
  background: rgba(238, 10, 36, 0.1);
}
.tc.run .tc__ico {
  color: var(--acm-accent, #3d7bff);
  border-color: rgba(61, 123, 255, 0.35);
  background: rgba(61, 123, 255, 0.12);
}
.tc__name {
  flex: none;
  font-size: 13px;
  font-weight: 600;
  color: var(--acm-text, #1b2430);
  white-space: nowrap;
}
.tc__preview {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  color: var(--acm-text-3, #9aa3b2);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  font-family: ui-monospace, Consolas, monospace;
}
.tc__state {
  flex: none;
  width: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.tc__mark {
  font-size: 12px;
  font-weight: 700;
}
.tc.ok .tc__mark {
  color: #07c160;
}
.tc.err .tc__mark {
  color: #ee0a24;
}
.tc__spin {
  width: 11px;
  height: 11px;
  border-radius: 50%;
  border: 2px solid rgba(61, 123, 255, 0.25);
  border-top-color: var(--acm-accent, #3d7bff);
  animation: tc-spin 0.9s linear infinite;
}
@keyframes tc-spin {
  to {
    transform: rotate(360deg);
  }
}
.tc__status {
  flex: none;
  font-size: 11px;
  font-weight: 600;
  padding: 1px 8px;
  border-radius: 6px;
}
.tc.ok .tc__status {
  color: #07c160;
  background: rgba(7, 193, 96, 0.12);
}
.tc.err .tc__status {
  color: #ee0a24;
  background: rgba(238, 10, 36, 0.1);
}
.tc.run .tc__status {
  color: #ff976a;
  background: rgba(255, 151, 106, 0.14);
}
.tc__caret {
  flex: none;
  width: 14px;
  height: 14px;
  color: var(--acm-text-3, #9aa3b2);
  transition: transform 0.15s;
}
.tc__caret.open {
  transform: rotate(90deg);
}
.tc__body {
  margin: 4px 0 6px;
  padding: 10px 12px 11px;
  border-radius: 10px;
  background: var(--acm-fill, #f1f4f9);
  border: 1px solid var(--acm-border, #e5ebf3);
}
.tc__part + .tc__part {
  margin-top: 9px;
  padding-top: 9px;
  border-top: 1px solid var(--acm-border, #e5ebf3);
}
.tc__label {
  font-size: 11px;
  font-weight: 600;
  color: var(--acm-text-3, #9aa3b2);
  margin-bottom: 4px;
  letter-spacing: 0.03em;
}
.tc__kv {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.tc__row {
  display: flex;
  gap: 8px;
  font-size: 12.5px;
  line-height: 1.55;
  min-width: 0;
}
.tc__k {
  flex: none;
  max-width: 42%;
  color: var(--acm-text-3, #9aa3b2);
  font-family: ui-monospace, Consolas, monospace;
  word-break: break-all;
}
.tc__row .tc__k::after {
  content: '：';
}
.tc__v {
  flex: 1;
  min-width: 0;
  color: var(--acm-text, #1b2430);
  white-space: pre-wrap;
  word-break: break-word;
}
.tc__pre {
  margin: 0;
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--acm-text, #1b2430);
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 320px;
  overflow: auto;
  -webkit-overflow-scrolling: touch;
}
.tc__waiting {
  font-size: 12px;
  color: var(--acm-text-3, #9aa3b2);
}
</style>

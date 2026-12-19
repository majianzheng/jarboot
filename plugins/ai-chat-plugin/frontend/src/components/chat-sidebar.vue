<template>
  <aside class="chat-sidebar" :class="{ collapsed }">
    <div class="sidebar-head">
      <button class="new-session-btn" type="button" @click="$emit('create')">
        <span class="ns-ico">＋</span>
        <span>新会话</span>
      </button>
      <button class="icon-btn" type="button" title="收起侧栏" @click="$emit('toggle')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M11 17l-5-5 5-5" />
          <path d="M18 17l-5-5 5-5" />
        </svg>
      </button>
    </div>
    <div class="session-list">
      <template v-for="g in groups" :key="g.label">
        <div class="session-group-label">{{ g.label }}</div>
        <div v-for="s in g.sessions" :key="s.id" class="session-item" :class="{ active: s.id === currentId }" @click="$emit('select', s.id)">
          <div class="session-content">
            <div class="session-title">{{ s.title || '新会话' }}</div>
            <div class="session-time">{{ fmtTime(s.updatedAt) }}{{ s.messageCount ? ' · ' + s.messageCount : '' }}</div>
          </div>
          <span v-if="s.compacted" class="session-badge">压缩</span>
          <div class="session-actions">
            <button class="sa-btn danger" type="button" title="删除会话" @click.stop="$emit('delete', s.id)">×</button>
          </div>
        </div>
      </template>
      <div v-if="!sessions.length" class="session-empty">暂无会话</div>
    </div>
    <div class="sidebar-foot">
      <button class="ghost wide" type="button" @click="$emit('settings')">
        <svg
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
          width="15"
          height="15">
          <circle cx="12" cy="12" r="3" />
          <path
            d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" />
        </svg>
        <span>AI 设置</span>
      </button>
    </div>
  </aside>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import type { AiSessionMeta } from '@/api/ai-chat';

const props = defineProps<{ sessions: AiSessionMeta[]; currentId: string | null; collapsed?: boolean }>();
defineEmits<{
  (e: 'create'): void;
  (e: 'select', id: string): void;
  (e: 'delete', id: string): void;
  (e: 'settings'): void;
  (e: 'toggle'): void;
}>();

function groupLabel(ts: number) {
  const d = new Date(ts);
  const now = new Date();
  if (d.toDateString() === now.toDateString()) return '今天';
  const y = new Date(now);
  y.setDate(now.getDate() - 1);
  if (d.toDateString() === y.toDateString()) return '昨天';
  return '更早';
}

function fmtTime(ts: number) {
  if (!ts) return '';
  const d = new Date(ts);
  const now = new Date();
  const hh = String(d.getHours()).padStart(2, '0');
  const mm = String(d.getMinutes()).padStart(2, '0');
  if (d.toDateString() === now.toDateString()) return `${hh}:${mm}`;
  return `${d.getMonth() + 1}/${d.getDate()}`;
}

const groups = computed(() => {
  const out: Array<{ label: string; sessions: AiSessionMeta[] }> = [];
  let last = '';
  for (const s of props.sessions) {
    const g = groupLabel(s.updatedAt);
    if (g !== last) {
      out.push({ label: g, sessions: [] });
      last = g;
    }
    out[out.length - 1].sessions.push(s);
  }
  return out;
});
</script>

<style scoped lang="scss">
.chat-sidebar {
  width: 264px;
  flex: 0 0 264px;
  display: flex;
  flex-direction: column;
  background: var(--el-bg-color);
  border-right: 1px solid var(--el-border-color-lighter);
  transition:
    margin-left 0.22s ease,
    opacity 0.22s ease;
}
.chat-sidebar.collapsed {
  margin-left: -264px;
  opacity: 0;
  pointer-events: none;
}
.sidebar-head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 12px 12px 8px;
}
.new-session-btn {
  flex: 1;
  height: 40px;
  border-radius: 11px;
  border: 1px solid var(--el-border-color-lighter);
  background: var(--el-fill-color-lighter);
  color: var(--el-text-color-primary);
  font-size: 13.5px;
  font-weight: 500;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 12px;
  transition: all 0.18s;
}
.new-session-btn:hover {
  border-color: var(--el-color-primary-light-5);
  box-shadow: var(--el-box-shadow-light);
  transform: translateY(-1px);
}
.ns-ico {
  width: 20px;
  height: 20px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #3d7bff 0%, #8b5cf6 100%);
  color: #fff;
  font-size: 14px;
  line-height: 1;
  flex: none;
}
.icon-btn {
  width: 32px;
  height: 32px;
  flex: 0 0 32px;
  border: none;
  background: transparent;
  color: var(--el-text-color-secondary);
  cursor: pointer;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.icon-btn:hover {
  background: var(--el-fill-color);
  color: var(--el-text-color-primary);
}
.icon-btn svg {
  width: 17px;
  height: 17px;
}
.session-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 4px 8px 10px;
}
.session-group-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--el-text-color-placeholder);
  letter-spacing: 0.04em;
  padding: 10px 10px 4px;
}
.session-item {
  position: relative;
  padding: 9px 10px;
  margin: 1px 0;
  border-radius: 10px;
  cursor: pointer;
  transition: background 0.16s;
  display: flex;
  align-items: center;
  gap: 6px;
}
.session-item:hover {
  background: var(--el-fill-color-light);
}
.session-item.active {
  background: var(--el-color-primary-light-9);
}
.session-item.active .session-title {
  color: var(--el-color-primary);
}
.session-content {
  flex: 1;
  min-width: 0;
}
.session-title {
  font-size: 13px;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.session-time {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  margin-top: 1px;
}
.session-badge {
  font-size: 9px;
  color: var(--el-text-color-placeholder);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 0 4px;
  line-height: 14px;
  flex: none;
}
.session-actions {
  display: flex;
  gap: 1px;
  opacity: 0;
  transition: opacity 0.15s;
  flex: none;
}
.session-item:hover .session-actions {
  opacity: 1;
}
.sa-btn {
  width: 22px;
  height: 22px;
  border: none;
  background: transparent;
  color: var(--el-text-color-placeholder);
  cursor: pointer;
  border-radius: 5px;
  font-size: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.sa-btn:hover {
  background: var(--el-fill-color);
  color: var(--el-text-color-primary);
}
.sa-btn.danger:hover {
  color: var(--el-color-danger);
}
.session-empty {
  padding: 28px 14px;
  text-align: center;
  color: var(--el-text-color-placeholder);
  font-size: 12.5px;
}
.sidebar-foot {
  padding: 10px 12px 12px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.ghost {
  border: 1px solid var(--el-border-color-lighter);
  background: transparent;
  color: var(--el-text-color-secondary);
  border-radius: 9px;
  padding: 7px 13px;
  font-size: 13px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  transition:
    background 0.16s,
    border-color 0.16s,
    color 0.16s;
}
.ghost:hover {
  background: var(--el-fill-color-light);
  border-color: var(--el-color-primary-light-5);
  color: var(--el-text-color-primary);
}
.ghost.wide {
  width: 100%;
}
</style>

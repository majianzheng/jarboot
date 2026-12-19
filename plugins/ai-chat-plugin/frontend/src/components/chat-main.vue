<template>
  <div class="chat-main">
    <header class="main-head">
      <div class="head-left">
        <!-- 侧栏收起时，展开与新会话入口放在页头左侧（不用悬浮按钮，避免被顶部菜单遮挡） -->
        <button v-if="sidebarHidden" class="icon-btn" type="button" title="展开侧栏" @click="$emit('toggleSidebar')">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <rect x="3" y="4" width="18" height="16" rx="3" />
            <path d="M9 4v16" />
          </svg>
        </button>
        <button v-if="sidebarHidden" class="icon-btn" type="button" title="新会话" @click="$emit('create')">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 5v14M5 12h14" />
          </svg>
        </button>
        <div class="brand">
          <span class="brand-ico">✦</span>
          <span class="brand-title">AI 助手</span>
        </div>
      </div>
    </header>

    <div ref="scrollEl" class="messages-wrap">
      <div class="messages">
        <div v-if="!hasUser" class="welcome">
          <div class="welcome-row">
            <svg class="welcome-icon" width="52" height="52" viewBox="0 0 34 34" aria-hidden="true">
              <defs>
                <linearGradient id="welcome-grad" x1="0%" y1="0%" x2="100%" y2="100%">
                  <stop offset="0%" stop-color="#3d7bff" />
                  <stop offset="100%" stop-color="#8b5cf6" />
                </linearGradient>
              </defs>
              <rect x="1" y="1" width="32" height="32" rx="9" fill="url(#welcome-grad)" />
              <path
                fill="#fff"
                d="M17 6.6c.68 5.06 2.34 6.72 7.4 7.4-5.06.68-6.72 2.34-7.4 7.4-.68-5.06-2.34-6.72-7.4-7.4 5.06-.68 6.72-2.34 7.4-7.4z" />
              <circle cx="25.3" cy="25.3" r="1.9" fill="#fff" opacity="0.95" />
              <circle cx="8.9" cy="25.6" r="1.3" fill="#fff" opacity="0.75" />
            </svg>
            <h3 class="welcome-title">你好，我是 Jarboot AI 助手</h3>
          </div>
          <p class="welcome-sub">我可以帮你管理服务、查询信息、联网搜索。</p>
          <div class="welcome-suggest">
            <button v-for="s in suggestions" :key="s" class="suggest-chip" type="button" @click="useSuggestion(s)">{{ s }}</button>
          </div>
        </div>

        <template v-for="(m, idx) in messages" :key="idx">
          <div v-if="m._type === 'compaction'" class="compaction-bar">
            <span class="cb-line" />
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M4 6h16M4 12h10M4 18h7" />
            </svg>
            <span :title="m.summary">已压缩 {{ m.dropped }} 条历史消息</span>
            <span class="cb-line" />
          </div>

          <div v-else class="msg-row" :class="m.role">
            <template v-if="m.role === 'user'">
              <div class="bubble user">{{ m.content }}</div>
              <div v-if="m.files && m.files.length" class="msg-files">
                <div v-for="f in m.files" :key="f.id" class="msg-file" :class="f.kind">
                  <img v-if="f.kind === 'image'" :src="fileUrl(f.id)" alt="" loading="lazy" />
                  <template v-else>
                    <span class="mf-ico" v-html="fileIconSvg(f.name)" />
                    <span class="mf-name">{{ f.name }}</span>
                  </template>
                </div>
              </div>
              <div class="msg-actions">
                <button class="meta-btn" type="button" title="撤回" @click="$emit('retract', idx)">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                    <path d="M9 14 4 9l5-5" />
                    <path d="M4 9h10.5a5.5 5.5 0 0 1 0 11H11" />
                  </svg>
                </button>
                <button class="meta-btn" type="button" title="复制" @click="copy(m.content)">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                    <rect x="9" y="9" width="13" height="13" rx="2" />
                    <path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" />
                  </svg>
                </button>
                <span v-if="fmtMsgTime(m.timestamp)" class="meta-time">{{ fmtMsgTime(m.timestamp) }}</span>
              </div>
            </template>

            <template v-else>
              <template v-for="(g, gi) in groupedBlocks(m)" :key="gi">
                <div v-if="g.kind === 'thinking'" class="think-box">
                  <div class="think-head" @click="toggleThink(idx)">
                    <div class="think-head-left">
                      <span class="think-ico">
                        <svg
                          viewBox="0 0 24 24"
                          fill="none"
                          stroke="currentColor"
                          stroke-width="2"
                          stroke-linecap="round"
                          stroke-linejoin="round">
                          <path d="M9 18h6M10 21h4" />
                          <path d="M12 3a6 6 0 0 0-4 10.5c.6.6 1 1.4 1 2.5h6c0-1.1.4-1.9 1-2.5A6 6 0 0 0 12 3z" />
                        </svg>
                      </span>
                      <span>{{ isStreamingMsg(m) ? '思考中' : '思考过程' }}</span>
                      <span v-if="isStreamingMsg(m)" class="thinking-loading" />
                      <span v-else-if="thinkMeta(g.items, m)" class="think-time">（{{ thinkMeta(g.items, m) }}）</span>
                    </div>
                    <span class="think-chevron" :class="{ open: thinkOpen(idx, m) }">▾</span>
                  </div>
                  <div v-if="thinkOpen(idx, m)" class="think-body">
                    <div class="tl">
                      <div v-for="(it, ii) in g.items" :key="ii" class="tl-item" :class="{ 'tl-item-tool': it.type === 'tool' }">
                        <span
                          v-if="it.type === 'tool'"
                          class="tl-node tl-node-tool"
                          :class="toolStatusClass(it.tool.status)"
                          v-html="toolIconSvg(it.tool.tool)" />
                        <span v-else-if="it.type === 'reasoning'" class="tl-node" />
                        <span v-else class="tl-node tl-node-text" />
                        <div class="tl-content">
                          <tool-call-panel v-if="it.type === 'tool'" :tool="it.tool" timeline />
                          <template v-else>
                            <markdown-render :content="it.text || ''" :class="{ 'tl-reasoning': it.type === 'reasoning' }" />
                            <!-- 思考阶段夹带的正文碎片（见 thinkingItems） -->
                            <markdown-render v-if="it.note" :content="it.note" class="tl-note" />
                          </template>
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
                <div v-else class="msg-text-block">
                  <markdown-render :content="g.block.text || ''" />
                  <span v-if="isStreamingMsg(m) && gi === groupedBlocks(m).length - 1" class="stream-cursor" />
                </div>
              </template>
              <div v-if="isStreamingMsg(m) && !m.blocks?.length" class="bubble assistant">
                <div class="typing"><span /><span /><span /></div>
              </div>
              <!-- 模型只输出了思考、没有正文（部分模型偶发）：给出明确提示，而不是留一片空白 -->
              <div v-else-if="!m.content.trim()" class="msg-empty">模型这次没有返回正文内容，请重试或换个问法。</div>
              <div v-if="!isStreamingMsg(m) && m.content" class="msg-actions">
                <button class="meta-btn" type="button" title="复制" @click="copy(m.content)">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                    <rect x="9" y="9" width="13" height="13" rx="2" />
                    <path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" />
                  </svg>
                </button>
                <button
                  class="meta-btn"
                  :class="{ active: m.feedback === 'like' }"
                  type="button"
                  title="点赞"
                  @click="$emit('feedback', idx, 'like')">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                    <path d="M7 10v12" />
                    <path
                      d="M15 5.88 14 10h5.83a2 2 0 0 1 1.92 2.56l-2.33 8A2 2 0 0 1 17.5 22H4a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2h2.76a2 2 0 0 0 1.79-1.11L12 2a3.13 3.13 0 0 1 3 3.88Z" />
                  </svg>
                </button>
                <button
                  class="meta-btn"
                  :class="{ active: m.feedback === 'dislike' }"
                  type="button"
                  title="点踩"
                  @click="$emit('feedback', idx, 'dislike')">
                  <svg
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="1.8"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                    style="transform: rotate(180deg)">
                    <path d="M7 10v12" />
                    <path
                      d="M15 5.88 14 10h5.83a2 2 0 0 1 1.92 2.56l-2.33 8A2 2 0 0 1 17.5 22H4a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2h2.76a2 2 0 0 0 1.79-1.11L12 2a3.13 3.13 0 0 1 3 3.88Z" />
                  </svg>
                </button>
                <span v-if="m.usage?.totalTokens" class="meta-stat">{{ m.usage.totalTokens }} tokens</span>
                <span v-if="m.durationMs" class="meta-stat">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
                    <circle cx="12" cy="12" r="10" />
                    <polyline points="12 6 12 12 16 14" />
                  </svg>
                  <span>用时 {{ fmtDuration(m.durationMs) }}</span>
                </span>
                <span v-if="fmtMsgTime(m.timestamp)" class="meta-time">{{ fmtMsgTime(m.timestamp) }}</span>
              </div>
            </template>
          </div>
        </template>
      </div>
    </div>

    <footer class="composer">
      <div
        class="composer-box"
        :class="{ 'drag-over': dragOver }"
        @dragover.prevent="dragOver = true"
        @dragleave="dragOver = false"
        @drop.prevent="onDrop">
        <div v-if="pendingFiles.length" class="composer-attachments">
          <div v-for="f in pendingFiles" :key="f.id" class="att-chip" :class="{ image: f.preview }">
            <img v-if="f.preview" :src="f.preview" alt="" />
            <template v-else>
              <span class="att-ico" v-html="fileIconSvg(f.name)" />
              <span class="att-name">{{ f.name }}</span>
            </template>
            <button class="att-del" type="button" @click="$emit('removeAttachment', f.id)">×</button>
          </div>
        </div>
        <textarea ref="inputEl" v-model="draft" rows="1" placeholder="输入消息…" @keydown="onKeydown" @input="autoGrow" @paste="onPaste" />
        <div class="composer-tools">
          <div class="composer-left">
            <button class="composer-btn" type="button" title="添加附件" @click="fileInput?.click()">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                <path d="M21.44 11.05l-9.19 9.19a6 6 0 0 1-8.49-8.49l9.19-9.19a4 4 0 0 1 5.66 5.66l-9.2 9.19a2 2 0 0 1-2.83-2.83l8.49-8.48" />
              </svg>
            </button>
            <input ref="fileInput" type="file" multiple hidden @change="onFilesPicked" />
            <!-- 模型选择：放在输入框内左下角（与 abyss / hx_soft_platform 一致），不再放页头右上角 -->
            <el-dropdown class="model-dropdown" trigger="click" placement="top-start" popper-class="model-popper" @command="onPickModel">
              <button class="model-pill" type="button" :title="modelText">
                <svg
                  class="mp-ico"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round">
                  <path d="M12 3v2.5M12 18.5V21M3 12h2.5M18.5 12H21M5.6 5.6l1.8 1.8M16.6 16.6l1.8 1.8M5.6 18.4l1.8-1.8M16.6 7.4l1.8-1.8" />
                  <circle cx="12" cy="12" r="3.4" />
                </svg>
                <span class="mp-text">{{ modelText }}</span>
                <svg
                  class="mp-caret"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round">
                  <path d="M6 9l6 6 6-6" />
                </svg>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <template v-for="p in providersWithModels" :key="p.key">
                    <div class="mm-group">{{ p.label }}</div>
                    <el-dropdown-item
                      v-for="m in p.models"
                      :key="m"
                      :command="p.key + '|||' + m"
                      :class="{ 'is-active': p.key === config?.currentProvider && m === config?.currentModel }"
                      >{{ modelDisplayName(p, m) }}</el-dropdown-item
                    >
                  </template>
                  <div v-if="!providersWithModels.length" class="mm-empty">还没有可用的模型，请先在「AI 设置」里填写 API Key 并获取模型</div>
                  <el-dropdown-item divided command="__manage__">管理模型</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <!-- 推理等级：当前模型配置了推理等级档位时才显示，切换后下一次回答生效 -->
            <el-dropdown
              v-if="reasoningLevels.length"
              class="model-dropdown"
              trigger="click"
              placement="top-start"
              popper-class="model-popper"
              @command="onPickReasoning">
              <button class="model-pill reason-pill" type="button" title="推理等级">
                <span class="mp-text">{{ currentLevel || '—' }}</span>
                <svg
                  class="mp-caret"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round">
                  <path d="M6 9l6 6 6-6" />
                </svg>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <div class="mm-group">推理等级</div>
                  <el-dropdown-item
                    v-for="lv in reasoningLevels"
                    :key="lv.level"
                    :command="lv.level"
                    :class="{ 'is-active': lv.level === currentLevel }"
                    >{{ lv.level }}</el-dropdown-item
                  >
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
          <div class="composer-actions">
            <!-- 发送/停止是同一个位置的一个按钮：回答中显示停止；回答中一旦输入了新内容就恢复成发送（点击会先停止当前回答再发新消息） -->
            <button v-if="showStop" class="stop" type="button" title="停止" @click="$emit('stop')"><span class="stop-square" /></button>
            <button v-else class="send" type="button" title="发送" :disabled="!draft.trim()" @click="send">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                <path d="M12 19V5M5 12l7-7 7 7" />
              </svg>
            </button>
          </div>
        </div>
      </div>
      <div class="composer-disclaimer">AI 生成内容仅供参考，涉及服务启停等操作请自行确认。</div>
    </footer>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue';
import { ElMessage } from '@/sdk';
import MarkdownRender from './markdown-render.vue';
import ToolCallPanel from './tool-call-panel.vue';
import {
  currentModelSetting,
  fileUrl,
  type AiAttachment,
  type AiChatMessage,
  type AiModelConfig,
  type AiProvider,
  type AiReasoningLevel,
} from '@/api/ai-chat';

const props = defineProps<{
  messages: AiChatMessage[];
  streaming: boolean;
  config: AiModelConfig | null;
  pendingFiles: AiAttachment[];
  sidebarHidden?: boolean;
}>();
const emit = defineEmits<{
  (e: 'send', text: string): void;
  (e: 'stop'): void;
  (e: 'openSettings'): void;
  (e: 'pickModel', provider: string, model: string): void;
  (e: 'pickReasoning', level: string): void;
  (e: 'retract', idx: number): void;
  (e: 'feedback', idx: number, rating: 'like' | 'dislike'): void;
  (e: 'addFiles', files: FileList | File[]): void;
  (e: 'removeAttachment', id: string): void;
  (e: 'toggleSidebar'): void;
  (e: 'create'): void;
}>();

const draft = ref('');
const scrollEl = ref<HTMLElement>();
const inputEl = ref<HTMLTextAreaElement>();
const fileInput = ref<HTMLInputElement>();
const dragOver = ref(false);
const thinkOpenMap = ref<Record<number, boolean>>({});
const suggestions = ['现在几点了？', '帮我看看有哪些服务', '搜索一下 Spring Boot 的最新文档'];

const providersWithModels = computed(() => (props.config?.providers || []).filter(p => (p.models || []).length));
/** 当前模型配置的推理等级档位（未启用推理等级时为空，输入框不显示切换按钮） */
const reasoningLevels = computed<AiReasoningLevel[]>(() => {
  const s = currentModelSetting(props.config);
  return s?.reasoningEnabled ? s.reasoningLevels || [] : [];
});
const currentLevel = computed(() => props.config?.currentReasoningLevel || reasoningLevels.value[0]?.level || '');
const modelText = computed(() => {
  const cfg = props.config;
  if (!cfg) return '选择模型';
  const p = (cfg.providers || []).find(x => x.key === cfg.currentProvider);
  const m = p && cfg.currentModel ? cfg.currentModel : '';
  if (!p || !m) return '选择模型';
  const s = currentModelSetting(cfg);
  // 配置了显示名就只显示显示名，不再附带「(模型 ID)」
  return `${p.label} / ${s?.name || m}`;
});
const hasUser = computed(() => props.messages.some(m => m.role === 'user'));
/** 回答进行中且输入框为空 → 显示停止；回答中输入了新内容 → 显示发送 */
const showStop = computed(() => props.streaming && !draft.value.trim());

function useSuggestion(s: string) {
  draft.value = s;
  send();
}
function onPickModel(cmd: string) {
  if (cmd === '__manage__') {
    emit('openSettings');
    return;
  }
  const [provider, model] = cmd.split('|||');
  if (provider && model) emit('pickModel', provider, model);
}

/** 下拉项：有显示名时只显示显示名，模型 ID 放到 title 里便于辨认 */
function modelDisplayName(p: AiProvider, id: string) {
  const s = (p.modelSettings || []).find(x => x.model === id);
  return s?.name || id;
}
function onPickReasoning(level: string) {
  if (level) emit('pickReasoning', level);
}
function send() {
  const text = draft.value.trim();
  if (!text) return;
  emit('send', text);
  draft.value = '';
  nextTick(autoGrow);
}
function onKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey) {
    e.preventDefault();
    send();
  }
}
function autoGrow() {
  const el = inputEl.value;
  if (!el) return;
  el.style.height = 'auto';
  el.style.height = Math.min(180, el.scrollHeight) + 'px';
}
function onPaste(e: ClipboardEvent) {
  const files = e.clipboardData?.files;
  if (files && files.length) {
    e.preventDefault();
    emit('addFiles', files);
  }
}
function onDrop(e: DragEvent) {
  dragOver.value = false;
  const files = e.dataTransfer?.files;
  if (files && files.length) emit('addFiles', files);
}
function onFilesPicked(e: Event) {
  const input = e.target as HTMLInputElement;
  if (input.files && input.files.length) emit('addFiles', input.files);
  input.value = '';
}
function copy(text: string) {
  if (!text) return;
  navigator.clipboard?.writeText(text).then(() => ElMessage.success('已复制'));
}
/** 耗时：<60s 显示秒；>=60s 显示 m 分 s 秒 */
function fmtDuration(ms?: number) {
  if (!ms || ms <= 0) return '';
  const total = Math.max(1, Math.round(ms / 1000));
  if (total < 60) return total + ' 秒';
  return Math.floor(total / 60) + ' 分 ' + (total % 60) + ' 秒';
}
function fmtMsgTime(ts?: number) {
  if (!ts) return '';
  const d = new Date(ts);
  return `${d.getMonth() + 1}月${d.getDate()}日 ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
}
function isStreamingMsg(m: AiChatMessage) {
  return !!(m as any)._streaming;
}
function toggleThink(idx: number) {
  thinkOpenMap.value[idx] = !thinkOpenMap.value[idx];
}
function thinkOpen(idx: number, m: AiChatMessage) {
  if (thinkOpenMap.value[idx] === undefined) return isStreamingMsg(m);
  return thinkOpenMap.value[idx];
}
function thinkMeta(items: any[], m: AiChatMessage) {
  const toolCount = items.filter(i => i.type === 'tool').length;
  const secs = Math.max(1, Math.round((m.thinkMs || (m as any)._thinkMs || 0) / 1000));
  if (toolCount && secs > 1) return `${toolCount} 次工具调用 · 已思考 ${secs} 秒`;
  if (toolCount) return `${toolCount} 次工具调用`;
  if (secs > 1) return `已思考 ${secs} 秒`;
  return '';
}
function ensureBlocks(m: AiChatMessage) {
  if (m.blocks) {
    return m.blocks;
  }
  // 历史消息没有分块信息：按 思考 → 工具 → 正文 的顺序还原
  const blocks: NonNullable<AiChatMessage['blocks']> = [];
  if (m.reasoning) blocks.push({ type: 'reasoning', text: m.reasoning });
  (m.tools || []).forEach(tc => blocks.push({ type: 'tool', tool: tc }));
  if (m.content) blocks.push({ type: 'text', text: m.content });
  m.blocks = blocks;
  return blocks;
}
function groupedBlocks(m: AiChatMessage) {
  const blocks = ensureBlocks(m);
  let first = -1;
  let last = -1;
  blocks.forEach((b, i) => {
    if (b.type === 'reasoning' || b.type === 'tool') {
      if (first < 0) first = i;
      last = i;
    }
  });
  const groups: Array<any> = [];
  // 相邻的正文块合并成一段，避免碎成多个段落
  const pushText = (start: number, end: number) => {
    const content = blocks
      .slice(start, end)
      .filter(b => b.type === 'text')
      .map(b => b.text || '')
      .join('');
    if (content) groups.push({ kind: 'text', block: { type: 'text', text: content } });
  };
  if (first < 0) {
    pushText(0, blocks.length);
    return groups;
  }
  pushText(0, first);
  groups.push({ kind: 'thinking', items: thinkingItems(blocks.slice(first, last + 1)) });
  pushText(last + 1, blocks.length);
  return groups;
}

/**
 * 思考阶段的时间轴节点：相邻的思考/正文碎片合并成一个节点（一个点），只有工具调用才开新节点。
 * 有些模型会把思考拆到 reasoning 与 content 两个通道交替输出（"我先"/"服务。"各来一段），
 * 这里按通道分别拼接后放在同一个节点里展示，保持"文本 → 工具 → 文本"的节奏。
 */
function thinkingItems(blocks: NonNullable<AiChatMessage['blocks']>) {
  const items: Array<any> = [];
  let reasoning = '';
  let content = '';
  const flush = () => {
    let r = reasoning.trim();
    let c = content.trim();
    // 只有标点没有文字的"思考"片段没有意义，并进正文末尾（通常是句尾标点）
    if (r && !/[\p{L}\p{N}]/u.test(r)) {
      c = c + r;
      r = '';
    }
    if (r || c) {
      items.push({ type: 'reasoning', text: r || c, note: r ? c : '' });
    }
    reasoning = '';
    content = '';
  };
  for (const b of blocks) {
    if (b.type === 'tool') {
      flush();
      items.push({ type: 'tool', tool: b.tool });
    } else if (b.type === 'reasoning') {
      reasoning += b.text || '';
    } else {
      content += b.text || '';
    }
  }
  flush();
  return items;
}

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
};
const META: Record<string, { icon: string }> = {
  get_current_time: { icon: 'clock' },
  web_search: { icon: 'search' },
  list_services: { icon: 'list' },
  get_service: { icon: 'info' },
  start_service: { icon: 'play' },
  stop_service: { icon: 'stop' },
  restart_service: { icon: 'refresh' },
  execute_command: { icon: 'terminal' },
  run_script: { icon: 'code' },
  list_files: { icon: 'folder' },
  read_file: { icon: 'file' },
  search_text: { icon: 'search' },
  ask_user: { icon: 'ask' },
};
function toolIconSvg(name: string) {
  return ICONS[META[name]?.icon ?? 'ask'] ?? ICONS.ask;
}
function toolStatusClass(status?: string) {
  if (status === 'success' || status === 'finished') return 'ok';
  if (status === 'error' || status === 'failed') return 'err';
  return 'run';
}
function fileIconSvg(name: string) {
  const ext = name && name.includes('.') ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : '';
  if (['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp', 'svg'].includes(ext)) {
    return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8.5" cy="8.5" r="1.5"/><path d="m21 15-5-5L5 21"/></svg>';
  }
  return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/><path d="M16 13H8M16 17H8M10 9H8"/></svg>';
}

watch(
  () => props.messages.map(m => `${m.content?.length || 0}:${m.blocks?.length || 0}`).join(','),
  () => {
    nextTick(() => {
      const el = scrollEl.value;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }
);
function scrollToBottom() {
  nextTick(() => {
    const el = scrollEl.value;
    if (el) el.scrollTop = el.scrollHeight;
  });
}
defineExpose({ scrollToBottom });
</script>

<style scoped lang="scss">
.chat-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  position: relative;
}
.main-head {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 18px;
  gap: 12px;
}
.head-left {
  display: flex;
  align-items: center;
  gap: 8px;
}
.brand {
  display: flex;
  align-items: center;
  gap: 9px;
}
.brand-ico {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #3d7bff 0%, #8b5cf6 100%);
  color: #fff;
  font-size: 15px;
  box-shadow: 0 4px 12px -3px rgba(61, 123, 255, 0.6);
}
.brand-title {
  font-size: 16px;
  font-weight: 600;
}
.icon-btn {
  width: 30px;
  height: 30px;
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
}
.icon-btn svg {
  width: 18px;
  height: 18px;
}
.model-dropdown {
  display: inline-flex;
  min-width: 0;
}
/* 输入框内的模型胶囊：无边框、跟随文字色，像 abyss 的 ModelPicker 一样"长在"输入框上 */
.model-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 260px;
  height: 30px;
  padding: 0 8px 0 6px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: var(--el-text-color-secondary);
  font-size: 12.5px;
  cursor: pointer;
  transition:
    background 0.15s,
    color 0.15s;
}
.model-pill:hover {
  background: var(--el-fill-color);
  color: var(--el-text-color-primary);
}
.model-pill svg {
  width: 14px;
  height: 14px;
  flex: none;
}
.mp-ico {
  color: var(--el-color-primary);
}
.mp-caret {
  width: 12px !important;
  height: 12px !important;
  color: var(--el-text-color-placeholder);
}
.mp-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.reason-pill {
  max-width: 170px;
}
.reason-pill .mp-text {
  font-size: 12px;
}
:global(.model-popper) {
  min-width: 240px;
  max-width: 320px;
}
:global(.model-popper .el-dropdown-menu__item.is-active) {
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  font-weight: 600;
}
:global(.mm-group) {
  padding: 6px 12px 2px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--el-text-color-placeholder);
}
:global(.mm-empty) {
  padding: 10px 14px;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  max-width: 260px;
  line-height: 1.6;
}

.messages-wrap {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  /* 与 .composer 的左右内边距一致：正文区域和输入框左右边缘对齐、等宽 */
  padding: 0 18px;
}
.messages {
  width: 100%;
  max-width: 880px;
  margin: 0 auto;
  padding: 18px 0 12px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  gap: 18px;
  min-height: 100%;
}
.welcome {
  margin: auto;
  text-align: center;
  max-width: 560px;
  padding: 40px 0;
  display: flex;
  flex-direction: column;
  align-items: center;
}
.welcome-row {
  display: flex;
  align-items: center;
  gap: 12px;
}
.welcome-icon {
  filter: drop-shadow(0 8px 22px rgba(61, 123, 255, 0.35));
}
.welcome-title {
  margin: 0;
  font-size: 24px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.welcome-sub {
  margin: 8px 0 0;
  font-size: 13.5px;
  line-height: 1.8;
  color: var(--el-text-color-secondary);
}
.welcome-suggest {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 8px;
  margin-top: 22px;
}
.suggest-chip {
  border: 1px solid var(--el-border-color-lighter);
  background: var(--el-bg-color);
  color: var(--el-text-color-regular);
  border-radius: 18px;
  padding: 7px 14px;
  font-size: 12.5px;
  cursor: pointer;
  box-shadow: var(--el-box-shadow-lighter);
  transition: all 0.16s;
}
.suggest-chip:hover {
  border-color: var(--el-color-primary-light-5);
  color: var(--el-color-primary);
  transform: translateY(-1px);
}

.msg-row {
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.msg-row.user {
  align-items: flex-end;
}
.bubble {
  padding: 10px 14px;
  border-radius: 16px;
  line-height: 1.72;
  word-break: break-word;
  font-size: 14px;
}
.bubble.user {
  background: linear-gradient(135deg, #3d7bff, #8b5cf6);
  color: #fff;
  border-top-right-radius: 5px;
  white-space: pre-wrap;
  box-shadow: 0 4px 14px -4px rgba(61, 123, 255, 0.55);
}
.bubble.assistant {
  background: var(--el-fill-color-lighter);
  border: 1px solid var(--el-border-color-lighter);
  border-top-left-radius: 5px;
}
.msg-text-block {
  padding: 2px 0;
}
.msg-empty {
  font-size: 13px;
  color: var(--el-text-color-placeholder);
}
.stream-cursor {
  display: inline-block;
  width: 2px;
  height: 15px;
  background: var(--el-color-primary);
  vertical-align: -2px;
  margin-left: 1px;
  animation: blink 1s infinite;
}
.typing {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 20px;
}
.typing span {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--el-text-color-placeholder);
  animation: blink 1.2s infinite;
}
.typing span:nth-child(2) {
  animation-delay: 0.2s;
}
.typing span:nth-child(3) {
  animation-delay: 0.4s;
}
@keyframes blink {
  0%,
  100% {
    opacity: 0.2;
  }
  50% {
    opacity: 1;
  }
}

.think-box {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  background: var(--el-fill-color-lighter);
  overflow: clip;
}
.think-head {
  position: sticky;
  top: 0;
  z-index: 12;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 13px;
  font-size: 12.5px;
  color: var(--el-text-color-regular);
  cursor: pointer;
  user-select: none;
  background: var(--el-fill-color-lighter);
}
.think-head:hover {
  background: var(--el-fill-color);
}
.think-head-left {
  display: flex;
  align-items: center;
  gap: 7px;
  font-weight: 500;
}
.think-ico {
  display: flex;
  color: var(--el-color-warning);
}
.think-ico svg {
  width: 14px;
  height: 14px;
}
.think-time {
  color: var(--el-text-color-placeholder);
  font-weight: 400;
  font-size: 11.5px;
}
.think-chevron {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  transition: transform 0.2s;
}
.think-chevron.open {
  transform: rotate(180deg);
}
.thinking-loading {
  width: 11px;
  height: 11px;
  border-radius: 50%;
  border: 2px solid var(--el-color-warning-light-7);
  border-top-color: var(--el-color-warning);
  animation: tool-spin 0.8s linear infinite;
}
.think-body {
  padding: 10px 15px 12px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.tl {
  position: relative;
  padding-left: 26px;
}
.tl::before {
  content: '';
  position: absolute;
  left: 9px;
  top: 13px;
  bottom: 13px;
  width: 1.5px;
  background: var(--el-border-color-lighter);
  border-radius: 1px;
}
.tl-item {
  position: relative;
  padding: 0 0 14px;
}
.tl-item:last-child {
  padding-bottom: 0;
}
.tl-node {
  position: absolute;
  left: -21.5px;
  top: 7px;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: var(--el-color-primary);
  border: 2px solid var(--el-fill-color-lighter);
}
.tl-node-text {
  background: var(--el-text-color-placeholder);
}
.tl-node-tool {
  position: absolute;
  left: -28px;
  /* 边框盒 22px，与首行 22px 行高等高、顶部对齐 → 图标中心 = 标题中心 */
  top: 0;
  box-sizing: border-box;
  width: 22px;
  height: 22px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 50%;
  color: var(--el-text-color-regular);
}
.tl-node-tool :deep(svg) {
  width: 11px;
  height: 11px;
}
.tl-node-tool.ok {
  color: var(--el-color-success);
  border-color: var(--el-color-success-light-5);
}
.tl-node-tool.err {
  color: var(--el-color-danger);
  border-color: var(--el-color-danger-light-5);
}
.tl-node-tool.run {
  color: var(--el-color-primary);
  border-color: var(--el-color-primary-light-5);
}
.tl-content {
  min-width: 0;
}
.tl-item-tool :deep(.tool-head) {
  padding-left: 0;
}
:deep(.tl-reasoning) {
  color: var(--el-text-color-regular);
  font-size: 13px;
}
/* 思考阶段夹带的正文碎片：紧跟在思考文字后面，作为同一节点的第二段 */
:deep(.tl-note) {
  color: var(--el-text-color-primary);
  font-size: 13px;
  margin-top: 4px;
}

.msg-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  min-height: 24px;
  opacity: 0.9;
}
.msg-row:hover .msg-actions {
  opacity: 1;
}
/* 用户消息的动作行整体靠右（跟在气泡下方），助手消息靠左：都由 .msg-row 的对齐决定 */
.msg-row.user .msg-actions {
  justify-content: flex-end;
}
.meta-btn {
  padding: 3px;
  width: 24px;
  height: 24px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  color: var(--el-text-color-placeholder);
  cursor: pointer;
  border-radius: 5px;
}
.meta-btn:hover {
  background: var(--el-fill-color);
  color: var(--el-text-color-primary);
}
.meta-btn.active {
  color: var(--el-color-primary);
}
.meta-btn svg {
  width: 14px;
  height: 14px;
}
.meta-stat {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--el-text-color-placeholder);
  margin-left: 4px;
}
.meta-stat svg {
  width: 12px;
  height: 12px;
}
.meta-time {
  font-size: 11.5px;
  color: var(--el-text-color-placeholder);
  margin-left: 4px;
  white-space: nowrap;
}

.compaction-bar {
  display: flex;
  align-items: center;
  gap: 7px;
  justify-content: center;
  font-size: 11.5px;
  color: var(--el-text-color-placeholder);
}
.compaction-bar svg {
  width: 12px;
  height: 12px;
}
.cb-line {
  flex: 1;
  height: 1px;
  background: var(--el-border-color-lighter);
}

.msg-files {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  justify-content: flex-end;
}
.msg-file.image img {
  max-width: 220px;
  max-height: 220px;
  border-radius: 12px;
  border: 1px solid var(--el-border-color-lighter);
  object-fit: cover;
}
.msg-file.doc {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
  padding: 6px 10px;
  max-width: 240px;
}
.mf-ico {
  display: flex;
  color: var(--el-text-color-regular);
}
.mf-ico :deep(svg) {
  width: 16px;
  height: 16px;
}
.mf-name {
  font-size: 12px;
  color: var(--el-text-color-regular);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.composer {
  flex: 0 0 auto;
  padding: 8px 18px 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}
.composer-box {
  width: 100%;
  max-width: 880px;
  /* 边框盒计入 880px，与正文区域（.messages）等宽对齐 */
  box-sizing: border-box;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 20px;
  padding: 10px 12px 8px;
  box-shadow: 0 8px 28px -12px rgba(20, 30, 60, 0.22);
  transition:
    border-color 0.18s,
    box-shadow 0.18s;
}
.composer-box:focus-within {
  border-color: var(--el-color-primary-light-5);
}
.composer-box.drag-over {
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 3px var(--el-color-primary-light-9);
}
.composer-box textarea {
  width: 100%;
  resize: none;
  border: none;
  outline: none;
  background: transparent;
  color: var(--el-text-color-primary);
  font: inherit;
  font-size: 14px;
  line-height: 1.6;
  max-height: 180px;
  padding: 2px 4px;
}
.composer-box textarea::placeholder {
  color: var(--el-text-color-placeholder);
}
.composer-tools {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-top: 6px;
}
.composer-left {
  display: flex;
  align-items: center;
  gap: 4px;
}
.composer-actions {
  display: flex;
  align-items: center;
  gap: 7px;
}
.composer-btn {
  width: 30px;
  height: 30px;
  border: none;
  background: transparent;
  color: var(--el-text-color-placeholder);
  cursor: pointer;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.composer-btn:hover {
  background: var(--el-fill-color);
  color: var(--el-text-color-primary);
}
.composer-btn svg {
  width: 16px;
  height: 16px;
}
.send {
  width: 36px;
  height: 36px;
  padding: 0;
  border-radius: 50%;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  color: #fff;
  cursor: pointer;
  background: linear-gradient(135deg, #3d7bff 0%, #8b5cf6 100%);
  box-shadow: 0 4px 12px -2px rgba(61, 123, 255, 0.5);
  transition:
    transform 0.16s,
    filter 0.16s;
}
.send:hover {
  transform: translateY(-1px);
  filter: brightness(1.06);
}
.send:disabled {
  opacity: 0.45;
  cursor: not-allowed;
  transform: none;
}
.send svg {
  width: 17px;
  height: 17px;
}
.stop {
  width: 36px;
  height: 36px;
  padding: 0;
  border-radius: 50%;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: var(--el-text-color-primary);
  color: var(--el-bg-color);
  cursor: pointer;
}
.stop-square {
  width: 11px;
  height: 11px;
  border-radius: 2.5px;
  background: currentColor;
}
.composer-disclaimer {
  font-size: 10.5px;
  color: var(--el-text-color-placeholder);
  text-align: center;
}
.composer-attachments {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 4px 4px 8px;
}
.att-chip {
  position: relative;
  display: flex;
  align-items: center;
  gap: 6px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
  padding: 4px 8px;
  max-width: 220px;
}
.att-chip.image {
  padding: 0;
  border: none;
  background: transparent;
}
.att-chip.image img {
  width: 56px;
  height: 56px;
  object-fit: cover;
  border-radius: 10px;
  border: 1px solid var(--el-border-color-lighter);
}
.att-ico {
  display: flex;
  color: var(--el-text-color-regular);
}
.att-ico :deep(svg) {
  width: 16px;
  height: 16px;
}
.att-name {
  font-size: 12px;
  color: var(--el-text-color-regular);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.att-del {
  position: absolute;
  top: -6px;
  right: -6px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  border: 1px solid var(--el-border-color-lighter);
  background: var(--el-bg-color);
  color: var(--el-text-color-regular);
  font-size: 12px;
  line-height: 1;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
}
.att-del:hover {
  color: var(--el-color-danger);
  border-color: var(--el-color-danger);
}
</style>

<template>
  <div class="acm">
    <!-- 顶部标题栏（Tab 页里是页面最顶上的栏，要自己让出刘海/状态栏；插件列表页由宿主提供标题栏，不让） -->
    <header class="acm-head" :class="{ 'acm-head--safe': topSafe }">
      <button class="icon-btn" type="button" aria-label="会话列表" @click="sessionsOpen = true">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M4 6h16M4 12h16M4 18h10" />
        </svg>
      </button>
      <div class="acm-head__title">
        <span class="acm-head__logo">✦</span>
        <span class="acm-head__text">
          <b>AI 助手</b>
          <small>{{ headSubtitle }}</small>
        </span>
      </div>
      <div class="acm-head__right">
        <button class="icon-btn" type="button" aria-label="新会话" @click="newSession">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 5v14M5 12h14" />
          </svg>
        </button>
        <button class="icon-btn" type="button" aria-label="AI 设置" @click="openSettings">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
            <circle cx="12" cy="12" r="3" />
            <path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" />
          </svg>
        </button>
      </div>
    </header>

    <!-- 消息列表 -->
    <main ref="scrollEl" class="acm-body">
      <div v-if="!hasUser" class="welcome">
        <div class="welcome__logo">
          <svg viewBox="0 0 34 34" width="60" height="60" aria-hidden="true">
            <defs>
              <linearGradient id="acm-grad" x1="0%" y1="0%" x2="100%" y2="100%">
                <stop offset="0%" stop-color="#3d7bff" />
                <stop offset="100%" stop-color="#8b5cf6" />
              </linearGradient>
            </defs>
            <rect x="1" y="1" width="32" height="32" rx="9" fill="url(#acm-grad)" />
            <path fill="#fff" d="M17 6.6c.68 5.06 2.34 6.72 7.4 7.4-5.06.68-6.72 2.34-7.4 7.4-.68-5.06-2.34-6.72-7.4-7.4 5.06-.68 6.72-2.34 7.4-7.4z" />
            <circle cx="25.3" cy="25.3" r="1.9" fill="#fff" opacity="0.95" />
            <circle cx="8.9" cy="25.6" r="1.3" fill="#fff" opacity="0.75" />
          </svg>
        </div>
        <h3 class="welcome__title">你好，我是 Jarboot AI 助手</h3>
        <p class="welcome__sub">我可以帮你管理服务、查询信息、联网搜索。</p>
        <div class="welcome__suggest">
          <button v-for="s in suggestions" :key="s" class="suggest" type="button" @click="useSuggestion(s)">{{ s }}</button>
        </div>
        <p class="welcome__note">AI 生成内容仅供参考，涉及服务启停等操作请自行确认。</p>
      </div>

      <div v-if="messages.length" class="acm-list">
        <!-- v-memo：流式回答时每个 token 只重渲染正在回答的那一条，历史消息（deps 不变）直接复用缓存 vnode；
             deps 带 m / idx 是为了防止「撤回」或「上下文压缩插入」后索引位移导致缓存 vnode 里的闭包过期 -->
        <template v-for="(m, idx) in messages" :key="idx" v-memo="[m, idx, m._v, m._thinkOpen, m._streaming]">
          <!-- 上下文压缩提示条 -->
          <div v-if="m._type === 'compaction'" class="compaction">
            <span class="compaction__line" />
            <span>已压缩 {{ m.dropped }} 条历史消息</span>
            <span class="compaction__line" />
          </div>

          <!-- 用户消息 -->
          <div v-else-if="m.role === 'user'" class="msg msg--user">
            <div class="bubble-user">{{ m.content }}</div>
            <div v-if="m.files && m.files.length" class="msg__files msg__files--user">
              <template v-for="f in m.files" :key="f.id">
                <div v-if="f.kind === 'image'" class="file-thumb"><img :src="fileUrl(f.id)" alt="" loading="lazy" /></div>
                <div v-else class="file-chip"><span>{{ f.name }}</span></div>
              </template>
            </div>
            <div class="msg__actions">
              <button class="link-btn" type="button" @click="retract(idx)">撤回</button>
              <button class="link-btn" type="button" @click="copyText(m.content)">复制</button>
              <span v-if="fmtMsgTime(m.timestamp)" class="msg__time">{{ fmtMsgTime(m.timestamp) }}</span>
            </div>
          </div>

          <!-- 助手消息 -->
          <div v-else-if="m.role === 'assistant'" class="msg msg--assistant">
            <template v-for="(g, gi) in renderGroups(m)" :key="gi">
              <!-- 思考过程（含工具调用）时间轴 -->
              <div v-if="g.kind === 'thinking'" class="think-box">
                <button class="think-head" type="button" @click="toggleThink(m)">
                  <span class="think-head__ico">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                      <path d="M9 18h6M10 21h4" />
                      <path d="M12 3a6 6 0 0 0-4 10.5c.6.6 1 1.4 1 2.5h6c0-1.1.4-1.9 1-2.5A6 6 0 0 0 12 3z" />
                    </svg>
                  </span>
                  <span class="think-head__title">{{ isStreamingMsg(m) ? '思考中' : '思考过程' }}</span>
                  <span v-if="isStreamingMsg(m)" class="dots dots--sm"><i /><i /><i /></span>
                  <span v-else-if="thinkMeta(g.items, m)" class="think-head__meta">{{ thinkMeta(g.items, m) }}</span>
                  <svg class="think-head__caret" :class="{ open: thinkOpen(m) }" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">
                    <path d="M6 9l6 6 6-6" />
                  </svg>
                </button>
                <div v-if="thinkOpen(m)" class="think-body">
                  <div v-for="(it, ii) in g.items" :key="ii" class="tl-item">
                    <template v-if="it.type === 'tool'">
                      <ToolCallCard :tool="it.tool" />
                    </template>
                    <template v-else>
                      <div class="tl-reason">
                        <MarkdownView :content="it.text || ''" />
                        <MarkdownView v-if="it.note" :content="it.note" class="tl-reason__note" />
                      </div>
                    </template>
                  </div>
                </div>
              </div>

              <!-- 正文段落 -->
              <div v-else class="seg-card">
                <MarkdownView :content="g.text" />
                <span v-if="isStreamingMsg(m) && g.last" class="cursor" />
              </div>
            </template>

            <div v-if="isStreamingMsg(m) && !(m.blocks && m.blocks.length)" class="seg-card typing-bubble">
              <span class="dots"><i /><i /><i /></span>
            </div>

            <div v-if="!isStreamingMsg(m) && (m.content || m.reasoning || (m.tools && m.tools.length))" class="msg__foot">
              <span v-if="fmtDuration(m.durationMs)">用时 {{ fmtDuration(m.durationMs) }}</span>
              <span v-if="m.usage && m.usage.totalTokens">· {{ m.usage.totalTokens }} tokens</span>
              <button class="link-btn" type="button" @click="copyText(m.content)">复制</button>
            </div>
          </div>
        </template>
      </div>
      <div class="acm-body__pad" />
    </main>

    <!-- 输入区 -->
    <footer class="acm-composer">
      <div v-if="pendingFiles.length" class="attach-strip">
        <div v-for="f in pendingFiles" :key="f.id" class="attach-item">
          <img v-if="f.kind === 'image' && f.preview" :src="f.preview" alt="" />
          <span v-else class="attach-item__doc">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
              <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
              <path d="M14 2v6h6" />
            </svg>
            <em>{{ f.name }}</em>
          </span>
          <button class="attach-item__x" type="button" aria-label="移除附件" @click="removeAttachment(f.id)">×</button>
        </div>
        <span v-if="uploading" class="attach-strip__loading">上传中…</span>
      </div>
      <div class="acm-inputbox">
        <button class="acm-attach" type="button" aria-label="添加附件" :disabled="uploading" @click="fileInput?.click()">
          <svg v-if="!uploading" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M21.4 11.1l-9.2 9.2a5 5 0 0 1-7.1-7.1l9.2-9.2a3.3 3.3 0 0 1 4.7 4.7l-9.2 9.2a1.7 1.7 0 0 1-2.4-2.4l8.5-8.5" />
          </svg>
          <span v-else class="mini-spin" />
        </button>
        <div class="acm-field">
          <textarea
            ref="inputEl"
            v-model="draft"
            rows="1"
            enterkeyhint="send"
            :placeholder="streaming ? '回答中，输入新问题可打断并发送…' : '输入消息…'"
            @keydown="onKeydown"
            @paste="onPaste"
          />
        </div>
        <button
          class="acm-send"
          :class="{ 'is-stop': showStop }"
          type="button"
          :disabled="!showStop && !draft.trim()"
          :aria-label="showStop ? '停止' : '发送'"
          @click="showStop ? stop() : send()">
          <span v-if="showStop" class="stop-square" />
          <svg v-else viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 19V5M5 12l7-7 7 7" />
          </svg>
        </button>
      </div>
      <input ref="fileInput" class="acm-file" type="file" multiple accept="image/*,.txt,.log,.json,.md,.csv,.pdf,.zip,.yaml,.yml,.xml,.js,.ts,.java,.properties" @change="onPickFiles" />
    </footer>

    <!-- 会话记录抽屉（lazy-render=false：列表在页面加载时就渲染好，点开只是显示，首次打开不用现挂载） -->
    <Popup v-model:show="sessionsOpen" :lazy-render="false" :duration="0.2" position="left" class="acm-drawer-pop" :style="{ width: '82%', height: '100%' }" safe-area-inset-top safe-area-inset-bottom>
      <div class="drawer">
        <div class="drawer__head">
          <span class="acm-head__logo">✦</span>
          <div>
            <b>Jarboot AI</b>
            <small>会话记录</small>
          </div>
          <button class="drawer__manage" type="button" @click="toggleManage">{{ manageMode ? '完成' : '管理' }}</button>
        </div>
        <button v-if="!manageMode" class="drawer__new" type="button" @click="newSession">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M12 5v14M5 12h14" /></svg>
          新建会话
        </button>
        <div v-else class="drawer__selbar">
          <button class="drawer__selbtn" type="button" @click="toggleSelectAll">{{ allSelected ? '取消全选' : '全选' }}</button>
          <span>已选 {{ selected.length }} 个</span>
        </div>
        <div class="drawer__list">
          <div v-if="!sessions.length" class="drawer__empty">暂无历史会话，开始你的第一次提问吧</div>
          <div
            v-for="s in sessions"
            :key="s.id"
            class="sess"
            :class="{ active: !manageMode && s.id === currentSessionId, picked: manageMode && selected.includes(s.id), 'sess--main': isMainSession(s) }"
            role="button"
            tabindex="0"
            @click="manageMode ? toggleSelect(s.id) : onSelectSession(s.id)">
            <span v-if="manageMode && !isMainSession(s)" class="sess__check" :class="{ on: selected.includes(s.id) }">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12l5 5L20 7" /></svg>
            </span>
            <div class="sess__main">
              <span class="sess__title">
                {{ s.title || '新会话' }}
                <em v-if="isMainSession(s)" class="sess__pin">置顶</em>
              </span>
              <span class="sess__meta">{{ fmtSessionTime(s.updatedAt) }} · {{ s.messageCount }} 条消息</span>
            </div>
            <button v-if="!manageMode && !isMainSession(s)" class="sess__del" type="button" aria-label="删除会话" @click.stop="onDeleteSession(s.id)">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
                <path d="M3 6h18M8 6V4h8v2M19 6l-1 14H6L5 6M10 11v6M14 11v6" />
              </svg>
            </button>
          </div>
        </div>
        <div v-if="!manageMode" class="drawer__foot">共 {{ sessions.length }} 个会话</div>
        <div v-else class="drawer__foot drawer__foot--manage">
          <button class="drawer__del" type="button" :disabled="!selected.length" @click="deleteSelected">删除{{ selected.length ? `（${selected.length}）` : '' }}</button>
        </div>
      </div>
    </Popup>

    <!-- AI 设置：与 PC 版同一套字段（当前模型 / 推理等级 / 服务商 / 模型列表 / 工具列表 / 脚本设置） -->
    <SettingsSheet v-model:show="settingsOpen" :config="config" @saved="onSettingsSaved" />
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onActivated, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { Popup, showConfirmDialog, showToast } from 'vant';
import MarkdownView from './MarkdownView.vue';
import SettingsSheet from './SettingsSheet.vue';
import ToolCallCard from './ToolCallCard.vue';
import {
  createSession,
  currentModelSetting,
  deleteSession,
  deleteSessions,
  fileUrl,
  getConfig,
  getSession,
  listSessions,
  streamChat,
  truncateSession,
  uploadFile,
  type AiAttachment,
  type AiChatMessage,
  type AiModelConfig,
  type AiReasoningLevel,
  type AiSessionMeta,
} from './api';

defineOptions({ name: 'AiChatMobile' });

/** 固定的「主对话」会话 id（服务端保留：置顶、不可删除；每次进入页面默认选中） */
const MAIN_SESSION_ID = 'main';

const sdk = window.JarbootMobile;
const route = sdk.router.useRoute();
const router = sdk.router.useRouter();

const config = ref<AiModelConfig | null>(null);
const sessions = ref<AiSessionMeta[]>([]);
const currentSessionId = ref<string | null>(null);
const messages = ref<AiChatMessage[]>([]);
const streaming = ref(false);
const pendingFiles = ref<AiAttachment[]>([]);
const uploading = ref(false);
const draft = ref('');

const sessionsOpen = ref(false);
const settingsOpen = ref(false);
/** 会话抽屉已做过一次布局预热（首次显示时的一次性样式/布局初始化放到空闲时间做掉，点开只剩切换显示） */
let drawerWarmed = false;
/** 会话记录抽屉的多选模式 */
const manageMode = ref(false);
const selected = ref<string[]>([]);

const scrollEl = ref<HTMLElement>();
const inputEl = ref<HTMLTextAreaElement>();
const fileInput = ref<HTMLInputElement>();
let abort: AbortController | null = null;
/** 正在进行的这一轮对话（用于「回答中又发新消息」时先等它收尾） */
let running: Promise<void> | null = null;

const suggestions = ['现在几点了？', '帮我看看有哪些服务', '搜索一下 Spring Boot 的最新文档'];

/* ------------------------------ 计算属性 ------------------------------ */

const hasUser = computed(() => messages.value.some(m => m.role === 'user'));

/** 当前模型配置的推理等级档位（未启用推理等级时为空；随消息发给服务端） */
const reasoningLevels = computed<AiReasoningLevel[]>(() => {
  const s = currentModelSetting(config.value);
  return s?.reasoningEnabled ? s.reasoningLevels || [] : [];
});
const currentLevel = computed(() => {
  const levels = reasoningLevels.value;
  if (!levels.length) return '';
  const cur = config.value?.currentReasoningLevel;
  return cur && levels.some(l => l.level === cur) ? cur : levels[0].level;
});
/** 顶栏副标题显示的模型名：配置了显示名就只显示显示名，不带模型 ID */
const modelText = computed(() => {
  const cfg = config.value;
  if (!cfg || !cfg.currentModel || !(cfg.providers || []).find(p => p.key === cfg.currentProvider)) return '选择模型';
  return currentModelSetting(cfg)?.name || cfg.currentModel;
});
/** Tab 页（/assistant）没有宿主标题栏 → 顶栏自己处理安全区；插件列表页宿主已有标题栏 → 不处理 */
const topSafe = computed(() => !isPluginPage());
const currentSessionTitle = computed(() => {
  if (!currentSessionId.value) return '新会话';
  if (isMainId(currentSessionId.value)) return '主对话';
  return sessions.value.find(s => s.id === currentSessionId.value)?.title || '对话中';
});
/** 可被选中/删除的会话（主对话除外） */
const selectableSessions = computed(() => sessions.value.filter(s => !isMainSession(s)));
const allSelected = computed(() => selectableSessions.value.length > 0 && selected.value.length === selectableSessions.value.length);
/** 顶栏副标题：会话标题 · 当前模型（纯文本，不是胶囊） */
const headSubtitle = computed(() => {
  const title = currentSessionId.value ? currentSessionTitle.value : '';
  return title ? `${title} · ${modelText.value}` : modelText.value;
});
/** 回答进行中且输入框为空 → 显示停止；回答中输入了新内容 → 显示发送 */
const showStop = computed(() => streaming.value && !draft.value.trim());

/* ------------------------------ 配置 / 会话加载 ------------------------------ */

async function loadConfig() {
  try {
    config.value = await getConfig();
  } catch {
    config.value = null;
  }
}
async function loadSessions() {
  try {
    sessions.value = (await listSessions()) || [];
    // 已不存在的会话从多选集合里剔除
    selected.value = selected.value.filter(id => sessions.value.some(s => s.id === id));
  } catch {
    sessions.value = [];
  }
}
function isMainId(id: string | null | undefined) {
  return !!id && id === MAIN_SESSION_ID;
}
function isMainSession(s: AiSessionMeta) {
  return isMainId(s.id) || !!s.main;
}
/**
 * 进入页面：落在「主对话」。插件列表页链接里显式带了 ?session=xx 时打开指定会话；否则打开主对话。
 */
async function restoreFromRoute() {
  const sid = isPluginPage() && route.query.session ? String(route.query.session) : '';
  if (sid && (await openSession(sid, true))) {
    return;
  }
  await openMainSession();
}
function isPluginPage() {
  return String(route.name ?? '') === 'PluginPage';
}
/** 打开主对话（服务端在列表接口里保证它存在） */
async function openMainSession() {
  if (isMainId(currentSessionId.value) && messages.value.length) return;
  if (!(await openSession(MAIN_SESSION_ID, true))) {
    // 极端情况下（接口失败）：留空，发送时仍会落到主对话
    currentSessionId.value = null;
    messages.value = [];
  }
}
/** 每次进入页面（挂载 / keep-alive 重新激活 / 从别的路由回来）都回到主对话 */
async function enterPage() {
  if (streaming.value) return;
  await Promise.all([loadConfig(), loadSessions()]);
  await restoreFromRoute();
  warmDrawer();
}
function warmDrawer() {
  if (drawerWarmed) return;
  // Vant Popup 的根是 Fragment（遮罩 + 弹层），模板 ref 的 $el 只是锚点，按弹层自身的 class 找元素
  const el = document.querySelector<HTMLElement>('.acm-drawer-pop');
  if (!(el instanceof HTMLElement) || el.style.display !== 'none') return;
  drawerWarmed = true;
  const run = () => {
    el.style.visibility = 'hidden';
    el.style.transition = 'none';
    el.style.display = 'block';
    el.getBoundingClientRect();
    el.style.display = 'none';
    el.style.visibility = '';
    el.style.transition = '';
  };
  // 首帧画完后立刻做（双 rAF），不等 requestIdleCallback（后台/节流下可能很久不触发）
  requestAnimationFrame(() => requestAnimationFrame(run));
}
onMounted(async () => {
  await enterPage();
});
onActivated(() => {
  enterPage();
});
watch(
  () => route.query.session,
  async v => {
    if (!isPluginPage()) return;
    const sid = v ? String(v) : null;
    if (streaming.value) return;
    if (sid !== currentSessionId.value) {
      if (sid) await restoreFromRoute();
      else await openMainSession();
    }
  },
);
function syncRoute(sid: string | null) {
  // 只有插件列表页把会话 id 记进地址栏（刷新后可恢复）；底部 Tab 页每次进入都回主对话，不记
  if (!isPluginPage()) return;
  const q = { ...route.query };
  if (sid) q.session = sid;
  else delete q.session;
  try {
    router.replace({ query: q }).catch(() => {});
  } catch {
    /* ignore */
  }
}
async function openSession(id: string, silent = false) {
  if (streaming.value) {
    if (!silent) showToast('回答中，请先停止当前回答');
    return false;
  }
  try {
    const s = await getSession(id);
    currentSessionId.value = id;
    messages.value = (s?.messages || []).map(m => ({ ...m, _thinkMs: m.thinkMs || 0 }));
    syncRoute(id);
    scrollToBottom(true);
    return true;
  } catch {
    if (!silent) showToast('加载会话失败');
    return false;
  }
}
async function onSelectSession(id: string) {
  if (id === currentSessionId.value) {
    sessionsOpen.value = false;
    return;
  }
  if (await openSession(id)) sessionsOpen.value = false;
}
function toggleManage() {
  manageMode.value = !manageMode.value;
  selected.value = [];
}
function toggleSelect(id: string) {
  if (isMainId(id)) return;
  selected.value = selected.value.includes(id) ? selected.value.filter(x => x !== id) : [...selected.value, id];
}
function toggleSelectAll() {
  selected.value = allSelected.value ? [] : selectableSessions.value.map(s => s.id);
}
async function deleteSelected() {
  const ids = selected.value.filter(id => !isMainId(id));
  if (!ids.length) return;
  try {
    await showConfirmDialog({
      title: '删除会话',
      message: `确定删除选中的 ${ids.length} 个会话？删除后无法恢复。`,
      confirmButtonText: '删除',
      confirmButtonColor: '#ee0a24',
      cancelButtonText: '取消',
    });
  } catch {
    return; // 取消
  }
  try {
    const n = await deleteSessions(ids);
    if (ids.includes(currentSessionId.value || '')) {
      currentSessionId.value = null;
      messages.value = [];
    }
    selected.value = [];
    await loadSessions();
    if (!currentSessionId.value) await openMainSession();
    showToast(`已删除 ${typeof n === 'number' ? n : ids.length} 个会话`);
  } catch {
    /* 请求层已提示 */
  }
}
function newSession() {
  if (streaming.value) {
    showToast('回答中，请先停止当前回答');
    return;
  }
  currentSessionId.value = null;
  messages.value = [];
  sessionsOpen.value = false;
  syncRoute(null);
}
async function onDeleteSession(id: string) {
  if (isMainId(id)) {
    showToast('主对话不可删除');
    return;
  }
  try {
    await showConfirmDialog({
      title: '删除会话',
      message: '确定删除该会话？删除后无法恢复。',
      confirmButtonText: '删除',
      confirmButtonColor: '#ee0a24',
      cancelButtonText: '取消',
    });
  } catch {
    return; // 取消
  }
  try {
    await deleteSession(id);
    if (currentSessionId.value === id) {
      await openMainSession();
    }
    await loadSessions();
    showToast('已删除');
  } catch {
    /* 请求层已提示 */
  }
}

/* ------------------------------ AI 设置（与 PC 版同一套字段：当前模型 / 推理等级 / 服务商 / 模型列表 / 工具列表 / 脚本设置） ------------------------------ */

function openSettings() {
  settingsOpen.value = true;
}

/** 设置弹层保存成功后同步配置（当前模型 / 推理等级在下一次发送时生效） */
function onSettingsSaved(cfg: AiModelConfig) {
  config.value = cfg;
}

/* ------------------------------ 附件 ------------------------------ */

async function addFiles(files: FileList | File[]) {
  const list = Array.from(files);
  if (!list.length) return;
  uploading.value = true;
  try {
    for (const f of list) {
      if (f.size > 20 * 1024 * 1024) {
        showToast('文件超过 20MB：' + f.name);
        continue;
      }
      try {
        const meta = await uploadFile(f);
        pendingFiles.value.push({
          ...meta,
          preview: f.type.startsWith('image/') ? URL.createObjectURL(f) : undefined,
        });
      } catch (e: any) {
        showToast('上传失败：' + (e?.msg || e?.message || f.name));
      }
    }
  } finally {
    uploading.value = false;
  }
}

function onPickFiles(e: Event) {
  const input = e.target as HTMLInputElement;
  if (input.files && input.files.length) addFiles(input.files);
  input.value = '';
}

function onPaste(e: ClipboardEvent) {
  const files = e.clipboardData?.files;
  if (files && files.length) {
    e.preventDefault();
    addFiles(files);
  }
}

function removeAttachment(id: string) {
  const i = pendingFiles.value.findIndex(f => f.id === id);
  if (i >= 0) {
    const f = pendingFiles.value[i];
    if (f.preview) URL.revokeObjectURL(f.preview);
    pendingFiles.value.splice(i, 1);
  }
}

/* ------------------------------ 发送 / 流式接收 ------------------------------ */

function scrollToBottom(force = false) {
  if (!force && scrollPending) return;
  scrollPending = true;
  requestAnimationFrame(() => {
    scrollPending = false;
    const el = scrollEl.value;
    if (el) el.scrollTop = el.scrollHeight;
  });
}
let scrollPending = false;

function appendBlock(m: AiChatMessage, type: string, text: string) {
  if (!m.blocks) m.blocks = [];
  const last = m.blocks[m.blocks.length - 1];
  if (last && last.type === type) last.text = (last.text || '') + text;
  else m.blocks.push({ type, text });
}

async function send() {
  const text = draft.value.trim();
  if (!text) return;
  draft.value = '';
  nextTick(autoGrow);
  if (streaming.value && running) {
    // 回答进行中又发了新消息：先停止当前回答，等它收尾（会话落盘）后再发，避免同一会话并发写
    abort?.abort();
    try {
      await running;
    } catch {
      /* ignore */
    }
  }
  const task = runSend(text);
  running = task;
  try {
    await task;
  } finally {
    if (running === task) running = null;
  }
}

function useSuggestion(s: string) {
  draft.value = s;
  send();
}

async function runSend(text: string) {
  if (!config.value?.currentModel) {
    showToast('请先在「AI 设置」里选择模型');
    openSettings();
    return;
  }
  let sid = currentSessionId.value;
  if (!sid) {
    try {
      const s = await createSession();
      currentSessionId.value = s.id;
      sid = s.id;
      syncRoute(s.id);
    } catch {
      return;
    }
  }
  const attachments = pendingFiles.value.map(f => ({ id: f.id, name: f.name, mime: f.mime, size: f.size, kind: f.kind }));
  messages.value.push({ role: 'user', content: text, timestamp: Date.now(), files: attachments });
  pendingFiles.value = [];
  const assistant = reactive<AiChatMessage>({
    role: 'assistant',
    content: '',
    reasoning: '',
    tools: [],
    blocks: [],
    timestamp: Date.now(),
    _streaming: true,
    _start: Date.now(),
    _thinkStart: 0,
    _thinkMs: 0,
  });
  messages.value.push(assistant);
  streaming.value = true;
  abort = new AbortController();
  scrollToBottom(true);
  try {
    await streamChat(
      {
        sessionId: sid,
        message: text,
        reasoningLevel: currentLevel.value || '',
        attachments,
      },
      evt => handleEvent(evt, assistant),
      abort.signal,
    );
  } catch (e: any) {
    if (e?.name !== 'AbortError') {
      if (!assistant.content) {
        assistant.content = '获取回复失败：' + (e?.message || '网络异常');
        appendBlock(assistant, 'text', assistant.content);
      }
      showToast(e?.message || '请求失败');
    }
  } finally {
    assistant._streaming = false;
    assistant._v = (assistant._v || 0) + 1;
    // 耗时以服务端 message_end 事件为准；中断/失败时退回本地计时
    if (!assistant.durationMs) assistant.durationMs = Date.now() - (assistant._start || Date.now());
    if (!assistant.timestamp) assistant.timestamp = Date.now();
    streaming.value = false;
    abort = null;
    loadSessions();
    scrollToBottom(true);
  }
}

function handleEvent(evt: any, m: AiChatMessage) {
  switch (evt.type) {
    case 'session':
      if (evt.data?.id) currentSessionId.value = evt.data.id;
      break;
    case 'text_delta': {
      const t = evt.data || evt.message || '';
      m.content += t;
      appendBlock(m, 'text', t);
      break;
    }
    case 'reasoning_delta': {
      const t = evt.data || evt.message || '';
      m.reasoning = (m.reasoning || '') + t;
      appendBlock(m, 'reasoning', t);
      if (!m._thinkStart) m._thinkStart = Date.now();
      break;
    }
    case 'tool_call':
      if (evt.data) {
        m.tools = m.tools || [];
        m.tools.push(evt.data);
        m.blocks = m.blocks || [];
        m.blocks.push({ type: 'tool', tool: evt.data });
      }
      break;
    case 'tool_result': {
      const tc = (m.tools || []).find(x => x.id === evt.data?.id);
      if (tc) {
        tc.status = evt.data.status;
        tc.result = evt.data.result;
      }
      break;
    }
    case 'compaction': {
      const idx = messages.value.indexOf(m);
      if (idx >= 0) {
        messages.value.splice(idx, 0, { _type: 'compaction', dropped: evt.data?.dropped || 0, summary: evt.data?.summary || '' } as AiChatMessage);
      }
      break;
    }
    case 'usage':
      m.usage = evt.data;
      break;
    case 'error': {
      const msg = evt.message || '请求出错';
      if (!m.content) {
        m.content = msg;
        appendBlock(m, 'text', msg);
      }
      showToast(msg);
      break;
    }
    case 'message_end':
      if (evt.data && typeof evt.data === 'object') {
        if (evt.data.durationMs) m.durationMs = evt.data.durationMs;
        if (evt.data.thinkMs) m._thinkMs = evt.data.thinkMs;
        if (evt.data.timestamp) m.timestamp = evt.data.timestamp;
      } else {
        m._thinkMs = m._thinkStart ? Date.now() - m._thinkStart : 0;
      }
      break;
    default:
      break;
  }
  // 每个事件把版本号 +1：配合 v-memo 只重渲染这一条消息
  m._v = (m._v || 0) + 1;
  scrollToBottom();
}

function stop() {
  abort?.abort();
}

async function retract(idx: number) {
  if (streaming.value) return;
  const m = messages.value[idx];
  if (!m || m.role !== 'user') return;
  let backendIndex = 0;
  for (let i = 0; i < idx; i++) if (!messages.value[i]._type) backendIndex++;
  try {
    if (currentSessionId.value) await truncateSession(currentSessionId.value, backendIndex);
  } catch {
    /* 撤回失败也保留本地视图一致，不阻塞 */
  }
  messages.value = messages.value.slice(0, idx);
  await loadSessions();
}

/* ------------------------------ 渲染工具 ------------------------------ */

function isStreamingMsg(m: AiChatMessage) {
  return !!m._streaming;
}

function toggleThink(m: AiChatMessage) {
  const cur = m._thinkOpen === undefined ? !!m._streaming : m._thinkOpen;
  m._thinkOpen = !cur;
}
function thinkOpen(m: AiChatMessage) {
  return m._thinkOpen === undefined ? !!m._streaming : !!m._thinkOpen;
}

function thinkMeta(items: any[], m: AiChatMessage) {
  const toolCount = items.filter(i => i.type === 'tool').length;
  const secs = Math.max(1, Math.round((m.thinkMs || m._thinkMs || 0) / 1000));
  if (toolCount && secs > 1) return `${toolCount} 次工具调用 · 已思考 ${secs} 秒`;
  if (toolCount) return `${toolCount} 次工具调用`;
  if (secs > 1) return `已思考 ${secs} 秒`;
  return '';
}

function ensureBlocks(m: AiChatMessage): NonNullable<AiChatMessage['blocks']> {
  if (m.blocks && m.blocks.length) return m.blocks;
  // 历史消息没有分块信息：按 思考 → 工具 → 正文 的顺序还原
  const blocks: NonNullable<AiChatMessage['blocks']> = [];
  if (m.reasoning) blocks.push({ type: 'reasoning', text: m.reasoning });
  (m.tools || []).forEach(tc => blocks.push({ type: 'tool', tool: tc }));
  if (m.content) blocks.push({ type: 'text', text: m.content });
  return blocks;
}

/** 思考阶段的时间轴节点：相邻的思考/正文碎片合并成一个节点，只有工具调用才开新节点 */
function thinkingItems(blocks: NonNullable<AiChatMessage['blocks']>) {
  const items: Array<any> = [];
  let reasoning = '';
  let content = '';
  const flush = () => {
    let r = reasoning.trim();
    let c = content.trim();
    // 只有标点没有文字的"思考"片段没有意义，并进正文末尾
    if (r && !/[\p{L}\p{N}]/u.test(r)) {
      c = c + r;
      r = '';
    }
    if (r || c) items.push({ type: 'reasoning', text: r || c, note: r ? c : '' });
    reasoning = '';
    content = '';
  };
  for (const b of blocks) {
    if (b.type === 'tool') {
      flush();
      items.push({ type: 'tool', tool: b.tool });
    } else if (b.type === 'reasoning') {
      reasoning += b.text || '';
    } else if (b.type === 'text') {
      content += b.text || '';
    }
  }
  flush();
  return items;
}

type RenderGroup = { kind: 'text'; text: string; last?: boolean } | { kind: 'thinking'; items: any[]; last?: boolean };

/** 渲染分组：thinking 时间轴 + 正文段落；最后一个分组带 last=true（流式光标只挂在它末尾） */
function renderGroups(m: AiChatMessage): RenderGroup[] {
  const groups = buildGroups(m);
  if (groups.length) groups[groups.length - 1].last = true;
  return groups;
}

function buildGroups(m: AiChatMessage): RenderGroup[] {
  const blocks = ensureBlocks(m);
  if (m._streaming && m.blocks && m.blocks.length) m.blocks = blocks;
  let first = -1;
  let last = -1;
  blocks.forEach((b, i) => {
    if (b.type === 'reasoning' || b.type === 'tool') {
      if (first < 0) first = i;
      last = i;
    }
  });
  const groups: RenderGroup[] = [];
  const pushText = (start: number, end: number) => {
    const content = blocks
      .slice(start, end)
      .filter(b => b.type === 'text')
      .map(b => b.text || '')
      .join('');
    if (content) groups.push({ kind: 'text', text: content });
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

/* ------------------------------ 杂项 ------------------------------ */

function fmtDuration(ms?: number) {
  if (!ms || ms <= 0) return '';
  const total = Math.max(1, Math.round(ms / 1000));
  if (total < 60) return total + ' 秒';
  return Math.floor(total / 60) + ' 分 ' + (total % 60) + ' 秒';
}
function fmtMsgTime(ts?: number) {
  if (!ts) return '';
  const d = new Date(ts);
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
}
function fmtSessionTime(ts?: number) {
  if (!ts) return '';
  const d = new Date(ts);
  const now = new Date();
  const sameDay = d.getFullYear() === now.getFullYear() && d.getMonth() === now.getMonth() && d.getDate() === now.getDate();
  if (sameDay) return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  if (d.getFullYear() === now.getFullYear()) return `${d.getMonth() + 1}月${d.getDate()}日`;
  return `${d.getFullYear()}/${d.getMonth() + 1}/${d.getDate()}`;
}

function copyText(text?: string) {
  if (!text) return;
  if (!navigator.clipboard?.writeText) {
    showToast('当前环境不支持复制');
    return;
  }
  navigator.clipboard.writeText(text).then(
    () => showToast('已复制'),
    () => showToast('复制失败'),
  );
}

/** 输入框自适应高度：空内容 1 行（36px，含 padding），内容多时最多长到 4 行（108px） */
const TA_MIN_H = 36;
const TA_MAX_H = 108;
function autoGrow() {
  const el = inputEl.value;
  if (!el) return;
  el.style.height = 'auto';
  const h = Math.max(TA_MIN_H, Math.min(TA_MAX_H, el.scrollHeight));
  el.style.height = h + 'px';
  el.style.overflowY = h >= TA_MAX_H ? 'auto' : 'hidden';
}
watch(draft, () => nextTick(autoGrow));

function onKeydown(e: KeyboardEvent) {
  // 桌面浏览器/外接键盘：Enter 发送，Shift+Enter 换行；触屏输入法回车保持换行
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault();
    if (!showStop.value) send();
  }
}

onBeforeUnmount(() => {
  abort?.abort();
  pendingFiles.value.forEach(f => f.preview && URL.revokeObjectURL(f.preview));
});
</script>

<style scoped>
.acm {
  /* 浅色为默认值；宿主在 html.dark 下切换 --jb-* 变量即为深色主题 */
  --acm-accent: var(--jb-brand, #3d7bff);
  --acm-accent-2: var(--jb-brand-2, #8b5cf6);
  --acm-gradient: var(--jb-gradient, linear-gradient(135deg, #3d7bff, #6a5cf6));
  --acm-card: var(--jb-card-bg, #ffffff);
  --acm-text: var(--jb-text, #1b2430);
  --acm-text-2: var(--jb-text-2, #5f6b7a);
  --acm-text-3: var(--jb-text-3, #8a93a3);
  --acm-border: var(--jb-line, #dfe4ec);
  --acm-fill: var(--jb-fill, #f2f4f7);
  touch-action: manipulation;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  overflow: hidden;
  /* 页面本身透明，跟随宿主背景；只有输入框有白色底 */
  background: transparent;
  color: var(--acm-text);
  font-family: -apple-system, BlinkMacSystemFont, 'Helvetica Neue', 'PingFang SC', 'Microsoft YaHei', sans-serif;
}

/* ---------- 顶栏 ---------- */
.acm-head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 52px;
  padding: 0 8px;
  background: var(--acm-card);
  border-bottom: 1px solid var(--acm-border);
}
.acm-head--safe {
  padding-top: env(safe-area-inset-top);
}
.icon-btn {
  width: 40px;
  height: 40px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  color: var(--acm-text);
  border-radius: 12px;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.icon-btn:active {
  background: var(--acm-fill);
}
.icon-btn svg {
  width: 22px;
  height: 22px;
}
.acm-head__title {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
}
.acm-head__logo {
  width: 30px;
  height: 30px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 9px;
  background: linear-gradient(135deg, #3d7bff, #8b5cf6);
  color: #fff;
  font-size: 17px;
  line-height: 1;
}
.acm-head__text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.25;
}
.acm-head__text b {
  font-size: 15.5px;
  font-weight: 600;
}
.acm-head__text small {
  font-size: 11px;
  color: var(--acm-text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}
.acm-head__right {
  display: flex;
  align-items: center;
  flex-shrink: 0;
}

/* ---------- 消息区 ---------- */
.acm-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
  overscroll-behavior: contain;
}
.acm-body__pad {
  height: 10px;
}
.welcome {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 44px 24px 20px;
  text-align: center;
}
.welcome__logo {
  line-height: 0;
  filter: drop-shadow(0 8px 18px rgba(61, 123, 255, 0.28));
}
.welcome__title {
  margin: 16px 0 6px;
  font-size: 19px;
  font-weight: 650;
  color: var(--acm-text);
}
.welcome__sub {
  margin: 0;
  font-size: 13.5px;
  color: var(--acm-text-2);
  line-height: 1.6;
}
.welcome__suggest {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 9px;
  margin-top: 22px;
}
.welcome__note {
  margin: 26px 0 0;
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--acm-text-3);
}
.suggest {
  padding: 8px 14px;
  border-radius: 18px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  color: var(--acm-text-2);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.suggest:active {
  background: var(--acm-fill);
  color: var(--acm-accent);
}
.acm-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 12px 12px 4px;
}
.compaction {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11.5px;
  color: var(--acm-text-3);
  white-space: nowrap;
}
.compaction__line {
  flex: 1;
  height: 1px;
  background: var(--acm-border);
}
.msg {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.msg--user {
  align-items: flex-end;
  gap: 6px;
}
.bubble-user {
  max-width: 86%;
  padding: 10px 14px;
  border-radius: 16px 16px 4px 16px;
  background: linear-gradient(135deg, #3d7bff, #6a5cf6);
  color: #fff;
  font-size: 15px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
  box-shadow: 0 3px 10px rgba(61, 123, 255, 0.22);
}
.msg__files {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.msg__files--user {
  justify-content: flex-end;
  max-width: 86%;
}
.file-thumb {
  width: 76px;
  height: 76px;
  border-radius: 12px;
  overflow: hidden;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
}
.file-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.file-chip {
  max-width: 180px;
  padding: 5px 10px;
  border-radius: 9px;
  background: var(--acm-fill);
  color: var(--acm-text-2);
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.msg__actions {
  display: flex;
  align-items: center;
  gap: 10px;
  padding-right: 2px;
  font-size: 11.5px;
  color: var(--acm-text-3);
}
.link-btn {
  border: none;
  background: transparent;
  padding: 2px 0;
  color: var(--acm-text-3);
  font-size: 11.5px;
  font-family: inherit;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.link-btn:active {
  color: var(--acm-accent);
}
.msg__time {
  font-size: 11px;
}
.msg--assistant {
  gap: 8px;
  align-items: stretch;
}
.seg-card {
  align-self: flex-start;
  max-width: 100%;
  min-width: 0;
  padding: 10px 13px;
  border-radius: 4px 16px 16px 16px;
  background: var(--acm-card);
  border: 1px solid var(--acm-border);
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.04);
}
.msg--assistant > .seg-card {
  max-width: 94%;
}
.typing-bubble {
  padding: 13px 16px;
}
.msg__foot {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-left: 4px;
  font-size: 11.5px;
  color: var(--acm-text-3);
}
.msg__foot .link-btn {
  margin-left: 2px;
  color: var(--acm-accent);
}

/* 思考过程：与 PC 一致，是正文上方的一个通栏块，撑满消息列 */
.think-box {
  align-self: stretch;
  width: 100%;
  max-width: 100%;
  min-width: 0;
  box-sizing: border-box;
  border-radius: 12px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  overflow: hidden;
}
.think-head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 11px;
  border: none;
  background: transparent;
  color: var(--acm-text-2);
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
  width: 100%;
  text-align: left;
  -webkit-tap-highlight-color: transparent;
}
.think-head__ico {
  width: 17px;
  height: 17px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #8b5cf6;
  flex-shrink: 0;
}
.think-head__ico svg {
  width: 16px;
  height: 16px;
}
.think-head__title {
  font-weight: 500;
  color: var(--acm-text-2);
  flex-shrink: 0;
}
.think-head__meta {
  color: var(--acm-text-3);
  font-size: 11.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.think-head__caret {
  width: 14px;
  height: 14px;
  margin-left: auto;
  flex-shrink: 0;
  color: var(--acm-text-3);
  transition: transform 0.2s;
}
.think-head__caret.open {
  transform: rotate(180deg);
}
.think-body {
  padding: 2px 11px 10px 12px;
  border-top: 1px solid var(--acm-border);
}
.tl-item {
  position: relative;
  padding: 8px 0 0 13px;
  border-left: 1.5px solid var(--acm-border);
}
.tl-item::before {
  content: '';
  position: absolute;
  left: -4px;
  top: 14px;
  width: 6.5px;
  height: 6.5px;
  border-radius: 50%;
  background: var(--acm-border);
}
.tl-reason {
  font-size: 12.5px;
  line-height: 1.65;
  color: var(--acm-text-3);
}
.tl-reason :deep(.md-body) {
  font-size: 12.5px;
  line-height: 1.65;
}
.tl-reason__note {
  margin-top: 4px;
  color: var(--acm-text-2);
}

/* 动画：省略号 / 光标 */
.dots {
  display: inline-flex;
  gap: 4px;
  align-items: center;
}
.dots i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--acm-accent);
  opacity: 0.35;
  animation: acm-blink 1.2s infinite ease-in-out;
}
.dots i:nth-child(2) {
  animation-delay: 0.2s;
}
.dots i:nth-child(3) {
  animation-delay: 0.4s;
}
.dots--sm {
  gap: 3px;
}
.dots--sm i {
  width: 4px;
  height: 4px;
}
@keyframes acm-blink {
  0%,
  80%,
  100% {
    opacity: 0.25;
    transform: scale(0.85);
  }
  40% {
    opacity: 1;
    transform: scale(1);
  }
}
.cursor {
  display: inline-block;
  width: 7px;
  height: 15px;
  margin-left: 2px;
  vertical-align: -2px;
  border-radius: 2px;
  background: var(--acm-accent);
  animation: acm-cursor 1s steps(2) infinite;
}
@keyframes acm-cursor {
  50% {
    opacity: 0;
  }
}

/* ---------- 输入区 ---------- */
/* 贴在插件区域底部：没有任何外层面板/背景，只有一个圆角输入框 */
.acm-composer {
  flex-shrink: 0;
  background: transparent;
  /* 宿主已为底栏 + 安全区预留了空间，这里不再叠加 env()，否则真机上输入框会离底栏很远 */
  padding: 6px 12px 8px;
}
.attach-strip {
  display: flex;
  align-items: center;
  gap: 8px;
  overflow-x: auto;
  padding: 0 2px 8px;
  scrollbar-width: none;
}
.attach-strip::-webkit-scrollbar {
  display: none;
}
.attach-item {
  position: relative;
  flex-shrink: 0;
  width: 56px;
  height: 56px;
  border-radius: 11px;
  border: 1px solid var(--acm-border);
  background: var(--acm-fill);
}
.attach-item img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  border-radius: 10px;
  display: block;
}
.attach-item__doc {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  width: 100%;
  height: 100%;
  color: var(--acm-text-2);
}
.attach-item__doc svg {
  width: 20px;
  height: 20px;
}
.attach-item__doc em {
  font-style: normal;
  font-size: 9px;
  max-width: 46px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.attach-item__x {
  position: absolute;
  top: -6px;
  right: -6px;
  width: 19px;
  height: 19px;
  border-radius: 50%;
  border: 1.5px solid var(--acm-card);
  background: #ee0a24;
  color: #fff;
  font-size: 13px;
  line-height: 1;
  padding: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}
.attach-strip__loading {
  font-size: 12px;
  color: var(--acm-text-3);
  flex-shrink: 0;
}
.acm-inputbox {
  display: flex;
  align-items: flex-end;
  gap: 4px;
  padding: 5px 5px 5px 4px;
  border-radius: 22px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  box-shadow: 0 2px 10px rgba(27, 36, 48, 0.06);
}
.acm-attach {
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: none;
  background: transparent;
  color: var(--acm-text-2);
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.acm-attach:disabled {
  opacity: 0.6;
}
.acm-attach svg {
  width: 19px;
  height: 19px;
}
.mini-spin {
  width: 15px;
  height: 15px;
  border-radius: 50%;
  border: 2px solid var(--acm-border);
  border-top-color: var(--acm-accent);
  animation: acm-rotate 0.8s linear infinite;
}
@keyframes acm-rotate {
  to {
    transform: rotate(360deg);
  }
}
.acm-field {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: flex-end;
  background: transparent;
  border-radius: 16px;
  padding: 0 2px;
  min-height: 36px;
  box-sizing: border-box;
}
.acm-field textarea {
  flex: 1;
  min-width: 0;
  width: 100%;
  border: none;
  outline: none;
  resize: none;
  background: var(--acm-card);
  color: var(--acm-text);
  -webkit-text-fill-color: var(--acm-text);
  caret-color: var(--acm-accent);
  opacity: 1;
  font-family: inherit;
  /* 16px 防止 iOS 聚焦时自动放大页面 */
  font-size: 16px;
  /* 固定行高 + border-box：scrollHeight 含 padding，autoGrow 用它设高度才不会每行多长 16px */
  line-height: 24px;
  box-sizing: border-box;
  height: 36px;
  padding: 6px;
  margin: 0;
  /* 最多 4 行：24 × 4 + 上下 padding 12 */
  max-height: 108px;
  overflow-y: auto;
  -webkit-appearance: none;
  appearance: none;
}
.acm-field textarea::placeholder {
  color: var(--acm-text-3);
  -webkit-text-fill-color: var(--acm-text-3);
  opacity: 1;
}
.acm-send {
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: none;
  background: var(--acm-gradient);
  color: #fff;
  cursor: pointer;
  box-shadow: 0 3px 8px rgba(61, 123, 255, 0.3);
  -webkit-tap-highlight-color: transparent;
  transition: opacity 0.15s, transform 0.1s;
}
.acm-send:active:not(:disabled) {
  transform: scale(0.94);
}
.acm-send:disabled {
  opacity: 0.4;
  box-shadow: none;
  cursor: default;
}
.acm-send svg {
  width: 19px;
  height: 19px;
}
.acm-send.is-stop {
  background: var(--acm-text);
  box-shadow: none;
}
.stop-square {
  width: 11px;
  height: 11px;
  border-radius: 2.5px;
  background: var(--acm-card);
}
.acm-file {
  display: none;
}

/* ---------- 抽屉（会话记录） ---------- */
.acm-drawer-pop {
  background: var(--van-background-2, #fff) !important;
}
.drawer {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--van-background-2, #fff);
  color: var(--van-text-color, #323233);
}
.drawer__head {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px 16px 12px;
}
.drawer__head b {
  display: block;
  font-size: 16.5px;
  line-height: 1.3;
}
.drawer__head small {
  font-size: 12px;
  color: var(--van-text-color-3, #969799);
}
.drawer__head > div {
  flex: 1;
  min-width: 0;
}
.drawer__manage {
  flex-shrink: 0;
  height: 30px;
  padding: 0 12px;
  border-radius: 15px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  color: var(--acm-accent);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
}
.drawer__selbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 2px 14px 10px;
  padding: 0 4px;
  font-size: 12.5px;
  color: var(--acm-text-2);
  flex-shrink: 0;
}
.drawer__selbtn {
  height: 30px;
  padding: 0 12px;
  border-radius: 15px;
  border: none;
  background: var(--acm-fill);
  color: var(--acm-text);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
}
.drawer__new {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin: 2px 14px 10px;
  height: 42px;
  border-radius: 12px;
  border: none;
  background: linear-gradient(135deg, #3d7bff, #6a5cf6);
  color: #fff;
  font-size: 14.5px;
  font-weight: 550;
  font-family: inherit;
  cursor: pointer;
  flex-shrink: 0;
  box-shadow: 0 4px 12px rgba(61, 123, 255, 0.25);
  -webkit-tap-highlight-color: transparent;
}
.drawer__new svg {
  width: 17px;
  height: 17px;
}
.drawer__list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0 10px 8px;
}
.drawer__empty {
  padding: 36px 18px;
  text-align: center;
  font-size: 13px;
  color: var(--van-text-color-3, #969799);
  line-height: 1.6;
}
.sess--main .sess__title {
  font-weight: 600;
}
.sess__pin {
  display: inline-block;
  margin-left: 6px;
  padding: 0 6px;
  border-radius: 8px;
  background: var(--acm-fill);
  color: var(--acm-text-2);
  font-size: 10.5px;
  font-style: normal;
  font-weight: 500;
  line-height: 16px;
  vertical-align: 1px;
}
.sess__check {
  flex-shrink: 0;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  border: 1.5px solid var(--acm-border);
  background: var(--acm-card);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: #fff;
}
.sess__check svg {
  width: 13px;
  height: 13px;
  opacity: 0;
}
.sess__check.on {
  border-color: var(--acm-accent);
  background: var(--acm-accent);
}
.sess__check.on svg {
  opacity: 1;
}
.sess.picked {
  background: rgba(61, 123, 255, 0.08);
}
.sess {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 8px 10px 12px;
  border-radius: 12px;
  cursor: pointer;
  margin-bottom: 3px;
  -webkit-tap-highlight-color: transparent;
}
.sess:active {
  background: var(--van-active-color, #f2f3f5);
}
.sess.active {
  background: rgba(61, 123, 255, 0.1);
}
.sess__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.sess__title {
  font-size: 14px;
  font-weight: 500;
  color: var(--van-text-color, #323233);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sess.active .sess__title {
  color: #3d7bff;
}
.sess__meta {
  font-size: 11.5px;
  color: var(--van-text-color-3, #969799);
}
.sess__del {
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  color: var(--van-text-color-3, #969799);
  border-radius: 8px;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.sess__del:active {
  color: #ee0a24;
  background: rgba(238, 10, 36, 0.08);
}
.sess__del svg {
  width: 16px;
  height: 16px;
}
.drawer__foot {
  flex-shrink: 0;
  padding: 10px 16px;
  font-size: 11.5px;
  color: var(--van-text-color-3, #969799);
  border-top: 1px solid var(--van-border-color, #ebedf0);
}
.drawer__foot--manage {
  padding: 10px 14px;
}
.drawer__del {
  width: 100%;
  height: 42px;
  border-radius: 12px;
  border: none;
  background: #ee0a24;
  color: #fff;
  font-size: 14.5px;
  font-weight: 550;
  font-family: inherit;
  cursor: pointer;
}
.drawer__del:disabled {
  opacity: 0.45;
  cursor: default;
}

</style>

<template>
  <div class="ai-chat-page">
    <chat-sidebar
      :sessions="sessions"
      :current-id="currentSessionId"
      :collapsed="sidebarCollapsed"
      @create="newSession"
      @select="openSession"
      @delete="onDeleteSession"
      @settings="settingsOpen = true"
      @toggle="sidebarCollapsed = true" />
    <chat-main
      ref="mainRef"
      :messages="messages"
      :streaming="streaming"
      :config="config"
      :pending-files="pendingFiles"
      :sidebar-hidden="sidebarCollapsed"
      @send="send"
      @stop="stop"
      @open-settings="settingsOpen = true"
      @pick-model="pickModel"
      @pick-reasoning="pickReasoning"
      @retract="retract"
      @feedback="feedback"
      @add-files="addFiles"
      @remove-attachment="removeAttachment"
      @toggle-sidebar="sidebarCollapsed = false"
      @create="newSession" />
    <chat-settings v-model="settingsOpen" :config="config" :tools="tools" @save="onSaveConfig" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue';
import { ElMessage, ElMessageBox, useRoute, useRouter } from '@/sdk';
import ChatSidebar from './components/chat-sidebar.vue';
import ChatMain from './components/chat-main.vue';
import ChatSettings from './components/chat-settings.vue';
import {
  createSession,
  deleteSession,
  getSession,
  listSessions,
  listTools,
  saveConfig,
  streamChat,
  truncateSession,
  uploadFile,
  getConfig,
  type AiAttachment,
  type AiChatMessage,
  type AiModelConfig,
  type AiSessionMeta,
  type AiToolInfo,
} from '@/api/ai-chat';

const route = useRoute();
const router = useRouter();
/** 本页面的路由名：页面被 keep-alive 缓存期间（已切到别的菜单）路由会变化，那些变化与本页无关 */
const ownRoute = String(route.name ?? '');

const config = ref<AiModelConfig | null>(null);
const tools = ref<AiToolInfo[]>([]);
const sessions = ref<AiSessionMeta[]>([]);
const currentSessionId = ref<string | null>(null);
const messages = ref<AiChatMessage[]>([]);
const streaming = ref(false);
const pendingFiles = ref<AiAttachment[]>([]);
const sidebarCollapsed = ref(false);
const settingsOpen = ref(false);
const mainRef = ref<InstanceType<typeof ChatMain>>();
let abort: AbortController | null = null;

onMounted(async () => {
  await Promise.all([loadConfig(), loadTools()]);
  await loadSessions();
  // 地址栏是会话的唯一来源：没有 ?session= 就是空白新会话，绝不自动进入历史会话
  await restoreFromRoute();
});

/**
 * 按地址栏恢复当前会话。
 * - 有 ?session=id：加载该会话；加载失败（不存在/无权限）则清掉 query，回到空白状态
 * - 没有 query：空白新会话，不碰任何历史记录
 */
async function restoreFromRoute() {
  const id = route.query.session ? String(route.query.session) : '';
  if (!id) {
    currentSessionId.value = null;
    messages.value = [];
    return;
  }
  if (!(await openSession(id, true))) {
    // 地址栏里的会话不存在/不可读：清掉 query 回到空白状态，避免每次刷新都报错
    currentSessionId.value = null;
    messages.value = [];
    syncRoute(null);
  }
}

// 组件被 keep-alive 缓存，地址栏在组件存活期间被外部改动（前进/后退、手动改 URL）时同步到界面
watch(
  () => route.query.session,
  async q => {
    // 容器被缓存期间路由已切到别的页面，忽略；回来时路由名恢复再同步
    if (String(route.name ?? '') !== ownRoute) return;
    const id = q ? String(q) : null;
    if (id === currentSessionId.value) return;
    if (streaming.value) return;
    if (id) {
      await restoreFromRoute();
    } else {
      currentSessionId.value = null;
      messages.value = [];
    }
  }
);

function syncRoute(id: string | null) {
  const query: Record<string, any> = { ...route.query };
  if (id) query.session = id;
  else delete query.session;
  try {
    router.replace({ query }).catch(() => {});
  } catch {
    /* ignore */
  }
}

async function loadConfig() {
  try {
    config.value = await getConfig();
  } catch {
    config.value = null;
  }
}
async function loadTools() {
  try {
    tools.value = (await listTools()) || [];
  } catch {
    tools.value = [];
  }
}
async function loadSessions() {
  try {
    sessions.value = (await listSessions()) || [];
  } catch {
    sessions.value = [];
  }
}

async function openSession(id: string, silent = false) {
  if (streaming.value) return false;
  try {
    const session = await getSession(id);
    currentSessionId.value = id;
    messages.value = (session?.messages || []).map(m => ({ ...m, _thinkMs: m.thinkMs || 0 }));
    syncRoute(id);
    return true;
  } catch (e: any) {
    if (!silent) ElMessage.error(e?.message || '加载会话失败');
    return false;
  }
}

function newSession() {
  if (streaming.value) return;
  // 新会话只是清空当前视图：不立刻创建后端会话，也不带 session 参数
  currentSessionId.value = null;
  messages.value = [];
  syncRoute(null);
}

/** 删除会话（与 api 的 deleteSession 同名会递归调用自身，这里改名） */
async function onDeleteSession(id: string) {
  try {
    await ElMessageBox.confirm('确定删除该会话？', '提示', { type: 'warning' });
  } catch {
    return;
  }
  try {
    await deleteSession(id);
    if (currentSessionId.value === id) {
      currentSessionId.value = null;
      messages.value = [];
      syncRoute(null);
    }
    await loadSessions();
  } catch (e: any) {
    ElMessage.error(e?.message || '删除失败');
  }
}

async function pickModel(provider: string, model: string) {
  if (!config.value) return;
  config.value.currentProvider = provider;
  config.value.currentModel = model;
  try {
    await onSaveConfig(config.value);
    config.value = await getConfig();
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败');
  }
}

/** 切换推理等级档位：保存到配置，下一次回答生效 */
async function pickReasoning(level: string) {
  if (!config.value) return;
  config.value.currentReasoningLevel = level;
  try {
    await onSaveConfig(config.value);
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败');
  }
}

/** 保存模型配置（与 api 的 saveConfig 同名会递归调用自身，这里改名） */
async function onSaveConfig(cfg: AiModelConfig) {
  try {
    await saveConfig(cfg);
    config.value = await getConfig();
    ElMessage.success('配置已保存');
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败');
  }
}

async function addFiles(files: FileList | File[]) {
  for (const f of Array.from(files)) {
    if (f.size > 20 * 1024 * 1024) {
      ElMessage.error('文件超过 20MB：' + f.name);
      continue;
    }
    try {
      const meta = await uploadFile(f);
      pendingFiles.value.push({ ...meta, preview: f.type.startsWith('image/') ? URL.createObjectURL(f) : undefined });
    } catch (e: any) {
      ElMessage.error('上传失败：' + (e?.message || ''));
    }
  }
}

function removeAttachment(id: string) {
  const i = pendingFiles.value.findIndex(f => f.id === id);
  if (i >= 0) pendingFiles.value.splice(i, 1);
}

function appendBlock(m: AiChatMessage, type: string, text: string) {
  if (!m.blocks) m.blocks = [];
  const last = m.blocks[m.blocks.length - 1];
  if (last && last.type === type) last.text = (last.text || '') + text;
  else m.blocks.push({ type, text });
}

/** 正在进行的这一轮对话（用于"对话中又发新消息"时先等它收尾） */
let running: Promise<void> | null = null;

async function send(text: string) {
  if (streaming.value && running) {
    // 对话进行中又发了新消息：先停止当前回答，等它收尾（会话落盘）后再发，避免同一会话并发写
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
    if (running === task) {
      running = null;
    }
  }
}

async function runSend(text: string) {
  if (!config.value?.currentModel) {
    ElMessage.warning('请先在「AI 设置」里选择模型');
    settingsOpen.value = true;
    return;
  }
  if (!currentSessionId.value) {
    try {
      const s = await createSession();
      currentSessionId.value = s.id;
      syncRoute(s.id);
    } catch (e: any) {
      ElMessage.error(e?.message || '新建会话失败');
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
  } as any);
  messages.value.push(assistant);
  streaming.value = true;
  abort = new AbortController();
  mainRef.value?.scrollToBottom();
  try {
    await streamChat(
      { sessionId: currentSessionId.value, message: text, reasoningLevel: config.value?.currentReasoningLevel || '', attachments },
      evt => handleEvent(evt, assistant),
      abort.signal
    );
  } catch (e: any) {
    if (e?.name !== 'AbortError') {
      assistant.content = assistant.content || '获取回复失败：' + (e?.message || '');
      ElMessage.error(e?.message || '请求失败');
    }
  } finally {
    (assistant as any)._streaming = false;
    // 耗时以服务端 message_end 事件为准；中断/失败时退回本地计时
    if (!assistant.durationMs) {
      assistant.durationMs = Date.now() - ((assistant as any)._start || Date.now());
    }
    if (!assistant.timestamp) assistant.timestamp = Date.now();
    streaming.value = false;
    abort = null;
    loadSessions();
    mainRef.value?.scrollToBottom();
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
      m.reasoning += t;
      appendBlock(m, 'reasoning', t);
      if (!(m as any)._thinkStart) (m as any)._thinkStart = Date.now();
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
        messages.value.splice(idx, 0, { _type: 'compaction', dropped: evt.data?.dropped || 0, summary: evt.data?.summary || '' } as any);
      }
      break;
    }
    case 'usage':
      m.usage = evt.data;
      break;
    case 'error':
      m.content = m.content || evt.message;
      if (evt.message) ElMessage.error(evt.message);
      break;
    case 'message_end':
      // 服务端统计：总耗时、思考耗时、完成时间（历史回放时也持久化在消息里）
      if (evt.data && typeof evt.data === 'object') {
        if (evt.data.durationMs) m.durationMs = evt.data.durationMs;
        if (evt.data.thinkMs) (m as any)._thinkMs = evt.data.thinkMs;
        if (evt.data.timestamp) m.timestamp = evt.data.timestamp;
      } else {
        (m as any)._thinkMs = (m as any)._thinkStart ? Date.now() - (m as any)._thinkStart : 0;
      }
      break;
    default:
      break;
  }
  mainRef.value?.scrollToBottom();
}

function stop() {
  abort?.abort();
}

async function retract(idx: number) {
  if (streaming.value) return;
  const m = messages.value[idx];
  if (!m || m.role !== 'user') return;
  let backendIndex = 0;
  for (let i = 0; i < idx; i++) if (!(messages.value[i] as any)._type) backendIndex++;
  try {
    if (currentSessionId.value) await truncateSession(currentSessionId.value, backendIndex);
  } catch {
    /* ignore */
  }
  messages.value = messages.value.slice(0, idx);
  await loadSessions();
}

function feedback(idx: number, rating: 'like' | 'dislike') {
  const m = messages.value[idx];
  if (!m) return;
  m.feedback = m.feedback === rating ? null : rating;
}
</script>

<style scoped lang="scss">
.ai-chat-page {
  display: flex;
  position: relative;
  /* 高度跟随控制台的插件页宿主（已减去顶部/底部导航），自己不参与外层滚动 */
  height: 100%;
  min-height: 0;
  overflow: hidden;
  background: var(--el-bg-color-page);
}
</style>

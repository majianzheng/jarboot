<template>
  <div class="jb-page console">
    <van-nav-bar
      :title="service?.title || service?.name || t('console.title')"
      left-arrow
      fixed
      placeholder
      :border="false"
      @click-left="back"
    >
      <template #right>
        <span v-if="service" class="jb-pill" :class="pillClass">
          <span class="jb-dot" :class="`jb-dot--${dot}`" />
          {{ t(statusKey(service.status)) }}
        </span>
      </template>
    </van-nav-bar>

    <div class="console__body">
      <!-- 状态与操作 -->
      <section class="jb-card console__hero">
        <div class="console__meta">
          <!-- 服务端不会下发受管服务的 pid，只有 attach 的外部 JVM 才有；没有 pid 时整列隐藏，不显示“—” -->
          <div v-if="showPid" class="console__meta-item">
            <span>{{ t('console.pid') }}</span>
            <b>{{ service?.pid }}</b>
          </div>
          <div class="console__meta-item">
            <span>{{ t('console.host') }}</span>
            <b>{{ service?.hostName || service?.host || t('services.localHost') }}</b>
          </div>
          <div class="console__meta-item">
            <span>{{ t('console.agent') }}</span>
            <b class="console__agent" :class="`console__agent--${agentState}`">
              <i class="jb-dot" :class="`jb-dot--${agentDot}`" />{{ agentText }}
            </b>
          </div>
        </div>
        <div class="console__agent-tip" :class="`console__agent-tip--${agentState}`">{{ agentTip }}</div>
        <div v-if="isExternal" class="console__actions">
          <button class="console__act console__act--stop" :disabled="busy" @click="detach">
            <van-icon name="close" size="14" />
            <span>{{ t('console.detach') }}</span>
          </button>
        </div>
        <div v-else class="console__actions">
          <button class="console__act console__act--start" :disabled="!canStart(service?.status) || busy" @click="act('start')">
            <van-icon name="play" size="16" />
            <span>{{ t('services.start') }}</span>
          </button>
          <button class="console__act console__act--stop" :disabled="!canStop(service?.status) || busy" @click="act('stop')">
            <van-icon name="stop" size="14" />
            <span>{{ t('services.stop') }}</span>
          </button>
          <button class="console__act console__act--restart" :disabled="!canRestart(service?.status) || busy" @click="act('restart')">
            <van-icon name="replay" size="16" />
            <span>{{ t('services.restart') }}</span>
          </button>
        </div>
      </section>

      <!-- 日志工具条 -->
      <div class="console__tools">
        <span class="console__tools-title">{{ t('console.liveLog') }}</span>
        <div class="console__chips">
          <button class="jb-chip jb-chip--brand" @click="dashOpen = true">{{ t('console.quickDashboard') }}</button>
          <button class="jb-chip" :disabled="!ready || !service" @click="sendDashboard()">dashboard</button>
          <button v-for="q in quick" :key="q" class="jb-chip console__chip-cmd" :disabled="!ready || !service" @click="send(q)">{{ q }}</button>
          <button class="jb-chip" @click="clear">{{ t('console.clear') }}</button>
          <button class="jb-chip jb-chip--danger" :disabled="!ready || !executing || cancelling" @click="cancel">{{ t('console.cancel') }}</button>
        </div>
      </div>

      <!-- 日志 -->
      <section class="console__log jb-card">
        <console-panel ref="panel" :dark="app.dark" @ready="onReady" @output="hasOutput = true" />
        <div v-if="executing" class="console__exec">
          <van-loading size="14" color="#fff" />
          <span class="console__exec-text">{{ t('consoleExt.executingCmd', { cmd: executing }) }}</span>
          <button class="console__exec-cancel" :disabled="cancelling" @click="cancel">
            {{ cancelling ? t('consoleExt.cancelling') : t('consoleExt.stop') }}
          </button>
        </div>
        <button v-else-if="dashReady && !dashOpen" class="console__dashbar" @click="dashOpen = true">
          <van-icon name="chart-trending-o" size="14" />
          <span>{{ t('consoleExt.dashboardHint') }}</span>
          <van-icon name="arrow" size="12" />
        </button>
        <div v-if="showEmpty" class="console__empty">
          <van-empty image="default" :description="emptyText">
            <button v-if="canStart(service?.status)" class="jb-btn" @click="act('start')">
              <van-icon name="play" size="14" />
              {{ t('services.start') }}
            </button>
          </van-empty>
        </div>
        <div v-else-if="app.wsState !== 'open'" class="console__mask">
          <van-loading size="18" />{{ t('console.disconnected') }}
        </div>
      </section>

      <!-- 输入栏 -->
      <div class="console__bar">
        <input
          v-model="cmd"
          class="jb-input console__input"
          :placeholder="t('console.inputPlaceholder')"
          autocomplete="off"
          autocapitalize="off"
          autocorrect="off"
          enterkeyhint="send"
          @keydown="onKey"
          @keyup.enter="send()"
        />
        <button class="console__send" :disabled="!cmd.trim()" :aria-label="t('console.send')" @click="send()">
          <van-icon name="arrow-up" size="18" />
        </button>
      </div>
    </div>

    <!-- 仪表盘 / 源码 / 堆转储 / 信任远程主机 -->
    <DashboardPanel
      v-model:show="dashOpen"
      :data="dashboard"
      :service-title="service?.title || service?.name || ''"
      :running="service?.status === 'RUNNING'"
      :updated-at="dashboardAt"
    />
    <CodeViewer v-model:show="jadOpen" :source="jad?.source || ''" :class-name="jad?.className" :location="jad?.location" />
    <HeapdumpDialog v-model:show="heapOpen" :result="heap" :cluster-host="service?.host || ''" :remote="service?.remote || ''" />
    <TrustDialog :show="trustHost !== ''" :host="trustHost" @update:show="onTrustShow" @choose="onTrust" />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog, showToast } from 'vant';
import ConsolePanel from '@/components/ConsolePanel.vue';
import DashboardPanel from '@/components/console/DashboardPanel.vue';
import CodeViewer from '@/components/console/CodeViewer.vue';
import HeapdumpDialog from '@/components/console/HeapdumpDialog.vue';
import TrustDialog from '@/components/console/TrustDialog.vue';
import { useServiceStore } from '@/stores/services';
import { ServiceApi } from '@/api/services';
import { useAppStore } from '@/stores/app';
import { ws } from '@/common/ws';
import { STATUS, canRestart, canStart, canStop, isBusy, statusKey } from '@/common/status';
import { useServiceAction } from '@/composables/service-action';
import { FuncCode, MsgEvent } from '@/types';
import type { MsgData, ServiceInstance } from '@/types';
import {
  NotifyType,
  formatTextResult,
  isDashboardCommand,
  parseNotice,
  routeJsonResult,
} from '@/common/notice';
import type { DashboardResult, HeapdumpResult, JadResult, JsonNotice, Notice } from '@/common/notice';

defineOptions({ name: 'ConsolePage' });
const { t } = useI18n();
const route = useRoute();
const router = useRouter();
const store = useServiceStore();
/** 在服务树里按 sid 找叶子（nodeType !== 1） */
function findInGroups(list: ServiceInstance[], sid: string): ServiceInstance | undefined {
  for (const n of list || []) {
    if (n.nodeType !== 1 && n.sid === sid) return n;
    const hit = findInGroups(n.children || [], sid);
    if (hit) return hit;
  }
  return undefined;
}
const app = useAppStore();
const { act: runAction } = useServiceAction();
const panel = ref<InstanceType<typeof ConsolePanel> | null>(null);
const cmd = ref('');
const ready = ref(false);
const busy = ref(false);
const hasOutput = ref(false);
const history = ref<string[]>([]);
const historyIndex = ref(-1);

// 执行态：从发送命令到 COMMAND_END / NOT_TRUSTED / 服务停止
const executing = ref('');
const cancelling = ref(false);
// 仪表盘
const dashboard = ref<DashboardResult | null>(null);
const dashboardAt = ref(0);
const dashOpen = ref(false);
const dashReady = ref(false); // 终端底部“点击查看”提示
const dashShown = ref(false); // 本次执行是否已写过提示行
const dashDismissed = ref(false); // 本次执行中用户是否手动关闭了面板
// jad / heapdump / 信任
const jad = ref<JadResult | null>(null);
const jadOpen = ref(false);
const heap = ref<HeapdumpResult | null>(null);
const heapOpen = ref(false);
const trustHost = ref('');

const DASH_POLL_MS = 5000;
const CANCEL_GUARD_MS = 4000;
let dashTimer: number | undefined;
let guardTimer: number | undefined;

/** PC 端常用命令（`status` 不是 agent 命令，服务端会返回 not found，故不放进来） */
const quick = ['help', 'thread', 'jvm', 'jad', 'heapdump', 'sysprop', 'sysenv', 'sc', 'sm', 'ognl', 'trace', 'watch'];

const sid = computed(() => String(route.params.sid || ''));
const service = computed(() => store.findBySid(sid.value));
/** 外部 attach 的 JVM（非受管服务）：不能启停，只能断开 */
const isExternal = computed(() => store.isExternal(sid.value));
const dot = computed(() => (service.value?.status || '').toLowerCase());
const pillClass = computed(() => {
  const s = service.value?.status;
  if (canStop(s)) return 'jb-pill--ok';
  if (isBusy(s)) return 'jb-pill--warn';
  if (s === 'EXITED') return 'jb-pill--danger';
  return '';
});
/** pid 仅在外部 attach 的 JVM 上有；启动中/停止中即使残留也隐藏 */
const showPid = computed(() => Boolean(service.value?.pid) && !isBusy(service.value?.status));

/**
 * 诊断代理（agent）连接态。受管服务：服务端在 agent websocket 连上后才置 RUNNING，
 * 所以 RUNNING ⟺ 可执行指令；STARTING 表示进程在起、agent 尚未连上；STOPPED/EXITED 即未连接。
 * 外部 attach 的 JVM：ATTACHED/TRUSTED 已连接，ATTACHING 连接中。
 */
type AgentState = 'connected' | 'connecting' | 'offline';
const agentState = computed<AgentState>(() => {
  const s = service.value;
  if (!s) return 'offline';
  const st = s.status;
  if (s.attached || st === STATUS.ATTACHED || st === STATUS.TRUSTED || st === STATUS.RUNNING || st === STATUS.SCHEDULE_TASK_RUNNING) {
    return 'connected';
  }
  if (s.attaching || st === STATUS.ATTACHING || st === STATUS.STARTING) return 'connecting';
  // 仅在没有任何状态时才用 REST 列表里的 online 兜底（online 不会随 WS 状态事件刷新，不能盖过 status）
  if (!st && s.online === true) return 'connected';
  return 'offline';
});
const agentDot = computed(() => (agentState.value === 'connected' ? 'running' : agentState.value === 'connecting' ? 'starting' : 'stopped'));
const agentText = computed(() => t(`console.agent_${agentState.value}`));
const agentTip = computed(() => {
  if (agentState.value === 'connected') return t('console.agentTipConnected');
  if (agentState.value === 'connecting') return t('console.agentTipConnecting');
  return canStart(service.value?.status) ? t('console.agentTipStopped') : t('console.agentTipOffline');
});
const stopped = computed(() => !service.value || canStart(service.value.status));
const showEmpty = computed(() => stopped.value && !hasOutput.value);
const emptyText = computed(() => (service.value ? t('console.stoppedHint', { name: service.value.title || service.value.name }) : t('common.loading')));

onMounted(() => {
  if (!store.loaded) store.reload();
  ws.connect();
});

function back() {
  if (window.history.state?.back) router.back();
  else router.replace('/services');
}

async function onReady() {
  ready.value = true;
  await resolveExternal(true);
  ws.callFunc(FuncCode.ACTIVE_WINDOW, sid.value, service.value?.host || '');
}
/** attach 是异步的，且 ATTACHED 事件可能在本页连上 WS 之前就发过了：外部 JVM 未连接期间轮询 jvmGroups 兜底 */
let extTimer = 0;
watch(isExternal, v => { window.clearInterval(extTimer); if (v) extTimer = window.setInterval(() => { if (agentState.value !== 'connected') resolveExternal(true); }, 3000); }, { immediate: true });

/** 断开外部 JVM 的 attach */
function detach() {
  showConfirmDialog({
    title: t('console.detachTitle'),
    message: t('console.detachTip', { name: service.value?.title || service.value?.name || '' }),
  }).then(() => {
    ws.callFunc(FuncCode.DETACH_FUNC, sid.value, service.value?.host || '');
    back();
  }).catch(() => undefined);
}

function onPrint(data: MsgData) {
  if (data.sid !== sid.value) return;
  hasOutput.value = true;
  panel.value?.write(data.body);
}

// ---------- NOTICE ----------

function onNotice(data: MsgData) {
  if (data.sid !== sid.value) return;
  hasOutput.value = true;
  const notice = parseNotice(data.body);
  switch (notice.type) {
    case NotifyType.INFO:
    case NotifyType.WARN:
    case NotifyType.ERROR:
      if (notice.message) {
        showToast({ type: notice.type === NotifyType.INFO && notice.success ? 'success' : 'fail', message: notice.message, wordBreak: 'break-word' });
      }
      break;
    case NotifyType.COMMAND_END:
      if (notice.message) panel.value?.writeln(notice.success ? notice.message : `\x1b[31m${notice.message}\x1b[0m`);
      finishExec();
      break;
    case NotifyType.JSON_RESULT:
      onJsonResult(notice);
      break;
    case NotifyType.CONSOLE:
    default:
      writeConsole(notice);
  }
}

function writeConsole(notice: Notice) {
  const msg = notice.message;
  // 兜底：个别版本把 dashboard JSON 以 CONSOLE 类型下发，不当文本刷屏
  const result = routeJsonResult(msg);
  if (result.kind === 'dashboard') {
    onJsonResult({ type: NotifyType.JSON_RESULT, success: true, message: msg, result });
    return;
  }
  panel.value?.write(msg.endsWith('\n') ? msg : `${msg}\n`);
}

function onJsonResult(notice: JsonNotice) {
  const r = notice.result;
  switch (r.kind) {
    case 'dashboard': {
      dashboard.value = r;
      dashboardAt.value = Date.now();
      if (!dashShown.value) {
        dashShown.value = true;
        panel.value?.writeln(`\x1b[36m📊 ${t('consoleExt.dashboardHint')}\x1b[0m`);
      }
      if (dashOpen.value) dashReady.value = false;
      else if (dashDismissed.value) dashReady.value = true;
      else dashOpen.value = true;
      break;
    }
    case 'jad':
      jad.value = r;
      jadOpen.value = true;
      panel.value?.writeln(`\x1b[36m📜 ${t('consoleExt.jadHint', { name: r.className || 'jad' })}\x1b[0m`);
      break;
    case 'heapdump':
      heap.value = r;
      heapOpen.value = true;
      panel.value?.writeln(`\x1b[36m💾 ${t('consoleExt.heapdumpHint', { file: r.dumpFile || t('consoleDash.na') })}\x1b[0m`);
      break;
    default:
      panel.value?.writeln(formatTextResult(r));
  }
}

// ---------- 执行态 ----------

function beginExec(c: string) {
  executing.value = c;
  cancelling.value = false;
  dashShown.value = false;
  dashDismissed.value = false;
  clearTimeout(guardTimer);
}

function finishExec() {
  clearTimeout(guardTimer);
  guardTimer = undefined;
  executing.value = '';
  cancelling.value = false;
  dashShown.value = false;
  dashDismissed.value = false;
}

function cancel() {
  if (!executing.value || cancelling.value) return;
  ws.callFunc(FuncCode.CANCEL_FUNC, sid.value, service.value?.host || '');
  cancelling.value = true;
  // 服务端取消后会下发 COMMAND_END；若迟迟没有，兜底解除执行态
  clearTimeout(guardTimer);
  guardTimer = window.setTimeout(() => {
    if (cancelling.value) finishExec();
  }, CANCEL_GUARD_MS);
}

// ---------- 状态事件 ----------

/**
 * 外部 attach 的 JVM 不在服务列表里：先按 sid 从 jvmGroups 找到它并登记到 store，
 * 否则页面既没有状态（显示“未连接”）也拿不到 host，指令根本发不出去。
 */
async function resolveExternal(force = false) {
  if (!force && (store.isExternal(sid.value) || findInGroups(store.groups, sid.value))) return;
  if (findInGroups(store.groups, sid.value)) return;
  try {
    const groups = (await ServiceApi.getJvmGroups()) || [];
    const leaf = findInGroups(groups, sid.value);
    if (leaf) store.registerExternal({ ...leaf, attached: leaf.status === STATUS.ATTACHED || leaf.status === STATUS.TRUSTED });
  } catch {
    /* 拉取失败时保持原状，等 WS 状态事件 */
  }
}
resolveExternal();

function onStatus(data: MsgData) {
  if (data.sid !== sid.value) return;
  store.setStatus(data.sid, data.body);
  const st = data.body;
  if (st === 'NOT_TRUSTED') {
    // 远程主机未信任：弹出信任对话框；本机进程无需信任
    if (service.value?.remote) trustHost.value = service.value.remote;
    finishExec();
  } else if (st === 'TRUSTED') {
    trustHost.value = '';
  }
  if (st === 'STOPPED' || st === 'STOPPING' || st === 'EXITED') finishExec();
}

function onTrustShow(v: boolean) {
  if (!v) trustHost.value = '';
}

function onTrust(mode: 'once' | 'always') {
  const host = trustHost.value;
  trustHost.value = '';
  ws.callFunc(mode === 'always' ? FuncCode.TRUST_ALWAYS_FUNC : FuncCode.TRUST_ONCE_FUNC, sid.value, service.value?.host || '', host);
}

function onReconnect() {
  store.reload().then(() => {
    ws.callFunc(FuncCode.ACTIVE_WINDOW, sid.value, service.value?.host || '');
  });
}

const offs = [
  ws.on(MsgEvent.STD_PRINT, onPrint),
  ws.on(MsgEvent.NOTICE, onNotice),
  ws.on(MsgEvent.SERVER_STATUS, onStatus),
  ws.on(MsgEvent.JVM_PROCESS_CHANGE, onStatus),
  ws.on(MsgEvent.RECONNECTED, onReconnect),
];

onUnmounted(() => {
  offs.forEach(off => off());
  window.clearInterval(dashTimer);
  window.clearTimeout(guardTimer);
  window.clearInterval(extTimer);
  // 与 PC 一致：有命令在执行先取消，再关闭窗口
  if (executing.value) ws.callFunc(FuncCode.CANCEL_FUNC, sid.value, service.value?.host || '');
  ws.callFunc(FuncCode.CLOSE_WINDOW, sid.value, service.value?.host || '');
});

// ---------- 发送 ----------

function send(c?: string) {
  const text = (c ?? cmd.value).trim();
  if (!text || !service.value) return;
  if (!ready.value) {
    showToast(t('console.connecting'));
    return;
  }
  if (agentState.value !== 'connected') {
    // 输入框保持可用，但 agent 未连上时服务端不会执行命令，直接给出口头提示
    showToast({ message: agentState.value === 'connecting' ? t('console.agentTipConnecting') : t('consoleExt.needAgent'), wordBreak: 'break-word' });
    return;
  }
  if (executing.value) {
    showToast({ message: t('consoleExt.blockWhileExecuting', { cmd: executing.value }), wordBreak: 'break-word' });
    return;
  }
  const ok = ws.send({
    host: service.value.host ?? null,
    service: service.value.name,
    sid: sid.value,
    body: text,
    func: FuncCode.CMD_FUNC,
    cols: panel.value?.size.cols || 80,
    rows: panel.value?.size.rows || 24,
  });
  if (!ok) {
    showToast(t('console.disconnected'));
    return;
  }
  hasOutput.value = true;
  panel.value?.writeln(`\x1b[90m$ ${text}\x1b[0m`);
  history.value = [text, ...history.value.filter(h => h !== text)].slice(0, 100);
  historyIndex.value = -1;
  cmd.value = '';
  beginExec(text);
}

function sendDashboard() {
  if (!service.value || executing.value || !ready.value) return;
  if (agentState.value !== 'connected') {
    showToast(t('consoleExt.dashboardNeedRunning'));
    return;
  }
  send('dashboard');
}

// 面板打开期间：dashboard 每 5s 由服务端持续推送；若当前没有 dashboard 在执行（被取消 / -n 结束），则重新下发
watch(dashOpen, open => {
  window.clearInterval(dashTimer);
  dashTimer = undefined;
  if (open) {
    dashReady.value = false;
    sendDashboard();
    dashTimer = window.setInterval(() => {
      if (!executing.value && agentState.value === 'connected') sendDashboard();
    }, DASH_POLL_MS);
  } else {
    // 关闭面板即停止 dashboard 持续输出
    if (isDashboardCommand(executing.value)) {
      dashDismissed.value = true;
      cancel();
    }
  }
});

function clear() {
  panel.value?.clear();
  if (stopped.value) hasOutput.value = false;
}

async function act(kind: 'start' | 'stop' | 'restart') {
  if (!service.value || busy.value) return;
  busy.value = true;
  try {
    await runAction(kind, service.value);
  } finally {
    setTimeout(() => (busy.value = false), 1500);
  }
}

function onKey(e: KeyboardEvent) {
  if (e.key === 'ArrowUp') {
    const next = Math.min(historyIndex.value + 1, history.value.length - 1);
    if (next >= 0) {
      historyIndex.value = next;
      cmd.value = history.value[next];
    }
    e.preventDefault();
  } else if (e.key === 'ArrowDown') {
    const prev = historyIndex.value - 1;
    historyIndex.value = Math.max(prev, -1);
    cmd.value = prev < 0 ? '' : history.value[prev];
    e.preventDefault();
  }
}
</script>

<style scoped>
.console__body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 6px 10px calc(10px + var(--jb-safe-bottom));
  gap: 10px;
}

.console__hero {
  padding: 12px 14px;
  flex-shrink: 0;
}
.console__meta {
  display: grid;
  grid-auto-flow: column;
  grid-auto-columns: 1fr;
  gap: 8px;
}
.console__meta-item span {
  display: block;
  font-size: 11px;
  color: var(--jb-text-3);
}
.console__meta-item b {
  display: block;
  margin-top: 2px;
  font-size: 13px;
  font-weight: 600;
  color: var(--jb-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.console__agent {
  display: flex;
  align-items: center;
  gap: 5px;
}
.console__agent .jb-dot {
  width: 7px;
  height: 7px;
  flex-shrink: 0;
}
.console__agent--connected {
  color: var(--jb-ok);
}
.console__agent--connecting {
  color: var(--jb-warn);
}
.console__agent--offline {
  color: var(--jb-text-2);
}
.console__agent-tip {
  margin-top: 8px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--jb-text-3);
}
.console__agent-tip--connected {
  color: var(--jb-ok);
}
.console__agent-tip--connecting {
  color: var(--jb-warn);
}
.console__actions {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-top: 12px;
}
.console__act {
  height: 40px;
  border: none;
  border-radius: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  color: #fff;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
  transition: opacity 0.15s ease, transform 0.12s ease;
}
.console__act:active {
  transform: scale(0.97);
}
.console__act:disabled {
  color: var(--jb-text-3);
  background: var(--jb-card-bg-2) !important;
  box-shadow: inset 0 0 0 1px var(--jb-line);
  cursor: default;
}
.console__act--start {
  background: var(--jb-gradient);
  box-shadow: 0 8px 18px -10px rgba(79, 110, 247, 0.6);
}
.console__act--stop {
  background: rgba(239, 68, 68, 0.12);
  color: var(--jb-danger);
}
.console__act--restart {
  background: rgba(245, 158, 11, 0.14);
  color: var(--jb-warn);
}

.console__tools {
  display: flex;
  align-items: center;
  gap: 10px;
  overflow: hidden;
  flex-shrink: 0;
}
.console__tools-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--jb-text-2);
  flex: none;
}
.console__chips {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  scrollbar-width: none;
}
.console__chips::-webkit-scrollbar {
  display: none;
}
.console__chip-cmd {
  font-family: Menlo, Consolas, monospace;
}
.console__chips .jb-chip--brand {
  background: var(--jb-brand-soft);
  color: var(--jb-brand);
  border-color: transparent;
}
.jb-chip:disabled {
  opacity: 0.45;
}

.console__log {
  position: relative;
  flex: 1;
  min-height: 0;
  overflow: hidden;
  background: var(--jb-term-bg);
}
.console__empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--jb-term-bg);
}
.console__mask {
  position: absolute;
  left: 50%;
  bottom: 12px;
  transform: translateX(-50%);
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 14px;
  border-radius: 999px;
  font-size: 12px;
  color: #fff;
  background: rgba(245, 158, 11, 0.9);
  white-space: nowrap;
}
/* 执行中：顶部“正在执行… 取消”胶囊 */
.console__exec {
  position: absolute;
  top: 8px;
  left: 50%;
  transform: translateX(-50%);
  max-width: calc(100% - 24px);
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 5px 6px 5px 12px;
  border-radius: 999px;
  font-size: 12px;
  color: #fff;
  background: rgba(79, 110, 247, 0.92);
  box-shadow: 0 6px 16px -8px rgba(79, 110, 247, 0.8);
  backdrop-filter: blur(6px);
  z-index: 3;
}
.console__exec-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: Menlo, Consolas, monospace;
}
.console__exec-cancel {
  flex-shrink: 0;
  height: 24px;
  padding: 0 10px;
  border: none;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.22);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.console__exec-cancel:disabled {
  opacity: 0.7;
}
/* 仪表盘就绪：底部“点击查看”入口 */
.console__dashbar {
  position: absolute;
  left: 50%;
  bottom: 12px;
  transform: translateX(-50%);
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: calc(100% - 24px);
  padding: 6px 12px;
  border: none;
  border-radius: 999px;
  font-size: 12px;
  color: #fff;
  background: rgba(34, 193, 195, 0.92);
  box-shadow: 0 6px 16px -8px rgba(34, 193, 195, 0.8);
  white-space: nowrap;
  cursor: pointer;
  z-index: 3;
}
.console__dashbar span {
  overflow: hidden;
  text-overflow: ellipsis;
}

.console__bar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.console__input {
  font-family: Menlo, Consolas, monospace;
  font-size: 13px;
}
.console__send {
  width: 40px;
  height: 40px;
  border: none;
  border-radius: 50%;
  background: var(--jb-gradient);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.console__send:disabled {
  opacity: 0.4;
}
</style>

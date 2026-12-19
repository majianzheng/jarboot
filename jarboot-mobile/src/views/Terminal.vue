<template>
  <div class="jb-page term">
    <van-nav-bar
      :title="activeService?.title || activeService?.name || t('terminal.title')"
      left-arrow
      fixed
      placeholder
      :border="false"
      @click-left="back"
    >
      <template #right>
        <button class="term__nav-btn" :aria-label="t('terminal.reconnect')" @click="reconnect">
          <van-icon name="replay" size="18" />
        </button>
      </template>
    </van-nav-bar>

    <div v-if="hostOptions.length > 1" class="term__hosts">
      <button
        v-for="h in hostOptions"
        :key="h.host"
        type="button"
        class="term__host"
        :class="{ 'term__host--on': host === h.host }"
        @click="selectHost(h.host)"
      >
        {{ h.name }}
      </button>
    </div>

    <div class="term__body">
      <section class="term__screen jb-card">
        <div ref="el" class="term__xterm jb-terminal" />
        <div v-if="state !== 'open'" class="term__mask">
          <template v-if="state === 'connecting'">
            <van-loading size="22">{{ t('terminal.connecting') }}</van-loading>
          </template>
          <template v-else>
            <van-icon name="warning-o" size="28" class="term__mask-icon" />
            <div class="term__mask-text">{{ t('terminal.disconnected') }}</div>
            <button class="jb-btn jb-btn--ghost" @click="reconnect">
              <van-icon name="replay" size="14" />
              {{ t('terminal.reconnect') }}
            </button>
          </template>
        </div>
      </section>

      <div class="term__keys">
        <button v-for="k in specialKeys" :key="k.label" type="button" class="term__key" :class="{ 'term__key--danger': k.danger }" @click="sendRaw(k.data)">
          {{ k.label }}
        </button>
      </div>
    </div>

    <div class="term__bar">
      <input
        v-model="input"
        class="jb-input term__input"
        :placeholder="t('terminal.placeholder')"
        autocomplete="off"
        autocapitalize="off"
        autocorrect="off"
        enterkeyhint="send"
        @keyup.enter="sendLine"
      />
      <button class="term__send" :disabled="state !== 'open' || !input" :aria-label="t('terminal.send')" @click="sendLine">
        <van-icon name="arrow-up" size="18" />
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { Terminal } from '@xterm/xterm';
import { FitAddon } from '@xterm/addon-fit';
import { termTheme } from '@/common/term-theme';
import { useAppStore } from '@/stores/app';
import { useUserStore } from '@/stores/user';
import { useServiceStore } from '@/stores/services';
import { ServiceApi } from '@/api/services';
import type { ClusterHost, ServiceInstance } from '@/types';

defineOptions({ name: 'TerminalPage' });
const route = useRoute();
const router = useRouter();
const { t } = useI18n();
const app = useAppStore();
const user = useUserStore();
const services = useServiceStore();

/** 目标服务：/terminal/:sid（sid 为服务端下发的终端/服务标识） */
const sid = computed(() => String(route.params.sid || ''));
const activeService = computed(() => services.flat.find((s: ServiceInstance) => s.sid === sid.value || s.name === sid.value));

const el = ref<HTMLDivElement>();
const state = ref<'connecting' | 'open' | 'closed'>('connecting');
const input = ref('');
/** 集群目标：'' 表示本机；其它值为在线集群实例 host */
const host = ref('');
const clusterHosts = ref<ClusterHost[]>([]);
const hostOptions = computed(() => {
  if (!clusterHosts.value.length) return [];
  return [{ host: '', name: t('terminal.localHost') }, ...clusterHosts.value.map(h => ({ host: h.host, name: h.name || h.host }))];
});

/** 手机软键盘没有的按键：Ctrl+C/转义/方向键等，直接发送原始字节 */
const specialKeys = [
  { label: 'Esc', data: '\x1b' },
  { label: 'Tab', data: '\t' },
  { label: 'Ctrl+C', data: '\x03', danger: true },
  { label: '↑', data: '\x1b[A' },
  { label: '↓', data: '\x1b[B' },
  { label: '←', data: '\x1b[D' },
  { label: '→', data: '\x1b[C' },
];

let term: Terminal | null = null;
let fit: FitAddon | null = null;
let socket: WebSocket | null = null;
let observer: ResizeObserver | null = null;
let resizeTimer: ReturnType<typeof setTimeout> | null = null;
let disposed = false;

function wsUrl(): string {
  const proto = location.protocol === 'https:' ? 'wss' : 'ws';
  const hostPart = import.meta.env.DEV ? `${location.hostname}:9899` : location.host;
  const params = new URLSearchParams({
    col: String(term?.cols || 80),
    row: String(term?.rows || 24),
    userDir: user.userDir || '',
  });
  if (host.value) params.set('clusterHost', host.value);
  return `${proto}://${hostPart}/jarboot/main/terminal/ws?${params.toString()}`;
}

/** 发送终端尺寸（二进制 JSON 帧）：服务端据此设置 PTY 行列，welcome 文本与换行才正确 */
function sendSize() {
  if (!term || !socket || socket.readyState !== WebSocket.OPEN) return;
  try {
    socket.send(new Blob([JSON.stringify({ col: term.cols, row: term.rows })], { type: 'text/plain' }));
  } catch {
    /* ignore */
  }
}

function fitNow() {
  if (!term || !fit || disposed) return;
  try {
    fit.fit();
  } catch {
    /* ignore */
  }
}

function closeSocket() {
  if (!socket) return;
  const s = socket;
  socket = null;
  try {
    s.close();
  } catch {
    /* ignore */
  }
}

function connect() {
  closeSocket();
  state.value = 'connecting';
  fitNow();
  let url: string;
  try {
    url = wsUrl();
  } catch {
    state.value = 'closed';
    return;
  }
  let s: WebSocket;
  try {
    s = new WebSocket(url);
  } catch {
    state.value = 'closed';
    return;
  }
  socket = s;
  s.onopen = () => {
    if (socket !== s || disposed) return;
    state.value = 'open';
    sendSize();
  };
  s.onmessage = ev => {
    if (socket !== s || !term) return;
    const d = ev.data;
    if (typeof d === 'string') {
      term.write(d);
    } else if (d instanceof ArrayBuffer) {
      term.write(new TextDecoder().decode(new Uint8Array(d)));
    } else if (d instanceof Blob) {
      d.text().then(txt => {
        if (socket === s && term) term.write(txt);
      });
    }
  };
  s.onclose = () => {
    if (socket === s) {
      socket = null;
      state.value = 'closed';
    }
  };
  s.onerror = () => {
    if (socket === s) state.value = 'closed';
  };
}

function sendRaw(data: string) {
  if (!socket || socket.readyState !== WebSocket.OPEN) return;
  try {
    socket.send(data);
  } catch {
    /* ignore */
  }
}

function sendLine() {
  if (state.value !== 'open') return;
  const line = input.value;
  sendRaw(line + '\r');
  input.value = '';
}

function reconnect() {
  connect();
  // disableStdin 下不抢焦点弹软键盘，仅滚动到底
  term?.scrollToBottom();
}

function selectHost(h: string) {
  if (h === host.value) return;
  host.value = h;
  reconnect();
}

function back() {
  if (window.history.state?.back) router.back();
  else router.replace('/services');
}

watch(
  () => app.dark,
  d => term && (term.options.theme = termTheme(d)),
);

onMounted(async () => {
  fit = new FitAddon();
  term = new Terminal({
    fontSize: 12,
    lineHeight: 1.25,
    fontFamily: 'Menlo, Consolas, "DejaVu Sans Mono", "Courier New", monospace',
    scrollback: 4000,
    disableStdin: true,
    cursorBlink: false,
    // 与 PC 终端一致：按 "\n" 换行的输出回到行首，避免满列行把下一行首字符挤到上一行末尾
    convertEol: true,
    theme: termTheme(app.dark),
  });
  term.loadAddon(fit);
  if (el.value) {
    term.open(el.value);
    requestAnimationFrame(() => {
      if (disposed) return;
      fitNow();
      connect();
    });
    observer = new ResizeObserver(() => {
      fitNow();
      if (resizeTimer) clearTimeout(resizeTimer);
      resizeTimer = setTimeout(sendSize, 80);
    });
    observer.observe(el.value);
  }
  try {
    const hs = await ServiceApi.getClusterHosts();
    clusterHosts.value = Array.isArray(hs) ? hs : [];
  } catch {
    clusterHosts.value = [];
  }
});

onBeforeUnmount(() => {
  disposed = true;
  if (resizeTimer) clearTimeout(resizeTimer);
  observer?.disconnect();
  observer = null;
  closeSocket();
  term?.dispose();
  term = null;
  fit = null;
});
</script>

<style scoped>
.term__nav-btn {
  width: 34px;
  height: 34px;
  border: none;
  border-radius: 50%;
  background: var(--jb-fill);
  color: var(--jb-text-2);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}
.term__hosts {
  display: flex;
  gap: 8px;
  padding: 4px 16px 8px;
  overflow-x: auto;
  flex-shrink: 0;
  scrollbar-width: none;
}
.term__host {
  flex-shrink: 0;
  height: 30px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid var(--jb-line);
  background: var(--jb-card-bg);
  color: var(--jb-text-2);
  font-size: 13px;
  cursor: pointer;
}
.term__host--on {
  background: var(--jb-brand-soft);
  border-color: transparent;
  color: var(--jb-brand);
  font-weight: 600;
}
.term__body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 6px 10px;
  gap: 10px;
}
.term__screen {
  position: relative;
  flex: 1;
  min-height: 0;
  overflow: hidden;
  background: var(--jb-term-bg);
}
.term__xterm {
  position: absolute;
  inset: 0;
}
.term__mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  background: var(--jb-term-bg);
  color: var(--jb-text-2);
  font-size: 13px;
  z-index: 2;
}
.term__mask-icon {
  color: var(--jb-warn);
}
.term__keys {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  flex-shrink: 0;
  scrollbar-width: none;
}
.term__keys::-webkit-scrollbar {
  display: none;
}
.term__key {
  flex: 1;
  min-width: 44px;
  height: 36px;
  border: 1px solid var(--jb-line);
  border-radius: 10px;
  background: var(--jb-card-bg);
  color: var(--jb-text);
  font-size: 12px;
  font-family: Menlo, Consolas, monospace;
  font-weight: 600;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.term__key:active {
  background: var(--jb-fill);
}
.term__key--danger {
  color: var(--jb-danger);
  border-color: rgba(239, 68, 68, 0.3);
}
.term__bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 16px calc(10px + var(--jb-safe-bottom));
  flex-shrink: 0;
}
.term__input {
  font-family: Menlo, Consolas, monospace;
  font-size: 13px;
}
.term__send {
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
.term__send:disabled {
  opacity: 0.4;
}
</style>

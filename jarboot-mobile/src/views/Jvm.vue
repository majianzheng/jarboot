<template>
  <div class="jb-page jvm" :class="{ 'jvm--embedded': embedded }">
    <van-nav-bar v-if="!embedded" :title="t('jvm.title')" left-arrow fixed placeholder :border="false" @click-left="back">
      <template #right>
        <van-icon name="replay" size="18" :class="{ 'jvm__spin': loading }" @click="load()" />
      </template>
    </van-nav-bar>

    <div :class="embedded ? 'jvm__embed' : 'jb-page__body'">
      <!-- 主机选择 -->
      <div v-if="hostOptions.length > 1" class="jvm__hosts">
        <button
          v-for="h in hostOptions"
          :key="h.key"
          class="jb-chip"
          :class="{ 'jb-chip--on': h.key === currentHost }"
          @click="currentHost = h.key"
        >
          {{ h.name }}
        </button>
      </div>

      <van-pull-refresh v-model="refreshing" :disabled="embedded" @refresh="load()">
        <van-loading v-if="loading && !processes.length" class="jvm__loading" size="22" vertical>{{ t('common.loading') }}</van-loading>

        <div v-else-if="!processes.length" class="jvm__empty">
          <van-icon name="desktop-o" size="40" />
          <p>{{ t('jvm.empty') }}</p>
        </div>

        <template v-else>
          <div v-for="g in visibleGroups" :key="g.key" class="jvm__group">
            <div v-if="hostOptions.length > 1" class="jb-section__sub">{{ g.name }}</div>
            <div class="jb-card jb-card--flat jvm__list">
              <div
                v-for="p in g.items"
                :key="p.sid || p.pid"
                class="jvm__row"
                :class="{ 'jvm__row--attached': isAttached(p) }"
                @click="openRow(p)"
              >
                <span class="jb-dot" :class="`jb-dot--${dotClass(p)}`" />
                <div class="jvm__main">
                  <div class="jvm__name">{{ displayName(p) }}</div>
                  <div class="jvm__meta">
                    <span class="jvm__pid">PID {{ p.pid }}</span>
                    <van-tag plain :type="statusType(p.status)">{{ t(statusKey(p.status)) }}</van-tag>
                  </div>
                </div>
                <div class="jvm__actions" @click.stop>
                  <van-loading v-if="isAttaching(p)" size="18" />
                  <button v-else-if="isAttached(p)" class="jvm__btn jvm__btn--detach" @click="detach(p)">{{ t('jvm.detach') }}</button>
                  <button v-else class="jvm__btn jvm__btn--attach" @click="attach(p)">{{ t('jvm.attach') }}</button>
                </div>
              </div>
            </div>
          </div>
          <div class="jvm__hint">{{ t('jvm.tapHint') }}</div>
        </template>
      </van-pull-refresh>
    </div>
  </div>
</template>

<script setup lang="ts">
  import { computed, onMounted, onUnmounted, ref } from 'vue';
  import { useRouter } from 'vue-router';
  import { useI18n } from 'vue-i18n';
  import { showConfirmDialog, showSuccessToast, showToast } from 'vant';
  import { ServiceApi } from '@/api/services';
  import { ws } from '@/common/ws';
  import { STATUS, statusKey, statusType } from '@/common/status';
  import { FuncCode, MsgEvent, type ServiceInstance } from '@/types';
  import { useAppStore } from '@/stores/app';

  defineOptions({ name: 'JvmPage' });
  /** embedded：作为「服务」页里的一个 tab 嵌入（无导航栏，由外层提供滚动） */
  const props = defineProps<{ embedded?: boolean }>();
  const embedded = computed(() => !!props.embedded);
  const { t } = useI18n();
  const router = useRouter();
  const app = useAppStore();

  const loading = ref(false);
  const refreshing = ref(false);
  /** 主机节点树（nodeType=1 → children 为 JVM 进程） */
  const groups = ref<ServiceInstance[]>([]);
  const currentHost = ref<string>('');

  type HostOpt = { key: string; name: string; host: string | null };
  const hostOptions = computed<HostOpt[]>(() => {
    const out: HostOpt[] = [];
    for (const g of groups.value) {
      if (g.nodeType !== 1) continue;
      const host = g.host || null;
      out.push({ key: host || '', name: g.hostName || g.name || host || t('jvm.localHost'), host });
    }
    return out;
  });

  const visibleGroups = computed(() => {
    const out: { key: string; name: string; items: ServiceInstance[] }[] = [];
    for (const g of groups.value) {
      if (g.nodeType !== 1) continue;
      const key = g.host || '';
      if (hostOptions.value.length > 1 && key !== currentHost.value) continue;
      const items = (g.children || []).filter(p => p.pid);
      if (items.length) out.push({ key, name: g.hostName || g.name || t('jvm.localHost'), items });
    }
    return out;
  });

  const processes = computed(() => visibleGroups.value.flatMap(g => g.items));

  function displayName(p: ServiceInstance) {
    const raw = (p.name || (p as { fullName?: string }).fullName || '').trim();
    if (!raw) return `pid ${p.pid}`;
    // 命令行过长时取首段/类名
    const first = raw.split(/\s+/)[0];
    const short = first.length > 48 ? `…${first.slice(-45)}` : first;
    return short;
  }
  function isAttached(p: ServiceInstance) {
    return !!p.attached || p.status === STATUS.ATTACHED || p.status === STATUS.TRUSTED;
  }
  function isAttaching(p: ServiceInstance) {
    return !!p.attaching || p.status === STATUS.ATTACHING;
  }
  function dotClass(p: ServiceInstance) {
    if (isAttached(p)) return 'attached';
    if (isAttaching(p)) return 'attaching';
    return 'stopped';
  }

  async function load() {
    loading.value = true;
    try {
      const list = (await ServiceApi.getJvmGroups()) || [];
      groups.value = Array.isArray(list) ? list : [];
      if (!hostOptions.value.some(h => h.key === currentHost.value)) {
        currentHost.value = hostOptions.value[0]?.key ?? '';
      }
    } catch {
      // 拦截器已提示
    } finally {
      loading.value = false;
      refreshing.value = false;
    }
  }

  async function attach(p: ServiceInstance) {
    try {
      await ServiceApi.attach(p.host || currentHost.value || null, p.pid);
      // 后续状态由 WS JVM_PROCESS_CHANGE 推送：ATTACHING → ATTACHED
      p.attaching = true;
      showToast(t('jvm.attachSent'));
    } catch {
      // 拦截器已提示
    }
  }

  function detach(p: ServiceInstance) {
    const sid = p.sid;
    if (!sid) return;
    const doDetach = () => {
      ws.callFunc(FuncCode.DETACH_FUNC, sid, p.host || currentHost.value || '');
      showSuccessToast(t('jvm.detached'));
    };
    if (p.remote) {
      showConfirmDialog({ title: t('jvm.detach'), message: t('jvm.detachConfirm') })
        .then(doDetach)
        .catch(() => undefined);
    } else {
      doDetach();
    }
  }

  function openRow(p: ServiceInstance) {
    if (!isAttached(p) || !p.sid) return;
    router.push({ name: 'Console', params: { sid: p.sid } });
  }

  // ---------- WS 状态 ----------
  let reloadTimer: ReturnType<typeof setTimeout> | null = null;
  function scheduleReload() {
    if (reloadTimer) clearTimeout(reloadTimer);
    reloadTimer = setTimeout(() => void load(), 600);
  }
  function onJvmChange(data: { event: number; sid: string; body: string }) {
    const leaf = processes.value.find(p => p.sid === data.sid);
    if (!leaf) {
      scheduleReload();
      return;
    }
    const status = data.body;
    if (status === STATUS.EXITED) {
      leaf.attaching = false;
      leaf.attached = false;
      leaf.status = STATUS.NOT_ATTACHED;
      scheduleReload();
      return;
    }
    if (status === STATUS.NOT_ATTACHED && !leaf.attaching) {
      scheduleReload();
      return;
    }
    switch (status) {
      case STATUS.ATTACHING:
        leaf.attaching = true;
        leaf.attached = false;
        leaf.status = STATUS.ATTACHING;
        break;
      case STATUS.ATTACHED:
        leaf.attaching = false;
        leaf.attached = true;
        leaf.status = STATUS.ATTACHED;
        break;
      case STATUS.TRUSTED:
        leaf.trusted = true;
        leaf.attached = true;
        leaf.status = STATUS.ATTACHED;
        break;
      case STATUS.NOT_TRUSTED:
        leaf.trusted = false;
        leaf.attached = true;
        leaf.status = STATUS.ATTACHED;
        break;
      default:
        break;
    }
  }

  const offs: Array<() => void> = [];
  onMounted(() => {
    ws.connect();
    offs.push(ws.on(MsgEvent.JVM_PROCESS_CHANGE, onJvmChange));
    offs.push(ws.on(MsgEvent.RECONNECTED, scheduleReload));
    offs.push(ws.on(MsgEvent.WORKSPACE_CHANGE, scheduleReload));
    void load();
  });
  onUnmounted(() => {
    offs.forEach(off => off());
    if (reloadTimer) clearTimeout(reloadTimer);
  });

  function back() {
    if (window.history.state?.back) router.back();
    else router.replace('/services');
  }
</script>

<style scoped>
  .jvm--embedded {
  min-height: 60vh;
}
.jvm__spin {
    animation: jvm-spin 1s linear infinite;
  }
  @keyframes jvm-spin {
    to {
      transform: rotate(360deg);
    }
  }
  .jvm__hosts {
    display: flex;
    gap: 8px;
    padding: 10px 16px 4px;
    overflow-x: auto;
    scrollbar-width: none;
  }
  .jvm__hosts::-webkit-scrollbar {
    display: none;
  }
  .jb-chip--on {
    color: #fff;
    background: var(--jb-gradient);
    border-color: transparent;
  }
  .jvm__loading {
    display: flex;
    justify-content: center;
    padding: 40px;
    color: var(--jb-text-3);
  }
  .jvm__empty {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 12px;
    padding: 56px 20px;
    color: var(--jb-text-3);
    font-size: 14px;
  }
  .jvm__group {
    padding: 8px 0;
  }
  .jvm__list {
    margin: 0 16px;
    overflow: hidden;
  }
  .jvm__row {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 13px 14px;
    cursor: pointer;
  }
  .jvm__row + .jvm__row {
    border-top: 1px solid var(--jb-line);
  }
  .jvm__row--attached {
    background: var(--jb-brand-soft);
  }
  .jvm__main {
    flex: 1;
    min-width: 0;
  }
  .jvm__name {
    font-size: 14px;
    font-weight: 600;
    color: var(--jb-text);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    font-family: Menlo, Consolas, monospace;
  }
  .jvm__meta {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-top: 4px;
    font-size: 12px;
    color: var(--jb-text-3);
  }
  .jvm__actions {
    flex-shrink: 0;
    display: flex;
    align-items: center;
    min-width: 64px;
    justify-content: flex-end;
  }
  .jvm__btn {
    height: 32px;
    padding: 0 14px;
    border-radius: 999px;
    border: 1px solid transparent;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;
    background: transparent;
  }
  .jvm__btn--attach {
    color: var(--jb-brand);
    border-color: var(--jb-brand);
    background: var(--jb-card-bg);
  }
  .jvm__btn--detach {
    color: var(--jb-danger);
    border-color: var(--jb-danger);
    background: var(--jb-card-bg);
  }
  .jvm__btn:active {
    opacity: 0.75;
  }
  .jvm__hint {
    padding: 14px 20px calc(14px + var(--jb-safe-bottom));
    text-align: center;
    font-size: 12px;
    color: var(--jb-text-3);
  }
</style>

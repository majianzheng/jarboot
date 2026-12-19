<template>
  <div class="jb-page home">
    <header class="home__header">
      <div class="home__who">
        <div class="home__avatar" @click="router.push('/mine')">
          <img v-if="user.avatar" :src="user.avatar" alt="" />
          <span v-else>{{ (user.displayName || 'J').slice(0, 1).toUpperCase() }}</span>
        </div>
        <div class="home__hello">
          <div class="home__hi">{{ hello }}</div>
          <div class="home__sub">
            <span class="jb-dot" :class="wsOpen ? 'jb-dot--running' : 'jb-dot--exited'" />
            {{ wsOpen ? t('home.online') : t('home.connecting') }}
          </div>
        </div>
      </div>
      <div class="home__tools">
        <button class="home__tool" :aria-label="t('mine.theme')" @click="app.toggleDark()">
          <svg v-if="app.dark" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <circle cx="12" cy="12" r="4" />
            <path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4" />
          </svg>
          <svg v-else viewBox="0 0 24 24" width="20" height="20" fill="currentColor" aria-hidden="true">
            <path d="M12 3a9 9 0 1 0 9 9c0-.46-.04-.92-.1-1.36a5.39 5.39 0 0 1-4.4 2.26 5.4 5.4 0 0 1-3.14-9.8c-.44-.06-.9-.1-1.36-.1z" />
          </svg>
        </button>
        <button class="home__tool" :aria-label="t('services.more')" @click="more = true">
          <van-icon name="ellipsis" size="20" />
        </button>
      </div>
    </header>

    <div class="jb-page__body jb-page__body--with-tabbar">
      <van-pull-refresh v-model="refreshing" @refresh="onRefresh">
        <div class="home__content">
          <!-- 服务 / JVM 进程 切换 -->
          <div class="seg">
            <button type="button" class="seg__item" :class="{ 'seg__item--on': mode === 'services' }" @click="mode = 'services'">{{ t('svc.modeServices') }}</button>
            <button type="button" class="seg__item" :class="{ 'seg__item--on': mode === 'jvm' }" @click="mode = 'jvm'">{{ t('svc.modeJvm') }}</button>
          </div>

          <!-- JVM 进程 tab：内容在切换条下方，首页头部保持不动 -->
          <jvm-page v-if="mode === 'jvm'" embedded />

          <template v-else>
          <!-- 概览卡 -->
          <section class="hero">
            <div class="hero__top">
              <div>
                <div class="hero__label">{{ t('home.runningLabel') }}</div>
                <div class="hero__big">
                  {{ running }}<span class="hero__big-total">/ {{ total }}</span>
                </div>
              </div>
              <van-icon name="chart-trending-o" size="28" class="hero__icon" />
            </div>
            <div class="hero__stats">
              <div class="hero__stat">
                <span>CPU</span>
                <b>{{ cpuPct ? cpuPct.toFixed(0) + '%' : '—' }}</b>
              </div>
              <div class="hero__stat">
                <span>{{ t('monitor.memory') }}</span>
                <b>{{ memPct ? memPct.toFixed(0) + '%' : '—' }}</b>
              </div>
              <div class="hero__stat">
                <span>{{ t('home.host') }}</span>
                <b class="hero__stat-ellipsis">{{ hostName }}</b>
              </div>
            </div>
          </section>

          <!-- 快捷入口 -->
          <section class="tiles">
            <button type="button" class="tile" @click="router.push('/terminal')">
              <span class="tile__icon tile__icon--indigo"><van-icon name="desktop-o" size="22" /></span>
              <span class="tile__label">{{ t('terminal.title') }}</span>
            </button>
            <button type="button" class="tile" @click="router.push('/files')">
              <span class="tile__icon tile__icon--amber">
                <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">
                  <path fill="currentColor" d="M10 4H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-8l-2-2z" />
                </svg>
              </span>
              <span class="tile__label">{{ t('files.title') }}</span>
            </button>
            <button type="button" class="tile" @click="router.push('/monitor')">
              <span class="tile__icon tile__icon--teal"><van-icon name="chart-trending-o" size="22" /></span>
              <span class="tile__label">{{ t('monitor.title') }}</span>
            </button>
            <button type="button" class="tile" @click="router.push('/settings')">
              <span class="tile__icon tile__icon--rose"><van-icon name="setting-o" size="22" /></span>
              <span class="tile__label">{{ t('settings.title') }}</span>
            </button>
          </section>

          <!-- 服务 -->
          <div class="jb-section">
            <div class="jb-section__title">
              {{ t('services.title') }}
              <span class="jb-section__sub">{{ total }}</span>
            </div>
            <div class="home__section-tools">
              <van-uploader
                v-model="importFiles"
                accept=".zip,application/zip"
                :max-count="1"
                :readonly="importing"
                :after-read="onImport"
              >
                <button type="button" class="home__section-tool" :disabled="importing">
                  <van-loading v-if="importing" size="13" />
                  <van-icon v-else name="upload-o" size="14" />
                  {{ importing ? importPct + '%' : t('svc.importZip') }}
                </button>
              </van-uploader>
              <button type="button" class="home__section-tool" @click="more = true">
                <van-icon name="apps-o" size="14" />
                {{ t('home.batchActions') }}
              </button>
            </div>
          </div>

          <van-loading v-if="store.loading && !store.loaded" class="home__loading" size="22" />
          <van-empty v-else-if="!total" :description="t('services.empty')" image="default" />
          <template v-for="g in groups" :key="g.name">
            <div v-if="g.name && store.grouped.length > 1" class="home__group">{{ g.name }}</div>
            <div
              v-for="s in g.items"
              :key="s.sid || s.name"
              class="home__svc"
              @touchstart.passive="pressStart(s, $event)"
              @touchmove.passive="pressCancel"
              @touchend="pressEnd"
              @touchcancel="pressCancel"
              @click.capture="suppressClickAfterPress"
              @contextmenu.prevent="openSvcMore(s)"
            >
              <service-card :service="s" @open="openConsole" />
            </div>
          </template>

          <!-- 新增服务 / 导入 -->
          <button type="button" class="add-card" @click="router.push({ path: '/service-config' })">
            <van-icon name="plus" size="18" />
            <span>{{ t('svc.add') }}</span>
            <small>{{ t('svc.addTip') }}</small>
          </button>
          <div v-if="total" class="home__press-hint">{{ t('svc.longPressHint') }}</div>

          <div v-if="!wsOpen" class="home__offline">
            <van-icon name="warning-o" />
            {{ t('console.disconnected') }}
          </div>
          </template>
        </div>
      </van-pull-refresh>
    </div>

    <app-tabbar />
    <van-action-sheet
      v-model:show="more"
      :actions="actions"
      :cancel-text="t('common.cancel')"
      close-on-click-action
      @select="onMore"
    />
    <van-action-sheet
      v-model:show="svcMore"
      :actions="svcActions"
      :cancel-text="t('common.cancel')"
      :description="svcTarget?.name"
      close-on-click-action
      @select="onSvcMore"
    />
  </div>
</template>

<script setup lang="ts">
  import { computed, onActivated, onMounted, onUnmounted, ref } from 'vue';
  import { useRouter } from 'vue-router';
  import { useI18n } from 'vue-i18n';
  import { closeToast, showConfirmDialog, showFailToast, showLoadingToast, showSuccessToast, showToast } from 'vant';
  import { canStop } from '@/common/status';
  import AppTabbar from '@/components/AppTabbar.vue';
  import JvmPage from '@/views/Jvm.vue';
  import ServiceCard from '@/components/ServiceCard.vue';
  import { ServiceApi } from '@/api/services';
  import { getServerInfo, pct } from '@/api/monitor';
  import { useServiceStore } from '@/stores/services';
  import { useAppStore } from '@/stores/app';
  import { useUserStore } from '@/stores/user';
  import { ws } from '@/common/ws';
  import { saveBlob, uploadFile } from '@/common/upload';
  import { MsgEvent } from '@/types';
  import type { MsgData, ServiceInstance } from '@/types';
  import type {UploaderFileListItem } from 'vant';

defineOptions({ name: 'ServicesPage' });
const { t } = useI18n();
const router = useRouter();
const store = useServiceStore();
const app = useAppStore();
const user = useUserStore();
const more = ref(false);
const refreshing = ref(false);
/** 顶部切换：服务 / JVM 进程 */
const mode = ref<'services' | 'jvm'>('services');

const groups = computed(() => store.grouped);
const total = computed(() => store.flat.length);
const running = computed(() => store.flat.filter(s => s.status === 'RUNNING' || s.status === 'ATTACHED').length);
const wsOpen = computed(() => app.wsState === 'open');

const hello = computed(() => {
  const h = new Date().getHours();
  const key = h < 6 ? 'night' : h < 12 ? 'morning' : h < 18 ? 'afternoon' : 'evening';
  return t(`home.${key}`, { name: user.displayName });
});

// 资源概览：进入页面与回到前台时刷新，之后每 15s 轮询一次
const info = ref<Awaited<ReturnType<typeof getServerInfo>> | null>(null);
const cpuPct = computed(() => pct(info.value?.cpu.used, info.value?.cpu.total));
const memPct = computed(() => pct(info.value?.mem.used, info.value?.mem.total));
const hostName = computed(() => info.value?.sys.computerName || t('services.localHost'));
let poll: ReturnType<typeof setInterval> | null = null;
async function loadInfo() {
  try {
    info.value = await getServerInfo();
  } catch {
    /* 静默 */
  }
}


const actions = computed(() => [
  { name: t('services.startAll'), key: 'startAll', disabled: !store.startable.length },
  { name: t('services.stopAll'), key: 'stopAll', color: '#ef4444', disabled: !store.stoppable.length },
  { name: t('services.restartAll'), key: 'restartAll' },
]);

function onStatus(data: MsgData) {
  if (data.sid) store.setStatus(data.sid, data.body);
}
function onReconnect() {
  store.reload();
}
const offStatus = ws.on(MsgEvent.SERVER_STATUS, onStatus);
const offReconnect = ws.on(MsgEvent.RECONNECTED, onReconnect);
ws.connect();

async function onRefresh() {
  await Promise.all([store.reload(), loadInfo()]);
  refreshing.value = false;
}

function openConsole(s: ServiceInstance) {
  if (!s.sid) return;
  router.push({ name: 'Console', params: { sid: s.sid } });
}

// ---------- 单个服务：长按 / 右键菜单 ----------
const svcMore = ref(false);
const svcTarget = ref<ServiceInstance | null>(null);
let pressTimer: ReturnType<typeof setTimeout> | null = null;
let pressFired = false;
let pressTarget: ServiceInstance | null = null;
let suppressClick = false;
function pressStart(s: ServiceInstance, _e: TouchEvent) {
  pressFired = false;
  pressTarget = null;
  if (pressTimer) clearTimeout(pressTimer);
  pressTimer = setTimeout(() => {
    pressTimer = null;
    pressFired = true;
    pressTarget = s;
  }, 550);
}
function pressCancel() {
  if (pressTimer) clearTimeout(pressTimer);
  pressTimer = null;
  pressFired = false;
}
/**
 * 松手时才弹出操作面板：面板若在手指仍按住时出现，松手产生的 click 会落在遮罩上（或卡片上），
 * 导致面板刚弹出就被关闭 / 直接跳进控制台。
 */
function pressEnd() {
  const target = pressFired ? pressTarget : null;
  pressCancel();
  if (target) openSvcMore(target);
}
/** 长按已触发时吞掉随后的 click，避免卡片 @click 打开控制台 */
function suppressClickAfterPress(e: Event) {
  if (!suppressClick) return;
  suppressClick = false;
  e.stopPropagation();
  e.preventDefault();
}
function openSvcMore(s: ServiceInstance) {
  suppressClick = true;
  svcTarget.value = s;
  svcMore.value = true;
  // 长按松手后浏览器会合成一次 click，此时遮罩已出现，click 会落到遮罩上并把面板关掉。
  // 卡片上的 click.capture 监听不到遮罩上的 click，因此在 document 捕获阶段一次性吞掉它。
  // 只吞遮罩目标（用户主动点操作项不吞），并在 250ms 后自动移除，避免影响后续正常点击。
  const swallow = (e: MouseEvent) => {
    const target = e.target as HTMLElement | null;
    if (target?.classList?.contains('van-overlay')) {
      e.stopPropagation();
      e.preventDefault();
    }
    document.removeEventListener('click', swallow, true);
    suppressClick = false;
  };
  document.addEventListener('click', swallow, true);
  setTimeout(() => {
    document.removeEventListener('click', swallow, true);
    suppressClick = false;
  }, 250);
}
const svcActions = computed(() => {
  const s = svcTarget.value;
  return [
    { name: t('svc.openConsole'), key: 'console', disabled: !s?.sid },
    { name: t('svc.edit'), key: 'edit' },
    { name: t('svc.exportZip'), key: 'export' },
    { name: t('svc.delete'), key: 'delete', color: '#ef4444' },
  ];
});
async function onSvcMore(action: { key: string }) {
  const s = svcTarget.value;
  if (!s) return;
  const name = s.name || '';
  if (action.key === 'console') {
    openConsole(s);
  } else if (action.key === 'edit') {
    router.push({ path: '/service-config', query: s.sid ? { sid: s.sid } : undefined });
  } else if (action.key === 'export') {
    try {
      const blob = await ServiceApi.exportService(name, s.host || undefined);
      saveBlob(blob, `${name}.zip`);
      showSuccessToast(t('svc.exportDone', { name }));
    } catch {
      showFailToast(t('svc.exportFailed'));
    }
  } else if (action.key === 'delete') {
    if (s.status !== 'STOPPED') {
      showToast(t('svc.deleteRunning', { name }));
      return;
    }
    try {
      await showConfirmDialog({
        title: t('svc.delete'),
        message: t('svc.deleteConfirm'),
        confirmButtonText: t('common.confirm'),
        confirmButtonColor: '#ef4444',
      });
    } catch {
      return;
    }
    try {
      await ServiceApi.deleteService([s]);
      showSuccessToast(t('svc.deleted'));
      await store.reload();
    } catch {
      // 已提示
    }
  }
}

// ---------- 导入 zip ----------
const importFiles = ref<UploaderFileListItem[]>([]);
const importing = ref(false);
const importPct = ref(0);
async function onImport(item: UploaderFileListItem | UploaderFileListItem[]) {
  const first = Array.isArray(item) ? item[0] : item;
  const file = first?.file;
  if (!file || importing.value) return;
  const name = file.name.replace(/\.zip$/i, '');
  // 后端导入是异步的：同名服务运行中会在上传完成后被拒绝（只通过 NOTICE 通知），上传接口本身返回成功。
  // 这里提前拦截，避免先弹"导入成功"再被拒绝。
  const running = store.flat.find(s => s.name === name && canStop(s.status));
  if (running) {
    showFailToast(t('svc.importRunning', { name }));
    importFiles.value = [];
    return;
  }
  const host = store.grouped.length === 1 ? store.grouped[0].items[0]?.host || undefined : undefined;
  importing.value = true;
  importPct.value = 0;
  const toast = showLoadingToast({ message: t('svc.importStart', { name }), forbidClick: true, duration: 0 });
  try {
    await uploadFile(file, {
      uploadMode: 'service',
      dstPath: `.cache/temp/${name}`,
      clusterHost: host,
      onProgress: (sent, total) => {
        const pctDone = total ? Math.min(100, Math.floor((sent / total) * 100)) : 0;
        importPct.value = pctDone;
        toast.message = `${t('svc.importStart', { name })} ${pctDone}%`;
      },
    });
    closeToast();
    showSuccessToast(t('svc.importDone'));
    await store.reload();
  } catch (e) {
    closeToast();
    showFailToast(e instanceof Error && e.message ? e.message : t('svc.importFailed'));
  } finally {
    importing.value = false;
    importFiles.value = [];
  }
}

async function onMore(action: { key: string }) {
  const map = {
    startAll: () => ServiceApi.start(store.startable),
    stopAll: () => ServiceApi.stop(store.stoppable),
    restartAll: () => ServiceApi.restart(store.flat),
  } as const;
  const run = map[action.key as keyof typeof map];
  if (!run) return;
  try {
    await showConfirmDialog({ message: t(`services.${action.key}Tip`) });
  } catch {
    return;
  }
  try {
    await run();
    showSuccessToast(t('services.sent'));
  } catch {
    // 已提示
  }
}

function onVisibility() {
  if (document.visibilityState === 'visible') {
    store.reload();
    loadInfo();
  }
}

onMounted(() => {
  if (!store.loaded) store.reload();
  loadInfo();
  
  poll = setInterval(loadInfo, 15000);
  document.addEventListener('visibilitychange', onVisibility);
});
onActivated(() => {
  store.reload();
});
onUnmounted(() => {
  offStatus();
  offReconnect();
  if (poll) clearInterval(poll);
  pressCancel();
  document.removeEventListener('visibilitychange', onVisibility);
});
</script>

<style scoped>
.home__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 16px 8px;
  padding-top: calc(14px + env(safe-area-inset-top, 0px));
  flex-shrink: 0;
}
.home__who {
  display: flex;
  align-items: center;
  gap: 12px;
}
.home__avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: var(--jb-gradient);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 18px;
  overflow: hidden;
  box-shadow: var(--jb-shadow);
}
.home__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.home__hi {
  font-size: 17px;
  font-weight: 700;
  color: var(--jb-text);
}
.home__sub {
  margin-top: 2px;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.home__tools {
  display: flex;
  gap: 8px;
}
.home__tool {
  width: 40px;
  height: 40px;
  border: none;
  border-radius: 50%;
  background: var(--jb-card-bg);
  color: var(--jb-text-2);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: var(--jb-shadow);
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.home__tool:active {
  transform: scale(0.94);
}
.home__content {
  padding: 6px 16px 12px;
}

/* 概览卡 */
.hero {
  position: relative;
  overflow: hidden;
  padding: 20px 20px 18px;
  border-radius: 22px;
  background: var(--jb-gradient);
  color: #fff;
  box-shadow: 0 14px 34px -14px rgba(79, 110, 247, 0.55);
}
.hero::after {
  content: '';
  position: absolute;
  right: -40px;
  top: -60px;
  width: 180px;
  height: 180px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.12);
}
.hero__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  position: relative;
}
.hero__label {
  font-size: 12px;
  opacity: 0.85;
  letter-spacing: 0.04em;
}
.hero__big {
  margin-top: 4px;
  font-size: 38px;
  font-weight: 800;
  line-height: 1;
  letter-spacing: -0.02em;
}
.hero__big-total {
  font-size: 18px;
  font-weight: 600;
  opacity: 0.7;
  margin-left: 6px;
}
.hero__icon {
  opacity: 0.9;
}
.hero__stats {
  position: relative;
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid rgba(255, 255, 255, 0.22);
}
.hero__stat span {
  display: block;
  font-size: 11px;
  opacity: 0.8;
}
.hero__stat b {
  display: block;
  margin-top: 2px;
  font-size: 15px;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 快捷入口 */
.tiles {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
  margin-top: 14px;
}
.tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 14px 4px 12px;
  border: none;
  border-radius: 18px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
  transition: transform 0.12s ease;
}
.tile:active {
  transform: scale(0.95);
}
.tile__icon {
  width: 44px;
  height: 44px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
}
.tile__icon--indigo {
  background: rgba(79, 110, 247, 0.14);
  color: #4f6ef7;
}
.tile__icon--amber {
  background: rgba(245, 158, 11, 0.16);
  color: #d97706;
}
.tile__icon--teal {
  background: rgba(34, 193, 195, 0.16);
  color: #0d9488;
}
.tile__icon--rose {
  background: rgba(244, 63, 94, 0.14);
  color: #e11d48;
}
.tile__label {
  font-size: 12px;
  font-weight: 500;
  color: var(--jb-text);
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.home__group {
  padding: 6px 6px 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--jb-text-2);
}
.home__svc + .home__svc,
.home__group + .home__svc {
  margin-top: 10px;
}
.home__loading {
  display: flex;
  justify-content: center;
  padding: 30px;
}
.home__offline {
  margin-top: 16px;
  padding: 12px;
  border-radius: 14px;
  text-align: center;
  font-size: 12px;
  color: var(--jb-warn);
  background: var(--jb-card-bg);
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
}
.seg {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 4px;
  margin-bottom: 14px;
  padding: 4px;
  border-radius: 14px;
  background: var(--jb-fill);
}
.seg__item {
  height: 34px;
  border: none;
  border-radius: 11px;
  background: transparent;
  color: var(--jb-text-2);
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}
.seg__item--on {
  color: var(--jb-brand);
  background: var(--jb-card-bg);
  box-shadow: 0 2px 8px -2px rgba(29, 41, 66, 0.18);
}
.home__section-tools {
  display: flex;
  gap: 8px;
}
.home__section-tool {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 28px;
  padding: 0 10px;
  border: 1px solid var(--jb-line);
  border-radius: 999px;
  background: var(--jb-card-bg);
  color: var(--jb-text-2);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.home__section-tool:disabled {
  opacity: 0.6;
}
.home__section-tools :deep(.van-uploader) {
  display: block;
}
.home__section-tools :deep(.van-uploader__wrapper) {
  display: block;
}
.home__section-tools :deep(.van-uploader__upload) {
  display: block;
  width: auto;
  height: auto;
  margin: 0;
}
.add-card {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  margin-top: 12px;
  padding: 16px;
  border: 1.5px dashed var(--jb-line);
  border-radius: 18px;
  background: transparent;
  color: var(--jb-brand);
  font-size: 14px;
  font-weight: 700;
  cursor: pointer;
}
.add-card small {
  flex-basis: 100%;
  font-size: 12px;
  font-weight: 400;
  color: var(--jb-text-3);
}
.home__press-hint {
  padding: 12px 4px 0;
  text-align: center;
  font-size: 11px;
  color: var(--jb-text-3);
}
</style>

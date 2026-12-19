<template>
  <div class="jb-page monitor">
    <van-nav-bar :title="t('monitor.title')" left-arrow fixed placeholder :border="false" @click-left="back">
      <template #right>
        <van-popover
          v-if="hostOptions.length > 1"
          :actions="hostActions"
          :theme="app.dark ? 'dark' : 'light'"
          trigger="click"
          placement="bottom-end"
          @select="onHostSelect"
        >
          <template #reference>
            <span class="monitor__nav-host">
              <van-icon name="cluster-o" size="16" />
              <span class="monitor__nav-host-name">{{ currentHostName }}</span>
              <van-icon name="arrow-down" size="12" />
            </span>
          </template>
        </van-popover>
        <van-icon name="replay" size="20" class="monitor__nav-btn" @click="reload(true)" />
      </template>
    </van-nav-bar>

    <div class="monitor__body">
      <van-pull-refresh v-model="refreshing" @refresh="reload(false)">
        <!-- 工具条：历史时间范围 + 自动刷新 -->
        <section class="monitor__card monitor__toolbar">
          <div class="monitor__ranges" role="tablist" :aria-label="t('monitorExt.range')">
            <button
              v-for="r in RANGES"
              :key="r"
              type="button"
              role="tab"
              class="monitor__range"
              :class="{ 'is-active': range === r }"
              :aria-selected="range === r"
              @click="setRange(r)"
            >{{ rangeLabel(r) }}</button>
          </div>
          <div class="monitor__refresh">
            <span class="monitor__refresh-label">{{ t('monitorExt.autoRefresh') }}</span>
            <van-switch :model-value="autoRefresh" size="20px" :aria-label="t('monitorExt.autoRefresh')" @update:model-value="setAutoRefresh" />
            <button type="button" class="monitor__interval" :class="{ 'is-disabled': !autoRefresh }" :disabled="!autoRefresh" @click="intervalPicker = true">
              {{ t('monitorExt.everyN', { n: interval }) }}
              <van-icon name="arrow-down" size="12" />
            </button>
          </div>
        </section>

        <!-- 历史趋势（echarts） -->
        <monitor-chart :title="t('monitorExt.cpuHistory')" :series="cpuSeries" :empty="!history.length" :empty-text="historyEmptyText" />
        <monitor-chart :title="t('monitorExt.memHistory')" :hint="memHint" :series="memSeries" :empty="!history.length" :empty-text="historyEmptyText" />
        <monitor-chart :title="t('monitorExt.jvmHistory')" :hint="jvmHint" :series="jvmSeries" :empty="!history.length" :empty-text="historyEmptyText" />

        <!-- 实时指标 -->
        <div class="monitor__section">{{ t('monitorExt.live') }}</div>
        <div v-if="!server && loading" class="monitor__center">
          <van-loading size="24" vertical>{{ t('common.loading') }}</van-loading>
        </div>
        <van-empty v-else-if="!server" image="error" :description="errorText || t('monitor.loadFailed')">
          <van-button size="small" type="primary" round @click="reload(true)">{{ t('files.retry') }}</van-button>
        </van-empty>
        <template v-else>
          <!-- CPU -->
          <section class="monitor__card">
            <div class="monitor__card-head">
              <span class="monitor__card-title">{{ t('monitor.cpu') }}</span>
              <span class="monitor__hint">{{ t('monitor.cores', { n: server.cpu.cpuNum }) }}</span>
            </div>
            <div class="monitor__cpu">
              <van-circle
                :current-rate="cpuUsed"
                :rate="cpuUsed"
                :speed="80"
                :stroke-width="90"
                size="112px"
                layer-color="var(--monitor-track)"
                :color="ringColor(cpuUsed)"
              >
                <div class="monitor__ring">
                  <b>{{ cpuUsed.toFixed(1) }}%</b>
                  <span>{{ t('monitor.user') }}</span>
                </div>
              </van-circle>
              <div class="monitor__cpu-stats">
                <div class="monitor__stat">
                  <span>{{ t('monitor.user') }}</span>
                  <b>{{ cpuUser.toFixed(1) }}%</b>
                </div>
                <div class="monitor__stat">
                  <span>{{ t('monitor.sys') }}</span>
                  <b>{{ cpuSys.toFixed(1) }}%</b>
                </div>
                <div class="monitor__stat">
                  <span>{{ t('monitor.idle') }}</span>
                  <b>{{ cpuFree.toFixed(1) }}%</b>
                </div>
              </div>
            </div>
          </section>

          <!-- 内存 -->
          <section class="monitor__card">
            <div class="monitor__card-head">
              <span class="monitor__card-title">{{ t('monitor.memory') }}</span>
              <span class="monitor__hint">{{ formatBytes(server.mem.used) }} / {{ formatBytes(server.mem.total) }}</span>
            </div>
            <van-progress :percentage="memPct" :show-pivot="true" :color="ringColor(memPct)" :track-color="'var(--monitor-track)'" stroke-width="8" :pivot-text="memPct.toFixed(1) + '%'" />
            <div class="monitor__legend">
              <span>{{ t('monitor.used', { v: formatBytes(server.mem.used) }) }}</span>
              <span>{{ t('monitor.total', { v: formatBytes(server.mem.total) }) }}</span>
            </div>

            <div class="monitor__card-head monitor__card-head--sub">
              <span class="monitor__card-title">{{ t('monitor.heap') }}</span>
              <span class="monitor__hint">{{ heapUsed }} / {{ heapMax }}</span>
            </div>
            <van-progress :percentage="heapPct" :show-pivot="true" :color="ringColor(heapPct)" :track-color="'var(--monitor-track)'" stroke-width="8" :pivot-text="heapPct.toFixed(1) + '%'" />
          </section>

          <!-- 磁盘 -->
          <section v-if="disks.length" class="monitor__card">
            <div class="monitor__card-head">
              <span class="monitor__card-title">{{ t('monitor.disks') }}</span>
            </div>
            <div v-for="(d, i) in disks" :key="i" class="monitor__disk">
              <div class="monitor__disk-head">
                <span class="monitor__disk-name">{{ d.dirName }}</span>
                <span class="monitor__hint">{{ d.typeName || d.sysTypeName }}</span>
              </div>
              <van-progress :percentage="clampPct(d.usage)" :show-pivot="true" :color="ringColor(clampPct(d.usage))" :track-color="'var(--monitor-track)'" stroke-width="6" :pivot-text="clampPct(d.usage).toFixed(0) + '%'" />
              <div class="monitor__legend">
                <span>{{ t('monitor.diskFree', { free: d.free, total: d.total }) }}</span>
              </div>
            </div>
          </section>

          <!-- JVM -->
          <van-cell-group inset :title="t('monitor.jvmInfo')" class="monitor__group">
            <van-cell :title="t('monitor.name')" :value="server.jvm.name || '—'" />
            <van-cell :title="t('monitor.version')" :value="server.jvm.version || '—'" />
            <van-cell :title="t('monitor.startTime')" :value="fmtTime(server.jvm.startTime)" />
            <van-cell :title="t('monitor.runTime')" :value="fmtDuration(server.jvm.runTime)" />
            <van-cell :title="t('monitor.home')" :label="server.jvm.home" :value="''" />
            <van-cell v-if="server.jvm.inputArgs" :title="t('monitor.args')" :label="server.jvm.inputArgs" :value="''" />
          </van-cell-group>

          <!-- 系统 -->
          <van-cell-group inset :title="t('monitor.sysInfo')" class="monitor__group">
            <van-cell :title="t('monitor.computerName')" :value="sys.computerName || '—'" />
            <van-cell :title="t('monitor.osName')" :value="sys.osName || '—'" />
            <van-cell :title="t('monitor.osArch')" :value="sys.osArch || '—'" />
            <van-cell v-if="sys.userDir" :title="t('monitor.userDir')" :label="sys.userDir" :value="''" />
          </van-cell-group>
          <div class="monitor__updated">{{ t('monitor.updatedAt', { t: updatedAt }) }}</div>
        </template>
      </van-pull-refresh>
    </div>

    <van-action-sheet
      v-model:show="intervalPicker"
      :actions="intervalActions"
      :title="t('monitorExt.refreshInterval')"
      close-on-click-action
      @select="onIntervalSelect"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, onActivated, onDeactivated, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { ActionSheet, Popover, Switch } from 'vant';
import type { ActionSheetAction, PopoverAction } from 'vant';
import { useAppStore } from '@/stores/app';
import { ServiceApi } from '@/api/services';
import { formatBytes, getMonitorHistory, getServerInfo, pct, type MonitorHistory, type ServerInfo } from '@/api/monitor';
import MonitorChart, { type MonitorChartSeries } from '@/components/MonitorChart.vue';
import type { ClusterHost } from '@/types';

defineOptions({ name: 'MonitorPage' });
const router = useRouter();
const { t } = useI18n();
const app = useAppStore();

/** 历史时间范围（分钟），与 PC 端一致：最近30分钟 / 1小时 / 6小时 */
const RANGES = [30, 60, 360] as const;
type RangeMin = (typeof RANGES)[number];
const INTERVALS = [3, 5, 10, 15, 30, 60];
const STORAGE_AUTO = 'jb-monitor-auto-refresh';
const STORAGE_INTERVAL = 'jb-monitor-interval';

function readNumber(key: string, fallback: number, min: number, max: number) {
  const n = Number(localStorage.getItem(key));
  return Number.isFinite(n) && n >= min && n <= max ? n : fallback;
}

const server = ref<ServerInfo | null>(null);
const loading = ref(true);
const refreshing = ref(false);
const errorText = ref('');
const updatedAt = ref('');
const host = ref('');
const clusterHosts = ref<ClusterHost[]>([]);
const hostOptions = computed(() => {
  if (!clusterHosts.value.length) return [];
  return [{ host: '', name: t('services.localHost') }, ...clusterHosts.value.map(h => ({ host: h.host, name: h.name || h.host }))];
});
const currentHostName = computed(() => hostOptions.value.find(h => h.host === host.value)?.name || t('services.localHost'));
const hostActions = computed<PopoverAction[]>(() => hostOptions.value.map(h => ({ text: h.name, disabled: h.host === host.value })));
function onHostSelect(_action: PopoverAction, index: number) {
  const item = hostOptions.value[index];
  if (item) selectHost(item.host);
}

// ---------- 自动刷新 ----------
const autoRefresh = ref(localStorage.getItem(STORAGE_AUTO) !== '0');
/** 轮询间隔（秒），3–60 */
const interval = ref(readNumber(STORAGE_INTERVAL, 5, 3, 60));
const intervalPicker = ref(false);
const intervalActions = computed<ActionSheetAction[]>(() =>
  INTERVALS.map(n => ({ name: t('monitorExt.everyN', { n }), disabled: n === interval.value })),
);
function onIntervalSelect(_action: ActionSheetAction, index: number) {
  const n = INTERVALS[index];
  if (n) setAutoRefresh(true, n);
}
function setAutoRefresh(on: boolean, sec = interval.value) {
  autoRefresh.value = on;
  interval.value = sec;
  localStorage.setItem(STORAGE_AUTO, on ? '1' : '0');
  localStorage.setItem(STORAGE_INTERVAL, String(sec));
}

// ---------- 历史趋势 ----------
const range = ref<RangeMin>(30);
const history = ref<MonitorHistory[]>([]);
const historyLoading = ref(false);
let hseq = 0;

function rangeLabel(r: number) {
  if (r <= 30) return t('monitorExt.range30m');
  if (r <= 60) return t('monitorExt.range1h');
  return t('monitorExt.range6h');
}

/** 拉取 [now - range, now] 的历史采样；my 为本轮序号，过期响应丢弃 */
async function loadHistory(clusterNode: string, my: number) {
  historyLoading.value = true;
  const end = Date.now();
  const start = end - range.value * 60000;
  try {
    const r = await getMonitorHistory(start, end, clusterNode);
    if (my !== hseq) return;
    history.value = Array.isArray(r) ? [...r].sort((a, b) => a.sampleTime - b.sampleTime) : [];
  } catch {
    if (my === hseq) history.value = [];
  } finally {
    if (my === hseq) historyLoading.value = false;
  }
}
function setRange(r: RangeMin) {
  if (r === range.value) return;
  range.value = r;
  history.value = [];
  loadHistory(host.value, ++hseq);
}

function pct2(part?: number, total?: number) {
  return Math.round(pct(part, total) * 100) / 100;
}
function clampPct(v?: number) {
  if (typeof v !== 'number' || !Number.isFinite(v)) return 0;
  return Math.max(0, Math.min(100, v));
}
/** cpu* 字段已是百分比；采样点缺失时按 null 断线 */
function cpuLine(pick: (m: MonitorHistory) => number | undefined): [number, number | null][] {
  return history.value.map(m => {
    const v = pick(m);
    return [m.sampleTime, typeof v === 'number' && Number.isFinite(v) ? clampPct(v) : null];
  });
}
function byteLine(used: (m: MonitorHistory) => number | undefined, total: (m: MonitorHistory) => number | undefined): [number, number | null][] {
  return history.value.map(m => {
    const u = used(m);
    const tt = total(m);
    return [m.sampleTime, typeof u === 'number' && tt ? pct2(u, tt) : null];
  });
}
const cpuSeries = computed<MonitorChartSeries[]>(() => [
  { name: t('monitor.user'), color: '--jb-brand', data: cpuLine(m => m.cpuUsed) },
  { name: t('monitor.sys'), color: '--jb-brand-2', data: cpuLine(m => m.cpuSys) },
  { name: t('monitor.idle'), color: '--jb-ok', data: cpuLine(m => m.cpuFree) },
]);
const memSeries = computed<MonitorChartSeries[]>(() => [{ name: t('monitorExt.used'), color: '--jb-brand', data: byteLine(m => m.memUsed, m => m.memTotal) }]);
const jvmSeries = computed<MonitorChartSeries[]>(() => [{ name: t('monitorExt.used'), color: '--jb-brand-2', data: byteLine(m => m.jvmUsed, m => m.jvmTotal) }]);
const memHint = computed(() => {
  const m = history.value[history.value.length - 1];
  return m ? `${formatBytes(m.memUsed)} / ${formatBytes(m.memTotal)}` : '';
});
const jvmHint = computed(() => {
  const m = history.value[history.value.length - 1];
  return m ? `${formatBytes(m.jvmUsed)} / ${formatBytes(m.jvmTotal)}` : '';
});
const historyEmptyText = computed(() => (historyLoading.value ? t('common.loading') : t('monitorExt.noHistory')));

// ---------- 实时指标 ----------
const sys = computed(() => server.value?.sys || {});
const disks = computed(() => server.value?.sysFiles || []);
const cpuUsed = computed(() => pct(server.value?.cpu.used, server.value?.cpu.total));
const cpuUser = computed(() => pct(server.value?.cpu.used, server.value?.cpu.total));
const cpuSys = computed(() => pct(server.value?.cpu.sys, server.value?.cpu.total));
const cpuFree = computed(() => pct(server.value?.cpu.free, server.value?.cpu.total));
const memPct = computed(() => pct(server.value?.mem.used, server.value?.mem.total));
/** JVM 已用 = total - free；上限用 max（未设置时为 total） */
const heapUsedBytes = computed(() => Math.max(0, (server.value?.jvm.total || 0) - (server.value?.jvm.free || 0)));
const heapMaxBytes = computed(() => server.value?.jvm.max || server.value?.jvm.total || 0);
const heapUsed = computed(() => formatBytes(heapUsedBytes.value));
const heapMax = computed(() => formatBytes(heapMaxBytes.value));
const heapPct = computed(() => pct(heapUsedBytes.value, heapMaxBytes.value));

function ringColor(p: number) {
  if (p >= 90) return 'var(--jb-danger)';
  if (p >= 75) return 'var(--jb-warn)';
  return 'var(--jb-brand)';
}

function pad(n: number) {
  return String(n).padStart(2, '0');
}
function fmtTime(ts?: number) {
  if (!ts) return '—';
  const d = new Date(ts);
  if (Number.isNaN(d.getTime())) return '—';
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
}
function fmtDuration(ms?: number) {
  if (!ms || ms < 0) return '—';
  let sec = Math.floor(ms / 1000);
  const d = Math.floor(sec / 86400);
  sec %= 86400;
  const h = Math.floor(sec / 3600);
  sec %= 3600;
  const m = Math.floor(sec / 60);
  sec %= 60;
  const parts: string[] = [];
  if (d) parts.push(`${d}d`);
  if (h) parts.push(`${h}h`);
  if (m) parts.push(`${m}m`);
  parts.push(`${sec}s`);
  return parts.join(' ');
}

// ---------- 刷新调度 ----------
let timer: ReturnType<typeof setInterval> | null = null;
let seq = 0;
let active = true;
let lastReloadAt = 0;

/** 每轮同时重拉实时指标 + 历史趋势 */
async function reload(manual: boolean) {
  const my = ++seq;
  lastReloadAt = Date.now();
  if (manual) loading.value = true;
  const node = host.value;
  void loadHistory(node, ++hseq);
  try {
    const r = await getServerInfo(node || undefined);
    if (my !== seq) return;
    if (r && r.cpu && r.mem && r.jvm) {
      server.value = r;
      errorText.value = '';
      const d = new Date();
      updatedAt.value = `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
    } else {
      errorText.value = t('monitor.loadFailed');
    }
  } catch (e: any) {
    if (my === seq) errorText.value = e?.msg || e?.message || t('monitor.loadFailed');
  } finally {
    if (my === seq) {
      loading.value = false;
      refreshing.value = false;
    }
  }
}

function selectHost(h: string) {
  if (h === host.value) return;
  host.value = h;
  server.value = null;
  history.value = [];
  reload(true);
}

function stopTimer() {
  if (timer) clearInterval(timer);
  timer = null;
}
function startTimer() {
  stopTimer();
  if (!autoRefresh.value || !active) return;
  // 页面不可见时跳过，避免后台耗电；可见时由 visibilitychange 触发一次补拉
  timer = setInterval(() => {
    if (document.visibilityState === 'visible') reload(false);
  }, interval.value * 1000);
}
watch([autoRefresh, interval], startTimer);

function onVisible() {
  if (document.visibilityState === 'visible') reload(false);
}

function back() {
  if (window.history.state?.back) router.back();
  else router.replace('/services');
}

onMounted(async () => {
  reload(true);
  startTimer();
  document.addEventListener('visibilitychange', onVisible);
  try {
    const hs = await ServiceApi.getClusterHosts();
    clusterHosts.value = Array.isArray(hs) ? hs : [];
  } catch {
    clusterHosts.value = [];
  }
});

// keep-alive 下停表 / 复表；首次挂载也会触发一次 activated，用时间戳避免与 mounted 的加载重复
onActivated(() => {
  active = true;
  if (Date.now() - lastReloadAt > 1500) reload(false);
  startTimer();
});
onDeactivated(() => {
  active = false;
  stopTimer();
});
onUnmounted(() => {
  active = false;
  seq++;
  hseq++;
  stopTimer();
  document.removeEventListener('visibilitychange', onVisible);
});
</script>

<style scoped>
.monitor {
  --monitor-track: var(--jb-fill);
}
.monitor__nav-host {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 120px;
  margin-right: 14px;
  padding: 4px 10px;
  border-radius: 999px;
  background: var(--jb-brand-soft);
  color: var(--jb-brand);
  font-size: 12px;
  font-weight: 600;
}
.monitor__nav-host-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.monitor__nav-btn {
  color: var(--jb-text);
}
.monitor__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
}
.monitor__toolbar {
  margin-top: 12px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px;
}
.monitor__ranges {
  display: flex;
  flex-shrink: 0;
  padding: 3px;
  border-radius: 12px;
  background: var(--jb-fill);
}
.monitor__range {
  appearance: none;
  border: 0;
  background: transparent;
  color: var(--jb-text-2);
  font-size: 12px;
  font-weight: 600;
  line-height: 1;
  padding: 8px 10px;
  border-radius: 9px;
  white-space: nowrap;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.monitor__range.is-active {
  background: var(--jb-card-bg);
  color: var(--jb-brand);
  box-shadow: var(--jb-shadow);
}
.monitor__refresh {
  display: flex;
  flex: 1 1 100%;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.monitor__refresh-label {
  font-size: 12px;
  color: var(--jb-text-2);
  white-space: nowrap;
}
.monitor__interval {
  appearance: none;
  border: 1px solid var(--jb-line);
  background: transparent;
  color: var(--jb-text-2);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  line-height: 1;
  padding: 7px 8px;
  border-radius: 8px;
  white-space: nowrap;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.monitor__interval.is-disabled {
  opacity: 0.5;
  cursor: default;
}
.monitor__section {
  margin: 18px 20px 10px;
  font-size: 13px;
  font-weight: 700;
  color: var(--jb-text-2);
  letter-spacing: 0.02em;
}
/* 子组件根节点会带上父级的 scope id，可直接按兄弟选择器排布趋势图卡片间距 */
.monitor__toolbar + .mchart,
.mchart + .mchart {
  margin-top: 12px;
}
.mchart + .monitor__card {
  margin-top: 12px;
}
.monitor__center {
  min-height: 60vh;
  display: flex;
  align-items: center;
  justify-content: center;
}
.monitor__card {
  margin: 0 16px;
  padding: 16px 16px 14px;
  border-radius: 18px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.monitor__card + .monitor__card {
  margin-top: 12px;
}
.monitor__card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 12px;
}
.monitor__card-head--sub {
  margin-top: 18px;
}
.monitor__card-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--jb-text);
}
.monitor__hint {
  font-size: 12px;
  color: var(--jb-text-3);
  text-align: right;
}
.monitor__cpu {
  display: flex;
  align-items: center;
  gap: 18px;
}
.monitor__ring {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  line-height: 1.25;
}
.monitor__ring b {
  font-size: 20px;
  font-weight: 700;
  color: var(--jb-text);
}
.monitor__ring span {
  font-size: 11px;
  color: var(--jb-text-3);
}
.monitor__cpu-stats {
  flex: 1;
  display: grid;
  gap: 8px;
}
.monitor__stat {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8px 12px;
  border-radius: 10px;
  background: var(--jb-card-bg-2);
  font-size: 13px;
  color: var(--jb-text-2);
}
.monitor__stat b {
  color: var(--jb-text);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}
.monitor__legend {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.monitor__disk + .monitor__disk {
  margin-top: 14px;
}
.monitor__disk-head {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 6px;
  font-size: 13px;
}
.monitor__disk-name {
  color: var(--jb-text);
  font-weight: 600;
  word-break: break-all;
}
.monitor__group {
  margin-top: 12px;
}
.monitor__group :deep(.van-cell__value) {
  flex: 0 1 auto;
  max-width: 62%;
  word-break: break-word;
}
.monitor__group :deep(.van-cell__label) {
  word-break: break-all;
  font-family: Menlo, Consolas, monospace;
  font-size: 11px;
  line-height: 1.5;
}
.monitor__updated {
  padding: 14px 0 calc(20px + env(safe-area-inset-bottom));
  text-align: center;
  font-size: 11px;
  color: var(--jb-text-3);
}
</style>

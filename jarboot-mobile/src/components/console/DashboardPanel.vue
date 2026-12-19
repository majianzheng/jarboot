<template>
  <Popup
    :show="show"
    position="bottom"
    class="dash"
    :close-on-click-overlay="false"
    :safe-area-inset-bottom="false"
    @update:show="onUpdateShow"
    @closed="emit('closed')"
  >
    <div class="dash__sheet">
      <header class="dash__head">
        <div class="dash__title-row">
          <div class="dash__titles">
            <div class="dash__title">
              {{ t('consoleDash.title') }}
              <span class="dash__live" :class="running ? 'dash__live--on' : 'dash__live--off'">
                <span class="jb-dot" :class="running ? 'jb-dot--running' : ''" />
                {{ running ? t('consoleDash.live') : t('consoleDash.paused') }}
              </span>
            </div>
            <div class="dash__sub">{{ serviceTitle }}<template v-if="updatedAt"> · {{ t('consoleDash.updatedAt', { time: fmtTime(updatedAt) }) }}</template></div>
          </div>
          <button class="dash__close" :aria-label="t('common.close')" @click="close">
            <Icon name="cross" size="20" />
          </button>
        </div>
      </header>

      <Tabs v-model:active="tab" class="dash__tabs" swipeable color="var(--jb-brand)" title-active-color="var(--jb-text)" title-inactive-color="var(--jb-text-3)" line-width="20">
        <Tab name="overview" :title="t('consoleDash.tabOverview')">
          <div class="dash__pane">
            <div v-if="!data" class="dash__empty">{{ t('consoleDash.noData') }}</div>
            <template v-else>
              <div class="dash__tiles">
                <div class="dash__tile">
                  <span>{{ t('consoleDash.activeThreads') }}</span>
                  <b>{{ runnable }}<small>/{{ data.threads.length }}</small></b>
                  <i>{{ t('consoleDash.activeThreadsSub') }}</i>
                </div>
                <div class="dash__tile">
                  <span>{{ t('consoleDash.cpu') }}</span>
                  <b :class="cpuClass(cpu)">{{ fmtPercent(cpu) }}</b>
                  <i>Σ {{ t('consoleDash.tabThreads') }}.cpu</i>
                </div>
                <div class="dash__tile">
                  <span>{{ t('consoleDash.heap') }}</span>
                  <b>{{ mb(heap.used) }}<small>/{{ mb(heap.total) }}</small></b>
                  <Progress :percentage="percent(heap.used, heap.total)" :color="memColor(percent(heap.used, heap.total))" track-color="var(--jb-fill)" stroke-width="6" :show-pivot="false" class="dash__bar" />
                </div>
                <div class="dash__tile">
                  <span>{{ t('consoleDash.nonHeap') }}</span>
                  <b>{{ mb(nonHeap.used) }}<small>/{{ mb(nonHeap.total) }}</small></b>
                  <Progress :percentage="percent(nonHeap.used, nonHeap.total)" :color="memColor(percent(nonHeap.used, nonHeap.total))" track-color="var(--jb-fill)" stroke-width="6" :show-pivot="false" class="dash__bar" />
                </div>
              </div>

              <div class="dash__section">
                <div class="dash__section-title">{{ t('consoleDash.memoryPools') }}</div>
                <div v-if="!pools.length" class="dash__empty">{{ t('consoleDash.noData') }}</div>
                <div v-for="p in pools" :key="p.key" class="dash__pool">
                  <div class="dash__pool-head">
                    <span class="dash__pool-tag" :class="`dash__pool-tag--${p.group}`">{{ poolLabel(p.group) }}</span>
                    <span class="dash__pool-name">{{ p.entry.name || p.entry.type || t('consoleDash.na') }}</span>
                    <span class="dash__pool-val">{{ t('consoleDash.poolUnit', { used: mb(p.entry.used), limit: p.limit > 0 ? mb(p.limit) : t('consoleDash.na') }) }}</span>
                  </div>
                  <Progress :percentage="percent(p.entry.used, p.limit)" :color="memColor(percent(p.entry.used, p.limit))" track-color="var(--jb-fill)" stroke-width="6" :show-pivot="false" />
                </div>
              </div>

              <div class="dash__section">
                <div class="dash__section-title">{{ t('consoleDash.gcTitle') }}</div>
                <GcInfo :items="data.gcInfos" />
              </div>
            </template>
          </div>
        </Tab>

        <Tab name="threads" :title="t('consoleDash.tabThreads')">
          <div class="dash__pane">
            <ThreadTable v-if="data" :threads="data.threads" />
            <div v-else class="dash__empty">{{ t('consoleDash.noData') }}</div>
          </div>
        </Tab>

        <Tab name="runtime" :title="t('consoleDash.tabRuntime')">
          <div class="dash__pane">
            <RuntimeInfo v-if="data" :info="data.runtimeInfo" />
            <div v-else class="dash__empty">{{ t('consoleDash.noData') }}</div>
          </div>
        </Tab>

        <Tab name="gc" :title="t('consoleDash.tabGc')">
          <div class="dash__pane">
            <GcInfo v-if="data" :items="data.gcInfos" />
            <div v-else class="dash__empty">{{ t('consoleDash.noData') }}</div>
          </div>
        </Tab>
      </Tabs>
    </div>
  </Popup>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { Icon, Popup, Progress, Tab, Tabs } from 'vant';
import type { DashboardResult, MemoryEntry } from '@/common/notice';
import ThreadTable from './ThreadTable.vue';
import RuntimeInfo from './RuntimeInfo.vue';
import GcInfo from './GcInfo.vue';
import { countState, cpuClass, fmtPercent, fmtTime, heapTotal, limitOf, mb, memClass, nonHeapTotal, percent, sumCpu } from './format';

const props = defineProps<{
  show: boolean;
  data: DashboardResult | null;
  serviceTitle: string;
  running: boolean;
  updatedAt: number;
}>();
const emit = defineEmits<{ (e: 'update:show', v: boolean): void; (e: 'closed'): void; (e: 'close'): void }>();
const { t } = useI18n();

const tab = ref<'overview' | 'threads' | 'runtime' | 'gc'>('overview');

const cpu = computed(() => (props.data ? sumCpu(props.data.threads) : 0));
const runnable = computed(() => (props.data ? countState(props.data.threads, 'RUNNABLE') : 0));
const heap = computed(() => (props.data ? heapTotal(props.data) : { used: 0, total: 0 }));
const nonHeap = computed(() => (props.data ? nonHeapTotal(props.data) : { used: 0, total: 0 }));

type Group = 'heap' | 'nonheap' | 'buffer';
const pools = computed(() => {
  const d = props.data;
  if (!d) return [];
  const mk = (group: Group, list: MemoryEntry[]) =>
    list.map((entry, i) => ({ key: `${group}-${entry.name || entry.type || i}`, group, entry, limit: limitOf(entry) }));
  return [...mk('heap', d.memoryInfo.heap), ...mk('nonheap', d.memoryInfo.nonheap), ...mk('buffer', d.memoryInfo.buffer_pool)];
});

function poolLabel(group: Group) {
  if (group === 'heap') return t('consoleDash.poolHeap');
  if (group === 'nonheap') return t('consoleDash.poolNonHeap');
  return t('consoleDash.poolBuffer');
}

function memColor(p: number) {
  const c = memClass(p);
  return c === 'mem-hot' ? 'var(--jb-danger)' : c === 'mem-warn' ? 'var(--jb-warn)' : 'var(--jb-ok)';
}

function onUpdateShow(v: boolean) {
  emit('update:show', v);
  if (!v) emit('close');
}

function close() {
  onUpdateShow(false);
}
</script>

<style scoped>
.dash {
  height: 100%;
  width: 100%;
  background: var(--jb-page-bg);
  display: flex;
  flex-direction: column;
}
.dash__sheet {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding-top: var(--van-safe-area-top, 0px);
}
.dash__head {
  padding: 10px 14px 6px;
  background: var(--jb-card-bg);
  border-bottom: 1px solid var(--jb-line);
  flex-shrink: 0;
}
.dash__title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.dash__titles {
  min-width: 0;
}
.dash__title {
  font-size: 16px;
  font-weight: 700;
  color: var(--jb-text);
  display: flex;
  align-items: center;
  gap: 8px;
}
.dash__live {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 999px;
}
.dash__live--on {
  color: var(--jb-ok);
  background: rgba(16, 185, 129, 0.12);
}
.dash__live--off {
  color: var(--jb-text-3);
  background: var(--jb-fill);
}
.dash__sub {
  margin-top: 2px;
  font-size: 12px;
  color: var(--jb-text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.dash__close {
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
  flex-shrink: 0;
}
.dash__tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--jb-page-bg);
}
.dash__tabs :deep(.van-tabs__wrap) {
  flex-shrink: 0;
  background: var(--jb-card-bg);
}
.dash__tabs :deep(.van-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
}
.dash__pane {
  padding: 12px 14px calc(16px + var(--jb-safe-bottom));
}
.dash__empty {
  padding: 28px 0;
  text-align: center;
  color: var(--jb-text-3);
  font-size: 13px;
}
.dash__tiles {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.dash__tile {
  padding: 12px;
  border-radius: 14px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
  min-width: 0;
}
.dash__tile > span {
  display: block;
  font-size: 11px;
  color: var(--jb-text-3);
}
.dash__tile b {
  display: block;
  margin-top: 4px;
  font-size: 20px;
  font-weight: 700;
  color: var(--jb-text);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.dash__tile b.cpu-ok {
  color: var(--jb-ok);
}
.dash__tile b.cpu-mid {
  color: var(--jb-purple);
}
.dash__tile b.cpu-hot {
  color: var(--jb-danger);
}
.dash__tile small {
  font-size: 12px;
  font-weight: 500;
  color: var(--jb-text-3);
  margin-left: 3px;
}
.dash__tile i {
  display: block;
  margin-top: 2px;
  font-style: normal;
  font-size: 10px;
  color: var(--jb-text-3);
}
.dash__bar {
  margin-top: 6px;
}
.dash {
  --jb-purple: #8b5cf6;
}
html.dark .dash {
  --jb-purple: #a78bfa;
}
.dash__section {
  margin-top: 12px;
  padding: 12px;
  border-radius: 14px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.dash__section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--jb-text-2);
  margin-bottom: 10px;
}
.dash__pool {
  padding: 6px 0 10px;
}
.dash__pool + .dash__pool {
  border-top: 1px dashed var(--jb-line);
  padding-top: 10px;
}
.dash__pool-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
  font-size: 12px;
}
.dash__pool-tag {
  flex-shrink: 0;
  font-size: 10px;
  padding: 1px 6px;
  border-radius: 4px;
  background: var(--jb-fill);
  color: var(--jb-text-3);
}
.dash__pool-tag--heap {
  background: rgba(79, 110, 247, 0.12);
  color: var(--jb-brand);
}
.dash__pool-tag--nonheap {
  background: rgba(34, 193, 195, 0.14);
  color: var(--jb-brand-2);
}
.dash__pool-name {
  flex: 1;
  min-width: 0;
  color: var(--jb-text);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: Menlo, Consolas, monospace;
}
.dash__pool-val {
  flex-shrink: 0;
  color: var(--jb-text-2);
  font-variant-numeric: tabular-nums;
  font-family: Menlo, Consolas, monospace;
}
</style>

<template>
  <div class="thread-table">
    <Search
      v-model="keyword"
      shape="round"
      :placeholder="t('consoleDash.searchThreads')"
      class="thread-table__search"
    />
    <div class="thread-table__hint">
      {{ t('consoleDash.sortHint') }} · {{ shown.length }}/{{ threads.length }}
    </div>
    <div class="thread-table__grid" role="table">
      <div class="thread-table__row thread-table__row--head" role="row">
        <button class="thread-table__cell thread-table__cell--id" @click="toggleSort('id')">
          {{ t('consoleDash.colId') }}<Icon v-if="sortKey === 'id'" :name="sortIcon" />
        </button>
        <button class="thread-table__cell thread-table__cell--name" @click="toggleSort('name')">
          {{ t('consoleDash.colName') }}<Icon v-if="sortKey === 'name'" :name="sortIcon" />
        </button>
        <button class="thread-table__cell thread-table__cell--state" @click="toggleSort('state')">
          {{ t('consoleDash.colState') }}<Icon v-if="sortKey === 'state'" :name="sortIcon" />
        </button>
        <button class="thread-table__cell thread-table__cell--cpu" @click="toggleSort('cpu')">
          {{ t('consoleDash.colCpu') }}<Icon v-if="sortKey === 'cpu'" :name="sortIcon" />
        </button>
        <button class="thread-table__cell thread-table__cell--time" @click="toggleSort('time')">
          {{ t('consoleDash.colTime') }}<Icon v-if="sortKey === 'time'" :name="sortIcon" />
        </button>
      </div>
      <div v-if="!shown.length" class="thread-table__empty">{{ t('consoleDash.emptyThreads') }}</div>
      <div
        v-for="th in shown"
        :key="th.id"
        class="thread-table__row"
        :class="{ 'thread-table__row--open': expanded.has(th.id) }"
        role="row"
        @click="toggleRow(th.id)"
      >
        <div class="thread-table__cell thread-table__cell--id" role="cell">{{ th.id }}</div>
        <div class="thread-table__cell thread-table__cell--name" role="cell">
          <div class="thread-table__name">
            {{ th.name }}<i v-if="th.daemon" class="thread-table__daemon">{{ t('consoleDash.daemon') }}</i>
          </div>
          <div class="thread-table__group">{{ th.group || t('consoleDash.na') }} · prio {{ th.priority }}</div>
        </div>
        <div class="thread-table__cell thread-table__cell--state" role="cell">
          <span class="thread-table__state" :class="stateClass(th.state)">{{ th.state }}</span>
        </div>
        <div class="thread-table__cell thread-table__cell--cpu" :class="cpuClass(th.cpu)" role="cell">{{ fmtPercent(th.cpu) }}</div>
        <div class="thread-table__cell thread-table__cell--time" role="cell">{{ fmtDuration(th.time) }}</div>
      </div>
      <button v-if="shown.length < sorted.length" class="thread-table__more" @click="limit += 100">
        {{ t('consoleDash.showMore', { n: sorted.length - shown.length }) }}
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { Icon, Search } from 'vant';
import type { ThreadInfo } from '@/common/notice';
import { cpuClass, fmtDuration, fmtPercent, stateClass } from './format';

type SortKey = 'id' | 'name' | 'state' | 'cpu' | 'time';

const props = defineProps<{ threads: ThreadInfo[] }>();
const { t } = useI18n();

const keyword = ref('');
const sortKey = ref<SortKey>('cpu');
const sortDir = ref<-1 | 1>(-1);
const limit = ref(100);
const expanded = ref<Set<number>>(new Set());

const sortIcon = computed(() => (sortDir.value === 1 ? 'arrow-up' : 'arrow-down'));

const sorted = computed(() => {
  const k = keyword.value.trim().toLowerCase();
  const list = (props.threads || []).filter(
    th => !k || th.name.toLowerCase().includes(k) || th.group.toLowerCase().includes(k) || String(th.id) === k,
  );
  const dir = sortDir.value;
  const key = sortKey.value;
  return [...list].sort((a, b) => {
    switch (key) {
      case 'id':
        return (a.id - b.id) * dir;
      case 'name':
        return a.name.localeCompare(b.name) * dir;
      case 'state':
        return a.state.localeCompare(b.state) * dir;
      case 'cpu':
        return (a.cpu - b.cpu) * dir;
      default:
        return (a.time - b.time) * dir;
    }
  });
});

const shown = computed(() => sorted.value.slice(0, limit.value));

watch(keyword, () => (limit.value = 100));

function toggleSort(key: SortKey) {
  if (sortKey.value === key) sortDir.value = sortDir.value === -1 ? 1 : -1;
  else {
    // CPU / 时间默认从大到小，其余从小到大
    sortDir.value = key === 'cpu' || key === 'time' ? -1 : 1;
    sortKey.value = key;
  }
}

function toggleRow(id: number) {
  const next = new Set(expanded.value);
  if (next.has(id)) next.delete(id);
  else next.add(id);
  expanded.value = next;
}
</script>

<style scoped>
.thread-table {
  --jb-cyan: #06b6d4;
  --jb-purple: #8b5cf6;
  --jb-blue: #3b82f6;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
html.dark .thread-table {
  --jb-cyan: #22d3ee;
  --jb-purple: #a78bfa;
  --jb-blue: #60a5fa;
}
.thread-table__search {
  padding: 0 0 4px;
  background: transparent;
}
.thread-table__search :deep(.van-search__content) {
  background: var(--jb-fill);
}
.thread-table__hint {
  font-size: 11px;
  color: var(--jb-text-3);
  padding: 0 2px;
}
.thread-table__grid {
  display: flex;
  flex-direction: column;
}
.thread-table__row {
  display: grid;
  grid-template-columns: 40px minmax(0, 1fr) 92px 56px 64px;
  align-items: center;
  gap: 6px;
  padding: 7px 6px;
  border-bottom: 1px solid var(--jb-line);
  font-size: 12px;
  color: var(--jb-text-2);
}
.thread-table__row--head {
  font-size: 11px;
  color: var(--jb-text-3);
  background: var(--jb-card-bg-2);
  border-bottom: none;
  border-radius: 8px;
  padding: 0;
  overflow: hidden;
}
.thread-table__row--head .thread-table__cell {
  display: flex;
  align-items: center;
  gap: 2px;
  height: 30px;
  padding: 0 4px;
  border: none;
  background: transparent;
  font-size: 11px;
  color: inherit;
  cursor: pointer;
}
.thread-table__cell {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.thread-table__cell--cpu,
.thread-table__cell--time {
  text-align: right;
  font-variant-numeric: tabular-nums;
  font-family: Menlo, Consolas, monospace;
}
.thread-table__cell--cpu.cpu-ok,
.thread-table__state.st-runnable {
  color: var(--jb-ok);
}
.thread-table__cell--cpu.cpu-mid,
.thread-table__state.st-timed {
  color: var(--jb-purple);
}
.thread-table__cell--cpu.cpu-hot,
.thread-table__state.st-blocked {
  color: var(--jb-danger);
}
.thread-table__state.st-new {
  color: var(--jb-cyan);
}
.thread-table__state.st-waiting {
  color: var(--jb-warn);
}
.thread-table__state.st-terminated {
  color: var(--jb-blue);
}
.thread-table__state.st-unknown {
  color: var(--jb-text-3);
}
.thread-table__name {
  color: var(--jb-text);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.thread-table__row--open .thread-table__name {
  white-space: normal;
  word-break: break-all;
}
.thread-table__daemon {
  margin-left: 6px;
  font-style: normal;
  font-size: 10px;
  padding: 0 5px;
  border-radius: 4px;
  background: var(--jb-fill);
  color: var(--jb-text-3);
}
.thread-table__group {
  font-size: 11px;
  color: var(--jb-text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.thread-table__empty {
  padding: 24px 0;
  text-align: center;
  color: var(--jb-text-3);
  font-size: 13px;
}
.thread-table__more {
  margin-top: 8px;
  height: 34px;
  border: 1px solid var(--jb-line);
  border-radius: 10px;
  background: var(--jb-card-bg-2);
  color: var(--jb-brand);
  font-size: 13px;
}
</style>

<template>
  <div class="gc">
    <div v-if="!items.length" class="gc__empty">{{ t('consoleDash.noData') }}</div>
    <div v-for="(g, i) in items" :key="g.name || i" class="gc__item">
      <div class="gc__name">{{ g.name || t('consoleDash.na') }}</div>
      <div class="gc__stats">
        <div class="gc__stat">
          <span>{{ t('consoleDash.gcCount') }}</span>
          <b>{{ g.collectionCount }}</b>
        </div>
        <div class="gc__stat">
          <span>{{ t('consoleDash.gcTime') }}</span>
          <b>{{ g.collectionTime }} ms</b>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useI18n } from 'vue-i18n';
import type { GcInfo } from '@/common/notice';

defineProps<{ items: GcInfo[] }>();
const { t } = useI18n();
</script>

<style scoped>
.gc {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.gc__empty {
  padding: 24px 0;
  text-align: center;
  color: var(--jb-text-3);
  font-size: 13px;
}
.gc__item {
  padding: 12px;
  border-radius: 12px;
  background: var(--jb-card-bg-2);
}
.gc__name {
  font-size: 13px;
  font-weight: 600;
  color: var(--jb-text);
  font-family: Menlo, Consolas, monospace;
  word-break: break-all;
}
.gc__stats {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  margin-top: 8px;
}
.gc__stat span {
  display: block;
  font-size: 11px;
  color: var(--jb-text-3);
}
.gc__stat b {
  display: block;
  margin-top: 2px;
  font-size: 15px;
  color: var(--jb-brand);
  font-variant-numeric: tabular-nums;
}
</style>

<template>
  <div class="rt">
    <div class="rt__title">{{ t('consoleDash.rtTitle') }}</div>
    <div class="rt__grid">
      <div class="rt__cell rt__cell--wide">
        <span>{{ t('consoleDash.rtOs') }}</span>
        <b>{{ info.osName || t('consoleDash.na') }} {{ info.osVersion }}</b>
      </div>
      <div class="rt__cell">
        <span>{{ t('consoleDash.rtJava') }}</span>
        <b>{{ info.javaVersion || t('consoleDash.na') }}</b>
      </div>
      <div class="rt__cell">
        <span>{{ t('consoleDash.rtProcessors') }}</span>
        <b>{{ info.processors || t('consoleDash.na') }}</b>
      </div>
      <div class="rt__cell">
        <span>{{ t('consoleDash.rtLoad') }}</span>
        <b>{{ info.systemLoadAverage >= 0 ? info.systemLoadAverage.toFixed(2) : t('consoleDash.na') }}</b>
      </div>
      <div class="rt__cell">
        <span>{{ t('consoleDash.rtUptime') }}</span>
        <b>{{ info.uptime > 0 ? fmtDuration(info.uptime * 1000) : t('consoleDash.na') }}</b>
      </div>
      <div class="rt__cell rt__cell--wide">
        <span>{{ t('consoleDash.rtJavaHome') }}</span>
        <b class="rt__mono">{{ info.javaHome || t('consoleDash.na') }}</b>
      </div>
      <div class="rt__cell rt__cell--wide">
        <span>{{ t('consoleDash.rtTime') }}</span>
        <b>{{ fmtTime(info.timestamp) }}</b>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useI18n } from 'vue-i18n';
import type { RuntimeInfo } from '@/common/notice';
import { fmtDuration, fmtTime } from './format';

defineProps<{ info: RuntimeInfo }>();
const { t } = useI18n();
</script>

<style scoped>
.rt__title {
  font-size: 13px;
  font-weight: 600;
  color: var(--jb-text-2);
  margin-bottom: 8px;
}
.rt__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.rt__cell {
  padding: 10px 12px;
  border-radius: 12px;
  background: var(--jb-card-bg-2);
  min-width: 0;
}
.rt__cell--wide {
  grid-column: 1 / -1;
}
.rt__cell span {
  display: block;
  font-size: 11px;
  color: var(--jb-text-3);
}
.rt__cell b {
  display: block;
  margin-top: 3px;
  font-size: 13px;
  font-weight: 600;
  color: var(--jb-text);
  word-break: break-all;
}
.rt__mono {
  font-family: Menlo, Consolas, monospace;
  font-weight: 500;
}
</style>

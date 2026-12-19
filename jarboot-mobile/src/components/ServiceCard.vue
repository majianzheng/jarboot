<template>
  <div class="svc-card jb-card" @click="$emit('open', service)">
    <span class="jb-dot" :class="`jb-dot--${(service.status || '').toLowerCase()}`" />
    <div class="svc-card__main">
      <div class="svc-card__name">{{ service.title || service.name }}</div>
      <div class="svc-card__meta">
        <span :class="`svc-card__state svc-card__state--${tone}`">{{ t(statusKey(service.status)) }}</span>
        <span v-if="service.pid" class="svc-card__sep">·</span>
        <span v-if="service.pid" class="svc-card__pid">PID {{ service.pid }}</span>
        <span v-if="service.pid" class="svc-card__sep">·</span>
        <span class="svc-card__host">{{ service.hostName || service.host || t('services.localHost') }}</span>
      </div>
    </div>
    <div class="svc-card__actions" @click.stop>
      <span v-if="transiting" class="svc-card__busy"><van-loading size="16" /></span>
      <button v-else-if="canStop(service.status)" class="svc-card__btn svc-card__btn--stop" @click="run('stop')">
        {{ t('services.stop') }}
      </button>
      <button v-else class="svc-card__btn svc-card__btn--start" @click="run('start')">
        <van-icon name="play" size="12" />
        {{ t('services.start') }}
      </button>
    </div>
    <van-icon name="arrow" size="16" class="svc-card__arrow" />
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { canStart, canStop, isBusy, statusKey } from '@/common/status';
import { useServiceAction } from '@/composables/service-action';
import type { ServiceInstance } from '@/types';

const props = defineProps<{ service: ServiceInstance }>();
const emit = defineEmits<{ (e: 'open', s: ServiceInstance): void }>();
const { t } = useI18n();
const { act } = useServiceAction();
const busy = ref(false);

const transiting = computed(() => busy.value || isBusy(props.service.status));
const tone = computed(() =>
  canStop(props.service.status) ? 'ok' : isBusy(props.service.status) ? 'warn' : props.service.status === 'EXITED' ? 'danger' : 'idle',
);

async function run(kind: 'start' | 'stop') {
  busy.value = true;
  try {
    await act(kind, props.service);
  } finally {
    setTimeout(() => (busy.value = false), 1500);
  }
}
</script>

<style scoped>
.svc-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 14px 14px 16px;
  cursor: pointer;
  transition: transform 0.12s ease;
}
.svc-card:active {
  transform: scale(0.985);
}
.svc-card__main {
  flex: 1;
  min-width: 0;
}
.svc-card__name {
  font-size: 16px;
  font-weight: 600;
  color: var(--jb-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.svc-card__meta {
  margin-top: 4px;
  font-size: 12px;
  color: var(--jb-text-3);
  display: flex;
  align-items: center;
  gap: 6px;
  overflow: hidden;
  white-space: nowrap;
}
.svc-card__state--ok {
  color: var(--jb-ok);
}
.svc-card__state--warn {
  color: var(--jb-warn);
}
.svc-card__state--danger {
  color: var(--jb-danger);
}
.svc-card__state--idle {
  color: var(--jb-text-2);
}
.svc-card__actions {
  display: flex;
  align-items: center;
  flex-shrink: 0;
}
.svc-card__busy {
  width: 52px;
  display: flex;
  justify-content: center;
}
.svc-card__btn {
  height: 32px;
  padding: 0 14px;
  border-radius: 10px;
  border: none;
  font-size: 13px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.svc-card__btn:active {
  transform: scale(0.95);
}
.svc-card__btn--start {
  background: var(--jb-brand-soft);
  color: var(--jb-brand);
}
.svc-card__btn--stop {
  background: var(--jb-card-bg-2);
  color: var(--jb-danger);
  box-shadow: inset 0 0 0 1px var(--jb-line);
}
.svc-card__arrow {
  color: var(--jb-text-3);
  flex: none;
}
</style>

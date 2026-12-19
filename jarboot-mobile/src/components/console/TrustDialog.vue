<template>
  <Popup :show="show" position="center" round class="trust" :close-on-click-overlay="false" @update:show="onUpdateShow">
    <div class="trust__body">
      <div class="trust__icon">
        <Icon name="warning-o" size="26" />
      </div>
      <div class="trust__title">{{ t('consoleExt.trustTitle') }}</div>
      <div class="trust__msg">{{ t('consoleExt.trustMsg', { host }) }}</div>
      <div v-if="host" class="trust__host">{{ host }}</div>
    </div>
    <div class="trust__footer">
      <button class="trust__btn" @click="onUpdateShow(false)">{{ t('common.cancel') }}</button>
      <button class="trust__btn trust__btn--ghost" @click="choose('once')">{{ t('consoleExt.trustOnce') }}</button>
      <button class="trust__btn trust__btn--primary" @click="choose('always')">{{ t('consoleExt.trustAlways') }}</button>
    </div>
  </Popup>
</template>

<script setup lang="ts">
import { useI18n } from 'vue-i18n';
import { Icon, Popup } from 'vant';

defineProps<{ show: boolean; host: string }>();
const emit = defineEmits<{ (e: 'update:show', v: boolean): void; (e: 'choose', mode: 'once' | 'always'): void }>();
const { t } = useI18n();

function onUpdateShow(v: boolean) {
  emit('update:show', v);
}

function choose(mode: 'once' | 'always') {
  emit('choose', mode);
  onUpdateShow(false);
}
</script>

<style scoped>
.trust {
  width: min(88vw, 360px);
  background: var(--jb-card-bg);
}
.trust__body {
  padding: 22px 20px 10px;
  text-align: center;
}
.trust__icon {
  width: 56px;
  height: 56px;
  margin: 0 auto 10px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: var(--jb-warn);
}
.trust__title {
  font-size: 17px;
  font-weight: 700;
  color: var(--jb-text);
}
.trust__msg {
  margin-top: 8px;
  font-size: 14px;
  line-height: 1.5;
  color: var(--jb-text-2);
}
.trust__host {
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: 10px;
  background: var(--jb-fill);
  font-family: Menlo, Consolas, monospace;
  font-size: 13px;
  color: var(--jb-text);
  word-break: break-all;
}
.trust__footer {
  display: flex;
  gap: 8px;
  padding: 16px 20px 20px;
}
.trust__btn {
  flex: 1;
  height: 40px;
  border: 1px solid var(--jb-line);
  border-radius: 12px;
  background: var(--jb-fill);
  color: var(--jb-text-2);
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
}
.trust__btn--ghost {
  border-color: var(--jb-brand);
  background: var(--jb-brand-soft);
  color: var(--jb-brand);
}
.trust__btn--primary {
  border: none;
  background: var(--jb-gradient);
  color: #fff;
}
</style>

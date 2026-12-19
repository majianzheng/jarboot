<template>
  <Popup
    :show="show"
    position="bottom"
    class="code"
    :close-on-click-overlay="false"
    :safe-area-inset-bottom="false"
    @update:show="onUpdateShow"
  >
    <div class="code__sheet">
      <header class="code__head">
        <div class="code__titles">
          <div class="code__title">{{ title || t('consoleCode.title') }}</div>
          <div class="code__sub">
            <span v-if="className">{{ t('consoleCode.className') }}: {{ className }}</span>
            <span v-if="lines.length">{{ t('consoleCode.lines', { n: lines.length }) }}</span>
            <span v-if="location">{{ t('consoleCode.location') }}: {{ location }}</span>
          </div>
        </div>
        <div class="code__actions">
          <button class="code__btn" :disabled="!source" @click="copy">
            <Icon name="description" size="16" />
            <span>{{ t('consoleCode.copy') }}</span>
          </button>
          <button class="code__btn code__btn--close" :aria-label="t('consoleExt.close')" @click="onUpdateShow(false)">
            <Icon name="cross" size="18" />
          </button>
        </div>
      </header>
      <div class="code__body">
        <div v-if="!source" class="code__empty">{{ t('consoleCode.noSource') }}</div>
        <pre v-else class="code__pre"><code><span v-for="(line, i) in lines" :key="i" class="code__line"><i class="code__ln">{{ i + 1 }}</i><span class="code__text">{{ line }}</span>{{ '\n' }}</span></code></pre>
      </div>
    </div>
  </Popup>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { useI18n } from 'vue-i18n';
import { showToast } from 'vant';
import { Icon, Popup } from 'vant';

const props = defineProps<{
  show: boolean;
  source: string;
  className?: string;
  location?: string;
  title?: string;
}>();
const emit = defineEmits<{ (e: 'update:show', v: boolean): void }>();
const { t } = useI18n();

const lines = computed(() => (props.source ? props.source.replace(/\r\n?/g, '\n').split('\n') : []));

function onUpdateShow(v: boolean) {
  emit('update:show', v);
}

async function copy() {
  const text = props.source;
  if (!text) return;
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
    } else {
      const ta = document.createElement('textarea');
      ta.value = text;
      ta.setAttribute('readonly', '');
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
    }
    showToast({ type: 'success', message: t('consoleCode.copied') });
  } catch {
    showToast({ type: 'fail', message: t('consoleCode.copyFailed') });
  }
}
</script>

<style scoped>
.code {
  height: 100%;
  width: 100%;
  background: var(--jb-card-bg);
  display: flex;
  flex-direction: column;
}
.code__sheet {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding-top: var(--van-safe-area-top, 0px);
}
.code__head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--jb-line);
  background: var(--jb-card-bg);
}
.code__titles {
  min-width: 0;
}
.code__title {
  font-size: 16px;
  font-weight: 700;
  color: var(--jb-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.code__sub {
  margin-top: 2px;
  font-size: 11px;
  color: var(--jb-text-3);
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  font-family: Menlo, Consolas, monospace;
}
.code__sub span {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.code__actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}
.code__btn {
  height: 34px;
  padding: 0 12px;
  border: none;
  border-radius: 999px;
  background: var(--jb-brand-soft);
  color: var(--jb-brand);
  font-size: 13px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  white-space: nowrap;
}
.code__btn:disabled {
  opacity: 0.5;
}
.code__btn--close {
  width: 34px;
  padding: 0;
  justify-content: center;
  background: var(--jb-fill);
  color: var(--jb-text-2);
}
.code__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: var(--jb-term-bg);
  -webkit-overflow-scrolling: touch;
}
.code__pre {
  margin: 0;
  padding: 10px 0 calc(16px + var(--jb-safe-bottom));
  font-family: Menlo, Consolas, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.6;
  color: var(--jb-term-fg);
  tab-size: 4;
  min-width: max-content;
}
.code__line {
  display: flex;
  white-space: pre;
}
.code__ln {
  flex-shrink: 0;
  width: 48px;
  padding-right: 10px;
  text-align: right;
  color: var(--jb-text-3);
  user-select: none;
  font-style: normal;
  opacity: 0.7;
}
.code__text {
  padding-right: 14px;
}
.code__empty {
  padding: 40px 0;
  text-align: center;
  color: var(--jb-text-3);
  font-size: 13px;
}
</style>

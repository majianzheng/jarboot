<template>
  <div class="jb-page">
    <van-nav-bar :title="t('about.title')" left-arrow fixed placeholder :border="false" @click-left="router.back()" />
    <div class="jb-page__body">
      <div class="about__hero">
        <div class="about__logo">J</div>
        <div class="about__name">{{ productName }}</div>
        <div class="about__ver">v{{ runtime?.version || '—' }}</div>
        <div v-if="release" class="about__tag" :class="{ 'about__tag--new': release.hasNewVersion }">
          {{ release.hasNewVersion ? t('about.hasNew', { v: release.latestVersion }) : t('about.latest') }}
        </div>
      </div>

      <van-cell-group inset :title="t('about.runtime')">
        <van-cell :title="t('about.mode')" :value="modeText" />
        <van-cell :title="t('about.machine')" :value="runtime?.machineCode || '—'" class="about__mono" />
        <van-cell :title="t('about.os')" :value="runtime ? `${runtime.os} · ${runtime.jdk}` : '—'" />
      </van-cell-group>

      <van-cell-group inset :title="t('about.links')">
        <van-cell :title="t('about.apiDoc')" is-link clickable @click="open('/api-doc/index.html')" />
        <van-cell :title="t('about.manual')" is-link clickable @click="open('https://gitee.com/majianzheng/jarboot')" />
        <van-cell :title="t('about.cli')" is-link clickable @click="open('/api/jarboot/public/serverRuntime/client-tools.zip')" />
      </van-cell-group>

      <div v-if="release && !runtime?.inDocker" class="about__upgrade jb-card">
        <div class="jb-section__title">{{ t('about.upgrade') }}</div>
        <div v-for="s in release.sources" :key="s.source" class="about__src">
          <van-icon :name="s.ok ? 'checked' : 'warning-o'" :class="s.ok ? 'about__ok' : 'about__warn'" />
          <span class="about__src-name">{{ s.source }}</span>
          <span class="about__src-ver">{{ s.ok ? s.tagName || s.version || '?' : s.error || t('about.unavailable') }}</span>
        </div>
        <div v-if="release.hasNewVersion" class="about__note">{{ t('about.upgradeTip', { v: release.latestVersion }) }}</div>
        <div class="about__actions">
          <button class="jb-btn jb-btn--ghost jb-btn--block" :disabled="checking" @click="check(true)">{{ t('about.recheck') }}</button>
          <button v-if="runtime?.dev" class="jb-btn jb-btn--block" disabled>{{ t('about.devNoUpgrade') }}</button>
          <button v-else class="jb-btn jb-btn--block" :disabled="upgrading || !release.sources.some(s => s.ok)" @click="upgrade">
            {{ upgrading ? t('about.upgrading') : t('about.onlineUpgrade') }}
          </button>
        </div>
        <div v-if="progress.length" class="about__progress">
          <div v-for="(l, i) in progress" :key="i" class="about__line">{{ l }}</div>
        </div>
      </div>

      <div v-else class="about__upgrade jb-card">
        <div class="jb-section__title">{{ t('about.upgrade') }}</div>
        <div class="about__note">{{ runtime?.inDocker ? t('about.dockerTip') : t('about.devNoUpgrade') }}</div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { showSuccessToast } from 'vant';
import { UpgradeApi, type ReleaseInfo, type ServerRuntime } from '@/api/plugins';
import { get } from '@/api/request';
import { ws } from '@/common/ws';
import { MsgEvent } from '@/types';

const { t } = useI18n();
const router = useRouter();
const runtime = ref<ServerRuntime | null>(null);
const release = ref<ReleaseInfo | null>(null);
const productName = ref('JarBoot');
const checking = ref(false);
const upgrading = ref(false);
const progress = ref<string[]>([]);
const modeText = computed(() => {
  if (!runtime.value) return '—';
  const parts = [runtime.value.inDocker ? 'Docker' : t('about.standalone')];
  if (runtime.value.dev) parts.push('Dev');
  return parts.join(' · ');
});

let off: (() => void) | null = null;
async function check(force: boolean) {
  checking.value = true;
  try {
    release.value = await UpgradeApi.check(force);
  } catch {
    /* 静默 */
  } finally {
    checking.value = false;
  }
}
async function upgrade() {
  const src = release.value?.source || 'auto';
  upgrading.value = true;
  progress.value = [];
  try {
    await UpgradeApi.online(src);
    showSuccessToast(t('about.upgradeSubmitted'));
  } catch {
    upgrading.value = false;
  }
}
function open(url: string) {
  const abs = url.startsWith('http') ? url : `${location.origin}${url}`;
  window.open(abs, '_blank');
}
function fmt(d: Date) {
  const p = (x: number) => String(x).padStart(2, '0');
  return `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
}

onMounted(async () => {
  try {
    runtime.value = await UpgradeApi.runtime();
  } catch {
    /* 静默 */
  }
  try {
    productName.value = (await get<string>('/jarboot/preferences/productName', undefined, { silent: true })) || 'JarBoot';
  } catch {
    /* 静默 */
  }
  if (!runtime.value?.dev) await check(false);
  off = ws.on(MsgEvent.UPGRADE_PROGRESS, msg => {
    try {
      const m = JSON.parse(msg.body || '');
      const texts: Record<number, string> = { 0: t('about.actInit'), 1: t('about.actVerify'), 2: t('about.actStart'), '-1': t('about.actFailed') };
      progress.value.push(`[${m.host || 'local'}] ${texts[m.action] ?? m.action}: ${m.msg || ''}`);
      if (m.action === -1 || m.action === 2) {
        upgrading.value = false;
        if (m.action === 2) showSuccessToast(t('about.upgradeDone'));
      }
    } catch {
      /* 非 JSON 忽略 */
    }
  });
});
onUnmounted(() => off?.());
</script>

<style scoped>
.about__hero {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 18px 0 22px;
}
.about__logo {
  width: 72px;
  height: 72px;
  border-radius: 22px;
  background: var(--jb-gradient);
  color: #fff;
  font-size: 38px;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 12px 28px rgba(79, 110, 247, 0.3);
}
.about__name {
  margin-top: 14px;
  font-size: 20px;
  font-weight: 800;
  color: var(--jb-text);
}
.about__ver {
  margin-top: 2px;
  font-size: 13px;
  color: var(--jb-text-3);
}
.about__tag {
  margin-top: 8px;
  padding: 3px 10px;
  border-radius: 999px;
  font-size: 12px;
  background: var(--jb-fill);
  color: var(--jb-text-2);
}
.about__tag--new {
  background: rgba(16, 185, 129, 0.12);
  color: var(--jb-ok);
}
.about__upgrade {
  margin: 20px 16px;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.about__src {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--jb-text-2);
}
.about__src-name {
  flex: 1;
}
.about__src-ver {
  font-size: 12px;
  color: var(--jb-text-3);
}
.about__ok {
  color: var(--jb-ok);
}
.about__warn {
  color: var(--jb-warn);
}
.about__note {
  font-size: 12px;
  line-height: 1.6;
  color: var(--jb-text-3);
}
.about__actions {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.about__progress {
  max-height: 180px;
  overflow: auto;
  padding: 10px;
  border-radius: 12px;
  background: var(--jb-fill);
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 11px;
  line-height: 1.6;
  color: var(--jb-text-2);
}
.about__line {
  word-break: break-all;
}
:deep(.about__mono .van-cell__value) {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
}
</style>

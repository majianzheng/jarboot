<template>
  <div class="jb-page">
    <van-nav-bar :title="t('settings.title')" left-arrow fixed placeholder :border="false" @click-left="router.back()" />
    <div class="jb-page__body">
      <van-cell-group inset :title="t('settings.general')">
        <van-cell :title="t('mine.language')" :value="langName" is-link clickable @click="langOpen = true" />
        <van-cell center :title="t('mine.theme')">
          <van-switch :model-value="app.dark" size="22" @update:model-value="app.setDark" />
        </van-cell>
      </van-cell-group>

      <van-cell-group inset :title="t('settings.system')">
        <van-cell v-for="p in pages" :key="p.key" :title="t(`settings.${p.key}`)" :icon="p.icon" is-link clickable @click="router.push({ name: 'SettingPage', params: { page: p.key } })" />
      </van-cell-group>

      <van-action-sheet
        v-model:show="langOpen"
        :actions="langActions"
        :cancel-text="t('common.cancel')"
        close-on-click-action
        @select="onLang"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { useAppStore } from '@/stores/app';
import { setLocale, type Locale } from '@/i18n';

const { t, locale } = useI18n();
const router = useRouter();
const app = useAppStore();
const langOpen = ref(false);

const pages = [
  { key: 'preference', icon: 'setting-o' },
  { key: 'system', icon: 'info-o' },
  { key: 'user', icon: 'friends-o' },
  { key: 'role', icon: 'manager-o' },
  { key: 'privilege', icon: 'lock' },
  { key: 'openApi', icon: 'link-o' },
  { key: 'trustedHosts', icon: 'shield-o', },
  { key: 'audit', icon: 'records' },
];
const langActions = computed(() => [
  { name: '中文', sub: '简体中文', lang: 'zh-CN' as Locale },
  { name: 'English', lang: 'en-US' as Locale },
]);
const langName = computed(() => (locale.value === 'zh-CN' ? '中文' : 'English'));

function onLang(a: { lang: Locale }) {
  setLocale(a.lang);
}
</script>

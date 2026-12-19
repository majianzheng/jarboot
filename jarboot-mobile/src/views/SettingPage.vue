<template>
  <div class="jb-page">
    <van-nav-bar :title="t(`settings.${page}`)" left-arrow fixed placeholder :border="false" @click-left="router.back()" />
    <div class="jb-page__body setting-body">
      <component :is="comp" v-if="comp" />
      <van-empty v-else :description="t('common.requestFailed')" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, defineAsyncComponent, type Component } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';

defineOptions({ name: 'SettingPage' });

const { t } = useI18n();
const route = useRoute();
const router = useRouter();

/** 路由 /settings/:page 的 page 参数与子页面的对应关系 */
const PAGES: Record<string, () => Promise<{ default: Component }>> = {
  preference: () => import('./settings/PreferencePage.vue'),
  system: () => import('./settings/SystemPage.vue'),
  user: () => import('./settings/UserPage.vue'),
  role: () => import('./settings/RolePage.vue'),
  privilege: () => import('./settings/PrivilegePage.vue'),
  openApi: () => import('./settings/OpenApiPage.vue'),
  trustedHosts: () => import('./settings/TrustedHostsPage.vue'),
  audit: () => import('./settings/AuditPage.vue'),
};

// 每个 page 只创建一次异步组件，切换子页面时复用
const cache: Record<string, Component> = {};

const page = computed(() => String(route.params.page || ''));
const comp = computed<Component | null>(() => {
  const loader = PAGES[page.value];
  if (!loader) return null;
  cache[page.value] ??= defineAsyncComponent(loader);
  return cache[page.value];
});

// 未知的 page 直接回到设置首页
if (!PAGES[page.value]) router.replace({ name: 'Settings' });
</script>

<style scoped>
.setting-body {
  padding-bottom: calc(16px + var(--jb-safe-bottom));
}
</style>

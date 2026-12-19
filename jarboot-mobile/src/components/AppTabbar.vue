<template>
  <van-tabbar :model-value="active" fixed placeholder safe-area-inset-bottom :border="false" @change="onChange">
    <van-tabbar-item icon="apps-o">{{ t('tab.services') }}</van-tabbar-item>
    <van-tabbar-item icon="chat-o">{{ t('tab.assistant') }}</van-tabbar-item>
    <van-tabbar-item icon="cluster-o">{{ t('tab.plugins') }}</van-tabbar-item>
    <van-tabbar-item icon="user-o">{{ t('tab.mine') }}</van-tabbar-item>
  </van-tabbar>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';

const route = useRoute();
const router = useRouter();
const { t } = useI18n();
const TABS = ['/services', '/assistant', '/plugins', '/mine'];
const active = computed(() => Math.max(0, TABS.indexOf('/' + (route.path.split('/')[1] || ''))));
function onChange(index: number | string) {
  router.push(TABS[Number(index)] || '/services');
}
</script>

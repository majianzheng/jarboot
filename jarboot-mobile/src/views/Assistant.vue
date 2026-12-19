<template>
  <div class="jb-page">
    <!-- 原生移动版插件自带头部，宿主不再重复显示标题栏 -->
    <van-nav-bar v-if="!plugin || !plugin.hasMobilePage" :title="title" fixed placeholder :border="false">
      <template #right>
        <van-icon v-if="plugin" name="ellipsis" size="20" class="assistant__more" @click="more = true" />
      </template>
    </van-nav-bar>
    <div class="jb-page__body jb-page__body--with-tabbar assistant__body">
      <plugin-host v-if="plugin" :dir="dir" :key="dir" scroll />
      <div v-else class="assistant__empty">
        <van-empty image="search" :description="t('assistant.none')">
          <van-button size="small" type="primary" round @click="router.push('/plugins')">{{ t('tab.plugins') }}</van-button>
        </van-empty>
      </div>
    </div>
    <van-action-sheet v-model:show="more" :actions="actions" cancelable close-on-click-action @select="onAction" />
    <app-tabbar />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import AppTabbar from '@/components/AppTabbar.vue';
import PluginHost from '@/components/PluginHost.vue';
import { ServiceApi } from '@/api/services';
import type { PluginInfo } from '@/types';

defineOptions({ name: 'AssistantPage' });
const { t } = useI18n();
const router = useRouter();
const list = ref<PluginInfo[]>([]);
const more = ref(false);

/** 主菜单里的“AI 助手”：自动挑选带移动页的 AI 类插件 */
const plugin = computed(() => list.value.find(p => p.hasMobilePage && /ai|chat|llm|assistant/i.test(`${p.name} ${p.showName || ''}`)));
const dir = computed(() => (plugin.value?.feDir || plugin.value?.name || '') as string);
const title = computed(() => {
  const n = plugin.value?.showName || plugin.value?.name || '';
  return n && n.length <= 6 ? n : t('tab.assistant');
});
const actions = computed(() => [{ name: t('assistant.openPlugin'), path: '/plugins' }]);

function onAction(a: { path: string }) {
  router.push(a.path);
}
onMounted(async () => {
  try {
    const r = await ServiceApi.getPlugins();
    list.value = Array.isArray(r) ? r : [];
  } catch {
    list.value = [];
  }
});
</script>

<style scoped>
.assistant__body {
  display: flex;
  flex-direction: column;
  /* 插件内部已自带 8px 底部留白，底栏由 placeholder 占位，这里不再加留白 */
  padding-bottom: 0;
}
.assistant__empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}
.assistant__more {
  color: var(--jb-text-2);
}
</style>

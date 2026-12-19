<template>
  <div class="jb-page">
    <!-- 标题栏始终由宿主提供，保证任何插件页面都能返回 -->
    <van-nav-bar :title="title" left-arrow fixed placeholder :border="false" @click-left="back" />
    <plugin-host class="plugin-page__host" :dir="dir" v-model:mode="mode" />
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import PluginHost from '@/components/PluginHost.vue';

defineOptions({ name: 'PluginPageHost' });
const route = useRoute();
const router = useRouter();

/** 插件安装目录名（由列表页 /plugins 传入） */
const dir = computed(() => String(route.params.dir || ''));
const title = computed(() => {
  const q = route.query.title;
  return q ? String(q) : dir.value;
});
const mode = ref<'mobile' | 'compat'>(route.query.mode === 'compat' ? 'compat' : 'mobile');

function back() {
  if (window.history.state?.back) router.back();
  else router.replace('/plugins');
}
</script>

<style scoped>
.plugin-page__host {
  height: 100%;
}
</style>

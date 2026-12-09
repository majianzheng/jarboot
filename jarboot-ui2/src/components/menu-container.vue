<template>
  <div class="setting-wrapper">
    <div class="menu-side" v-if="subMenus?.length">
      <el-menu :default-active="data.key" class="menu-vertical" @select="doSelect" :collapse-transition="true">
        <el-menu-item :class="{ 'is-active': data.key === conf.name }" :index="conf.name" v-for="(conf, i) in subMenus" :key="i">
          <span v-if="conf.iconUrl" class="menu-icon-mask" :style="{ '--menu-icon': `url(${conf.iconUrl})` }"></span>
          <icon-pro v-else-if="conf.icon" :icon="conf.icon"></icon-pro>
          <template #title v-if="!basic.mobileDevice">{{ menuLabel(conf) }}</template>
        </el-menu-item>
      </el-menu>
    </div>
    <div class="setting-content">
      <router-view></router-view>
    </div>
  </div>
</template>

<script lang="ts" setup>
import { reactive, watch, onMounted, computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { useBasicStore } from '@/stores';
import { menuLabelOf } from '@/common/menu-label';
import type { MenuItem } from '@/types';

const props = defineProps<{
  menu: string;
}>();

const route = useRoute();
const router = useRouter();
const basic = useBasicStore();
const { t, te } = useI18n();

/** 菜单文案：三级回退（插件 i18n → 静态 title → 内置 i18n） */
const menuLabel = (item: MenuItem): string => menuLabelOf(item, t, te);

const data = reactive({
  key: '',
});

watch(
  () => route.name,
  newValue => (data.key = newValue as string)
);

const subMenus = computed<MenuItem[]>(() => basic.menus.find(config => props.menu === config?.module)?.children || ([] as MenuItem[]));

function doSelect(name: string) {
  router.push({ name });
}

onMounted(() => {
  data.key = route.name as string;
});
</script>

<style lang="less" scoped>
@import '@/assets/main.less';
.setting-wrapper {
  display: flex;
  width: 100%;
  /* 减去顶部导航高度：侧栏与内容区以此为基准铺满，内容区内的插件页才能用 height:100% 撑满 */
  height: calc(100vh - var(--jb-header-h, 52px));
  min-height: 0;
  .menu-side {
    height: 100%;
  }
  .setting-content {
    flex: auto;
    padding: 10px;
    min-height: 0;
    overflow: auto;
    box-sizing: border-box;
  }
}
.menu-vertical {
  height: calc(100vh - 60px);
  // 插件图标（CSS mask）：与 el-icon 尺寸一致，颜色跟随菜单项文字色（激活态变色）
  .menu-icon-mask {
    width: 18px;
    height: 18px;
    margin-right: 5px;
    flex-shrink: 0;
    display: inline-block;
    background-color: currentColor;
    -webkit-mask: var(--menu-icon) center / contain no-repeat;
    mask: var(--menu-icon) center / contain no-repeat;
  }
}
</style>

<template>
  <!-- 只有一个子项的主菜单（如插件新建的「AI」）：没有可切换的兄弟项，侧栏只剩一个孤零零的入口，不显示，内容区铺满 -->
  <div class="setting-wrapper" :class="{ 'no-side': subMenus.length <= 1 }">
    <div class="menu-side" v-if="subMenus.length > 1">
      <el-menu :default-active="data.key" class="menu-vertical" @select="doSelect" :collapse-transition="true">
        <el-menu-item :class="{ 'is-active': data.key === conf.name }" :index="conf.name" v-for="(conf, i) in subMenus" :key="i">
          <span v-if="conf.iconUrl" class="menu-icon-mask" :style="{ '--menu-icon': `url(${conf.iconUrl})` }"></span>
          <icon-pro v-else-if="conf.icon" :icon="conf.icon"></icon-pro>
          <template #title v-if="!basic.mobileDevice">{{ menuLabel(conf) }}</template>
        </el-menu-item>
      </el-menu>
    </div>
    <div class="setting-content">
      <!-- 带 keepAlive 的子页（如插件声明 menu.keepAlive=true 的 AI 对话页）切到别的主菜单再回来不重建：
           流式输出、侧栏状态等都保留。容器本身被 home.vue 的 keep-alive 缓存，但缓存期间路由已切走、
           内层 router-view 会解析不到子页（Component 为空），这里继续渲染最后一个子页，避免把页面卸载 -->
      <router-view v-slot="{ Component }">
        <keep-alive>
          <component :is="pick(Component).Component" v-if="pick(Component).Component && pick(Component).keepAlive" :key="pick(Component).key" />
        </keep-alive>
        <component :is="pick(Component).Component" v-if="pick(Component).Component && !pick(Component).keepAlive" :key="pick(Component).key" />
      </router-view>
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

/**
 * 最后一个能解析到的子页；容器被 keep-alive 缓存期间（路由已切到别的主菜单）继续渲染它，不让页面被卸载。
 * 刻意不用 ref：渲染期间写响应式状态会让 router-view 递归重渲染（Maximum recursive updates）。
 */
let frozen: { Component: unknown; keepAlive: boolean; key: string } | null = null;
const EMPTY_CHILD: { Component: unknown; keepAlive: boolean; key: string } = { Component: null, keepAlive: false, key: '' };
/** 本容器自己的路由名（挂载时当前叶子路由的上一级）；内层 router-view 只按深度解析，缓存期间会把别的容器的子页也解析进来，必须排除 */
const ownContainer = route.matched.length >= 2 ? route.matched[route.matched.length - 2]?.name : undefined;

function pick(Component: unknown) {
  // 当前路由已经不属于本容器（切到了别的主菜单）：继续渲染上一个子页，不接管别人的页面
  if (!route.matched.some(r => r.name === ownContainer)) {
    return frozen ?? EMPTY_CHILD;
  }
  const key = String(route.name ?? route.path);
  if (Component) {
    frozen = { Component, keepAlive: !!route.meta.keepAlive, key };
  }
  return frozen ?? EMPTY_CHILD;
}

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
  /* 减去顶部导航（移动端再减去底部导航）：侧栏与内容区以此为基准铺满，内容区内的插件页才能用 height:100% 撑满 */
  height: calc(100vh - var(--jb-header-h, 52px) - var(--jb-bottom-nav-h, 0px));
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
  // 无侧栏时内容区即整个区域，插件页在此用 height:100% 铺满
  &.no-side .setting-content {
    display: flex;
    flex-direction: column;
    overflow: hidden;
    // 单页面主菜单（如插件新建的「AI」）：整屏页面贴边铺满，不留内边距
    padding: 0;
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

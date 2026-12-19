<script setup lang="ts">
import { RouterView, useRoute, useRouter } from 'vue-router';
import { LOGO_DARK_URL, LOGO_URL } from '@/common/CommonConst';
import { useBasicStore, useServiceStore, useUserStore } from '@/stores';
import { computed, onMounted, reactive } from 'vue';
import { useDark } from '@vueuse/core';
import { WsManager } from '@/common/WsManager';
import { pubsub } from '@/views/services/ServerPubsubImpl';
import type { MenuItem } from '@/types';
import routesConfig from '@/router/routes-config';
import StringUtil from '@/common/StringUtil';
import OAuthService from '@/services/OAuthService';
import { PAGE_JVM, PAGE_SERVICE } from '@/common/route-name-constants';
import { defer } from 'lodash';
import { useI18n } from 'vue-i18n';
import { registerPluginMenus } from '@/common/plugin-menu';
import { menuLabelOf } from '@/common/menu-label';

const { t, te } = useI18n();

const state = reactive({
  dialog: false,
  resetPassword: false,
});

// 品牌字标 261x96，跟随明暗主题切换（与 theme-switch 的 useDark 共用同一状态源）
const isDark = useDark();
const logoUrl = computed(() => (isDark.value ? LOGO_DARK_URL : LOGO_URL));

const user = useUserStore();
const route = useRoute();
const router = useRouter();
const basic = useBasicStore();
const service = useServiceStore();

router.afterEach(to => {
  const name = to.name;
  const menu = basic.subNameMap.get(name);
  if (menu) {
    menu.subName = name;
    menu.params = to.params;
    menu.query = to.query;
  }
  defer(reload);
});

function checkPermission(config: any): boolean {
  if (!user?.privileges) {
    return false;
  }
  if ('jarboot' === user.username) {
    return true;
  }
  if (config?.meta?.code) {
    return user.privileges[config.meta.code] as boolean;
  }
  return true;
}

const filterMenu = (config: any): boolean => {
  // 带路径参数的是详情页/子页面，不能作为一级菜单入口
  if (config.meta.hideMenu === true) {
    return false;
  }
  const permission = checkPermission(config);
  if (!permission) {
    return false;
  }

  const children = config.children?.filter((c: any) => checkPermission(c));
  if (config.meta.menu && !children?.length) {
    console.log(config.meta.module + '页面配置了menu却没用子路由');
    return false;
  }
  return StringUtil.isNotEmpty(config.meta.module);
};

function createMenuData(config: any) {
  let subName = '';
  const filtered = config?.children?.filter((c: any) => checkPermission(c));
  if (filtered?.length) {
    const first = filtered[0];
    subName = first.name;
  }

  const menu: MenuItem = {
    name: config.name,
    path: config.path,
    module: config.meta.module,
    icon: config.meta.icon,
    code: config.meta.code,
    subName,
  };
  if (subName) {
    menu.children = filtered.map((child: any) => {
      const menuItem = { name: child.name, path: child.path, code: child.meta.code, icon: child.meta.icon };
      basic.subNameMap.set(menuItem.name, menu);
      return menuItem;
    });
  }
  return menu;
}

async function reload() {
  if (PAGE_SERVICE === route.name) {
    await service.reload();
    return;
  }
  if (PAGE_JVM === route.name) {
    await service.reloadJvmList();
  }
}

async function visibilitychange() {
  if (basic.upgradeLoading) {
    console.info('系统升级中，忽略检验');
    return;
  }
  if (document.visibilityState === 'visible') {
    // 这里可以执行唤醒后的操作
    try {
      const curUser = await OAuthService.getCurrentUser();
      if (StringUtil.isEmpty(curUser?.username)) {
        // 登录认证过期
        location.reload();
        return;
      }
      user.setCurrentUser(curUser);
    } catch (err) {
      console.error(err);
      location.reload();
      return;
    }
    const curTimestamp = Date.now();
    if (curTimestamp - basic.latestWeak > 10000) {
      await reload();
    }
    basic.latestWeak = curTimestamp;
    WsManager.initWebsocket();
    WsManager.ping();
  } else {
    basic.latestWeak = Date.now();
  }
}

const welcome = () => {
  console.log(`%c▅▇█▓▒(’ω’)▒▓█▇▅▂`, 'color: magenta');
  console.log(`%c(灬°ω°灬) `, 'color:magenta');
  console.log(`%c（づ￣3￣）づ╭❤～`, 'color:red');
  WsManager.initWebsocket();
  pubsub.init();
  document.onvisibilitychange = visibilitychange;
};

const isActive = (menu: MenuItem): boolean => {
  if (route.name === menu.name) {
    return true;
  }
  // 插件页路由/容器子页：按 route.meta.module（所属主菜单）匹配，不依赖 subNameMap 的对象引用
  if (route.meta.module === menu.module) {
    return true;
  }
  return false;
};

/** 菜单文案：插件菜单带 i18nKey/title，内置菜单走 i18n */
const menuLabel = (menu: MenuItem): string => menuLabelOf(menu, t, te);

const goTo = (menu: any) => {
  // 仅用于高亮的菜单项：路由本身需要动态参数，菜单却没带参数时不跳转，
  // 否则 router 会抛 Missing required param 错误
  if (String(menu.path ?? '').includes(':') && !menu.params) {
    return;
  }
  if (route.name !== menu.name && !isActive(menu)) {
    router.push({ name: menu.subName || menu.name, params: menu.params, query: menu.query });
  }
};

function modifyUser() {
  state.resetPassword = false;
  state.dialog = true;
}
function resetPassword() {
  state.resetPassword = true;
  state.dialog = true;
}

function updatePrivilegeMenu() {
  const menus = routesConfig.filter(config => filterMenu(config)).map(config => createMenuData(config));
  basic.setMenus(menus);
  if (route.path === '/' && menus?.length) {
    router.push({ name: menus[0].subName || menus[0].name });
  }
  // 静态菜单装配完成后再追加插件菜单，保留权限过滤结果
  registerPluginMenus(router);
}

onMounted(() => {
  updatePrivilegeMenu();
  welcome();
});
</script>

<template>
  <main :class="{ mobile: basic.mobileDevice }">
    <header>
      <img alt="Jarboot logo" class="logo" :class="{ mobile: basic.mobileDevice }" :src="logoUrl" />
      <div class="wrapper" v-if="!basic.mobileDevice">
        <nav>
          <a v-for="(menu, i) in basic.menus" :key="i" :class="{ 'router-link-exact-active': isActive(menu) }" @click="goTo(menu)">
            <!-- 插件图标为 SVG 地址（约定 icon.svg）：用 CSS mask 渲染，颜色跟随菜单文字色（hover/激活态自动变色）；
                 <img> 做不到这一点（SVG 作为图片无法继承 currentColor） -->
            <span v-if="menu.iconUrl" class="menu-icon-mask" :style="{ '--menu-icon': `url(${menu.iconUrl})` }"></span>
            <icon-pro v-else-if="menu.icon" :icon="menu.icon"></icon-pro>
            {{ menuLabel(menu) }}
          </a>
        </nav>
      </div>
      <div style="flex: auto"></div>
      <div class="right-extra">
        <div class="tools-box">
          <div class="menu-button"></div>
          <div class="menu-button">
            <file-upload></file-upload>
          </div>
          <div class="menu-button">
            <jarboot-version></jarboot-version>
          </div>
          <div class="menu-button">
            <theme-switch></theme-switch>
          </div>
          <div class="menu-button">
            <language-switch></language-switch>
          </div>
        </div>
        <div class="user-avatar">
          <el-dropdown>
            <div style="display: flex">
              <el-avatar>
                <img v-if="user.avatar" :src="user.avatar" height="40" width="40" alt="avatar" />
                <svg-icon v-else icon="icon-panda" style="width: 26px; height: 26px" />
              </el-avatar>
              <div class="user-name">
                <span v-if="!basic.mobileDevice">{{ user.fullName || user.username }}</span>
                <icon-pro icon="ArrowDown" class="el-icon--right"></icon-pro>
              </div>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item icon="UserFilled" @click="modifyUser">{{ user.fullName || user.username }}</el-dropdown-item>
                <el-dropdown-item icon="Edit" @click="resetPassword">{{ $t('MODIFY_PWD') }}</el-dropdown-item>
                <el-dropdown-item icon="Right" @click="user.logout()">{{ $t('SIGN_OUT') }}</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </div>
    </header>
    <router-view v-slot="{ Component }">
      <transition name="slide-fade">
        <keep-alive>
          <component :is="Component" :key="route.path" v-if="route.meta.keepAlive" />
        </keep-alive>
      </transition>
      <component :is="Component" :key="route.path" v-if="!route.meta.keepAlive" />
    </router-view>
    <div v-if="basic.mobileDevice">
      <bottom-nav></bottom-nav>
    </div>
    <modify-user-dialog v-model:visible="state.dialog" :reset-password="state.resetPassword" :username="user.username"></modify-user-dialog>
  </main>
</template>
<style lang="less" scoped>
header {
  position: sticky;
  top: 0;
  display: flex;
  align-items: center;
  height: 52px;
  /* 让 1px 底边框计入 52px 高度，避免实际渲染高 53px，
     导致「100vh - 52px」的整屏页面（如设置/插件页）溢出 1px 出现最外层滚动条 */
  box-sizing: border-box;
  padding: 0 18px 0 16px;
  background: color-mix(in srgb, var(--jb-panel) 88%, transparent);
  /* backdrop-filter 会让 header 成为 fixed 子元素的包含块，
     头部组件里的 el-dialog/el-drawer 必须加 append-to-body，否则弹层只会盖住这条 52px 的头部 */
  backdrop-filter: blur(14px);
  border-bottom: 1px solid var(--jb-line-soft);
  z-index: 1000;
  .logo {
    height: 34px;
    margin: 0 10px 0 2px;
    &.mobile {
      margin: 6px 0 6px 5px;
    }
  }
  /* 导航容器撑满头部高度，菜单项的 height:100% 才有参照，
     悬停/点击的底色才是整条导航的高度而不是一行文字的高度 */
  .wrapper {
    display: flex;
    align-items: stretch;
    height: 100%;
  }
  nav {
    display: flex;
    align-items: center;
    gap: 4px;
    height: 100%;
    font-size: 13.5px;
    font-weight: 400;
    a {
      position: relative;
      display: flex;
      align-items: center;
      gap: 6px;
      height: 100%;
      padding: 0 14px;
      border-radius: 8px;
      text-decoration: none;
      color: var(--jb-text-2);
      cursor: pointer;
      transition:
        color 0.15s,
        background-color 0.15s;
      // 插件图标（CSS mask）：与 icon-pro 的 el-icon 视觉尺寸一致（16px），背景色取当前文字色
      .menu-icon-mask {
        width: 16px;
        height: 16px;
        flex-shrink: 0;
        display: inline-block;
        background-color: currentColor;
        -webkit-mask: var(--menu-icon) center / contain no-repeat;
        mask: var(--menu-icon) center / contain no-repeat;
      }
      &:hover {
        color: var(--el-text-color-primary);
        background: var(--jb-fill);
      }
      &.router-link-exact-active {
        color: var(--el-text-color-primary);
        font-weight: 600;
        background: transparent;
        cursor: default;
        &::after {
          content: '';
          position: absolute;
          left: 14px;
          right: 14px;
          bottom: -1px;
          height: 2px;
          border-radius: 2px;
          background: var(--jb-gradient);
        }
      }
      &:first-of-type {
        margin-left: 8px;
      }
    }
  }
  .right-extra {
    display: flex;
    .tools-box {
      display: flex;
      margin: auto 5px;
      border-right: 1px solid var(--jb-line-soft);
    }
    .menu-button {
      margin-right: 15px;
    }
    .user-avatar {
      margin: auto 10px;
      .el-icon--right {
        margin-left: 6px;
        position: relative;
      }
    }
  }
  ._jarboot_username {
    line-height: 40px;
  }
  .user-name {
    line-height: 40px;
    margin-left: 5px;
    :hover {
      cursor: pointer;
      color: var(--el-color-primary);
    }
  }
}
</style>

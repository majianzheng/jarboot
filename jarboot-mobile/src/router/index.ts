import { createRouter, createWebHashHistory } from 'vue-router';
import { setUnauthorizedHandler } from '@/api/request';
import { useUserStore } from '@/stores/user';

const routes = [
  { path: '/', redirect: '/services' },
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { public: true },
  },
  {
    path: '/services',
    name: 'Services',
    component: () => import('@/views/Services.vue'),
    meta: { keepAlive: true },
  },
  {
    path: '/console/:sid',
    name: 'Console',
    component: () => import('@/views/Console.vue'),
  },
  {
    path: '/terminal/:sid?',
    name: 'Terminal',
    component: () => import('@/views/Terminal.vue'),
  },
  {
    path: '/files',
    name: 'Files',
    component: () => import('@/views/Files.vue'),
  },
  {
    path: '/monitor',
    name: 'Monitor',
    component: () => import('@/views/Monitor.vue'),
  },
  {
    path: '/plugins/page/:dir',
    name: 'PluginPage',
    component: () => import('@/views/PluginPage.vue'),
  },
  {
    path: '/assistant',
    name: 'Assistant',
    component: () => import('@/views/Assistant.vue'),
    meta: { keepAlive: true },
  },
  {
    path: '/settings',
    name: 'Settings',
    component: () => import('@/views/Settings.vue'),
  },
  {
    path: '/settings/:page',
    name: 'SettingPage',
    component: () => import('@/views/SettingPage.vue'),
  },
  {
    path: '/about',
    name: 'About',
    component: () => import('@/views/About.vue'),
  },
  {
    path: '/jvm',
    name: 'Jvm',
    component: () => import('@/views/Jvm.vue'),
  },
  {
    path: '/service-config',
    name: 'ServiceConfig',
    component: () => import('@/views/ServiceConfig.vue'),
  },
  {
    path: '/plugins',
    name: 'Plugins',
    component: () => import('@/views/Plugins.vue'),
    meta: { keepAlive: true },
  },
  {
    path: '/mine',
    name: 'Mine',
    component: () => import('@/views/Mine.vue'),
    meta: { keepAlive: true },
  },
  { path: '/:pathMatch(.*)*', redirect: '/services' },
];

const router = createRouter({
  history: createWebHashHistory('/jarboot/m/'),
  routes,
  scrollBehavior: () => ({ top: 0 }),
});

router.beforeEach(async to => {
  if (to.meta.public) return true;
  const user = useUserStore();
  if (user.loggedIn === null) {
    await user.fetchUser();
  }
  if (!user.loggedIn) {
    // 回到登录页后清掉“未登录”缓存：之后每次跳转都重新校验 Cookie，
    // 这样在其他标签页登录过、或登录态恢复后可以直接进入，不会一直卡在登录页
    user.loggedIn = null;
    return { name: 'Login', query: { redirect: to.fullPath } };
  }
  return true;
});

setUnauthorizedHandler(() => {
  const user = useUserStore();
  user.loggedIn = false;
  if (router.currentRoute.value.name !== 'Login') {
    router.replace({ name: 'Login', query: { redirect: router.currentRoute.value.fullPath } });
  }
});

export default router;

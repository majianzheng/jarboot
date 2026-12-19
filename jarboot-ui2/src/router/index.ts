import { createRouter, createWebHashHistory, type RouteLocationNormalized } from 'vue-router';
import OAuthService from '@/services/OAuthService';
import StringUtil from '@/common/StringUtil';
import { useUserStore } from '@/stores';
import { PAGE_LOGIN } from '@/common/route-name-constants';
import routesConfig from '@/router/routes-config';
import CommonNotice from '@/common/CommonNotice';
import { registerPluginRoutes } from '@/common/plugin-menu';

/**
 * 插件页等动态路由是在 home.vue 挂载后才注册的。刷新时路由守卫先于注册执行，
 * 目标地址（如 /ai/plugin-ai-chat-plugin）此时匹配不到任何路由，会落成空白页。
 * 这里保证：首个导航若没匹配到路由，先等插件路由注册完成，再按最终匹配结果导航。
 */
let pluginRoutesReady: Promise<void> | null = null;
async function ensurePluginRoutes(to: RouteLocationNormalized): Promise<RouteLocationNormalized | undefined> {
  // 已能匹配到具名路由，说明是静态路由或插件路由已注册，无需等待
  if (to.matched.some(r => String(r.name ?? '') !== '')) {
    return undefined;
  }
  if (!pluginRoutesReady) {
    pluginRoutesReady = registerPluginRoutes(router).then(() => undefined);
  }
  await pluginRoutesReady;
  // 注册前匹配不到的地址现在可能有了归属：带上原 query/hash 重新定位
  const again = router.resolve({ path: to.path, query: to.query, hash: to.hash });
  return again.matched.length ? (again as RouteLocationNormalized) : undefined;
}

const router = createRouter({
  history: createWebHashHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: PAGE_LOGIN,
      component: () => import('@/views/login.vue'),
    },
    {
      path: '/win-terminal',
      name: 'win-terminal',
      component: () => import('@/views/win-terminal.vue'),
      meta: {
        keepAlive: true,
        roles: ['ROLE_ADMIN'],
      },
    },
    {
      path: '/',
      // 根路由需要稳定的 name：插件菜单等动态路由通过 addRoute(ROOT_ROUTE_NAME, …) 挂到 home.vue 之下。
      // 若用 addRoute('/', …)（第一个参数是 parent 的 name 而非 path），会新建一个同级根路由并顶掉整个 home 外壳。
      name: 'root',
      component: () => import('@/views/home.vue'),
      children: routesConfig,
    },
  ],
});

router.beforeEach(async (to, _from) => {
  if (PAGE_LOGIN === to.name) {
    return true;
  }
  const user = await OAuthService.getCurrentUser();
  if (StringUtil.isEmpty(user?.username)) {
    return { name: PAGE_LOGIN, force: true };
  }
  const userStore = useUserStore();
  userStore.setCurrentUser(user);
  if (null === userStore.avatar) {
    await userStore.fetchAvatar();
  }
  const redirected = await ensurePluginRoutes(to);
  if (redirected) {
    return redirected;
  }
  if ('/' === to.path) {
    return true;
  }
  if ('jarboot' === userStore.username) {
    // jarboot用户无需校验
    return true;
  }
  const code = to?.meta?.code as string;
  if (code) {
    if (!userStore.privileges[code]) {
      // 无权限
      CommonNotice.warn('无权限');
      return false;
    }
  }
  return true;
});

export default router;

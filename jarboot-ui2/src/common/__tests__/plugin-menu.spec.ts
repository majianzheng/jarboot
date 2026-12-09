import { beforeEach, describe, expect, it, vi } from 'vitest';
import { createMemoryHistory, createRouter, type Router } from 'vue-router';
import { createPinia, setActivePinia } from 'pinia';

// 不加载真实页面组件：动态 import 在测试里用桩替代
vi.mock('@/views/plugins/plugin-page.vue', () => ({ default: { template: '<div/>' } }));
vi.mock('@/components/menu-container.vue', () => ({ default: { template: '<div/>' } }));

const pluginsPayload = { value: [] as Array<Record<string, unknown>> };
vi.mock('@/services/PluginsService', () => ({
  default: {
    getAgentPlugins: vi.fn(() => Promise.resolve(pluginsPayload.value)),
  },
}));

import {
  PLUGIN_ROUTE_PREFIX,
  isPluginRoute,
  parseMenuDecl,
  pluginRouteName,
  registerPluginMenus,
  resetPluginMenuRegistry,
} from '../plugin-menu';
import { useBasicStore } from '@/stores';

const Stub = { template: '<div/>' };

/** 与生产一致的"缩微路由表"：根路由有 name，TOOLS 下有绝对路径子路由 /monitor 与相对路径子路由 */
function makeRouter(): Router {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        path: '/',
        name: 'root',
        component: Stub,
        children: [
          { path: '/services', name: 'service-mgr', component: Stub, meta: { module: 'SERVICES_MGR', code: 'SERVICES_MGR' } },
          {
            path: '/tools',
            name: 'tools',
            component: Stub,
            meta: { module: 'TOOLS', code: 'TOOLS' },
            children: [
              // 与 routes-config.ts 一致：monitor 是绝对路径、带 meta.module=TOOLS
              { path: '/monitor', name: 'monitor', component: Stub, meta: { module: 'TOOLS', code: 'MONITOR' } },
              { path: 'terminal', name: 'terminal', component: Stub, meta: { module: 'TOOLS', code: 'TERMINAL' } },
            ],
          },
          { path: '/plugins', name: 'plugins', component: Stub, meta: { module: 'PLUGINS', code: 'PLUGINS' } },
        ],
      },
    ],
  });
}

/** 模拟 home.vue 的静态菜单装配结果 */
function seedStaticMenus(router: Router) {
  const basic = useBasicStore();
  const tools = router.getRoutes().find(r => r.name === 'tools')!;
  basic.setMenus([
    { name: 'service-mgr', path: '/services', module: 'SERVICES_MGR' },
    { name: 'tools', path: '/tools', module: 'TOOLS', subName: 'monitor', children: [{ name: 'monitor', path: '/monitor' }, { name: 'terminal', path: 'terminal' }] },
    { name: 'plugins', path: '/plugins', module: 'PLUGINS' },
  ]);
  basic.subNameMap.set('monitor', basic.menus[1]);
  basic.subNameMap.set('terminal', basic.menus[1]);
  return tools;
}

function plugin(over: Record<string, unknown>) {
  return { id: 1, name: 'demo-plugin', fileName: 'demo-plugin.jar', type: 'server', hasPage: true, showName: '演示插件', ...over } as never;
}

beforeEach(() => {
  setActivePinia(createPinia());
  pluginsPayload.value = [];
  // 每个用例从干净的路由记忆开始，避免上一个用例的注册结果影响下一个（测试隔离）
  resetPluginMenuRegistry();
  // 插件 i18n 走 fetch：测试里返回 404，避免真实网络请求与告警
  vi.stubGlobal('fetch', vi.fn(() => Promise.resolve({ ok: false, status: 404, json: () => Promise.resolve({}) })));
});

describe('parseMenuDecl', () => {
  it('parses parent / new / title / icon / order', () => {
    expect(parseMenuDecl(plugin({ menu: '{"parent":"TOOLS","icon":"icon-plugin"}' }))).toEqual({
      parent: 'TOOLS', new: undefined, title: undefined, icon: 'icon-plugin', order: undefined,
    });
    expect(parseMenuDecl(plugin({ menu: '{"new":"MY","title":"我的","order":10}' }))).toEqual({
      parent: undefined, new: 'MY', title: '我的', icon: undefined, order: 10,
    });
  });

  it('returns null for empty, malformed or keyless declarations', () => {
    expect(parseMenuDecl(plugin({ menu: null }))).toBeNull();
    expect(parseMenuDecl(plugin({ menu: '' }))).toBeNull();
    expect(parseMenuDecl(plugin({ menu: '{not json' }))).toBeNull();
    expect(parseMenuDecl(plugin({ menu: '{"icon":"x"}' }))).toBeNull();
    expect(parseMenuDecl(plugin({ menu: '{"parent":"","new":""}' }))).toBeNull();
  });

  it('drops non-finite order and non-string fields', () => {
    const decl = parseMenuDecl(plugin({ menu: '{"parent":"TOOLS","order":"abc","icon":42,"title":7}' }));
    expect(decl).toEqual({ parent: 'TOOLS', new: undefined, title: undefined, icon: undefined, order: undefined });
  });
});

describe('route names', () => {
  it('derives stable, non-colliding route names', () => {
    expect(pluginRouteName(plugin({}))).toBe(`${PLUGIN_ROUTE_PREFIX}demo-plugin`);
    expect(isPluginRoute('plugin:demo-plugin')).toBe(true);
    expect(isPluginRoute('plugins')).toBe(false);
    expect(isPluginRoute(undefined)).toBe(false);
  });
});

describe('registerPluginMenus - submenu (menu.parent)', () => {
  it('nests under the top-level menu route, NOT under a sibling child with the same meta.module', async () => {
    // 回归：monitor 的 meta.module 也是 TOOLS，曾被误认为父菜单，导致路径变成 /monitor/plugin-xxx
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"TOOLS","icon":"icon-plugin"}' })];
    await registerPluginMenus(router);

    const page = router.getRoutes().find(r => r.name === 'plugin:demo-plugin');
    expect(page?.path).toBe('/tools/plugin-demo-plugin');
    // 解析后的子路由必须以 /tools/ 开头（绝对路径），且所属主菜单 module 正确
    expect(page?.meta.module).toBe('TOOLS');
    expect(router.resolve({ name: 'plugin:demo-plugin' }).path).toBe('/tools/plugin-demo-plugin');
  });

  it('appends the plugin as a child and keeps the built-in default landing page', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"TOOLS"}' })];
    await registerPluginMenus(router);
    const basic = useBasicStore();
    const tools = basic.menus.find(m => m.module === 'TOOLS')!;
    expect(tools.children?.map(c => c.name)).toEqual(['monitor', 'terminal', 'plugin:demo-plugin']);
    // 回归：插件不能抢占 subName，否则点顶部「工具」会直接进入插件、且插件页无法返回
    expect(tools.subName).toBe('monitor');
    expect(basic.subNameMap.get('plugin:demo-plugin')).toBe(tools);
  });

  it('is idempotent when called twice (no duplicated children)', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"TOOLS"}' })];
    await registerPluginMenus(router);
    await registerPluginMenus(router);
    const tools = useBasicStore().menus.find(m => m.module === 'TOOLS')!;
    expect(tools.children?.filter(c => c.name === 'plugin:demo-plugin')).toHaveLength(1);
  });

  it('re-creates the route when a plugin changes its declared placement', async () => {
    // 回归：registeredRoutes 曾只记录"已注册"，插件从 TOOLS 子菜单改为新建主菜单后，
    // 旧记录让路由"看起来已注册"，页面仍指向 /tools/... 而新菜单下没有路由
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"TOOLS"}' })];
    await registerPluginMenus(router);
    expect(router.getRoutes().find(r => r.name === 'plugin:demo-plugin')?.path).toBe('/tools/plugin-demo-plugin');

    pluginsPayload.value = [plugin({ menu: '{"new":"MOVED"}' })];
    await registerPluginMenus(router);
    const moved = router.getRoutes().find(r => r.name === 'plugin:demo-plugin');
    expect(moved?.path).toBe('/moved/plugin-demo-plugin');
    expect(moved?.meta.module).toBe('MOVED');
    // 旧位置不再可达
    expect(router.resolve('/tools/plugin-demo-plugin').matched.some(r => r.name === 'plugin:demo-plugin')).toBe(false);
    // 菜单同步：TOOLS 下不再有它，新菜单下有
    const basic = useBasicStore();
    expect(basic.menus.find(m => m.module === 'TOOLS')?.children?.some(c => c.name === 'plugin:demo-plugin')).toBe(false);
    expect(basic.menus.find(m => m.module === 'MOVED')?.children?.map(c => c.name)).toEqual(['plugin:demo-plugin']);
  });

  it('skips plugins whose declared parent does not exist', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"NOPE"}' })];
    await registerPluginMenus(router);
    expect(router.hasRoute('plugin:demo-plugin')).toBe(false);
    expect(warn).toHaveBeenCalled();
    warn.mockRestore();
  });
});

describe('registerPluginMenus - new top-level menu (menu.new)', () => {
  it('creates the container as a CHILD of the root route so the home shell survives', async () => {
    // 回归：addRoute('/', …) 的第一个参数是 parent 的 name 而非 path，
    // 曾新建同级根路由并顶掉整个 home.vue（顶部导航消失）
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"new":"DEMO_PLUGIN","title":"演示插件","icon":"icon-plugin","order":10}' })];
    await registerPluginMenus(router);

    const container = router.getRoutes().find(r => r.name === 'plugin-menu:DEMO_PLUGIN');
    expect(container?.path).toBe('/demo_plugin');
    // 容器必须是根路由的子路由，而不是新的根：
    // 根路由 name 仍存在且唯一，容器的路径能被根路由解析到（新根路由不会出现在 '/' 的 children 解析链上）
    const root = router.getRoutes().find(r => r.name === 'root');
    expect(root).toBeTruthy();
    expect(root?.path).toBe('/');
    // 若被误加为同级根路由，则 '/' 下不会有 /demo_plugin 这个子路径，而是另起一个根
    const asRootChild = router.resolve('/demo_plugin').matched.map(r => r.name ?? r.path);
    expect(asRootChild[0]).toBe('root');
    expect(asRootChild[asRootChild.length - 1]).toBe('plugin-menu:DEMO_PLUGIN');

    const page = router.getRoutes().find(r => r.name === 'plugin:demo-plugin');
    expect(page?.path).toBe('/demo_plugin/plugin-demo-plugin');
    expect(page?.meta.module).toBe('DEMO_PLUGIN');
  });

  it('adds a new top-level menu after built-ins, with title/subName pointing at the plugin', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"new":"DEMO_PLUGIN","title":"演示插件"}' })];
    await registerPluginMenus(router);
    const basic = useBasicStore();
    const menu = basic.menus.find(m => m.module === 'DEMO_PLUGIN')!;
    expect(menu).toMatchObject({
      module: 'DEMO_PLUGIN', title: '演示插件', subName: 'plugin:demo-plugin', path: '/demo_plugin',
    });
    // 图标走插件统一接口：未显式声明时取插件自带的 icon.svg，不再用内置 iconfont
    expect(menu.iconUrl).toContain('/demo-plugin/icon.svg');
    expect(menu.i18nKey).toBe('plugin.demo-plugin.name');
    expect(basic.menus.map(m => m.module)).toEqual(['SERVICES_MGR', 'TOOLS', 'PLUGINS', 'DEMO_PLUGIN']);
  });

  it('groups several plugins declaring the same menu.new under one top-level menu', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [
      plugin({ name: 'p-a', menu: '{"new":"SUITE","title":"套件"}' }),
      plugin({ name: 'p-b', menu: '{"new":"SUITE"}' }),
    ];
    await registerPluginMenus(router);
    const basic = useBasicStore();
    const suite = basic.menus.filter(m => m.module === 'SUITE');
    expect(suite).toHaveLength(1);
    expect(suite[0].children?.map(c => c.name)).toEqual(['plugin:p-a', 'plugin:p-b']);
    expect(suite[0].subName).toBe('plugin:p-a');
  });
});

describe('registerPluginMenus - misc', () => {
  it('ignores plugins without a page or without a declaration', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ name: 'no-page', menu: '{"parent":"TOOLS"}', hasPage: false }), plugin({ name: 'no-decl' })];
    await registerPluginMenus(router);
    expect(router.getRoutes().some(r => isPluginRoute(r.name))).toBe(false);
  });

  it('leaves menus untouched when the plugin list cannot be loaded', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
    const router = makeRouter();
    seedStaticMenus(router);
    const PluginsService = (await import('@/services/PluginsService')).default;
    (PluginsService.getAgentPlugins as unknown as { mockRejectedValueOnce: (e: Error) => void }).mockRejectedValueOnce(new Error('network'));
    await registerPluginMenus(router);
    expect(useBasicStore().menus.map(m => m.module)).toEqual(['SERVICES_MGR', 'TOOLS', 'PLUGINS']);
    warn.mockRestore();
  });
});

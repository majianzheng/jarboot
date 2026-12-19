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
  registerPluginRoutes,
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
    {
      name: 'tools',
      path: '/tools',
      module: 'TOOLS',
      subName: 'monitor',
      children: [
        { name: 'monitor', path: '/monitor' },
        { name: 'terminal', path: 'terminal' },
      ],
    },
    { name: 'plugins', path: '/plugins', module: 'PLUGINS' },
  ]);
  basic.subNameMap.set('monitor', basic.menus[1]);
  basic.subNameMap.set('terminal', basic.menus[1]);
  return tools;
}

function plugin(over: Record<string, unknown>) {
  return {
    id: 1,
    name: 'develop-help-plugin',
    fileName: 'develop-help-plugin.jar',
    type: 'server',
    hasPage: true,
    showName: '演示插件',
    ...over,
  } as never;
}

beforeEach(() => {
  setActivePinia(createPinia());
  pluginsPayload.value = [];
  // 每个用例从干净的路由记忆开始，避免上一个用例的注册结果影响下一个（测试隔离）
  resetPluginMenuRegistry();
  // 插件 i18n 走 fetch：测试里返回 404，避免真实网络请求与告警
  vi.stubGlobal(
    'fetch',
    vi.fn(() => Promise.resolve({ ok: false, status: 404, json: () => Promise.resolve({}) }))
  );
});

describe('parseMenuDecl', () => {
  it('parses parent / new / title / icon / order', () => {
    expect(parseMenuDecl(plugin({ menu: '{"parent":"TOOLS","icon":"icon-plugin"}' }))).toEqual({
      parent: 'TOOLS',
      new: undefined,
      title: undefined,
      icon: 'icon-plugin',
      order: undefined,
      keepAlive: false,
    });
    expect(parseMenuDecl(plugin({ menu: '{"new":"MY","title":"我的","order":10,"keepAlive":true}' }))).toEqual({
      parent: undefined,
      new: 'MY',
      title: '我的',
      icon: undefined,
      order: 10,
      keepAlive: true,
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
    expect(decl).toEqual({ parent: 'TOOLS', new: undefined, title: undefined, icon: undefined, order: undefined, keepAlive: false });
  });
});

describe('route names', () => {
  it('derives stable, non-colliding route names', () => {
    expect(pluginRouteName(plugin({}))).toBe(`${PLUGIN_ROUTE_PREFIX}develop-help-plugin`);
    expect(isPluginRoute('plugin:develop-help-plugin')).toBe(true);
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

    const page = router.getRoutes().find(r => r.name === 'plugin:develop-help-plugin');
    expect(page?.path).toBe('/tools/plugin-develop-help-plugin');
    // 解析后的子路由必须以 /tools/ 开头（绝对路径），且所属主菜单 module 正确
    expect(page?.meta.module).toBe('TOOLS');
    expect(router.resolve({ name: 'plugin:develop-help-plugin' }).path).toBe('/tools/plugin-develop-help-plugin');
  });

  it('appends the plugin as a child and keeps the built-in default landing page', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"TOOLS"}' })];
    await registerPluginMenus(router);
    const basic = useBasicStore();
    const tools = basic.menus.find(m => m.module === 'TOOLS')!;
    expect(tools.children?.map(c => c.name)).toEqual(['monitor', 'terminal', 'plugin:develop-help-plugin']);
    // 回归：插件不能抢占 subName，否则点顶部「工具」会直接进入插件、且插件页无法返回
    expect(tools.subName).toBe('monitor');
    expect(basic.subNameMap.get('plugin:develop-help-plugin')).toBe(tools);
  });

  it('is idempotent when called twice (no duplicated children)', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"TOOLS"}' })];
    await registerPluginMenus(router);
    await registerPluginMenus(router);
    const tools = useBasicStore().menus.find(m => m.module === 'TOOLS')!;
    expect(tools.children?.filter(c => c.name === 'plugin:develop-help-plugin')).toHaveLength(1);
  });

  it('re-creates the route when a plugin changes its declared placement', async () => {
    // 回归：registeredRoutes 曾只记录"已注册"，插件从 TOOLS 子菜单改为新建主菜单后，
    // 旧记录让路由"看起来已注册"，页面仍指向 /tools/... 而新菜单下没有路由
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"TOOLS"}' })];
    await registerPluginMenus(router);
    expect(router.getRoutes().find(r => r.name === 'plugin:develop-help-plugin')?.path).toBe('/tools/plugin-develop-help-plugin');

    pluginsPayload.value = [plugin({ menu: '{"new":"MOVED"}' })];
    await registerPluginMenus(router);
    const moved = router.getRoutes().find(r => r.name === 'plugin:develop-help-plugin');
    // 新容器里的第一个页面直接落在容器路径上
    expect(moved?.path).toBe('/moved');
    expect(router.resolve({ name: 'plugin:develop-help-plugin' }).path).toBe('/moved');
    expect(moved?.meta.module).toBe('MOVED');
    // 旧位置不再可达
    expect(router.resolve('/tools/plugin-develop-help-plugin').matched.some(r => r.name === 'plugin:develop-help-plugin')).toBe(false);
    // 菜单同步：TOOLS 下不再有它，新菜单下有
    const basic = useBasicStore();
    expect(basic.menus.find(m => m.module === 'TOOLS')?.children?.some(c => c.name === 'plugin:develop-help-plugin')).toBe(false);
    expect(basic.menus.find(m => m.module === 'MOVED')?.children?.map(c => c.name)).toEqual(['plugin:develop-help-plugin']);
  });

  it('skips plugins whose declared parent does not exist', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"parent":"NOPE"}' })];
    await registerPluginMenus(router);
    expect(router.hasRoute('plugin:develop-help-plugin')).toBe(false);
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
    // 容器与它的第一个页面（path 为空，落在容器路径上）都在解析链里
    expect(asRootChild).toContain('plugin-menu:DEMO_PLUGIN');
    expect(asRootChild[asRootChild.length - 1]).toBe('plugin:develop-help-plugin');

    const page = router.getRoutes().find(r => r.name === 'plugin:develop-help-plugin');
    // 容器里的第一个插件页面直接落在容器路径上：地址是 /demo_plugin，而不是 /demo_plugin/plugin-develop-help-plugin
    expect(page?.path).toBe('/demo_plugin');
    expect(router.resolve({ name: 'plugin:develop-help-plugin' }).path).toBe('/demo_plugin');
    expect(page?.meta.module).toBe('DEMO_PLUGIN');
    expect(page?.meta.keepAlive).toBe(false);
  });

  it('adds a new top-level menu after built-ins, with title/subName pointing at the plugin', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ menu: '{"new":"DEMO_PLUGIN","title":"演示插件"}' })];
    await registerPluginMenus(router);
    const basic = useBasicStore();
    const menu = basic.menus.find(m => m.module === 'DEMO_PLUGIN')!;
    expect(menu).toMatchObject({
      module: 'DEMO_PLUGIN',
      title: '演示插件',
      subName: 'plugin:develop-help-plugin',
      path: '/demo_plugin',
    });
    // 图标走插件统一接口：未显式声明时取插件自带的 icon.svg，不再用内置 iconfont
    expect(menu.iconUrl).toContain('/develop-help-plugin/icon.svg');
    expect(menu.i18nKey).toBe('plugin.develop-help-plugin.name');
    expect(basic.menus.map(m => m.module)).toEqual(['SERVICES_MGR', 'TOOLS', 'PLUGINS', 'DEMO_PLUGIN']);
  });

  it('groups several plugins declaring the same menu.new under one top-level menu', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ name: 'p-a', menu: '{"new":"SUITE","title":"套件"}' }), plugin({ name: 'p-b', menu: '{"new":"SUITE"}' })];
    await registerPluginMenus(router);
    const basic = useBasicStore();
    const suite = basic.menus.filter(m => m.module === 'SUITE');
    expect(suite).toHaveLength(1);
    expect(suite[0].children?.map(c => c.name)).toEqual(['plugin:p-a', 'plugin:p-b']);
    expect(suite[0].subName).toBe('plugin:p-a');
    // 第一个页面占容器路径，第二个才是子路径
    expect(router.resolve({ name: 'plugin:p-a' }).path).toBe('/suite');
    expect(router.resolve({ name: 'plugin:p-b' }).path).toBe('/suite/plugin-p-b');
  });
});

describe('registerPluginMenus - misc', () => {
  it('ignores plugins without a page (no page/index.js in the jar) or without a declaration', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
    pluginsPayload.value = [plugin({ name: 'no-page', menu: '{"parent":"TOOLS"}', hasPage: false }), plugin({ name: 'no-decl' })];
    await registerPluginMenus(router);
    expect(router.getRoutes().some(r => isPluginRoute(r.name))).toBe(false);
    expect(warn.mock.calls.some(c => String(c[0]).includes('no-page'))).toBe(true);
    warn.mockRestore();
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

describe('registerPluginRoutes - refresh on a plugin page', () => {
  it('registers plugin page routes WITHOUT touching menus (used by the router guard before home mounts)', async () => {
    // 回归：插件页路由是动态添加的，刷新时路由守卫先于 home.vue 执行，此时路由还不存在 → 白屏。
    // 守卫只能补路由，绝不能在静态菜单装配前往 store 里写菜单（否则随后会被静态菜单覆盖/相互踩踏）
    const router = makeRouter();
    seedStaticMenus(router);
    const before = JSON.parse(JSON.stringify(useBasicStore().menus));
    pluginsPayload.value = [
      plugin({ name: 'p-tool', menu: '{"parent":"TOOLS"}' }),
      plugin({ name: 'p-top', menu: '{"new":"AI","title":"AI"}' }),
      plugin({ name: 'p-nopage', menu: '{"parent":"TOOLS"}', hasPage: false }),
    ];

    expect(await registerPluginRoutes(router)).toBe(true);

    expect(router.resolve({ name: 'plugin:p-tool' }).path).toBe('/tools/plugin-p-tool');
    const top = router.getRoutes().find(r => r.name === 'plugin:p-top');
    expect(top?.path).toBe('/ai');
    expect(router.resolve({ name: 'plugin:p-top' }).path).toBe('/ai');
    expect(top?.meta.module).toBe('AI');
    expect(router.hasRoute('plugin:p-nopage')).toBe(false);
    // 菜单与 subNameMap 完全没动
    expect(useBasicStore().menus).toEqual(before);
  });

  it('works even when no static menus exist yet, and is idempotent', async () => {
    // 守卫阶段 store 还是空的：只注册路由不依赖菜单
    const router = makeRouter();
    pluginsPayload.value = [plugin({ name: 'p-tool', menu: '{"parent":"TOOLS"}' })];
    expect(await registerPluginRoutes(router)).toBe(true);
    expect(await registerPluginRoutes(router)).toBe(true);
    const routes = router.getRoutes().filter(r => r.name === 'plugin:p-tool');
    expect(routes).toHaveLength(1);
  });

  it('returns false when the plugin list cannot be loaded', async () => {
    vi.spyOn(console, 'warn').mockImplementation(() => {});
    const router = makeRouter();
    seedStaticMenus(router);
    const PluginsService = (await import('@/services/PluginsService')).default;
    (PluginsService.getAgentPlugins as unknown as { mockRejectedValueOnce: (e: Error) => void }).mockRejectedValueOnce(new Error('network'));
    expect(await registerPluginRoutes(router)).toBe(false);
    vi.restoreAllMocks();
  });

  it('still merges menus properly when registerPluginMenus runs afterwards', async () => {
    // 完整的刷新时序：守卫先补路由 → home 挂载后装配静态菜单 → 再合并插件菜单
    const router = makeRouter();
    pluginsPayload.value = [plugin({ name: 'p-top', menu: '{"new":"AI","title":"AI"}' })];
    await registerPluginRoutes(router);
    seedStaticMenus(router);
    await registerPluginMenus(router);

    const basic = useBasicStore();
    expect(basic.menus.map(m => m.module)).toEqual(['SERVICES_MGR', 'TOOLS', 'PLUGINS', 'AI']);
    expect(basic.menus.find(m => m.module === 'AI')?.children?.map(c => c.name)).toEqual(['plugin:p-top']);
    expect(router.getRoutes().filter(r => r.name === 'plugin:p-top')).toHaveLength(1);
  });
});

describe('disabled plugins (enabled = false)', () => {
  it('does not register menu / route / i18n for a disabled plugin, but keeps enabled ones', async () => {
    const fetchSpy = vi.mocked(fetch);
    fetchSpy.mockClear();
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [
      plugin({ name: 'p-off', fileName: 'p-off.jar', menu: '{"parent":"TOOLS"}', enabled: false }),
      plugin({ name: 'p-on', fileName: 'p-on.jar', menu: '{"parent":"TOOLS"}', enabled: true }),
    ];
    await registerPluginMenus(router);

    expect(router.hasRoute('plugin:p-off')).toBe(false);
    expect(router.hasRoute('plugin:p-on')).toBe(true);
    const tools = useBasicStore().menus.find(m => m.module === 'TOOLS')!;
    expect(tools.children?.map(c => c.name)).toEqual(['monitor', 'terminal', 'plugin:p-on']);
    // 禁用的插件不拉取 i18n（fetch 只会为启用的插件发起）
    const urls = fetchSpy.mock.calls.map(c => String(c[0]));
    expect(urls.some(u => u.includes('/p-on/'))).toBe(true);
    expect(urls.some(u => u.includes('/p-off/'))).toBe(false);
  });

  it('removes the route of a plugin that gets disabled later, and drops an emptied plugin top-level menu', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ name: 'p-top', menu: '{"new":"AI","title":"AI"}' })];
    await registerPluginMenus(router);
    expect(router.hasRoute('plugin:p-top')).toBe(true);
    expect(router.hasRoute('plugin-menu:AI')).toBe(true);

    // 控制台里点了「禁用」后重新装配：页面路由与已经空掉的主菜单容器一起移除，直达 /ai 不再可达
    pluginsPayload.value = [plugin({ name: 'p-top', menu: '{"new":"AI","title":"AI"}', enabled: false })];
    await registerPluginMenus(router);
    expect(router.hasRoute('plugin:p-top')).toBe(false);
    expect(router.hasRoute('plugin-menu:AI')).toBe(false);
    expect(router.resolve('/ai').matched.some(r => r.name === 'plugin-menu:AI')).toBe(false);
    expect(useBasicStore().menus.some(m => m.module === 'AI')).toBe(false);
  });

  it('treats a missing enabled field as enabled (older backend)', async () => {
    const router = makeRouter();
    seedStaticMenus(router);
    pluginsPayload.value = [plugin({ name: 'p-legacy', menu: '{"parent":"TOOLS"}' })];
    await registerPluginMenus(router);
    expect(router.hasRoute('plugin:p-legacy')).toBe(true);
  });
});

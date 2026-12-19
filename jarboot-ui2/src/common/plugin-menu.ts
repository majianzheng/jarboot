import type { RouteRecordRaw, Router } from 'vue-router';
import type { MenuItem, PluginInfo, PluginMenuDecl } from '@/types';
import { useBasicStore } from '@/stores';
import PluginsService from '@/services/PluginsService';
import routesConfig from '@/router/routes-config';
import { i18n, HOST_MESSAGES } from '@/common/i18n-instance';
import { loadPluginI18n, mergePluginMessagesDeep, resolvePluginIcon, PLUGIN_I18N_NAME_KEY, PLUGIN_I18N_ROOT } from '@/common/plugin-assets';
import { pluginPageDir } from '@/views/plugins/plugin-utils';

/** 插件页路由名前缀，保证与静态路由名不冲突 */
export const PLUGIN_ROUTE_PREFIX = 'plugin:';
/** 插件新建主菜单的容器路由名前缀 */
export const PLUGIN_MENU_PREFIX = 'plugin-menu:';

/** 已注册的路置：路由名 -> 所在容器名。用于避免重复 addRoute，并能在插件"换了挂载位置"时重建路由 */
const registeredRoutes = new Map<string, string>();

/** 插件页路由名：plugin:<name>，name 为插件代号（不含 .jar） */
export function pluginRouteName(plugin: PluginInfo): string {
  return `${PLUGIN_ROUTE_PREFIX}${plugin.name}`;
}

/** 插件新建主菜单的容器路由名 */
export function pluginMenuRouteName(module: string): string {
  return `${PLUGIN_MENU_PREFIX}${module}`;
}

/** 根路由（home.vue）的 name：动态路由必须挂到它之下才能保留顶部导航外壳 */
export const ROOT_ROUTE_NAME = 'root';

/**
 * 插件文案在主界面 i18n 中的命名空间：`plugin.<插件代号>.<key>`（定义见 plugin-assets）。
 * 每个插件一个命名空间，插件之间不会互相覆盖；与主界面的 key 也天然不冲突。
 * 插件的 i18n/zh-CN.json 里直接写扁平 key（如 {"name": "演示插件"}），加载时自动挂到该命名空间下。
 */
export { PLUGIN_I18N_ROOT, PLUGIN_I18N_NAME_KEY };

/** 取某插件某 key 的完整 i18n key，如 plugin.demo-plugin.name */
export function pluginI18nKey(pluginName: string, key: string = PLUGIN_I18N_NAME_KEY): string {
  return `${PLUGIN_I18N_ROOT}.${pluginName}.${key}`;
}

/** 清空路由记忆（仅供单测做用例隔离；运行时的插件变更由位置比对自动处理） */
export function resetPluginMenuRegistry() {
  registeredRoutes.clear();
}

/** 解析后端透传的菜单声明 JSON，非法或为空返回 null */
export function parseMenuDecl(plugin: PluginInfo): PluginMenuDecl | null {
  if (!plugin.menu) {
    return null;
  }
  try {
    const raw = JSON.parse(plugin.menu) as PluginMenuDecl;
    const parent = typeof raw.parent === 'string' && raw.parent ? raw.parent : undefined;
    const isNew = typeof raw.new === 'string' && raw.new ? raw.new : undefined;
    if (!parent && !isNew) {
      return null;
    }
    const str = (v: unknown) => (typeof v === 'string' && v ? v : undefined);
    return {
      parent,
      new: isNew,
      title: str(raw.title),
      icon: str(raw.icon),
      order: typeof raw.order === 'number' && Number.isFinite(raw.order) ? raw.order : undefined,
      keepAlive: raw.keepAlive === true,
    };
  } catch {
    return null;
  }
}

/** 插件页宿主：运行期加载插件 jar 内的 page/index.js 并直接渲染（不使用 iframe） */
const pluginPageComponent = () => import('@/views/plugins/plugin-page.vue');
/** 带左侧子菜单的容器（与"工具""设置"一致） */
const menuContainerComponent = () => import('@/components/menu-container.vue');

/** 当前路由是否为插件页（供菜单高亮判断） */
export function isPluginRoute(name: unknown): boolean {
  return typeof name === 'string' && name.startsWith(PLUGIN_ROUTE_PREFIX);
}

/**
 * 为单个插件注册页面路由。
 * 关键：插件页必须挂在"容器路由"之下，才能渲染在 menu-container 的 router-view 里（左侧子菜单不消失）。
 * - 子菜单：容器即父菜单路由（如 TOOLS），path 为 /<父path>/plugin-<name>
 * - 新主菜单：容器为插件新建的 /<module> 路由
 * 返回所在容器的路由名；失败返回 null。
 */
function addPluginRoute(router: Router, decl: PluginMenuDecl, plugin: PluginInfo): string | null {
  const pageName = pluginRouteName(plugin);
  let containerName: string;
  let pagePath: string;
  if (decl.parent) {
    // menu.parent 声明的是主菜单的 module（如 TOOLS）。内置主菜单路由的识别方式：
    //   name 等于 module 的小写（tools）、path 为 /tools，或 meta.code 等于 module
    //   （子路由如 monitor 的 meta.module 也是 TOOLS，但其 meta.code 是 MONITOR，据此区分）
    const lower = decl.parent.toLowerCase();
    const parentRoute = router
      .getRoutes()
      .find(r => r.name === decl.parent || r.name === lower || r.path === `/${lower}` || r.meta?.code === decl.parent);
    if (!parentRoute || !parentRoute.name) {
      console.warn(`[plugin-menu] parent menu "${decl.parent}" not found for plugin ${plugin.name}, skipped`);
      return null;
    }
    containerName = String(parentRoute.name);
    // 用绝对路径：内置子路由（/monitor 等）都是绝对路径，相对路径会被 vue-router 按第一个兄弟路由
    // 推导出错误前缀（如 /monitor/plugin-xxx）
    const parentPath = String(parentRoute.path).replace(/\/+$/, '');
    pagePath = `${parentPath}/plugin-${plugin.name}`;
  } else {
    containerName = pluginMenuRouteName(decl.new!);
    // 同样用绝对路径，挂在新建的主菜单容器之下。
    // 该容器的第一个插件页面直接落在容器路径上（如 /ai，而不是 /ai/plugin-xxx）：
    // 单插件主菜单的地址更干净，也便于页面自己用 ?query 管理状态；之后再加入的插件才用子路径
    const existing = [...registeredRoutes.entries()].filter(([n, c]) => n.startsWith(PLUGIN_ROUTE_PREFIX) && c === containerName).length;
    pagePath = existing === 0 ? '' : `/${decl.new!.toLowerCase()}/plugin-${plugin.name}`;
    if (!registeredRoutes.has(containerName)) {
      // 必须挂到根路由（home.vue）之下，才能保留顶部导航等外壳；
      // addRoute 的第一个参数是 parent 的 name，即 router/index.ts 里根路由的 name
      router.addRoute(ROOT_ROUTE_NAME, {
        path: `/${decl.new!.toLowerCase()}`,
        name: containerName,
        component: menuContainerComponent,
        props: { menu: decl.new },
        meta: { keepAlive: true, module: decl.new, code: decl.new },
      });
      registeredRoutes.set(containerName, ROOT_ROUTE_NAME);
    }
  }
  // 插件的挂载位置可能变化（如从 menu.parent=TOOLS 改为 menu.new，或换父菜单）：
  // 此时必须先移除旧路由再按新位置重建，否则旧记录会让路由"看起来已注册"而实际指向错误容器
  if (registeredRoutes.get(pageName) !== containerName) {
    if (router.hasRoute(pageName)) {
      router.removeRoute(pageName);
    }
    router.addRoute(containerName, {
      path: pagePath,
      name: pageName,
      component: pluginPageComponent,
      meta: {
        // menu.keepAlive=true 时页面被 keep-alive 缓存（如 AI 对话页切走再回来不丢流式状态）
        keepAlive: decl.keepAlive === true,
        hideMenu: true,
        plugin: true,
        pluginHasPage: true,
        // module 指向所属主菜单，使顶部主菜单正确高亮
        module: decl.parent ?? decl.new,
        // 页面目录与类型透传给 plugin-page（后端落盘目录可能与插件名不同，如带 -agent 后缀）
        pluginDir: plugin.feDir || plugin.name,
        pluginType: plugin.type,
      },
    } as RouteRecordRaw);
    registeredRoutes.set(pageName, containerName);
  }
  return containerName;
}

/** 把一个插件的国际化资源合并进主界面（主界面优先）。
 * 插件文案挂在 `plugin.<插件代号>` 命名空间下；合并时以主界面【内置】文案为准，插件不能改写主界面文案。
 * 基准取 HOST_MESSAGES（内置文案的原始副本）而不是 i18n 当前状态：
 * 否则第二次注册时，上一轮合并进去的插件文案会被当成"主界面"而压住本轮更新。 */
/**
 * 插件是否提供界面：以插件 jar 为准（后端 hasPage = jar 内存在 page/index.js）。
 * 页面随插件发布，由控制台运行期加载（无 iframe）；控制台自身不内置任何插件代码。
 */
export function providesNativePage(plugin: PluginInfo): boolean {
  return plugin.hasPage !== false;
}

/**
 * 插件是否启用：控制台「禁用」后（后端 enabled=false）不注册菜单、页面路由与国际化，
 * 已注册的路由一并移除；jar 仍在原位，重新启用后恢复。
 */
export function isPluginEnabled(plugin: PluginInfo): boolean {
  return plugin.enabled !== false;
}

/** 移除某个插件已注册的页面路由（禁用或卸载后调用），返回是否真的移除了 */
function removePluginRoute(router: Router, plugin: PluginInfo): boolean {
  const pageName = pluginRouteName(plugin);
  const container = registeredRoutes.get(pageName);
  if (!router.hasRoute(pageName)) {
    registeredRoutes.delete(pageName);
    return false;
  }
  router.removeRoute(pageName);
  registeredRoutes.delete(pageName);
  // 插件新建的主菜单容器里已经没有任何页面时，容器路由也一并移除，避免直达 /xxx 落成空壳
  if (container && container.startsWith(PLUGIN_MENU_PREFIX)) {
    const stillUsed = [...registeredRoutes.values()].includes(container);
    if (!stillUsed && router.hasRoute(container)) {
      router.removeRoute(container);
      registeredRoutes.delete(container);
    }
  }
  return true;
}

async function mergePluginI18n(plugin: PluginInfo): Promise<void> {
  const dir = pluginPageDir(plugin);
  await loadPluginI18n(dir, (locale, messages) => {
    const namespaced = { [PLUGIN_I18N_ROOT]: { [plugin.name]: messages } };
    const merged = mergePluginMessagesDeep(HOST_MESSAGES[locale], namespaced);
    // 只提交该插件的命名空间，避免把"内置+本插件"整体覆盖掉其它插件已合并的命名空间
    i18n.global.mergeLocaleMessage(locale, { [PLUGIN_I18N_ROOT]: merged[PLUGIN_I18N_ROOT] } as never);
  });
}

/**
 * 加载插件列表（失败返回空列表，由调用方决定是否告警）。
 * 同一时刻的并发请求共用一次结果，避免路由守卫与 home.vue 同时触发时重复拉取。
 */
let pluginsInflight: Promise<PluginInfo[]> | null = null;
function loadPlugins(): Promise<PluginInfo[]> {
  if (!pluginsInflight) {
    pluginsInflight = PluginsService.getAgentPlugins()
      .then(list => list || [])
      .finally(() => {
        pluginsInflight = null;
      });
  }
  return pluginsInflight;
}

/**
 * 把插件菜单合并进 basic.menus。
 * 必须在静态菜单装配（updatePrivilegeMenu）之后调用：以当前已装配的菜单为基底追加插件项，
 * 这样权限过滤的结果得以保留，插件只会挂到用户有权访问的主菜单下。
 */
export async function registerPluginMenus(router: Router): Promise<void> {
  let plugins: PluginInfo[];
  try {
    plugins = await loadPlugins();
  } catch (e) {
    console.warn('[plugin-menu] load plugins failed', e);
    return;
  }
  const basic = useBasicStore();
  // 过滤掉上一轮注入的插件项，防止重复累积（menus 是响应式数组，直接重建）
  // 同时把内置主菜单的 subName 固定为"第一个非插件子项"，避免被插件抢占
  const base: MenuItem[] = basic.menus
    .filter(m => !m.name.startsWith(PLUGIN_MENU_PREFIX))
    .map(m => {
      const children = (m.children || []).filter(c => !isPluginRoute(c.name));
      const builtIn = { ...m, children };
      if (children.length) {
        builtIn.subName = children[0].name;
      }
      return builtIn;
    });
  const byModule = new Map<string, MenuItem>();
  base.forEach(m => byModule.set(m.module!, m));

  // 先并发拉取所有带页面的插件的国际化资源（与路由注册无依赖，放循环外避免串行等待）
  const withPage = plugins.filter(p => isPluginEnabled(p) && providesNativePage(p) && parseMenuDecl(p));
  await Promise.all(withPage.map(p => mergePluginI18n(p)));

  for (const plugin of plugins) {
    if (!isPluginEnabled(plugin)) {
      // 禁用的插件：菜单项已在上面按路由名过滤掉，这里再把残留的页面路由移除，避免直达 URL 仍能打开
      if (removePluginRoute(router, plugin)) {
        console.info(`[plugin-menu] plugin ${plugin.name} is disabled, route removed`);
      }
      continue;
    }
    const decl = parseMenuDecl(plugin);
    if (!decl || !providesNativePage(plugin)) {
      if (decl) {
        console.warn(`[plugin-menu] plugin ${plugin.name} declares a menu but has no page/index.js in its jar, skipped`);
      }
      continue;
    }
    const container = addPluginRoute(router, decl, plugin);
    if (!container) {
      continue;
    }
    const pageName = pluginRouteName(plugin);
    // 文案：优先走插件的 i18n 资源（i18nKey），未提供时回退到声明/展示名
    const label = plugin.showName || plugin.name;
    const i18nKey = pluginI18nKey(plugin.name);
    // 图标：显式声明优先；否则按约定取插件自带的 icon.svg
    const icon = resolvePluginIcon(plugin, decl.icon);
    const iconUrl = icon && icon.kind === 'url' ? icon.iconUrl : undefined;
    const iconName = icon && icon.kind === 'font' ? icon.icon : undefined;
    const module = decl.parent ?? decl.new!;
    let menu = byModule.get(module);
    if (!menu) {
      // 插件新建的主菜单：首个声明它的插件决定菜单名与图标
      menu = {
        name: container,
        path: `/${module.toLowerCase()}`,
        module,
        code: module,
        // 顶部主菜单文案：优先插件 i18n；未提供 i18n 时回退到声明的 title，再次插件展示名
        i18nKey,
        title: decl.title || label,
        order: decl.order ?? 1000,
      };
      if (iconUrl) {
        menu.iconUrl = iconUrl;
      } else {
        menu.icon = iconName || 'icon-plugin';
      }
      byModule.set(module, menu);
      base.push(menu);
    }
    const child: MenuItem = { name: pageName, path: `plugin-${plugin.name}`, code: pageName, i18nKey, title: label };
    if (iconUrl) {
      child.iconUrl = iconUrl;
    } else {
      child.icon = iconName;
    }
    menu.children = menu.children || [];
    if (!menu.children.some(c => c.name === pageName)) {
      menu.children.push(child);
    }
    // 只有插件新建的主菜单才需要设置默认落地页；内置主菜单（工具/设置）的 subName
    // 必须保持原值（如 monitor），否则点顶部「工具」会直接进入插件、且插件页无法"返回"
    if (!menu.subName && !decl.parent) {
      menu.subName = pageName;
    }
  }

  // subNameMap 必须指向最终入 store 的菜单对象（上面用 {...m} 复制过，旧引用会对不上）
  base.forEach(m => (m.children || []).forEach(c => basic.subNameMap.set(c.name, m)));

  // 排序：内置主菜单保持原顺序，插件新建的按 order 排在其后
  const staticOrder = new Map(routesConfig.map((r, i) => [r.meta?.module as string, i]));
  base.sort((a, b) => {
    const ia = staticOrder.has(a.module!) ? staticOrder.get(a.module!)! : 1000 + (a.order ?? 0);
    const ib = staticOrder.has(b.module!) ? staticOrder.get(b.module!)! : 1000 + (b.order ?? 0);
    return ia - ib;
  });
  basic.setMenus(base);
}

/**
 * 只注册插件页路由，不改动菜单与国际化。
 *
 * 用于路由守卫：插件页路由是动态添加的，刷新时守卫先于 home.vue 执行，此时路由还不存在，
 * 目标地址会匹配不到而落成白屏。守卫据此先把路由补齐，再重新解析目标地址。
 * 与 registerPluginMenus 共用 registeredRoutes 记录，重复调用不会产生重复路由。
 *
 * @returns 是否注册了至少一个插件页路由
 */
export async function registerPluginRoutes(router: Router): Promise<boolean> {
  let plugins: PluginInfo[];
  try {
    plugins = await loadPlugins();
  } catch (e) {
    console.warn('[plugin-menu] load plugins failed', e);
    return false;
  }
  let registered = false;
  for (const plugin of plugins) {
    if (!isPluginEnabled(plugin)) {
      removePluginRoute(router, plugin);
      continue;
    }
    const decl = parseMenuDecl(plugin);
    if (!decl || !providesNativePage(plugin)) {
      continue;
    }
    if (addPluginRoute(router, decl, plugin)) {
      registered = true;
    }
  }
  return registered;
}

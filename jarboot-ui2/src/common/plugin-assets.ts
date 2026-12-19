import type { PluginInfo } from '@/types';
import { pluginPageDir } from '@/views/plugins/plugin-utils';

/**
 * 插件资源统一接入规范（i18n / 菜单图标）。
 *
 * 插件不需要写任何接入代码，只需把资源放进插件 jar 的固定位置：
 *
 *   page/i18n/zh-CN.json   国际化资源（按主界面支持的 locale 命名，缺哪个就不提供哪个）
 *   page/icon.svg          菜单图标（SVG，16~24px 下清晰，currentColor 可继承主题色）
 *
 * jar 打包后这些文件与插件页面一起被解包到 fe/{插件目录}/，由静态资源处理器直接对外提供，
 * 因此对主界面而言它们就是一组固定约定的 URL——这就是"统一标准的接口"。
 *
 * 国际化合并规则（见 mergePluginMessages）：以主界面为主。
 *   - 主界面已有的 key 不会被插件覆盖（冲突时主界面优先）
 *   - 插件只能新增 key，不能改写主界面文案
 */

/** 插件前端资源所在的服务端源：开发态由 VITE_PLUGIN_PAGE_ORIGIN 指向后端，生产态同源取空串 */
const PLUGIN_PAGE_ORIGIN = (import.meta.env.VITE_PLUGIN_PAGE_ORIGIN || '').replace(/\/+$/, '');

/** 主界面支持的 locale（与 main.ts 的 createI18n 保持一致） */
export const HOST_LOCALES = ['zh-CN', 'zh-TW', 'en-US'] as const;
export type HostLocale = (typeof HOST_LOCALES)[number];

/**
 * 插件文案在主界面 i18n 中的命名空间：`plugin.<插件代号>.<key>`。
 * 每个插件一个命名空间，插件之间不会互相覆盖；与主界面的 key 也天然不冲突。
 */
export const PLUGIN_I18N_ROOT = 'plugin';
/** 菜单文案使用的 key（插件 i18n 资源里的字段名） */
export const PLUGIN_I18N_NAME_KEY = 'name';

/** 插件 i18n 资源地址 */
export function pluginI18nUrl(dir: string, locale: string): string {
  return `${PLUGIN_PAGE_ORIGIN}/${encodeURIComponent(dir)}/i18n/${encodeURIComponent(locale)}.json`;
}

/** 插件页面脚本/样式的入口文件名（随插件 jar 发布，运行期由控制台直接加载，不使用 iframe） */
export const PLUGIN_PAGE_ENTRY = 'index.js';
export const PLUGIN_PAGE_STYLE = 'index.css';

/** 插件 jar 内 page/ 下某个资源对外提供的地址（开发态指向后端源，生产态同源） */
export function pluginAssetUrl(dir: string, file: string): string {
  return `${PLUGIN_PAGE_ORIGIN}/${encodeURIComponent(dir)}/${file.split('/').map(encodeURIComponent).join('/')}`;
}

/** 插件菜单图标地址 */
export function pluginIconUrl(plugin: PluginInfo): string {
  return `${PLUGIN_PAGE_ORIGIN}/${encodeURIComponent(pluginPageDir(plugin))}/icon.svg`;
}

/**
 * 解析菜单图标，返回渲染方式：
 *   - { kind: 'font', icon }        iconfont / Element Plus 图标名，由 icon-pro 渲染
 *   - { kind: 'url', iconUrl }      SVG 地址，由 CSS mask 渲染（跟随文字色）
 *   - null                          无可用图标
 *
 * 优先级：显式声明 menu.icon > 约定 page/icon.svg。
 * 显式声明既可以是图标名（icon-xxx / HomeFilled），也可以是地址（/path/x.svg、http(s):、data:）。
 */
export function resolvePluginIcon(
  plugin: PluginInfo,
  declared?: string
): { kind: 'font'; icon: string } | { kind: 'url'; iconUrl: string } | null {
  if (declared) {
    if (isIconName(declared)) {
      return { kind: 'font', icon: declared };
    }
    if (isIconUrl(declared)) {
      return { kind: 'url', iconUrl: declared };
    }
    console.warn(`[plugin-icon] 无法识别的图标声明 "${declared}"，回退到插件约定图标`);
  }
  // 约定图标：插件 jar 内 page/icon.svg。是否真实存在由浏览器加载时决定，缺失时显示为空白而不报错
  return { kind: 'url', iconUrl: pluginIconUrl(plugin) };
}

/** iconfont / Element Plus 图标名：字母开头，允许字母数字、连字符、下划线 */
export function isIconName(v: string): boolean {
  return /^[A-Za-z][A-Za-z0-9_-]*$/.test(v);
}

/** 图标地址：站点绝对路径、相对路径、http(s)、data: */
export function isIconUrl(v: string): boolean {
  return v.startsWith('/') || v.startsWith('./') || v.startsWith('../') || /^(https?:|data:)/i.test(v);
}

/**
 * 合并插件的国际化资源到主界面（主界面优先）。
 * @param host    主界面已有的该 locale 文案
 * @param plugin  插件提供的该 locale 文案
 * @return 合并后的文案；任何一端非对象时返回另一端，不抛错
 */
export function mergePluginMessages(host: unknown, plugin: unknown): Record<string, unknown> {
  const h = isPlainObject(host) ? host : {};
  const p = isPlainObject(plugin) ? plugin : {};
  // 先铺插件，再用主界面覆盖：等价于"冲突时主界面优先"
  return { ...p, ...h };
}

/**
 * 递归按"主界面优先"合并：嵌套对象逐层合并，其它类型（含数组）整体以主界面为准。
 * vue-i18n 支持嵌套 message，扁平对象不足以表达层级，故对普通对象做一层层合并。
 */
export function mergePluginMessagesDeep(host: unknown, plugin: unknown): Record<string, unknown> {
  const h = isPlainObject(host) ? host : {};
  const p = isPlainObject(plugin) ? plugin : {};
  const out: Record<string, unknown> = { ...p };
  for (const key of Object.keys(h)) {
    const hv = h[key];
    const pv = out[key];
    if (isPlainObject(hv) && isPlainObject(pv)) {
      out[key] = mergePluginMessagesDeep(hv, pv);
    } else {
      out[key] = hv;
    }
  }
  return out;
}

function isPlainObject(v: unknown): v is Record<string, unknown> {
  return Object.prototype.toString.call(v) === '[object Object]';
}

/** 校验 i18n 资源：必须是 JSON 对象，且所有值都是字符串或嵌套对象（不允许数组/数字等非法 message） */
export function validateMessages(data: unknown, path = ''): string[] {
  const errors: string[] = [];
  if (!isPlainObject(data)) {
    return [`${path || '<root>'} 必须是 JSON 对象`];
  }
  for (const [k, v] of Object.entries(data)) {
    const at = path ? `${path}.${k}` : k;
    if (typeof v === 'string') {
      continue;
    }
    if (isPlainObject(v)) {
      errors.push(...validateMessages(v, at));
    } else {
      errors.push(`${at} 的值必须是字符串或对象`);
    }
  }
  return errors;
}

/**
 * 拉取并合并一个插件的全部国际化资源。
 * 任何 locale 失败只影响该 locale（记一条 warn），不中断其它插件与主流程。
 * @param dir       插件前端目录名
 * @param merge     由调用方提供：把某 locale 的文案合并进主界面（通常包一层 host 优先）
 * @returns 实际加载成功的 locale 列表
 */
export async function loadPluginI18n(
  dir: string,
  merge: (locale: HostLocale, messages: Record<string, unknown>) => void
): Promise<HostLocale[]> {
  const loaded: HostLocale[] = [];
  await Promise.all(
    HOST_LOCALES.map(async locale => {
      try {
        const res = await fetch(pluginI18nUrl(dir, locale), { credentials: 'same-origin' });
        if (!res.ok) {
          return; // 该 locale 未提供，属正常情况
        }
        const data: unknown = await res.json();
        const errors = validateMessages(data);
        if (errors.length) {
          console.warn(`[plugin-i18n] ${dir} ${locale} 资源不合法，已跳过`, errors.slice(0, 5));
          return;
        }
        merge(locale, data as Record<string, unknown>);
        loaded.push(locale);
      } catch (e) {
        console.warn(`[plugin-i18n] 加载 ${dir} ${locale} 失败`, e);
      }
    })
  );
  return loaded;
}

import moment from 'moment';
import type { PluginInfo } from '@/types';

/** 后端暂未返回的字段统一占位符 */
export const PLUGIN_PLACEHOLDER = '—';

/** 预留字段的默认值，后端补齐后直接以返回值覆盖 */
export const PLUGIN_FIELD_DEFAULTS = {
  version: PLUGIN_PLACEHOLDER,
  author: PLUGIN_PLACEHOLDER,
  description: PLUGIN_PLACEHOLDER,
  size: PLUGIN_PLACEHOLDER,
  hasPage: true,
};

/** 前端侧的插件大小上限，服务端仍需自行限制 */
export const MAX_PLUGIN_SIZE = 50 * 1024 * 1024;

/** 展示名称长度上限，与后端校验一致 */
export const MAX_SHOW_NAME_LENGTH = 32;

/** 列表 key，后端 id 按类型分别编号可能重复 */
export function pluginKey(plugin: PluginInfo): string {
  return `${plugin.type}:${plugin.fileName}`;
}

/** 插件代号，用于页面路径与路由参数，不可被用户改名影响 */
export function pluginCodeName(plugin: PluginInfo): string {
  if (plugin.name) {
    return plugin.name;
  }
  return plugin.fileName.replace(/\.jar$/i, '');
}

/** 插件展示名称：showName → name → 文件名去 .jar */
export function pluginName(plugin: PluginInfo): string {
  if (plugin.showName) {
    return plugin.showName;
  }
  return pluginCodeName(plugin);
}

/** 插件前端资源目录名：后端落盘目录优先，未返回时回退插件代号 */
export function pluginPageDir(plugin: PluginInfo): string {
  return plugin.feDir || pluginCodeName(plugin);
}

/** 插件页面所在的服务端源：开发态由 VITE_PLUGIN_PAGE_ORIGIN 指向后端，生产态同源取空串 */
const PLUGIN_PAGE_ORIGIN = (import.meta.env.VITE_PLUGIN_PAGE_ORIGIN || '').replace(/\/+$/, '');

/** 当前控制台语言（与 i18n 实例的 locale 一致），透传给插件页面 */
export function currentLocale(): string {
  try {
    return localStorage.getItem('locale') || 'zh-CN';
  } catch {
    return 'zh-CN';
  }
}

/** 按目录名拼插件页面入口地址，资源由静态处理器从 fe/{dir} 直接返回 */
export function pluginPageUrlByDir(dir: string, theme?: 'dark' | 'light', locale?: string): string {
  const url = `${PLUGIN_PAGE_ORIGIN}/${encodeURIComponent(dir)}/index.html`;
  // 把当前主题与语言透传给插件页面，插件可按需适配亮/暗两套配色与多语言
  const query = new URLSearchParams();
  if (theme) {
    query.set('theme', theme);
  }
  query.set('locale', locale || currentLocale());
  return `${url}?${query.toString()}`;
}

/** 插件页面入口地址，资源由静态处理器从 fe/{dir} 直接返回 */
export function pluginPageUrl(plugin: PluginInfo): string {
  return pluginPageUrlByDir(pluginPageDir(plugin));
}

/** jar 大小，未知时返回占位符 */
export function formatSize(size?: number): string {
  if (!size || size <= 0) {
    return PLUGIN_PLACEHOLDER;
  }
  if (size < 1024) {
    return `${size} B`;
  }
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(0)} KB`;
  }
  return `${(size / 1024 / 1024).toFixed(2)} MB`;
}

/** 更新时间，未知时返回占位符 */
export function formatTime(timestamp?: number): string {
  return timestamp ? moment(timestamp).format('YYYY-MM-DD HH:mm') : PLUGIN_PLACEHOLDER;
}

/**
 * 统一补齐预留字段：
 * 后端返回了就按返回值展示，没返回就落到 PLUGIN_FIELD_DEFAULTS 的占位符
 */
export function normalizePlugin(plugin: PluginInfo): PluginInfo {
  return {
    ...plugin,
    type: plugin.type === 'server' ? 'server' : 'agent',
    version: plugin.version || PLUGIN_FIELD_DEFAULTS.version,
    author: plugin.author || PLUGIN_FIELD_DEFAULTS.author,
    description: plugin.description || PLUGIN_FIELD_DEFAULTS.description,
    hasPage: plugin.hasPage !== false,
  };
}

/**
 * 演示数据，仅在地址带 ?mock=1 时启用，便于没有后端时预览页面 . 如: http://localhost:5173/jarboot/#/plugins?mock=1
 */
export const DEMO_PLUGINS: PluginInfo[] = [
  {
    id: 1,
    name: 'rest-api-plugin',
    fileName: 'rest-api-plugin.jar',
    type: 'server',
    size: 1300234,
    lastModified: new Date('2026-11-28T14:22:00').getTime(),
    hasPage: true,
    version: '3.0.0',
    author: 'jarboot',
    description: '基于 jarboot-api 的 Service 接口扩展后端能力，对外提供服务的查询、启停与状态查询接口，便于接入自有运维平台。',
  },
  {
    id: 2,
    name: 'ldap-auth-plugin',
    fileName: 'ldap-auth-plugin.jar',
    type: 'server',
    size: 497664,
    lastModified: new Date('2026-11-16T09:05:00').getTime(),
    hasPage: true,
    version: '1.4.2',
    author: 'ops-team',
    description: '把登录认证交给 LDAP / AD，统一企业账号体系，支持按用户组映射 Jarboot 角色与菜单权限。',
  },
  {
    id: 3,
    name: 'notify-plugin',
    fileName: 'notify-plugin.jar',
    type: 'server',
    size: 319488,
    lastModified: new Date('2026-10-30T17:48:00').getTime(),
    hasPage: false,
    version: '1.1.0',
    author: 'jarboot',
    description: '进程守护触发、服务异常退出时推送告警到企业微信、飞书与邮件，支持按服务分组配置接收人。',
  },
  {
    id: 4,
    name: 'shell-plugin',
    fileName: 'shell-plugin.jar',
    type: 'agent',
    size: 131072,
    lastModified: new Date('2026-12-02T11:30:00').getTime(),
    hasPage: true,
    version: '3.0.0',
    author: 'jarboot',
    description: '为在线诊断扩充 cat / ls / cd / pwd / sh 五条调试命令，可直接在目标进程内查看文件与执行脚本命令。',
  },
  {
    id: 5,
    name: 'monitor-plugin',
    fileName: 'monitor-plugin.jar',
    type: 'agent',
    size: 760832,
    lastModified: new Date('2026-11-21T15:10:00').getTime(),
    hasPage: true,
    version: '1.6.3',
    author: 'jarboot',
    description: '采集目标进程的线程数、GC 次数与堆内存占用，补充资源监控的时间序列数据。',
  },
  {
    id: 6,
    name: 'trace-plugin',
    fileName: 'trace-plugin.jar',
    type: 'agent',
    size: 928768,
    lastModified: new Date('2026-11-08T20:14:00').getTime(),
    hasPage: true,
    version: '0.9.7',
    author: 'community',
    description: '无侵入的方法级耗时统计与慢调用定位，执行结果输出到诊断终端，支持按类名与方法名过滤。',
  },
];

import { computed } from 'vue';
import { useI18n } from 'vue-i18n';
import { PLUGIN_I18N_ROOT } from '@/common/plugin-assets';

/**
 * 读取插件 jar 内 `page/i18n/<locale>.json` 的文案。
 *
 * 文案由 registerPluginMenus 在注册菜单时合并进 vue-i18n 的 `plugin.<插件名>` 命名空间，
 * 这里用 `tm()` 取原始对象而不是 `t()`：插件文案是纯字符串（可能含 `<code>` 等标记、`|` 等
 * 特殊字符），不应被 vue-i18n 的消息编译器解释。key 既支持嵌套路径，也支持带点的扁平 key。
 *
 * @param pluginName 插件名（jar 文件名去掉 .jar，即 i18n 命名空间名）
 */
export function usePluginMessages(pluginName: string) {
  const { tm, locale } = useI18n();
  const dict = computed<Record<string, unknown>>(() => {
    // 显式读取 locale：语言切换时重新取值
    void locale.value;
    const value = tm(`${PLUGIN_I18N_ROOT}.${pluginName}`);
    return value && typeof value === 'object' ? (value as Record<string, unknown>) : {};
  });

  /** 取文案；未命中（资源未提供/未加载）返回 fallback，页面照常可用 */
  function t(key: string, fallback = ''): string {
    const value = lookupPluginMessage(dict.value, key);
    return typeof value === 'string' ? value : fallback;
  }

  return { t, locale, dict };
}

/**
 * 在插件文案对象里按 key 取值：先整体匹配扁平 key（如 "section.endpoint.title"），
 * 再按 "." 逐级查嵌套对象（如 info.title）
 */
export function lookupPluginMessage(obj: unknown, path: string): unknown {
  if (!obj || typeof obj !== 'object') {
    return undefined;
  }
  const record = obj as Record<string, unknown>;
  // 扁平 key（如 "section.endpoint.title"）优先整体匹配
  if (path in record) {
    return record[path];
  }
  let cur: unknown = obj;
  for (const part of path.split('.')) {
    if (!cur || typeof cur !== 'object') {
      return undefined;
    }
    cur = (cur as Record<string, unknown>)[part];
  }
  return cur;
}

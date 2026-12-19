import { createI18n } from 'vue-i18n';

import zhCN from './locales/zh-CN';
import enUS from './locales/en-US';

const KEY = 'jb-lang';
export type Locale = 'zh-CN' | 'en-US';

export function getLocale(): Locale {
  const saved = localStorage.getItem(KEY) as Locale | null;
  if (saved === 'zh-CN' || saved === 'en-US') {
    return saved;
  }
  return navigator.language?.toLowerCase().startsWith('zh') ? 'zh-CN' : 'en-US';
}

export function setLocale(locale: Locale) {
  localStorage.setItem(KEY, locale);
  i18n.global.locale.value = locale;
}

/**
 * 按功能拆分的文案：src/locales/ext/<feature>.ts 默认导出
 *   { 'zh-CN': { ns: {...} }, 'en-US': { ns: {...} } }
 * 这里自动合并，避免多人/多功能同时改同一个语言文件。
 */
type ExtMessages = Partial<Record<Locale, Record<string, any>>>;
const extFiles = import.meta.glob('./locales/ext/*.ts', { eager: true }) as Record<string, { default: ExtMessages }>;

function mergeExt(target: Record<string, any>, locale: Locale) {
  for (const file of Object.values(extFiles)) {
    const part = file.default?.[locale];
    if (!part) continue;
    for (const [ns, body] of Object.entries(part)) {
      for (const [k, v] of Object.entries(body as Record<string, any>)) {
        target[ns] ??= {};
        target[ns][k] = v;
      }
    }
  }
}

// 文案按命名空间合并，类型太深会让 vue-i18n 的泛型推导爆炸，这里显式放宽
const messages: any = { 'zh-CN': { ...zhCN }, 'en-US': { ...enUS } };
mergeExt(messages['zh-CN'], 'zh-CN');
mergeExt(messages['en-US'], 'en-US');

export const i18n = createI18n({
  legacy: false,
  locale: getLocale(),
  fallbackLocale: 'zh-CN',
  messages,
});

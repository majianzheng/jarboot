import { createI18n } from 'vue-i18n';
import zh from '@/locales/zh-CN';
import zhTw from '@/locales/zh-TW';
import en from '@/locales/en-US';

/**
 * 全局 i18n 实例。单独成模块，方便在 main.ts 之外（如插件资源接入）拿到同一个实例做 mergeLocaleMessage。
 * 主界面文案是"主界面为主"合并策略的基准：插件资源通过 mergeLocaleMessage 合并，
 * 冲突时主界面已有 key 不会被覆盖（见 plugin-assets.ts 的 mergePluginMessagesDeep）。
 */
export const SUPPORTED_LOCALES = ['zh-CN', 'zh-TW', 'en-US'] as const;
export type SupportedLocale = (typeof SUPPORTED_LOCALES)[number];

/** 主界面内置文案（未被插件合并污染的原始副本，用于"主界面优先"合并） */
export const HOST_MESSAGES: Record<SupportedLocale, Record<string, unknown>> = {
  'zh-CN': zh,
  'zh-TW': zhTw,
  'en-US': en,
};

/** 安全读取语言偏好：隐私模式 / 测试环境中 localStorage 可能不可用 */
function savedLocale(): string {
  try {
    return localStorage.getItem('locale') || 'zh-CN';
  } catch {
    return 'zh-CN';
  }
}

export const i18n = createI18n({
  globalInjection: true,
  legacy: false,
  locale: savedLocale(),
  messages: HOST_MESSAGES as never,
});

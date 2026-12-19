export type DeviceKind = 'phone' | 'tablet' | 'pc';

export function detectDevice(): DeviceKind {
  const ua = navigator.userAgent || '';
  const touch = navigator.maxTouchPoints > 1;
  // iPadOS 13+ 的 Safari 把 UA 伪装成 Macintosh，靠触点数识别
  if (/Macintosh/.test(ua) && touch) return 'tablet';
  if (/iPad/.test(ua)) return 'tablet';
  if (/Android|HarmonyOS|Harmony|OpenHarmony|ArkWeb/i.test(ua) && !/Mobile/i.test(ua)) return 'tablet';
  if (/Mobile|iPhone|iPod|Windows Phone/i.test(ua)) return 'phone';
  if (/Android/.test(ua)) return 'phone';
  return 'pc';
}

export const device = detectDevice();
export const isTablet = device === 'tablet';

/** 平板：宽度 ≥ 768 时使用双栏布局 */
export function isWideTablet() {
  return isTablet && window.innerWidth >= 768;
}

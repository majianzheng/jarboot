import type { MenuItem } from '@/types';

/**
 * 菜单文案解析（三级回退，home.vue / menu-container.vue / plugin-page.vue 共用）：
 *   1. i18nKey：插件文案。仅当主界面 i18n 中确实存在该 key 时使用（用 te 判定，
 *      避免插件没提供该语言时把 key 原样显示出来）
 *   2. title：插件声明的静态文案 / 新建主菜单的 title
 *   3. $t(module | code)：内置菜单
 */
export function menuLabelOf(menu: MenuItem, t: (key: string) => string, te: (key: string) => boolean): string {
  if (menu.i18nKey && te(menu.i18nKey)) {
    return t(menu.i18nKey);
  }
  if (menu.title) {
    return menu.title;
  }
  return t((menu.module ?? menu.code ?? '') as string);
}

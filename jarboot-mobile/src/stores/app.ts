import { defineStore } from 'pinia';
import { useDark } from '@vueuse/core';

// 默认在 <html> 上切换 `dark` 类；Vant 由 App.vue 的 ConfigProvider theme 接管组件暗色
const isDark = useDark({ storageKey: 'jb-theme' });

export const useAppStore = defineStore('app', {
  state: () => ({
    /** ws 连接状态：connecting | open | closed */
    wsState: 'closed' as 'connecting' | 'open' | 'closed',
    dark: isDark.value,
  }),
  actions: {
    toggleDark() {
      this.setDark(!this.dark);
    },
    setDark(v: boolean) {
      isDark.value = v;
      this.dark = v;
    },
  },
});

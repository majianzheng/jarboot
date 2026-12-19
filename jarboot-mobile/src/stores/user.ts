import { defineStore } from 'pinia';
import { AuthService } from '@/api/auth';
import type { SysUser } from '@/types';

export const useUserStore = defineStore('user', {
  state: () => ({
    user: {} as SysUser,
    /** null = 尚未探测；避免路由守卫重复请求 */
    loggedIn: null as boolean | null,
  }),
  getters: {
    username: state => state.user?.username || '',
    displayName: state => state.user?.fullName || state.user?.username || '',
    avatar: state => state.user?.avatar || '',
    roles: state => state.user?.roles || '',
    userDir: state => state.user?.userDir || '',
  },
  actions: {
    async login(username: string, password: string) {
      const user = await AuthService.login(username, password);
      if (user && typeof user === 'object') this.user = user;
      this.loggedIn = true;
      // 登录接口只返回令牌与基础信息，缺少 userDir / fullName 等字段；
      // 立即拉取完整用户资料，文件管理根目录、终端 userDir、个人页都依赖它。
      await this.fetchUser();
    },
    async fetchUser() {
      try {
        const user = await AuthService.getCurrentUser();
        if (user && typeof user === 'object' && user.username) {
          this.user = user;
          this.loggedIn = true;
          return true;
        }
      } catch {
        // 忽略：未登录
      }
      this.loggedIn = false;
      return false;
    },
    async logout() {
      try {
        await AuthService.logout();
      } finally {
        this.user = {} as SysUser;
        this.loggedIn = false;
      }
    },
  },
});

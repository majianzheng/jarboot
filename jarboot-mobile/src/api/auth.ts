import { get, post } from './request';
import type { SysUser } from '@/types';

const urlBase = '/api/jarboot/auth';

export const AuthService = {
  getCurrentUser() {
    return get<SysUser>(`${urlBase}/getCurrentUser`, {}, { silent: true });
  },
  login(username: string, password: string) {
    const form = new FormData();
    form.append('username', username);
    form.append('password', password);
    return post<SysUser>(`${urlBase}/login`, form, { silent: true });
  },
  logout() {
    return post<void>(`${urlBase}/logout`, {});
  },
};

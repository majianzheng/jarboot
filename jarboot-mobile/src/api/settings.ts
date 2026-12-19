import { del, get, post, put } from './request';

/**
 * 设置模块（偏好 / 系统 / 角色 / 权限 / 用户 / OpenAPI Token / 白名单 / 日志记录）接口。
 * 对应 PC 端 jarboot-ui2/src/views/setting/*.vue 与 services/*.ts。
 *
 * 分页约定（已对后端实测）：
 *  - getUsers / getRoles / open-api-token 后端形参为 pageNo / pageSize（0 基），缺失时直接 500；
 *  - auditLog 后端形参为 page / limit（0 基），缺失时直接 500；
 *  - 前三者统一同时发送 pageNo+pageSize 与 page+limit（同值），后者只发送 page+limit。
 *  - 列表响应均为 { rows, total }。
 */

export interface PagedList<T> {
  rows: T[];
  total: number;
}

/** 偏好设置里的三类图片（服务端按文件名落盘） */
export type PrefImageKind = 'logo.png' | 'favicon.ico' | 'bg.png';

/** 系统设置（后端 SystemSetting） */
export interface GlobalSetting {
  workspace: string;
  defaultVmOptions: string;
  jdkPath: string;
  servicesAutoStart: boolean;
  maxStartTime: number;
  maxExitTime: number;
  afterServerOfflineExec: string;
  fileChangeShakeTime: number;
}

export interface RoleInfo {
  id: string;
  role: string;
  name: string;
  createTime?: number;
  updateTime?: number;
}

export interface Privilege {
  id?: string;
  role: string;
  authCode: string;
  permission: boolean;
}

export interface UserRow {
  id: string;
  username: string;
  fullName: string | null;
  /** 逗号拼接的角色码，如 "ROLE_SYS,ROLE_ADMIN" */
  roles: string;
  userDir: string;
  createTime?: number;
  updateTime?: number;
}

export interface OpenApiToken {
  id: string;
  username: string;
  token: string;
  /** 毫秒时间戳；null = 无限期 */
  expireTime: number | null;
  createTime?: number;
}

export interface AuditLog {
  id: string;
  username: string;
  operation: string;
  method: string;
  argument: string;
  remoteIp: string;
  createTime: number;
  updateTime?: number;
}

export interface PageQuery {
  pageNo: number;
  pageSize: number;
}

export type RolePageQuery = PageQuery & { role?: string; name?: string };
export type UserPageQuery = PageQuery & { username?: string; role?: string };
export type TokenPageQuery = PageQuery & { username?: string };
export type AuditPageQuery = PageQuery & { username?: string; operation?: string };

/** 同时带上 pageNo/pageSize 与 page/limit，两套后端签名都能绑定 */
function both(q: PageQuery) {
  return { pageNo: q.pageNo, pageSize: q.pageSize, page: q.pageNo, limit: q.pageSize, ...stripPage(q) };
}

/** auditLog 只认 page/limit */
function plain(q: PageQuery) {
  return { page: q.pageNo, limit: q.pageSize, ...stripPage(q) };
}

function stripPage(q: PageQuery) {
  const { pageNo: _p, pageSize: _s, ...rest } = q;
  return rest;
}

/** 对象 → multipart 表单，跳过 undefined / null */
export function toForm(obj: Record<string, unknown>): FormData {
  const form = new FormData();
  for (const [k, v] of Object.entries(obj)) {
    if (v === undefined || v === null) continue;
    form.append(k, v instanceof Blob ? v : String(v));
  }
  return form;
}

// ------------------------------------------------------------------ 偏好设置
// 注意：偏好设置接口挂载在 /jarboot/preferences（不在 /api 下），且图片读取无需登录态。

export const PREFERENCES_BASE = '/jarboot/preferences';

/** 偏好图片地址（带时间戳破缓存） */
export function prefImageUrl(name: PrefImageKind, ts?: number) {
  return `${PREFERENCES_BASE}/image/${name}${ts ? `?t=${ts}` : ''}`;
}

export function getProductName() {
  return get<string>(`${PREFERENCES_BASE}/productName`);
}

export function setProductName(productName: string) {
  return put<void>(`${PREFERENCES_BASE}/productName`, undefined, { params: { productName } });
}

export function uploadPreferenceImage(kind: PrefImageKind, file: File) {
  const form = new FormData();
  form.append('file', file);
  return post<void>(`${PREFERENCES_BASE}/image/${kind}`, form);
}

export function deleteLoginBg() {
  return del<void>(`${PREFERENCES_BASE}/image/bg.png`);
}

// ------------------------------------------------------------------ 系统设置

export function getGlobalSetting() {
  return get<GlobalSetting>('/api/jarboot/setting/globalSetting');
}

/** 整个对象回传（含未编辑的 workspace） */
export function saveGlobalSetting(setting: GlobalSetting) {
  return post<void>('/api/jarboot/setting/globalSetting', setting);
}

// ------------------------------------------------------------------ 角色管理

export function getRoles(params: RolePageQuery) {
  return get<PagedList<RoleInfo>>('/api/jarboot/role/getRoles', both(params));
}

export function createRole(role: string, name: string) {
  return put<void>('/api/jarboot/role', toForm({ role, name }));
}

export function renameRole(role: string, name: string) {
  return put<void>('/api/jarboot/role/name', toForm({ role, name }));
}

export function deleteRole(role: string) {
  return del<void>('/api/jarboot/role', { role });
}

/** 全量角色（下拉 / 筛选用，不分页） */
export function getRoleList() {
  return get<RoleInfo[]>('/api/jarboot/role/getRoleList');
}

// ------------------------------------------------------------------ 权限管理

export function getPrivilegeByRole(role: string) {
  return get<Privilege[]>('/api/jarboot/privilege/getPrivilegeByRole', { role });
}

export function hasPrivilege(role: string, authCode: string) {
  return get<boolean>('/api/jarboot/privilege', { role, authCode });
}

export function setPrivilege(role: string, authCode: string, permission: boolean) {
  return put<void>('/api/jarboot/privilege', toForm({ role, authCode, permission }));
}

// ------------------------------------------------------------------ 用户管理

export function getUsers(params: UserPageQuery) {
  return get<PagedList<UserRow>>('/api/jarboot/user/getUsers', both(params));
}

export function getUserDirs() {
  return get<string[]>('/api/jarboot/user/userDirs');
}

export function getUserAvatar(username: string) {
  return get<string>('/api/jarboot/user/avatar', { username });
}

/**
 * 创建用户 / 修改用户共用一份表单字段。
 * @param isEdit 修改时走 /update 且不携带密码
 */
export function saveUser(
  data: {
    username: string;
    fullName?: string;
    password?: string;
    roles: string;
    userDir?: string;
    avatar?: string;
  },
  isEdit = false,
) {
  const { password, ...rest } = data;
  const body = toForm(isEdit ? rest : { ...rest, password });
  return post<void>(isEdit ? '/api/jarboot/user/update' : '/api/jarboot/user', body);
}

export function createUser(data: Parameters<typeof saveUser>[0]) {
  return saveUser(data, false);
}

export function updateUser(data: Parameters<typeof saveUser>[0]) {
  return saveUser(data, true);
}

export function deleteUser(id: string) {
  return del<void>('/api/jarboot/user', { id });
}

/** 仅 jarboot 用户或本人可改 */
export function changePassword(data: { username: string; password: string; oldPassword: string }) {
  return put<void>('/api/jarboot/user', toForm(data));
}

// ------------------------------------------------------------------ OpenAPI Token

export function getOpenApiTokens(params: TokenPageQuery) {
  return get<PagedList<OpenApiToken>>('/api/jarboot/user/open-api-token', both(params));
}

/** @returns token 字符串 */
export function createOpenApiToken(data: { username: string; password: string; expireTimestamp?: number }) {
  return post<string>('/api/jarboot/user/open-api-token', toForm(data));
}

export function deleteOpenApiToken(id: string) {
  return del<void>(`/api/jarboot/user/open-api-token/${id}`);
}

// ------------------------------------------------------------------ 白名单

export function getTrustedHosts() {
  return get<string[]>('/api/jarboot/setting/trustedHost');
}

export function addTrustedHost(host: string) {
  return post<void>('/api/jarboot/setting/trustedHost', toForm({ host }));
}

export function deleteTrustedHost(host: string) {
  return del<void>('/api/jarboot/setting/trustedHost', { host });
}

// ------------------------------------------------------------------ 日志记录

export function getAuditLogs(params: AuditPageQuery) {
  return get<PagedList<AuditLog>>('/api/jarboot/auditLog', plain(params));
}

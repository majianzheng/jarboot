import type { FuncCode } from '@/common/EventConst';

export type SelectOption = {
  label: string;
  value: any;
  children?: SelectOption[];
};

export type SearchConfig = {
  prop: string;
  name?: string;
  placeholder?: string;
  startPlaceholder?: string;
  endPlaceholder?: string;
  pickerOptions?: any;
  defaultTime?: any;
  type: 'input' | 'input-number' | 'single-selection' | 'multi-selection' | 'daterange' | 'datetimerange' | 'date' | 'switch' | 'cascader';
  options?: SelectOption[];
};

export type ResponseVo = {
  success: boolean;
  msg: string;
  data: any;
  errorCode: number;
  errStack: string;
  extraData: any;
};

export type SysUser = {
  id?: string;
  username: string;
  fullName: string;
  roles: string;
  userDir: string;
  password?: string;
  avatar: string;
};

export type RoleInfo = {
  id?: string;
  role: string;
  name: string;
};

export type Privilege = {
  role: string;
  authCode: string;
  permission: boolean;
};

export type FileNode = {
  name: string;
  parent?: string;
  key: string;
  directory: boolean;
  progress: number | null;
  size?: number;
  modifyTime: number;
  leaf: boolean;
  children?: FileNode[];
};

export type ServerSetting = {
  host: string;
  applicationType: 'java' | 'shell' | 'executable';
  args: string;
  command: string;

  scheduleType: string;
  cron: string;
  daemon: boolean;
  envs?: string[];
  group: string;
  fileUpdateWatch: boolean;
  jdkPath: string;
  lastModified: number;
  name: string;
  priority: number;
  sid: string;
  vm: string;
  vmContent: string;
  workDirectory: string;
  workspace: string;
  serviceDir: FileNode;
  autoStart: boolean | number | null | undefined;
};
export type GlobalSetting = {
  workspace: string;
  defaultVmOptions: string;
  jdkPath: string;
  servicesAutoStart: boolean;
  maxStartTime: number;
  maxExitTime: number;
  afterServerOfflineExec: string;
  fileChangeShakeTime: number;
};

export type MsgData = {
  event: number;
  sid: string;
  body: any;
};
export type MsgReq = {
  host: string;
  service?: string;
  sid?: string;
  body: string;
  func: FuncCode;
  cols: number;
  rows: number;
};
export enum CONSOLE_TOPIC {
  APPEND_LINE,
  STD_PRINT,
  BACKSPACE,
  FINISH_LOADING,
  INSERT_TO_HEADER,
  START_LOADING,
  CLEAR_CONSOLE,
  SCROLL_TO_END,
  SCROLL_TO_TOP,
}
export interface TreeNode {
  sid?: string;
  title?: string;
  key?: string;
  selectable?: boolean;
  isLeaf: boolean;
}

export interface ServiceInstance extends TreeNode {
  host: string;
  hostName: string;
  name: string;
  status: string;
  group?: string;
  path?: string;
  attaching: boolean;
  nodeType: number;
  pid: string;

  remote: string;
  trusted: boolean;
  attached: boolean;
  children?: ServiceInstance[];
}

export interface JvmProcess extends TreeNode {
  fullName?: string;
  pid: number;
  attached: boolean;
  remote: string;
  attaching: boolean;
  trusted: boolean;
  children?: JvmProcess[];
}

export type ServerRuntimeInfo = {
  version: string;
  uuid: string;
  host: string;
  workspace: string;
  masterHost: string;
  inDocker: boolean;
  dev: boolean;
  os: string;
  jdk: string;
  machineCode: string;
};
export type UploadFileInfo = {
  id: string;
  filename: string;
  clusterHost: string;
  md5: string;
  dstPath: string;
  totalSize: number;
  pause: boolean;
  uploadSize: number;
  errorMsg?: string;
  event?: string;
};
export type MenuItem = {
  name: string;
  path: string;
  module?: string;
  code?: string;
  icon?: string;
  subName?: string;
  children?: MenuItem[];
  /** 显示文案；有值时直接使用（插件菜单），否则走 $t(module/code) */
  title?: string;
  /** 同级排序，仅插件新建的主菜单使用 */
  order?: number;
  /** 国际化 key：有值时优先于 title，用于插件文案（合并进主界面 i18n 后按 key 取） */
  i18nKey?: string;
  /** 图标地址（http/data: 或插件约定 URL）：icon-pro 无法渲染的图片地址走 <img> */
  iconUrl?: string;
};

/**
 * 插件信息，字段与后端 PluginInfo 对齐
 * showName 为用户可修改的展示名称，界面一律优先取它；name 是插件代号，用于页面路径，不可改
 */
export interface PluginInfo {
  id?: number;
  name: string;
  /** 展示名称，默认与 name 相同，用户可修改 */
  showName?: string;
  fileName: string;
  type: 'server' | 'agent';
  lastModified?: number;
  /** jar 文件大小，单位字节 */
  size?: number;
  /** 插件版本号 */
  version?: string;
  /** 插件作者 */
  author?: string;
  /** 插件描述 */
  description?: string;
  /** jar 内是否存在 page/index.js（插件页面脚本）；有无界面以此为准，见 pluginHasPage */
  hasPage?: boolean;
  /** 是否启用（默认 true）。禁用的插件不注册菜单与页面路由，重启 Jarboot 后后端也不再加载 */
  enabled?: boolean;
  /** 前端资源落盘目录名：插件包内 page/ 解包到 fe/{feDir}（index.js/index.css/icon.svg/i18n） */
  feDir?: string;
  /** 菜单注册声明 JSON 字符串（后端透传），结构见 PluginMenuDecl */
  menu?: string | null;
}

/**
 * 插件菜单注册声明（解析自 PluginInfo.menu）
 * - parent：注册为该主菜单的子菜单
 * - new：新建主菜单（module 名）
 * - title：新主菜单显示名（缺省用插件展示名）
 * - icon / order：图标与同级排序
 * - keepAlive：页面是否被控制台 keep-alive 缓存（menu.keepAlive=true，如 AI 对话页切走再回来不丢状态）
 */
export interface PluginMenuDecl {
  parent?: string;
  new?: string;
  title?: string;
  icon?: string;
  order?: number;
  keepAlive?: boolean;
}

/**
 * 插件详情，对应 GET /api/jarboot/plugins/detail
 */
export interface PluginDetail {
  type: 'server' | 'agent';
  /** 插件代号，页面路径使用 */
  name: string;
  showName?: string;
  fileName: string;
  size?: number;
  lastModified?: number;
  version?: string;
  author?: string;
  description?: string;
  hasPage?: boolean;
  /** 兼容旧客户端保留，控制台不再读取该字段 */
  pageEntry?: string | null;
  /** 前端资源落盘目录名：插件包内 page/ 解包到 fe/{feDir}（index.js/index.css/icon.svg/i18n） */
  feDir?: string;
  /** jar 内 page 目录下文件数（图标、多语言等静态资源） */
  pageFiles?: number;
  /** 是否启用（默认 true），见 PluginInfo.enabled */
  enabled?: boolean;
  /** LOADED / PENDING_RESTART / DISABLED / UNKNOWN */
  loadState?: 'LOADED' | 'PENDING_RESTART' | 'DISABLED' | 'UNKNOWN';
  loadStateText?: string;
  /** 元数据解析异常信息 */
  metaError?: string | null;
}

/**
 * 某个下载源（Gitee / GitHub）上的最新发布，对应后端 ReleaseInfo.SourceRelease
 */
export interface ReleaseSource {
  /** gitee / github */
  source: string;
  /** 是否检查成功 */
  ok?: boolean;
  /** 失败原因，如「连接超时」 */
  error?: string | null;
  /** 发布 tag，如 3.3.0 */
  tagName?: string | null;
  /** 规范化后的版本号 */
  version?: string | null;
  releaseName?: string | null;
  publishedAt?: string | null;
  /** 发布说明页地址 */
  releaseNotesUrl?: string | null;
  releaseNotes?: string | null;
  /** 安装包文件名，如 jarboot-bin-v3.3.0.zip */
  assetName?: string | null;
  assetSize?: number | null;
  downloadUrl?: string | null;
}

/**
 * 检查更新结果，对应 GET /api/jarboot/upgrade/check
 */
export interface ReleaseInfo {
  currentVersion?: string;
  /** 首选可用来源（Gitee 优先）的最新版本；两个来源都不可用时为 null */
  latestVersion?: string | null;
  hasNewVersion?: boolean;
  /** 首选来源：gitee / github */
  source?: string | null;
  /** 各来源的检查结果 */
  sources?: ReleaseSource[];
  checkedAt?: number;
}

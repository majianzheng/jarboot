export type SysUser = {
  id?: string;
  username: string;
  fullName: string;
  roles: string;
  userDir: string;
  password?: string;
  avatar: string;
  privileges?: Record<string, boolean>;
};

export interface ServiceInstance {
  sid?: string;
  title?: string;
  key?: string;
  isLeaf?: boolean;
  host: string;
  hostName: string;
  name: string;
  status: string;
  group?: string;
  path?: string;
  attaching: boolean;
  /** 服务端 /services 返回的 agent 在线标记（受管服务：agent websocket 已连上） */
  online?: boolean;
  nodeType: number;
  pid: string;
  remote: string;
  trusted: boolean;
  attached: boolean;
  children?: ServiceInstance[];
}

export interface PluginInfo {
  id?: number;
  name: string;
  showName?: string;
  fileName: string;
  type: 'server' | 'agent';
  lastModified?: number;
  size?: number;
  version?: string;
  author?: string;
  description?: string;
  hasPage?: boolean;
  /** 是否带移动端页面（page/mobile/index.js），由服务端 PluginMetaReader 探测 */
  hasMobilePage?: boolean;
  enabled?: boolean;
  /** 安装目录名：移动端页面的访问路径 /{feDir}/mobile/index.js */
  feDir?: string;
  /** 插件注册的菜单：{ new: 'AI' } 顶级菜单 或 { parent: 'TOOLS' } 挂到已有菜单 */
  menu?: Record<string, unknown> | string;
}

/** 文件管理器节点（/api/jarboot/file-manager 返回） */
export interface FileNode {
  name: string;
  directory?: boolean;
  parent?: string;
  key?: string;
  modifyTime?: string;
  size?: number;
  leaf?: boolean;
  children?: FileNode[];
}

export interface ClusterHost {
  host: string;
  name: string;
}

export enum FuncCode {
  CMD_FUNC = 0,
  CANCEL_FUNC = 1,
  TRUST_ONCE_FUNC = 2,
  CHECK_TRUSTED_FUNC = 3,
  DETACH_FUNC = 4,
  TRUST_ALWAYS_FUNC = 5,
  SESSION_CLOSED_FUNC = 6,
  ACTIVE_WINDOW = 7,
  CLOSE_WINDOW = 8,
}

export enum MsgEvent {
  NOTICE = 0,
  STD_PRINT = 1,
  SERVER_STATUS = 2,
  WORKSPACE_CHANGE = 3,
  JVM_PROCESS_CHANGE = 4,
  GLOBAL_LOADING = 5,
  UPGRADE_PROGRESS = 6,
  /** 本地事件：重连成功 */
  RECONNECTED = -1,
}

export type MsgData = { event: number; sid: string; body: string };

export type MsgReq = {
  /** 本机服务为 null（与 /cluster/manager/services 下发一致），服务端按 null 处理 */
  host: string | null;
  service?: string;
  sid?: string;
  body: string;
  func: FuncCode;
  cols?: number;
  rows?: number;
};

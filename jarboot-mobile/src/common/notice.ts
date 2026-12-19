/**
 * 控制台 NOTICE 消息解析（与 PC 端 ServerPubsubImpl / NotifyType 保持一致）。
 *
 * 协议：NOTICE 的 body 为 `${success}${type},${msg}`
 *   - success：'0' 成功，'1' 失败
 *   - type：NotifyType 序号
 *   - msg：文本；JSON_RESULT 时 msg 为 JSON 字符串，按 `name` 路由（dashboard / jad / heapdump）
 *
 * 这里只做纯函数解析，不依赖 Vue / Vant，方便单元测试。
 */

export enum NotifyType {
  INFO = 0,
  WARN = 1,
  ERROR = 2,
  CONSOLE = 3,
  COMMAND_END = 4,
  JSON_RESULT = 5,
  UNKNOWN = -1,
}

// ---------- 数据模型 ----------

export interface ThreadInfo {
  id: number;
  name: string;
  group: string;
  priority: number;
  state: string;
  /** CPU 占用（百分比） */
  cpu: number;
  deltaTime: number;
  /** 累计 CPU 时间（毫秒） */
  time: number;
  interrupted: boolean;
  daemon: boolean;
}

export interface MemoryEntry {
  type: string;
  name: string;
  used: number;
  total: number;
  /** 可能为 -1（未定义），使用前需判断 > 0 */
  max: number;
}

export interface MemoryInfo {
  heap: MemoryEntry[];
  nonheap: MemoryEntry[];
  buffer_pool: MemoryEntry[];
}

export interface GcInfo {
  name: string;
  collectionCount: number;
  /** 毫秒 */
  collectionTime: number;
}

export interface RuntimeInfo {
  timestamp: number;
  osName: string;
  osVersion: string;
  javaVersion: string;
  javaHome: string;
  systemLoadAverage: number;
  processors: number;
  /** 秒 */
  uptime: number;
}

export interface DashboardResult {
  kind: 'dashboard';
  name: 'dashboard';
  id: string;
  threads: ThreadInfo[];
  memoryInfo: MemoryInfo;
  gcInfos: GcInfo[];
  runtimeInfo: RuntimeInfo;
}

export interface JadResult {
  kind: 'jad';
  name: 'jad';
  className: string;
  location: string;
  source: string;
}

export interface HeapdumpResult {
  kind: 'heapdump';
  name: 'heapdump';
  dumpFile: string;
  encrypted: string;
  live: boolean;
}

export interface TextResult {
  kind: 'text';
  name: string;
  raw: unknown;
  text: string;
}

/** JSON_RESULT 的判别联合 */
export type JsonResult = DashboardResult | JadResult | HeapdumpResult | TextResult;

export interface BaseNotice {
  success: boolean;
  message: string;
}

export interface TextNotice extends BaseNotice {
  type: Exclude<NotifyType, NotifyType.JSON_RESULT>;
}

export interface JsonNotice extends BaseNotice {
  type: NotifyType.JSON_RESULT;
  result: JsonResult;
}

export type Notice = TextNotice | JsonNotice;

// ---------- 解析 ----------

export function parseNotice(body: string | null | undefined): Notice {
  const text = body ?? '';
  const success = text.charAt(0) === '0';
  const comma = text.indexOf(',');
  const typeRaw = comma >= 0 ? text.slice(1, comma) : text.slice(1);
  const parsed = Number.parseInt(typeRaw, 10);
  const type = Number.isNaN(parsed) ? NotifyType.UNKNOWN : (parsed as NotifyType);
  const message = comma >= 0 ? text.slice(comma + 1) : '';
  if (type === NotifyType.JSON_RESULT) {
    return { type, success, message, result: routeJsonResult(message) };
  }
  return { type, success, message } as TextNotice;
}

/** 把 JSON_RESULT 的 msg 转为判别联合；非 JSON 或解析失败降级为 text */
export function routeJsonResult(message: string): JsonResult {
  const raw = message.trim();
  if (!raw.startsWith('{')) {
    return { kind: 'text', name: '', raw: message, text: message };
  }
  let json: unknown;
  try {
    json = JSON.parse(raw);
  } catch {
    return { kind: 'text', name: '', raw: message, text: message };
  }
  if (!json || typeof json !== 'object' || Array.isArray(json)) {
    return { kind: 'text', name: '', raw: json, text: JSON.stringify(json) };
  }
  const obj = json as Record<string, unknown>;
  const name = str(obj.name);
  switch (name) {
    case 'dashboard':
      return parseDashboard(obj);
    case 'jad':
      return {
        kind: 'jad',
        name,
        className: str((obj.classInfo as Record<string, unknown> | undefined)?.name),
        location: str(obj.location),
        source: str(obj.source),
      };
    case 'heapdump':
      return {
        kind: 'heapdump',
        name,
        dumpFile: str(obj.dumpFile),
        encrypted: str(obj.encrypted),
        live: Boolean(obj.live),
      };
    default:
      return { kind: 'text', name, raw: json, text: JSON.stringify(json) };
  }
}

function parseDashboard(obj: Record<string, unknown>): DashboardResult {
  const mem = (obj.memoryInfo ?? {}) as Record<string, unknown>;
  const rt = (obj.runtimeInfo ?? {}) as Record<string, unknown>;
  return {
    kind: 'dashboard',
    name: 'dashboard',
    id: str(obj.id),
    threads: arr(obj.threads).map(t => {
      const o = (t ?? {}) as Record<string, unknown>;
      return {
        id: num(o.id),
        name: str(o.name),
        group: str(o.group),
        priority: num(o.priority),
        state: str(o.state) || 'UNKNOWN',
        cpu: num(o.cpu),
        deltaTime: num(o.deltaTime),
        time: num(o.time),
        interrupted: Boolean(o.interrupted),
        daemon: Boolean(o.daemon),
      };
    }),
    memoryInfo: {
      heap: arr(mem.heap).map(toMemoryEntry),
      nonheap: arr(mem.nonheap).map(toMemoryEntry),
      buffer_pool: arr(mem.buffer_pool).map(toMemoryEntry),
    },
    gcInfos: arr(obj.gcInfos).map(g => {
      const o = (g ?? {}) as Record<string, unknown>;
      return {
        name: str(o.name),
        collectionCount: num(o.collectionCount),
        collectionTime: num(o.collectionTime),
      };
    }),
    runtimeInfo: {
      timestamp: num(rt.timestamp),
      osName: str(rt.osName),
      osVersion: str(rt.osVersion),
      javaVersion: str(rt.javaVersion),
      javaHome: str(rt.javaHome),
      systemLoadAverage: num(rt.systemLoadAverage, -1),
      processors: num(rt.processors),
      uptime: num(rt.uptime),
    },
  };
}

function toMemoryEntry(v: unknown): MemoryEntry {
  const o = (v ?? {}) as Record<string, unknown>;
  return { type: str(o.type), name: str(o.name), used: num(o.used), total: num(o.total), max: num(o.max, -1) };
}

function arr(v: unknown): unknown[] {
  return Array.isArray(v) ? v : [];
}
function str(v: unknown): string {
  return typeof v === 'string' ? v : v == null ? '' : String(v);
}
function num(v: unknown, d = 0): number {
  const n = typeof v === 'number' ? v : Number(v);
  return Number.isFinite(n) ? n : d;
}

// ---------- 辅助 ----------

/** 文本类通知的终端输出（去掉多余换行） */
export function noticeLine(notice: BaseNotice): string {
  return notice.message.replace(/\s+$/, '');
}

/** 文本 JSON 的可读输出：短对象美化，长对象压缩成单行 */
export function formatTextResult(result: TextResult): string {
  if (result.raw && typeof result.raw === 'object') {
    const compact = JSON.stringify(result.raw);
    const head = result.name ? `${result.name}: ` : '';
    if (compact.length <= 400) return head + JSON.stringify(result.raw, null, 2);
    return head + compact;
  }
  return result.text;
}

/** 当前命令是否为 dashboard（服务端每 5s 推送一次，直到取消） */
export function isDashboardCommand(command: string): boolean {
  return /^\s*dashboard\b/i.test(command);
}

/** 远程主机是否就是本机（本机才允许直接下载 heapdump） */
export function isLocalRemote(remote: string | null | undefined): boolean {
  const r = (remote ?? '').trim().toLowerCase();
  return !r || r === 'localhost' || r === '127.0.0.1' || r === '::1' || r === '0.0.0.0';
}

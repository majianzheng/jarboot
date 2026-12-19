/** 控制台面板用到的纯格式化 / 分类工具（无 Vue 依赖） */
import type { DashboardResult, ThreadInfo } from '@/common/notice';

export const mb = (bytes: number, digits = 1): string => `${(bytes / 1048576).toFixed(digits)} MB`;

/** 有效上限：max <= 0 视为未定义，退回 total */
export function limitOf(e: { total: number; max: number }): number {
  return e.max > 0 ? e.max : e.total > 0 ? e.total : 0;
}

export function percent(used: number, limit: number): number {
  if (!(limit > 0)) return 0;
  return Math.max(0, Math.min(100, (used / limit) * 100));
}

/** 毫秒 → d h m s */
export function fmtDuration(ms: number): string {
  if (!Number.isFinite(ms) || ms < 0) return '—';
  const s = Math.floor(ms / 1000);
  const d = Math.floor(s / 86400);
  const h = Math.floor((s % 86400) / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = s % 60;
  if (d > 0) return `${d}d ${h}h ${m}m`;
  if (h > 0) return `${h}h ${m}m ${sec}s`;
  if (m > 0) return `${m}m ${sec}s`;
  return `${sec}s`;
}

export function fmtPercent(v: number, digits = 1): string {
  return `${v.toFixed(digits)}%`;
}

export function fmtTime(ts: number): string {
  if (!ts) return '—';
  const d = new Date(ts);
  const p = (n: number) => String(n).padStart(2, '0');
  return `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
}

export function sumCpu(threads: ThreadInfo[]): number {
  return threads.reduce((s, t) => s + (t.cpu || 0), 0);
}

export function countState(threads: ThreadInfo[], state: string): number {
  const u = state.toUpperCase();
  return threads.filter(t => t.state.toUpperCase() === u).length;
}

export function heapTotal(d: DashboardResult): { used: number; total: number } {
  return poolTotal(d.memoryInfo.heap);
}

export function nonHeapTotal(d: DashboardResult): { used: number; total: number } {
  return poolTotal(d.memoryInfo.nonheap);
}

/** 取聚合项（name 与 type 同名，如 heap/nonheap），否则求和 */
function poolTotal(list: { type: string; name: string; used: number; total: number }[]): { used: number; total: number } {
  const agg = list.find(e => e.name === e.type);
  if (agg) return { used: agg.used, total: agg.total };
  return list.reduce((acc, e) => ({ used: acc.used + e.used, total: acc.total + e.total }), { used: 0, total: 0 });
}

/** 线程状态 → 颜色类名（与 PC 一致） */
export function stateClass(state: string): string {
  switch ((state || '').toUpperCase()) {
    case 'NEW':
      return 'st-new';
    case 'RUNNABLE':
      return 'st-runnable';
    case 'BLOCKED':
      return 'st-blocked';
    case 'WAITING':
      return 'st-waiting';
    case 'TIMED_WAITING':
      return 'st-timed';
    case 'TERMINATED':
      return 'st-terminated';
    default:
      return 'st-unknown';
  }
}

/** CPU 占比 → 颜色类名：≤5 绿 / ≤15 紫 / 其余红（与 PC 一致） */
export function cpuClass(cpu: number): string {
  if (cpu <= 5) return 'cpu-ok';
  if (cpu <= 15) return 'cpu-mid';
  return 'cpu-hot';
}

export function memClass(p: number): string {
  if (p >= 90) return 'mem-hot';
  if (p >= 70) return 'mem-warn';
  return 'mem-ok';
}

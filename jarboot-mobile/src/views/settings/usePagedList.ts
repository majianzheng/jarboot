import { ref, type Ref } from 'vue';
import type { PagedList } from '@/api/settings';

export const PAGE_SIZE = 20;

export interface PageQuery {
  pageNo: number;
  pageSize: number;
}

/**
 * van-list（上拉加载）+ van-pull-refresh（下拉刷新）共用的分页状态。
 * 页码从 0 开始；加载失败时置 error，列表「点击重试」会再次触发 onLoad。
 */
export function usePagedList<T>(
  fetcher: (query: PageQuery) => Promise<PagedList<T>>,
  opts: { immediate?: boolean } = {},
) {
  const items: Ref<T[]> = ref([]);
  const loading = ref(false);
  const finished = ref(false);
  const error = ref(false);
  const refreshing = ref(false);
  const total = ref(0);
  let pageNo = 0;
  let fetching = false;
  let pendingReload = false;

  async function onLoad() {
    if (fetching) return;
    fetching = true;
    error.value = false;
    try {
      const res = await fetcher({ pageNo, pageSize: PAGE_SIZE });
      const rows = res?.rows ?? [];
      items.value = pageNo === 0 ? rows : items.value.concat(rows);
      total.value = res?.total ?? rows.length;
      finished.value = items.value.length >= total.value;
      pageNo += 1;
    } catch {
      error.value = true;
      finished.value = false;
    } finally {
      fetching = false;
      loading.value = false;
      refreshing.value = false;
      if (pendingReload) {
        pendingReload = false;
        void reload();
      }
    }
  }

  /** 回到第一页重拉（搜索、下拉刷新、增删改之后）；若正在请求则排队到其结束后再拉 */
  async function reload() {
    if (fetching) {
      pendingReload = true;
      return;
    }
    pageNo = 0;
    finished.value = false;
    error.value = false;
    loading.value = true;
    await onLoad();
  }

  function onRefresh() {
    refreshing.value = true;
    void reload();
  }

  if (opts.immediate) {
    loading.value = true;
    void onLoad();
  }

  return { items, loading, finished, error, refreshing, total, reload, onRefresh, onLoad };
}

export function pad(n: number) {
  return String(n).padStart(2, '0');
}

/** 毫秒时间戳 → "YYYY-MM-DD HH:mm[:ss]" */
export function formatTime(ms?: number | string | null, withSeconds = false) {
  if (ms === undefined || ms === null || ms === '' || Number.isNaN(Number(ms))) return '—';
  const d = new Date(Number(ms));
  const base = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
  return withSeconds ? `${base}:${pad(d.getSeconds())}` : base;
}

/**
 * 复制文本到剪贴板：优先 navigator.clipboard，非安全上下文（http）回落到 textarea + execCommand。
 * @returns 是否成功
 */
export async function copyText(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    // 继续回落
  }
  try {
    const ta = document.createElement('textarea');
    ta.value = text;
    ta.setAttribute('readonly', '');
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    const ok = document.execCommand('copy');
    document.body.removeChild(ta);
    return ok;
  } catch {
    return false;
  }
}

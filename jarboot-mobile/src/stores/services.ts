import { defineStore } from 'pinia';
import { i18n } from '@/i18n';
import { ServiceApi } from '@/api/services';
import { STATUS, canStart, canStop } from '@/common/status';
import type { ServiceInstance } from '@/types';

function find(list: ServiceInstance[], sid: string): ServiceInstance | null {
  for (const s of list) {
    if (s.sid === sid) return s;
    if (s.children?.length) {
      const hit = find(s.children, sid);
      if (hit) return hit;
    }
  }
  return null;
}

/** 收集叶子服务（nodeType 1 = 容器/分组节点，与 PC 端一致；接口未下发 isLeaf，故以 children 判定） */
function collect(list: ServiceInstance[], out: ServiceInstance[]) {
  for (const s of list) {
    if (s.children?.length) collect(s.children, out);
    else if (s.nodeType !== 1 && s.name) out.push(s);
  }
}

/**
 * 服务列表（与 PC 端 useServiceStore 同源数据：GET /api/jarboot/services，扁平数组；兼容 /groups 的树形结构）。
 * WS SERVER_STATUS 事件通过 setStatus 增量更新单个服务状态。
 */
export const useServiceStore = defineStore('services', {
  state: () => ({
    groups: [] as ServiceInstance[],
    /** 外部 attach 的 JVM 进程（来自 jvmGroups），不在服务列表里显示，但控制台页需要它的状态 */
    externals: [] as ServiceInstance[],
    loading: false,
    loaded: false,
  }),
  getters: {
    flat(state): ServiceInstance[] {
      const out: ServiceInstance[] = [];
      collect(state.groups, out);
      return out;
    },
    /** 按主机（hostName / host）分组渲染；单机时只有一组且不显示组名 */
    grouped(state): { name: string; items: ServiceInstance[] }[] {
      const out: { name: string; items: ServiceInstance[] }[] = [];
      const items = this.flat;
      const byHost = new Map<string, ServiceInstance[]>();
      for (const s of items) {
        const key = s.hostName || s.host || '';
        if (!byHost.has(key)) byHost.set(key, []);
        byHost.get(key)!.push(s);
      }
      if (byHost.size <= 1) {
        if (items.length) out.push({ name: '', items });
      } else {
        for (const [name, list] of byHost) {
          out.push({ name: name || i18n.global.t('services.localHost'), items: list });
        }
      }
      return out;
    },
    startable(): ServiceInstance[] {
      return this.flat.filter(s => canStart(s.status));
    },
    stoppable(): ServiceInstance[] {
      return this.flat.filter(s => canStop(s.status));
    },
  },
  actions: {
    async reload() {
      this.loading = true;
      try {
        const groups = (await ServiceApi.getServices()) || [];
        this.groups = Array.isArray(groups) ? groups : [];
        this.loaded = true;
      } finally {
        this.loading = false;
      }
    },
    isExternal(sid: string) {
      return this.externals.some(e => e.sid === sid);
    },
    findBySid(sid: string) {
      return find(this.groups, sid) || this.externals.find(e => e.sid === sid);
    },
    /** 登记外部 attach 的 JVM（重复登记时合并，保留最新状态） */
    registerExternal(item: ServiceInstance) {
      const i = this.externals.findIndex(e => e.sid === item.sid);
      if (i >= 0) this.externals.splice(i, 1, { ...this.externals[i], ...item });
      else this.externals.push(item);
    },
    setStatus(sid: string, status: string) {
      const service = this.findBySid(sid);
      if (!service || service.status === status) return service;
      switch (status) {
        case STATUS.STARTING:
        case STATUS.STOPPING:
        case STATUS.STOPPED:
        case STATUS.SCHEDULING:
        case STATUS.SCHEDULE_TASK_RUNNING:
        case STATUS.RUNNING:
          service.status = status;
          service.online = status !== STATUS.STOPPED;
          break;
        case STATUS.ATTACHING:
          service.attaching = true;
          service.attached = false;
          break;
        case STATUS.ATTACHED:
          service.attaching = false;
          service.attached = true;
          service.status = STATUS.ATTACHED;
          break;
        case STATUS.EXITED:
          service.attaching = false;
          service.attached = false;
          service.status = STATUS.NOT_ATTACHED;
          break;
        case STATUS.TRUSTED:
          service.trusted = true;
          service.status = STATUS.ATTACHED;
          break;
        case STATUS.NOT_TRUSTED:
          service.trusted = false;
          service.status = STATUS.ATTACHED;
          break;
        default:
          break;
      }
      this.groups = [...this.groups];
      return service;
    },
  },
});

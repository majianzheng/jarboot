export const STATUS = {
  RUNNING: 'RUNNING',
  STOPPED: 'STOPPED',
  STARTING: 'STARTING',
  STOPPING: 'STOPPING',
  SCHEDULING: 'SCHEDULING',
  SCHEDULE_TASK_RUNNING: 'SCHEDULE_TASK_RUNNING',
  ATTACHED: 'ATTACHED',
  NOT_ATTACHED: 'NOT_ATTACHED',
  ATTACHING: 'ATTACHING',
  EXITED: 'EXITED',
  TRUSTED: 'TRUSTED',
  NOT_TRUSTED: 'NOT_TRUSTED',
} as const;

export type TagType = 'primary' | 'success' | 'warning' | 'danger' | 'default';

/** 状态 → Vant Tag 类型 */
export function statusType(status?: string): TagType {
  switch (status) {
    case STATUS.RUNNING:
    case STATUS.ATTACHED:
    case STATUS.TRUSTED:
      return 'success';
    case STATUS.STARTING:
    case STATUS.STOPPING:
    case STATUS.ATTACHING:
    case STATUS.SCHEDULE_TASK_RUNNING:
      return 'warning';
    case STATUS.STOPPED:
    case STATUS.EXITED:
      // 已停止/已退出属于正常状态，用中性灰而非红色告警
      return 'default';
    case STATUS.NOT_ATTACHED:
    case STATUS.NOT_TRUSTED:
    case STATUS.SCHEDULING:
      return 'warning';
    default:
      return 'default';
  }
}

/** 状态 → i18n key */
export function statusKey(status?: string) {
  return status && status in STATUS ? `status.${status}` : 'status.UNKNOWN';
}

/** 是否处于过渡中（启动中 / 停止中 / 接入中） */
export function isBusy(status?: string) {
  return status === STATUS.STARTING || status === STATUS.STOPPING || status === STATUS.ATTACHING;
}

export function canStart(status?: string) {
  return status === STATUS.STOPPED || status === STATUS.EXITED;
}

export function canStop(status?: string) {
  return status === STATUS.RUNNING || status === STATUS.ATTACHED || status === STATUS.SCHEDULING;
}

export function canRestart(status?: string) {
  return canStop(status) || canStart(status);
}

import { useI18n } from 'vue-i18n';
import { showConfirmDialog, showSuccessToast } from 'vant';
import { ServiceApi } from '@/api/services';
import { isBusy } from '@/common/status';
import type { ServiceInstance } from '@/types';

export type ServiceAction = 'start' | 'stop' | 'restart';

/**
 * 服务启停的统一交互：确认 → 调集群接口 → 轻提示。
 * host 为 null/空表示本机服务，服务端正常接受，不需要前端拦截。
 */
export function useServiceAction() {
  const { t } = useI18n();

  async function act(kind: ServiceAction, service: ServiceInstance): Promise<boolean> {
    if (!service || isBusy(service.status)) return false;
    try {
      await showConfirmDialog({
        title: service.title || service.name,
        message: t(`services.${kind}Tip`, { name: service.name }),
        confirmButtonColor: kind === 'stop' ? '#ef4444' : undefined,
      });
    } catch {
      return false;
    }
    try {
      await ServiceApi[kind]([service]);
      showSuccessToast(t('services.sent'));
      return true;
    } catch {
      // 请求拦截器已提示
      return false;
    }
  }

  return { act };
}

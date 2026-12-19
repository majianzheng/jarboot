<template>
  <div class="audit">
    <div class="jb-pad audit__search">
      <van-search v-model="q.username" shape="round" :placeholder="t('settings.auditPage.username')" @search="apply" @clear="apply" />
      <van-search v-model="q.operation" shape="round" :placeholder="t('settings.auditPage.searchOperation')" @search="apply" @clear="apply" />
    </div>
    <div class="jb-pad audit__total">
      <span>{{ t('settings.sc.all') }} {{ total }}</span>
    </div>

    <van-pull-refresh v-model="refreshing" @refresh="onRefresh">
      <van-list
        v-model:loading="loading"
        :finished="finished"
        :error="error"
        :error-text="t('settings.sc.retry')"
        :loading-text="t('common.loading')"
        @load="onLoad"
      >
        <div class="jb-pad">
          <div v-for="log in items" :key="log.id" class="jb-card audit__item">
            <div class="audit__head">
              <span class="jb-pill audit__method">{{ log.method || '—' }}</span>
              <span class="audit__op">{{ log.operation || '—' }}</span>
              <span class="audit__time">{{ formatTime(log.createTime, true) }}</span>
            </div>
            <div class="audit__meta">
              <span class="audit__who">
                <van-icon name="user-o" />
                {{ log.username || '—' }}
              </span>
              <span class="audit__who">
                <van-icon name="location-o" />
                {{ log.remoteIp || '—' }}
              </span>
            </div>
            <div v-if="log.argument" class="audit__arg" @click="showArg(log)">{{ log.argument }}</div>
          </div>
          <van-empty v-if="finished && !items.length && !error" :description="t('settings.sc.empty')" />
        </div>
      </van-list>
    </van-pull-refresh>
  </div>
</template>

<script setup lang="ts">
import { reactive } from 'vue';
import { useI18n } from 'vue-i18n';
import { showDialog } from 'vant';
import { getAuditLogs, type AuditLog } from '@/api/settings';
import { formatTime, usePagedList } from './usePagedList';

defineOptions({ name: 'AuditPage' });
const { t } = useI18n();

const q = reactive({ username: '', operation: '' });
const { items, loading, finished, error, refreshing, total, reload, onRefresh, onLoad } = usePagedList<AuditLog>(params =>
  getAuditLogs({ ...params, ...q }),
);

function apply() {
  void reload();
}

/** 参数可能很长，点击后弹窗完整展示 */
function showArg(log: AuditLog) {
  showDialog({
    title: log.operation || t('settings.auditPage.argument'),
    message: log.argument,
    confirmButtonText: t('common.ok'),
    messageAlign: 'left',
  });
}
</script>

<style scoped>
.audit {
  padding: 4px 0 8px;
}
.audit__search {
  display: flex;
  gap: 8px;
  padding: 0;
}
.audit__search :deep(.van-search) {
  flex: 1;
  padding: 6px 8px;
  background: transparent;
}
.audit__search :deep(.van-search__content) {
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.audit__total {
  font-size: 12px;
  color: var(--jb-text-3);
}
.audit__item {
  padding: 12px 14px;
}
.audit__head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.audit__method {
  flex: none;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}
.audit__op {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--jb-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.audit__time {
  flex: none;
  font-size: 11px;
  color: var(--jb-text-3);
}
.audit__meta {
  display: flex;
  gap: 14px;
  margin-top: 6px;
  font-size: 12px;
  color: var(--jb-text-2);
}
.audit__who {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.audit__arg {
  margin-top: 8px;
  padding: 6px 10px;
  border-radius: 8px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  color: var(--jb-text-2);
  background: var(--jb-fill);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>

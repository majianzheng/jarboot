<template>
  <div class="hosts">
    <van-pull-refresh v-model="refreshing" :success-text="t('settings.sc.refreshList')" @refresh="load">
      <div class="jb-pad">
        <van-cell-group inset>
          <van-cell v-for="(h, i) in hosts" :key="h" center>
            <template #title>
              <div class="hosts__row">
                <span class="hosts__idx">{{ i + 1 }}</span>
                <span class="hosts__host">{{ h }}</span>
              </div>
            </template>
            <template #right-icon>
              <button type="button" class="jb-chip jb-chip--danger" @click="remove(h)">{{ t('settings.sc.delete') }}</button>
            </template>
          </van-cell>
        </van-cell-group>
        <van-empty v-if="!loading && !hosts.length" :description="t('settings.hosts.empty')" />
        <div v-if="loading && !hosts.length" class="hosts__loading"><van-loading size="20" vertical>{{ t('common.loading') }}</van-loading></div>
      </div>
    </van-pull-refresh>

    <button type="button" class="jb-fab hosts__fab" :aria-label="t('settings.hosts.add')" @click="openAdd">
      <van-icon name="plus" />
    </button>

    <SettingsPopup :show="showEdit" :title="t('settings.hosts.add')" :busy="saving">
      <van-form ref="formRef" @submit="submit">
        <van-cell-group inset>
          <van-field
            v-model="form.host"
            name="host"
            :label="t('settings.hosts.host')"
            :placeholder="t('settings.hosts.hostPh')"
            clearable
            :rules="[{ validator: v => !!(v && v.trim()) || t('settings.hosts.hostRequired') }]"
          />
        </van-cell-group>
      </van-form>
      <template #footer>
        <button type="button" class="jb-btn jb-btn--ghost" @click="showEdit = false">{{ t('common.cancel') }}</button>
        <button type="button" class="jb-btn" :disabled="saving" @click="formRef?.submit()">{{ t('settings.sc.create') }}</button>
      </template>
    </SettingsPopup>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog, showSuccessToast, type FormInstance } from 'vant';
import { addTrustedHost, deleteTrustedHost, getTrustedHosts } from '@/api/settings';
import SettingsPopup from './SettingsPopup.vue';

defineOptions({ name: 'TrustedHostsPage' });
const { t } = useI18n();

const hosts = ref<string[]>([]);
const loading = ref(false);
const refreshing = ref(false);

async function load() {
  loading.value = true;
  try {
    hosts.value = (await getTrustedHosts()) ?? [];
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false;
    refreshing.value = false;
  }
}

const showEdit = ref(false);
const saving = ref(false);
const formRef = ref<FormInstance>();
const form = reactive({ host: '' });

function openAdd() {
  form.host = '';
  showEdit.value = true;
}

async function submit() {
  if (saving.value) return;
  saving.value = true;
  try {
    await addTrustedHost(form.host.trim());
    showSuccessToast(t('settings.sc.created'));
    showEdit.value = false;
    await load();
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false;
  }
}

async function remove(host: string) {
  try {
    await showConfirmDialog({ message: t('settings.sc.confirmDelete', { name: host }) });
  } catch {
    return;
  }
  try {
    await deleteTrustedHost(host);
    showSuccessToast(t('settings.sc.deleted'));
    await load();
  } catch {
    /* 拦截器已提示 */
  }
}

void load();
</script>

<style scoped>
.hosts {
  padding: 4px 0 8px;
}
.hosts__row {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}
.hosts__idx {
  flex: none;
  width: 24px;
  height: 24px;
  border-radius: 8px;
  font-size: 11px;
  line-height: 24px;
  text-align: center;
  color: var(--jb-text-2);
  background: var(--jb-fill);
}
.hosts__host {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 14px;
  color: var(--jb-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hosts__fab {
  position: fixed;
  right: 16px;
  bottom: calc(24px + var(--jb-safe-bottom));
}
.hosts__loading {
  padding: 24px 0;
  color: var(--jb-text-3);
}
</style>

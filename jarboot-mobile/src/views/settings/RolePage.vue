<template>
  <div class="role">
    <div class="role__search jb-pad">
      <van-search v-model="q.role" shape="round" :placeholder="t('settings.rolePage.searchRole')" @search="apply" @clear="apply" />
      <van-search v-model="q.name" shape="round" :placeholder="t('settings.rolePage.searchName')" @search="apply" @clear="apply" />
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
          <div v-for="r in items" :key="r.id" class="jb-card role__item">
            <div class="role__head">
              <div class="role__title">
                <span class="role__code">{{ r.role }}</span>
                <span v-if="isBuiltIn(r.role)" class="jb-pill role__pill">{{ t('settings.sc.builtIn') }}</span>
              </div>
              <div class="role__name">{{ r.name }}</div>
            </div>
            <div class="role__meta">
              <span>{{ t('settings.sc.createdAt') }} {{ formatTime(r.createTime) }}</span>
            </div>
            <div class="role__btns">
              <button type="button" class="jb-chip" @click="openEdit(r)">{{ t('settings.sc.edit') }}</button>
              <button
                type="button"
                class="jb-chip jb-chip--danger"
                :disabled="isBuiltIn(r.role)"
                @click="remove(r)"
              >
                {{ t('settings.sc.delete') }}
              </button>
            </div>
          </div>
          <van-empty v-if="finished && !items.length && !error" :description="t('settings.sc.empty')" />
        </div>
      </van-list>
    </van-pull-refresh>

    <button type="button" class="jb-fab role__fab" :aria-label="t('settings.rolePage.create')" @click="openCreate">
      <van-icon name="plus" />
    </button>

    <SettingsPopup :show="showEdit" :title="editing ? t('settings.rolePage.edit') : t('settings.rolePage.create')" :busy="saving">
      <van-form ref="formRef" @submit="submit">
        <van-cell-group inset>
          <van-field
            v-model="form.role"
            name="role"
            :label="t('settings.rolePage.role')"
            :placeholder="t('settings.rolePage.rolePh')"
            :disabled="editing"
            clearable
            :rules="[{ validator: roleRule }]"
          />
          <van-field
            v-model="form.name"
            name="name"
            :label="t('settings.rolePage.name')"
            :placeholder="t('settings.rolePage.namePh')"
            clearable
            maxlength="26"
            :rules="[{ validator: nameRule }]"
          />
        </van-cell-group>
        <div class="role__tip">{{ t('settings.rolePage.builtInTip') }}</div>
      </van-form>
      <template #footer>
        <button type="button" class="jb-btn jb-btn--ghost" @click="showEdit = false">{{ t('common.cancel') }}</button>
        <button type="button" class="jb-btn" :disabled="saving" @click="formRef?.submit()">{{ t('settings.sc.save') }}</button>
      </template>
    </SettingsPopup>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog, showSuccessToast, type FormInstance } from 'vant';
import { createRole, deleteRole, getRoles, renameRole, type RoleInfo } from '@/api/settings';
import SettingsPopup from './SettingsPopup.vue';
import { formatTime, usePagedList } from './usePagedList';

defineOptions({ name: 'RolePage' });
const { t } = useI18n();

const BUILT_IN = ['ROLE_ADMIN', 'ROLE_SYS', 'ROLE_CLUSTER'];
const isBuiltIn = (role: string) => BUILT_IN.includes(role);

/** 后端 RoleServiceImpl 的 PATTEN */
const ROLE_PATTERN = /^ROLE_[A-Z0-9]{1,10}$/;

const q = reactive({ role: '', name: '' });
const { items, loading, finished, error, refreshing, reload, onRefresh, onLoad } = usePagedList<RoleInfo>(params =>
  getRoles({ ...params, ...q }),
);

/** 搜索条件变化后回到第一页 */
function apply() {
  void reload();
}

// ---------------------------------------------------------------- 表单
const showEdit = ref(false);
const editing = ref(false);
const saving = ref(false);
const formRef = ref<FormInstance>();
const form = reactive({ role: '', name: '' });

const roleRule = (v: string) => ROLE_PATTERN.test(v.trim()) || t('settings.rolePage.rolePattern');
const nameRule = (v: string) => {
  const s = (v ?? '').trim();
  return (s.length >= 1 && s.length <= 26) || t('settings.rolePage.nameLength');
};

function openCreate() {
  editing.value = false;
  form.role = '';
  form.name = '';
  showEdit.value = true;
}

function openEdit(r: RoleInfo) {
  editing.value = true;
  form.role = r.role;
  form.name = r.name;
  showEdit.value = true;
}

async function submit() {
  if (saving.value) return;
  saving.value = true;
  try {
    if (editing.value) {
      await renameRole(form.role, form.name.trim());
      showSuccessToast(t('settings.sc.updated'));
    } else {
      await createRole(form.role.trim(), form.name.trim());
      showSuccessToast(t('settings.sc.created'));
    }
    showEdit.value = false;
    await reload();
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false;
  }
}

async function remove(r: RoleInfo) {
  try {
    await showConfirmDialog({ message: t('settings.sc.confirmDelete', { name: r.name || r.role }) });
  } catch {
    return;
  }
  try {
    await deleteRole(r.role);
    showSuccessToast(t('settings.sc.deleted'));
    await reload();
  } catch {
    /* 拦截器已提示 */
  }
}
</script>

<style scoped>
.role {
  padding: 4px 0 8px;
}
.role__search {
  display: flex;
  gap: 8px;
  padding: 0;
}
.role__search :deep(.van-search) {
  flex: 1;
  padding: 6px 8px;
  background: transparent;
}
.role__search :deep(.van-search__content) {
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.role__item {
  padding: 14px 14px 12px;
}
.role__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.role__title {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.role__code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 15px;
  font-weight: 700;
  color: var(--jb-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.role__pill {
  flex: none;
}
.role__name {
  flex: none;
  max-width: 45%;
  font-size: 13px;
  color: var(--jb-text-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.role__meta {
  margin-top: 6px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.role__btns {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}
.role__btns :deep(button:disabled) {
  opacity: 0.45;
}
.role__fab {
  position: fixed;
  right: 16px;
  bottom: calc(24px + var(--jb-safe-bottom));
}
.role__tip {
  padding: 12px 20px 4px;
  font-size: 12px;
  color: var(--jb-text-3);
}
</style>

<template>
  <div class="user">
    <div class="jb-pad">
      <van-search v-model="q.username" shape="round" :placeholder="t('settings.userPage.username')" @search="apply" @clear="apply" />
      <div v-if="allRoles.length" class="user__chips">
        <button type="button" class="jb-chip" :class="{ 'user__chip--on': q.role === '' }" @click="setRole('')">
          {{ t('settings.sc.all') }}
        </button>
        <button
          v-for="r in allRoles"
          :key="r.role"
          type="button"
          class="jb-chip"
          :class="{ 'user__chip--on': q.role === r.role }"
          @click="setRole(r.role)"
        >
          {{ r.name || r.role }}
        </button>
      </div>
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
          <div v-for="u in items" :key="u.id" class="jb-card user__item">
            <div class="user__head">
              <div class="user__avatar">
                <img v-if="avatars[u.username]" :src="avatars[u.username]" alt="" />
                <van-icon v-else name="user-o" />
              </div>
              <div class="user__who">
                <div class="user__uname">
                  <span>{{ u.username }}</span>
                  <span v-if="u.username === 'jarboot'" class="jb-pill user__pill">{{ t('settings.sc.builtIn') }}</span>
                </div>
                <div class="user__full">{{ u.fullName || u.userDir || '' }}</div>
              </div>
            </div>
            <div class="user__roles">
              <span v-for="r in roleOf(u.roles)" :key="r" class="jb-pill jb-pill--brand">{{ roleName(r) }}</span>
            </div>
            <div class="user__meta">
              <span v-if="u.userDir">{{ t('settings.userPage.userDir') }}: {{ u.userDir }}</span>
              <span>{{ t('settings.sc.createdAt') }} {{ formatTime(u.createTime) }}</span>
            </div>
            <div class="user__btns">
              <button type="button" class="jb-chip" @click="openEdit(u)">{{ t('settings.sc.edit') }}</button>
              <button v-if="canChangePassword(u)" type="button" class="jb-chip" @click="openPassword(u)">
                {{ t('settings.userPage.changePassword') }}
              </button>
              <button type="button" class="jb-chip jb-chip--danger" :disabled="u.username === 'jarboot'" @click="remove(u)">
                {{ t('settings.sc.delete') }}
              </button>
            </div>
          </div>
          <van-empty v-if="finished && !items.length && !error" :description="t('settings.sc.empty')" />
        </div>
      </van-list>
    </van-pull-refresh>

    <button type="button" class="jb-fab user__fab" :aria-label="t('settings.userPage.create')" @click="openCreate">
      <van-icon name="plus" />
    </button>

    <!-- 新增 / 编辑 -->
    <SettingsPopup :show="showEdit" :title="editing ? t('settings.userPage.edit') : t('settings.userPage.create')" :busy="saving">
      <van-form ref="formRef" @submit="submit">
        <div class="user__avatar-row">
          <button type="button" class="user__avatar user__avatar--lg" @click="pickAvatar">
            <img v-if="form.avatar" :src="form.avatar" alt="" />
            <van-icon v-else name="photograph" />
          </button>
          <div class="user__avatar-text">
            <div>{{ t('settings.userPage.avatar') }}</div>
            <div class="user__avatar-sub">{{ t('settings.userPage.changeAvatar') }}</div>
          </div>
          <input ref="avatarInput" type="file" accept="image/*" hidden @change="onAvatar" />
        </div>
        <van-cell-group inset>
          <van-field
            v-model="form.username"
            name="username"
            :label="t('settings.userPage.username')"
            :placeholder="t('settings.userPage.usernamePh')"
            :disabled="editing"
            clearable
            maxlength="18"
            :rules="[{ validator: usernameRule }]"
          />
          <van-field
            v-model="form.fullName"
            name="fullName"
            :label="t('settings.userPage.fullName')"
            :placeholder="t('settings.userPage.fullNamePh')"
            clearable
            maxlength="26"
            :rules="[{ validator: fullNameRule }]"
          />
          <van-field name="roles" :label="t('settings.userPage.roles')" :rules="[{ validator: rolesRule }]">
            <template #input>
              <van-checkbox-group v-model="form.roles" :disabled="editing && form.username === 'jarboot'" direction="horizontal" class="user__checks">
                <van-checkbox v-for="r in assignableRoles" :key="r.role" :name="r.role" shape="square" icon-size="18">
                  {{ r.name || r.role }}
                </van-checkbox>
              </van-checkbox-group>
            </template>
          </van-field>
          <van-field
            v-model="form.userDir"
            name="userDir"
            :label="t('settings.userPage.userDir')"
            :placeholder="t('settings.userPage.userDirPh')"
            clearable
            maxlength="18"
            :rules="[{ validator: userDirRule }]"
          />
        </van-cell-group>
        <div v-if="dirs.length" class="user__dirs">
          <span class="user__dirs-label">{{ t('settings.userPage.userDirTip') }}</span>
          <button v-for="d in dirs" :key="d" type="button" class="jb-chip" :class="{ 'user__chip--on': form.userDir === d }" @click="form.userDir = d">
            {{ d }}
          </button>
        </div>
        <van-cell-group v-if="!editing" inset class="user__pw">
          <van-field
            v-model="form.password"
            name="password"
            type="password"
            :label="t('settings.userPage.password')"
            :placeholder="t('settings.userPage.passwordPh')"
            maxlength="17"
            :rules="[{ validator: passwordRule }]"
          />
          <van-field
            v-model="form.rePassword"
            name="rePassword"
            type="password"
            :label="t('settings.userPage.rePassword')"
            :placeholder="t('settings.userPage.passwordPh')"
            maxlength="17"
            :rules="[{ validator: rePasswordRule }]"
          />
        </van-cell-group>
        <div v-if="editing && form.username === 'jarboot'" class="user__tip">{{ t('settings.userPage.builtInTip') }}</div>
      </van-form>
      <template #footer>
        <button type="button" class="jb-btn jb-btn--ghost" @click="showEdit = false">{{ t('common.cancel') }}</button>
        <button type="button" class="jb-btn" :disabled="saving" @click="formRef?.submit()">{{ t('settings.sc.save') }}</button>
      </template>
    </SettingsPopup>

    <!-- 修改密码 -->
    <SettingsPopup :show="showPwd" :title="t('settings.userPage.changePassword')" :busy="saving">
      <div class="user__pwd-user">{{ pwdForm.username }}</div>
      <van-form ref="pwdFormRef" @submit="submitPassword">
        <van-cell-group inset>
          <van-field
            v-model="pwdForm.oldPassword"
            type="password"
            name="oldPassword"
            :label="t('settings.userPage.oldPassword')"
            :rules="[{ validator: requiredRule(t('settings.userPage.oldPasswordRequired')) }]"
          />
          <van-field
            v-model="pwdForm.password"
            type="password"
            name="password"
            :label="t('settings.userPage.password')"
            :placeholder="t('settings.userPage.passwordPh')"
            maxlength="17"
            :rules="[{ validator: passwordRule }]"
          />
          <van-field
            v-model="pwdForm.rePassword"
            type="password"
            name="rePassword"
            :label="t('settings.userPage.rePassword')"
            :rules="[{ validator: v => v === pwdForm.password || t('settings.userPage.passwordMismatch') }]"
          />
        </van-cell-group>
      </van-form>
      <template #footer>
        <button type="button" class="jb-btn jb-btn--ghost" @click="showPwd = false">{{ t('common.cancel') }}</button>
        <button type="button" class="jb-btn" :disabled="saving" @click="pwdFormRef?.submit()">{{ t('settings.sc.save') }}</button>
      </template>
    </SettingsPopup>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog, showSuccessToast, type FormInstance } from 'vant';
import {
  changePassword,
  createUser,
  deleteUser,
  getRoleList,
  getUserAvatar,
  getUserDirs,
  getUsers,
  updateUser,
  type RoleInfo,
  type UserRow,
} from '@/api/settings';
import { useUserStore } from '@/stores/user';
import SettingsPopup from './SettingsPopup.vue';
import { formatTime, usePagedList } from './usePagedList';

defineOptions({ name: 'UserPage' });
const { t } = useI18n();
const userStore = useUserStore();

/** 后端 UserServiceImpl 校验：用户名/目录 3–18 位字母数字下划线，密码 5–17 位 */
const NAME_PATTERN = /^[A-Za-z0-9_]{3,18}$/;
/** 这些角色不能分配给用户 */
const NOT_ASSIGNABLE = ['ROLE_SYS', 'ROLE_CLUSTER'];

const q = reactive({ username: '', role: '' });
const { items, loading, finished, error, refreshing, reload, onRefresh, onLoad } = usePagedList<UserRow>(params =>
  getUsers({ ...params, ...q }),
);

const allRoles = ref<RoleInfo[]>([]);
/** 可分配给用户的角色（排除系统 / 集群角色） */
const assignableRoles = computed(() => allRoles.value.filter(r => !NOT_ASSIGNABLE.includes(r.role)));
const roleMap = reactive<Record<string, string>>({});
const dirs = ref<string[]>([]);
const avatars = reactive<Record<string, string>>({});

function apply() {
  void reload();
}
function setRole(role: string) {
  q.role = role;
  void reload();
}

function roleOf(roles: string) {
  return (roles || '').split(',').filter(Boolean);
}
function roleName(role: string) {
  return roleMap[role] || role;
}

async function loadRoles() {
  try {
    const list = (await getRoleList()) ?? [];
    allRoles.value = list.filter(r => r.role !== 'ROLE_SYS');
    for (const r of list) roleMap[r.role] = r.name;
  } catch {
    /* 拦截器已提示 */
  }
}
async function loadDirs() {
  try {
    dirs.value = (await getUserDirs()) ?? [];
  } catch {
    /* 拦截器已提示 */
  }
}

const canChangePassword = (u: UserRow) => userStore.username === 'jarboot' || userStore.username === u.username;

// ---------------------------------------------------------------- 新增 / 编辑
const showEdit = ref(false);
const editing = ref(false);
const saving = ref(false);
const formRef = ref<FormInstance>();
const avatarInput = ref<HTMLInputElement>();
const form = reactive({ username: '', fullName: '', roles: [] as string[], userDir: '', password: '', rePassword: '', avatar: '' });

const requiredRule = (msg: string) => (v: string) => (!!v && v.length > 0) || msg;
const usernameRule = (v: string) => NAME_PATTERN.test(v ?? '') || t('settings.userPage.usernamePattern');
const fullNameRule = (v: string) => {
  const s = v ?? '';
  return (s.length <= 26 && !/[\r\n]/.test(s)) || t('settings.userPage.fullNameMax');
};
const rolesRule = (v: string[]) => (Array.isArray(v) && v.length > 0) || t('settings.userPage.rolesRequired');
const userDirRule = (v: string) => !v || NAME_PATTERN.test(v) || t('settings.userPage.userDirPattern');
const passwordRule = (v: string) => (v?.length >= 5 && v?.length <= 17) || t('settings.userPage.passwordRange');
const rePasswordRule = (v: string) => v === form.password || t('settings.userPage.passwordMismatch');

function resetForm() {
  Object.assign(form, { username: '', fullName: '', roles: [], userDir: '', password: '', rePassword: '', avatar: '' });
}

function openCreate() {
  editing.value = false;
  resetForm();
  showEdit.value = true;
}

async function openEdit(u: UserRow) {
  editing.value = true;
  resetForm();
  form.username = u.username;
  form.fullName = u.fullName ?? '';
  form.roles = roleOf(u.roles);
  form.userDir = u.userDir ?? '';
  showEdit.value = true;
  if (!avatars[u.username]) {
    try {
      const a = await getUserAvatar(u.username);
      if (a) avatars[u.username] = a;
    } catch {
      /* 拦截器已提示 */
    }
  }
  form.avatar = avatars[u.username] ?? '';
}

function pickAvatar() {
  avatarInput.value?.click();
}

/** 选图后缩放到 128px 的 data URL（与 PC 端头像裁剪输出一致，直接作为字符串字段提交） */
function onAvatar(e: Event) {
  const input = e.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file) return;
  const url = URL.createObjectURL(file);
  const img = new Image();
  img.onload = () => {
    const size = 128;
    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext('2d');
    if (ctx) {
      // 居中裁方
      const side = Math.min(img.width, img.height);
      ctx.drawImage(img, (img.width - side) / 2, (img.height - side) / 2, side, side, 0, 0, size, size);
      form.avatar = canvas.toDataURL('image/png');
    }
    URL.revokeObjectURL(url);
  };
  img.onerror = () => URL.revokeObjectURL(url);
  img.src = url;
}

async function submit() {
  if (saving.value) return;
  saving.value = true;
  try {
    const data = {
      username: form.username,
      fullName: form.fullName.trim(),
      roles: form.roles.join(','),
      userDir: form.userDir.trim(),
      avatar: form.avatar,
    };
    if (editing.value) {
      await updateUser(data);
      showSuccessToast(t('settings.sc.updated'));
      if (form.avatar) avatars[form.username] = form.avatar;
      else delete avatars[form.username];
      if (form.username === userStore.username) await userStore.fetchUser();
    } else {
      await createUser({ ...data, password: form.password });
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

// ---------------------------------------------------------------- 修改密码
const showPwd = ref(false);
const pwdFormRef = ref<FormInstance>();
const pwdForm = reactive({ username: '', oldPassword: '', password: '', rePassword: '' });

function openPassword(u: UserRow) {
  Object.assign(pwdForm, { username: u.username, oldPassword: '', password: '', rePassword: '' });
  showPwd.value = true;
}

async function submitPassword() {
  if (saving.value) return;
  saving.value = true;
  try {
    await changePassword({ username: pwdForm.username, password: pwdForm.password, oldPassword: pwdForm.oldPassword });
    showSuccessToast(t('settings.sc.saved'));
    showPwd.value = false;
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false;
  }
}

async function remove(u: UserRow) {
  try {
    await showConfirmDialog({ message: t('settings.sc.confirmDelete', { name: u.username }) });
  } catch {
    return;
  }
  try {
    await deleteUser(u.id);
    showSuccessToast(t('settings.sc.deleted'));
    await reload();
  } catch {
    /* 拦截器已提示 */
  }
}

void loadRoles();
void loadDirs();
</script>

<style scoped>
.user {
  padding: 4px 0 8px;
}
.user :deep(.van-search) {
  padding: 6px 0;
  background: transparent;
}
.user :deep(.van-search__content) {
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.user__chips {
  display: flex;
  gap: 8px;
  margin: 4px 0 8px;
  overflow-x: auto;
  scrollbar-width: none;
}
.user__chips::-webkit-scrollbar {
  display: none;
}
.user__chip--on {
  color: var(--jb-card-bg);
  background: var(--jb-gradient);
  border-color: transparent;
}
.user__item {
  padding: 14px 14px 12px;
}
.user__head {
  display: flex;
  align-items: center;
  gap: 12px;
}
.user__avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  flex: none;
  border-radius: 50%;
  overflow: hidden;
  color: var(--jb-text-3);
  background: var(--jb-fill);
  border: 0;
  padding: 0;
}
.user__avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.user__avatar--lg {
  width: 64px;
  height: 64px;
  font-size: 22px;
  color: var(--jb-brand);
  background: var(--jb-card-bg-2);
}
.user__who {
  min-width: 0;
  flex: 1;
}
.user__uname {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 700;
  color: var(--jb-text);
}
.user__pill {
  flex: none;
}
.user__full {
  margin-top: 2px;
  font-size: 12px;
  color: var(--jb-text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.user__roles {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}
.user__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 14px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.user__btns {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}
.user__btns :deep(button:disabled) {
  opacity: 0.45;
}
.user__fab {
  position: fixed;
  right: 16px;
  bottom: calc(24px + var(--jb-safe-bottom));
}
.user__avatar-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 16px 20px 8px;
}
.user__avatar-text {
  font-size: 14px;
  font-weight: 600;
  color: var(--jb-text);
}
.user__avatar-sub {
  margin-top: 2px;
  font-size: 12px;
  font-weight: 400;
  color: var(--jb-text-3);
}
.user__checks {
  gap: 10px;
  padding: 6px 0;
}
.user__dirs {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 12px 20px 4px;
}
.user__dirs-label {
  font-size: 12px;
  color: var(--jb-text-3);
}
.user__pw {
  margin-top: 12px;
}
.user__tip {
  padding: 12px 20px 4px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.user__pwd-user {
  padding: 0 20px 12px;
  font-size: 13px;
  color: var(--jb-text-2);
}
</style>

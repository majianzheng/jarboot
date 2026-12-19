<template>
  <div class="priv">
    <div class="priv__roles jb-pad">
      <div class="priv__chips">
        <button
          v-for="r in roles"
          :key="r.role"
          type="button"
          class="jb-chip priv__chip"
          :class="{ 'priv__chip--on': r.role === current }"
          @click="select(r.role)"
        >
          {{ r.name || r.role }}
        </button>
        <div v-if="!roles.length && !loadingRoles" class="priv__hint">{{ t('settings.perm.selectRole') }}</div>
      </div>
    </div>

    <div v-if="locked" class="priv__lock">
      <van-icon name="lock" />
      <span>{{ t('settings.perm.lockedTip') }}</span>
    </div>

    <div class="jb-pad">
      <van-cell-group inset>
        <van-cell center v-for="code in CODES" :key="code">
          <template #title>
            <div class="priv__label">
              <span>{{ t(`settings.perm.${code}`) }}</span>
              <span class="priv__code">{{ code }}</span>
            </div>
          </template>
          <template #right-icon>
            <van-switch
              :model-value="state[code]"
              :disabled="locked || savingCode === code"
              size="22"
              :loading="savingCode === code"
              @update:model-value="v => toggle(code, v)"
            />
          </template>
        </van-cell>
      </van-cell-group>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { showSuccessToast } from 'vant';
import { getPrivilegeByRole, getRoleList, setPrivilege, type RoleInfo } from '@/api/settings';
import { useUserStore } from '@/stores/user';

defineOptions({ name: 'PrivilegePage' });
const { t } = useI18n();

/** 与 PC 端一致的权限码全集 */
const CODES = [
  'SERVICES_MGR',
  'ONLINE_DEBUG',
  'TOOLS',
  'MONITOR',
  'FILE_MGR',
  'TERMINAL',
  'PLUGINS',
  'SETTING',
  'PREFERENCES_CONFIG',
  'SYSTEM_SETTING',
  'ROLE_MGR',
  'USER_LIST',
  'PRIVILEGE_MGR',
  'OPEN_API',
  'TRUSTED_HOSTS',
  'AUDIT_LOG',
] as const;
type Code = (typeof CODES)[number];

/** PC 端默认赋予的权限：没有显式记录时视为开启 */
const DEFAULT_PRIVILEGE: Partial<Record<Code, boolean>> = {
  SERVICES_MGR: true,
  ONLINE_DEBUG: true,
  TOOLS: true,
  MONITOR: true,
  FILE_MGR: true,
};

/** 这两个角色后端恒为全权限，且不允许修改 */
const LOCKED_ROLES = ['ROLE_SYS', 'ROLE_ADMIN'];

const userStore = useUserStore();
const roles = ref<RoleInfo[]>([]);
const loadingRoles = ref(false);
const current = ref('');
const state = reactive<Record<Code, boolean>>(emptyState());
const savingCode = ref<Code | ''>('');

const locked = computed(() => LOCKED_ROLES.includes(current.value));

/** 当前登录用户拥有的角色列表（store 里是逗号拼接的字符串） */
function myRoles() {
  return userStore.roles
    .split(',')
    .map(s => s.trim())
    .filter(Boolean);
}

function emptyState(): Record<Code, boolean> {
  return Object.fromEntries(CODES.map(c => [c, false])) as Record<Code, boolean>;
}

async function loadRoles() {
  loadingRoles.value = true;
  try {
    const list = (await getRoleList()) ?? [];
    roles.value = list;
    const mine = myRoles().find(r => r !== 'ROLE_ADMIN' && r !== 'ROLE_SYS') ?? '';
    // 优先选中当前用户拥有的第一个角色，否则取第一个
    current.value = list.some(r => r.role === mine) ? mine : (list[0]?.role ?? '');
  } catch {
    /* 拦截器已提示 */
  } finally {
    loadingRoles.value = false;
  }
}

function select(role: string) {
  current.value = role;
}

async function loadPrivileges(role: string) {
  Object.assign(state, emptyState());
  if (locked.value) {
    for (const c of CODES) state[c] = true;
    return;
  }
  try {
    const list = (await getPrivilegeByRole(role)) ?? [];
    if (current.value !== role) return; // 已切到别的角色
    for (const c of CODES) {
      const rec = list.find(p => p.authCode === c);
      state[c] = rec ? !!rec.permission : (DEFAULT_PRIVILEGE[c] ?? false);
    }
  } catch {
    /* 拦截器已提示 */
  }
}

watch(current, role => {
  if (role) void loadPrivileges(role);
});

async function toggle(code: Code, val: boolean) {
  if (locked.value || savingCode.value) return;
  const role = current.value;
  const prev = state[code];
  state[code] = val;
  savingCode.value = code;
  try {
    await setPrivilege(role, code, val);
    // 改的是自己拥有的角色时刷新登录态里的权限
    if (myRoles().includes(role)) await userStore.fetchUser();
  } catch {
    state[code] = prev;
  } finally {
    savingCode.value = '';
  }
}

void loadRoles();
</script>

<style scoped>
.priv {
  padding: 4px 0 8px;
}
.priv__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.priv__chip {
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.priv__chip--on {
  color: var(--jb-card-bg);
  background: var(--jb-gradient);
  border-color: transparent;
}
.priv__hint {
  font-size: 12px;
  color: var(--jb-text-3);
}
.priv__lock {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 4px 16px 10px;
  padding: 8px 12px;
  border-radius: 12px;
  font-size: 12px;
  color: var(--jb-warn);
  background: var(--jb-fill);
}
.priv__label {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 15px;
  color: var(--jb-text);
}
.priv__code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  color: var(--jb-text-3);
}
</style>

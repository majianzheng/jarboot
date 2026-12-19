<template>
  <div class="jb-page">
    <van-nav-bar :title="t('mine.title')" fixed placeholder :border="false" />
    <div class="jb-page__body jb-page__body--with-tabbar">
      <div class="mine">
        <div class="mine__card">
          <van-image v-if="user.avatar" round width="52" height="52" :src="user.avatar" fit="cover" />
          <div v-else class="mine__avatar">{{ initial }}</div>
          <div class="mine__info">
            <div class="mine__name">{{ user.displayName }}</div>
            <div class="mine__roles">{{ user.roles }}</div>
          </div>
        </div>

        <van-cell-group inset class="mine__group">
          <van-cell :title="t('mine.userDir')" :value="user.userDir || '-'" />
          <van-cell :title="t('mine.roles')" :value="user.roles" />
        </van-cell-group>

        <van-cell-group inset class="mine__group">
          <van-cell :title="t('settings.title')" icon="setting-o" is-link clickable @click="router.push('/settings')" />
        </van-cell-group>

        <van-cell-group inset class="mine__group">
          <van-cell :title="t('mine.changePwd')" icon="lock" is-link clickable @click="pwdOpen = true" />
          <van-cell :title="t('about.title')" icon="info-o" is-link clickable @click="router.push('/about')" />
        </van-cell-group>

        <van-cell-group inset class="mine__group">
          <van-cell :title="t('mine.logout')" icon="replay" is-link clickable class="mine__logout" @click="logout" />
        </van-cell-group>

        <div class="mine__about">{{ t('app.title') }}{{ version ? ` · ${t('mine.version')} ${version}` : '' }}</div>
      </div>
    </div>
    <app-tabbar />

    <van-dialog v-model:show="pwdOpen" :title="t('mine.changePwd')" show-cancel-button :before-close="onPwdClose" confirm-button-color="#4f6ef7">
      <div class="mine__pwd">
        <van-field v-model="pwd.old" type="password" :label="t('mine.oldPwd')" :placeholder="t('mine.oldPwdPh')" clearable autocomplete="off" />
        <van-field v-model="pwd.next" type="password" :label="t('mine.newPwd')" :placeholder="t('mine.newPwdPh')" clearable autocomplete="off" />
        <van-field v-model="pwd.confirm" type="password" :label="t('mine.confirmPwd')" :placeholder="t('mine.confirmPwdPh')" clearable autocomplete="off" />
      </div>
    </van-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog } from 'vant';
import { useRouter } from 'vue-router';
import AppTabbar from '@/components/AppTabbar.vue';
import { getServerVersion } from '@/api/plugins';
import { onMounted } from 'vue';
import { useUserStore } from '@/stores/user';
import { useAppStore } from '@/stores/app';
import { showSuccessToast, showToast } from 'vant';
import { put } from '@/api/request';

defineOptions({ name: 'MinePage' });
const pwdOpen = ref(false);
const pwd = reactive({ old: '', next: '', confirm: '' });
async function onPwdClose(action: string): Promise<boolean> {
  if (action !== 'confirm') return true;
  if (!pwd.old || !pwd.next) {
    showToast(t('mine.pwdRequired'));
    return false;
  }
  if (pwd.next !== pwd.confirm) {
    showToast(t('mine.pwdMismatch'));
    return false;
  }
  const fd = new FormData();
  fd.append('username', user.username);
  fd.append('password', pwd.next);
  fd.append('oldPassword', pwd.old);
  await put('/api/jarboot/user', fd);
  pwd.old = pwd.next = pwd.confirm = '';
  showSuccessToast(t('mine.pwdChanged'));
  return true;
}
const { t } = useI18n();
const router = useRouter();
const user = useUserStore();
const app = useAppStore();

const version = ref('');
onMounted(async () => { version.value = await getServerVersion(); });
const initial = computed(() => (user.displayName || '?').slice(0, 1).toUpperCase());


async function logout() {
  try {
    await showConfirmDialog({ message: t('mine.logoutTip') });
  } catch {
    return;
  }
  await user.logout();
  router.replace({ name: 'Login' });
}
</script>

<style scoped>
.mine {
  padding: 4px 0 20px;
}
.mine__card {
  display: flex;
  align-items: center;
  gap: 14px;
  margin: 0 16px 14px;
  padding: 18px 16px;
  border-radius: 18px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.mine__avatar {
  width: 56px;
  height: 56px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  background: var(--jb-gradient);
  box-shadow: 0 6px 14px rgba(79, 110, 247, 0.25);
}
.mine__name {
  font-size: 17px;
  font-weight: 700;
  color: var(--jb-text);
}
.mine__roles {
  margin-top: 4px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.mine__group {
  margin: 0 16px 12px;
}
.mine__logout :deep(.van-cell__title) {
  color: var(--jb-danger);
}
.mine__about {
  margin-top: 20px;
  text-align: center;
  font-size: 12px;
  color: var(--jb-text-3);
}
.mine__pwd {
  padding: 8px 4px;
}
</style>

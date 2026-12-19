<template>
  <div class="login">
    <div class="login__bg" aria-hidden="true"></div>
    <div class="login__hero">
      <div class="login__logo">
        <svg viewBox="0 0 48 48" width="30" height="30" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round">
          <path d="M14 8h20M16 8v22a8 8 0 0 0 16 0V8" />
          <path d="M12 40h24" />
        </svg>
      </div>
      <div class="login__title">{{ t('app.title') }}</div>
      <div class="login__sub">{{ t('login.slogan') }}</div>
    </div>

    <div class="login__card">
      <van-form @submit="onSubmit">
        <van-field
          v-model="form.username"
          :placeholder="t('login.usernamePlaceholder')"
          name="username"
          clearable
          autocomplete="username"
          left-icon="user-o"
          :rules="[{ required: true, message: t('login.usernamePlaceholder') }]"
        />
        <van-field
          v-model="form.password"
          type="password"
          :placeholder="t('login.passwordPlaceholder')"
          name="password"
          autocomplete="current-password"
          left-icon="lock"
          :rules="[{ required: true, message: t('login.passwordPlaceholder') }]"
        />
        <div class="login__submit">
          <van-button type="primary" block round native-type="submit" :loading="loading" loading-text="">
            {{ t('login.submit') }}
          </van-button>
        </div>
      </van-form>
    </div>
    <div class="login__foot">{{ t('app.title') }}{{ version ? ` · v${version}` : '' }}</div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { getServerVersion } from '@/api/plugins';
import { useRoute, useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { showFailToast } from 'vant';
import { useUserStore } from '@/stores/user';

defineOptions({ name: 'LoginPage' });
const { t } = useI18n();
const router = useRouter();
const route = useRoute();
const user = useUserStore();
const form = reactive({ username: '', password: '' });
const loading = ref(false);
const version = ref('');
onMounted(async () => {
  version.value = await getServerVersion();
});

async function onSubmit() {
  loading.value = true;
  try {
    await user.login(form.username.trim(), form.password);
    const redirect = (route.query.redirect as string) || '/services';
    router.replace(redirect.startsWith('/') ? redirect : '/services');
  } catch (e: any) {
    showFailToast(e?.msg || e?.message || t('login.failed'));
  } finally {
    loading.value = false;
  }
}
</script>

<style scoped>
.login {
  position: relative;
  min-height: 100%;
  display: flex;
  flex-direction: column;
  padding: 0 24px calc(28px + env(safe-area-inset-bottom));
  overflow: hidden;
  background: var(--jb-page-bg);
}
.login__bg {
  position: absolute;
  top: -160px;
  left: -80px;
  right: -80px;
  height: 440px;
  background: var(--jb-gradient);
  border-radius: 0 0 50% 50%;
  opacity: 0.95;
}
.login__hero {
  position: relative;
  text-align: center;
  padding-top: calc(12vh + env(safe-area-inset-top));
  margin-bottom: 32px;
  color: #fff;
}
.login__logo {
  width: 68px;
  height: 68px;
  margin: 0 auto 14px;
  border-radius: 22px;
  background: rgba(255, 255, 255, 0.2);
  backdrop-filter: blur(8px);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 10px 24px rgba(20, 40, 90, 0.18);
}
.login__title {
  font-size: 26px;
  font-weight: 800;
  letter-spacing: 1px;
}
.login__sub {
  margin-top: 6px;
  font-size: 13px;
  opacity: 0.9;
}
.login__card {
  position: relative;
  padding: 8px 4px 4px;
  border-radius: 20px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.login__card :deep(.van-cell) {
  padding: 14px 12px;
}
.login__card :deep(.van-field__left-icon) {
  color: var(--jb-text-3);
  margin-right: 8px;
  font-size: 18px;
}
.login__card :deep(.van-field__control) {
  font-size: 15px;
}
.login__card :deep(.van-cell::after) {
  left: 42px;
  right: 12px;
}
.login__submit {
  padding: 18px 12px 14px;
}
.login__foot {
  margin-top: auto;
  padding-top: 24px;
  text-align: center;
  font-size: 11px;
  color: var(--jb-text-3);
}
</style>

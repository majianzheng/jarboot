<template>
  <div class="token">
    <div class="jb-pad">
      <van-search v-model="q.username" shape="round" :placeholder="t('settings.openApiPage.username')" @search="apply" @clear="apply" />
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
          <div v-for="tk in items" :key="tk.id" class="jb-card token__item">
            <div class="token__head">
              <div class="token__user">
                <van-icon name="user-o" />
                <span>{{ tk.username }}</span>
              </div>
              <span class="jb-pill" :class="statusOf(tk).cls">{{ statusOf(tk).text }}</span>
            </div>
            <div class="token__value" @click="copy(tk.token)">
              <span class="token__text">{{ short(tk.token) }}</span>
              <van-icon name="description" class="token__copy" />
            </div>
            <div v-if="tk.expireTime && tk.expireTime > now" class="token__remaining">
              {{ t('settings.openApiPage.remaining', remaining(tk.expireTime)) }}
            </div>
            <div class="token__meta">
              <span>{{ t('settings.sc.createdAt') }} {{ formatTime(tk.createTime) }}</span>
            </div>
            <div class="token__btns">
              <button type="button" class="jb-chip" @click="copy(tk.token)">{{ t('settings.sc.copy') }}</button>
              <button type="button" class="jb-chip jb-chip--danger" @click="revoke(tk)">{{ t('settings.openApiPage.revoke') }}</button>
            </div>
          </div>
          <van-empty v-if="finished && !items.length && !error" :description="t('settings.sc.empty')" />
        </div>
      </van-list>
    </van-pull-refresh>

    <button type="button" class="jb-fab token__fab" :aria-label="t('settings.openApiPage.create')" @click="openCreate">
      <van-icon name="plus" />
    </button>

    <!-- 新增 -->
    <SettingsPopup :show="showEdit" :title="t('settings.openApiPage.create')" :busy="saving">
      <van-form ref="formRef" @submit="submit">
        <van-cell-group inset>
          <van-field
            v-model="form.username"
            name="username"
            :label="t('settings.openApiPage.username')"
            :placeholder="t('settings.openApiPage.username')"
            clearable
            :rules="[{ validator: v => !!v || t('settings.openApiPage.usernameRequired') }]"
          />
          <van-field
            v-model="form.password"
            type="password"
            name="password"
            :label="t('settings.openApiPage.password')"
            :placeholder="t('settings.openApiPage.password')"
            :rules="[{ validator: v => !!v || t('settings.openApiPage.passwordRequired') }]"
          />
          <van-field
            :model-value="form.expireTimestamp ? formatTime(form.expireTimestamp, true) : ''"
            name="expire"
            :label="t('settings.openApiPage.expireAt')"
            :placeholder="t('settings.openApiPage.expireOptional')"
            readonly
            is-link
            clearable
            @click="openPicker"
            @clear="clearExpire"
          />
        </van-cell-group>
        <div class="token__tip">{{ t('settings.openApiPage.createdTip') }}</div>
      </van-form>
      <template #footer>
        <button type="button" class="jb-btn jb-btn--ghost" @click="showEdit = false">{{ t('common.cancel') }}</button>
        <button type="button" class="jb-btn" :disabled="saving" @click="formRef?.submit()">{{ t('settings.sc.create') }}</button>
      </template>
    </SettingsPopup>

    <!-- 到期时间选择 -->
    <van-popup :show="showPicker" position="bottom" round safe-area-inset-bottom @update:show="showPicker = $event">
      <div class="token__picker-bar">
        <button type="button" class="jb-chip" @click="clearExpire">{{ t('settings.openApiPage.clearExpire') }}</button>
      </div>
      <van-picker-group
        v-model="pickerValue"
        :title="t('settings.openApiPage.expireAt')"
        :tabs="[t('settings.openApiPage.expireDateTab'), t('settings.openApiPage.expireTimeTab')]"
        next-tab-text="→"
        @confirm="onPick"
        @cancel="showPicker = false"
      >
        <van-date-picker
          v-model="pickerValue[0]"
          :min-date="minDate"
          :max-date="maxDate"
          :columns-type="['year', 'month', 'day']"
        />
        <van-time-picker v-model="pickerValue[1]" :columns-type="['hour', 'minute']" />
      </van-picker-group>
    </van-popup>

    <!-- 创建成功：展示完整 token -->
    <van-dialog
      v-model:show="createdShow"
      :title="t('settings.openApiPage.created')"
      :message="t('settings.openApiPage.createdTip')"
      confirm-button-text="OK"
      close-on-click-overlay
    >
      <div class="token__created">
        <div class="token__created-label">{{ t('settings.openApiPage.token') }}</div>
        <div class="token__created-value" @click="copy(createdToken)">{{ createdToken }}</div>
        <button type="button" class="jb-btn jb-btn--ghost jb-btn--block" @click="copy(createdToken)">
          {{ t('settings.sc.copy') }}
        </button>
      </div>
    </van-dialog>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog, showSuccessToast, showToast, type FormInstance } from 'vant';
import { createOpenApiToken, deleteOpenApiToken, getOpenApiTokens, type OpenApiToken } from '@/api/settings';
import SettingsPopup from './SettingsPopup.vue';
import { copyText, formatTime, usePagedList } from './usePagedList';

defineOptions({ name: 'OpenApiPage' });
const { t } = useI18n();

const q = reactive({ username: '' });
const { items, loading, finished, error, refreshing, reload, onRefresh, onLoad } = usePagedList<OpenApiToken>(params =>
  getOpenApiTokens({ ...params, ...q }),
);

function apply() {
  void reload();
}

// ---------------------------------------------------------------- 展示
const now = ref(Date.now());
let timer: ReturnType<typeof setInterval> | null = null;
function ensureTick() {
  if (!timer) timer = setInterval(() => (now.value = Date.now()), 1000);
}
onBeforeUnmount(() => {
  if (timer) clearInterval(timer);
  timer = null;
});

const short = (s: string) => (s?.length > 28 ? `${s.slice(0, 16)}…${s.slice(-8)}` : s);

function statusOf(tk: OpenApiToken) {
  const exp = tk.expireTime;
  if (!exp) return { text: t('settings.sc.unlimited'), cls: 'jb-pill--ok' };
  if (exp <= now.value) {
    return { text: t('settings.openApiPage.expired', { time: formatTime(exp) }), cls: 'jb-pill--danger' };
  }
  return { text: t('settings.openApiPage.expireAtTime', { time: formatTime(exp) }), cls: 'jb-pill--warn' };
}

function remaining(exp: number) {
  let diff = Math.max(0, Math.floor((exp - now.value) / 1000));
  const d = Math.floor(diff / 86400);
  diff %= 86400;
  const h = Math.floor(diff / 3600);
  diff %= 3600;
  const m = Math.floor(diff / 60);
  const s = diff % 60;
  return { d, h, m, s };
}

async function copy(text: string) {
  if (!text) {
    showToast(t('settings.sc.copyFailed'));
    return;
  }
  const ok = await copyText(text);
  showToast(ok ? t('settings.sc.copied') : t('settings.sc.copyFailed'));
}

async function revoke(tk: OpenApiToken) {
  try {
    await showConfirmDialog({ message: t('settings.openApiPage.confirmRevoke') });
  } catch {
    return;
  }
  try {
    await deleteOpenApiToken(tk.id);
    showSuccessToast(t('settings.sc.deleted'));
    await reload();
  } catch {
    /* 拦截器已提示 */
  }
}

// ---------------------------------------------------------------- 新增
const showEdit = ref(false);
const showPicker = ref(false);
const saving = ref(false);
const formRef = ref<FormInstance>();
const form = reactive({ username: '', password: '', expireTimestamp: 0 });
const minDate = new Date(new Date().setHours(0, 0, 0, 0));
const maxDate = new Date(new Date().setFullYear(new Date().getFullYear() + 10));
/** [日期列, 时间列] */
const pickerValue = ref<[string[], string[]]>([toPickerValue(Date.now() + 7 * 86400000), ['23', '59']]);

function toPickerValue(ts: number): string[] {
  const d = new Date(ts);
  return [String(d.getFullYear()), String(d.getMonth() + 1), String(d.getDate()), String(d.getHours()), String(d.getMinutes())];
}

function openCreate() {
  Object.assign(form, { username: q.username || '', password: '', expireTimestamp: 0 });
  resetPicker();
  showEdit.value = true;
}

/** 默认选中「一周后 23:59」或已选的到期时间 */
function resetPicker() {
  const ts = form.expireTimestamp || Date.now() + 7 * 86400000;
  const [y, mo, d] = toPickerValue(ts);
  const dt = new Date(ts);
  pickerValue.value = [
    [y, mo, d],
    [String(form.expireTimestamp ? dt.getHours() : 23), String(form.expireTimestamp ? dt.getMinutes() : 59)],
  ];
}

function openPicker() {
  resetPicker();
  showPicker.value = true;
}

function clearExpire() {
  form.expireTimestamp = 0;
  showPicker.value = false;
}

function onPick({ selectedValues }: { selectedValues: string[][] }) {
  const [y, mo, d] = selectedValues[0].map(Number);
  const [h, mi] = selectedValues[1].map(Number);
  form.expireTimestamp = new Date(y, mo - 1, d, h, mi, 0, 0).getTime();
  showPicker.value = false;
}

const createdShow = ref(false);
const createdToken = ref('');

async function submit() {
  if (saving.value) return;
  saving.value = true;
  try {
    const token = await createOpenApiToken({
      username: form.username.trim(),
      password: form.password,
      expireTimestamp: form.expireTimestamp || undefined,
    });
    showEdit.value = false;
    createdToken.value = String(token ?? '');
    createdShow.value = !!createdToken.value;
    if (!createdToken.value) showToast(t('common.requestFailed'));
    await reload();
  } catch {
    /* 拦截器已提示 */
  } finally {
    saving.value = false;
  }
}

// 列表里若有未到期的 token 则每秒刷新倒计时
watch(
  items,
  list => {
    if (list.some(tk => tk.expireTime && tk.expireTime > now.value)) ensureTick();
  },
  { immediate: true },
);
</script>

<style scoped>
.token {
  padding: 4px 0 8px;
}
.token :deep(.van-search) {
  padding: 6px 0;
  background: transparent;
}
.token :deep(.van-search__content) {
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.token__item {
  padding: 14px 14px 12px;
}
.token__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.token__user {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 700;
  color: var(--jb-text);
}
.token__value {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: 10px;
  background: var(--jb-fill);
}
.token__text {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--jb-text-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.token__copy {
  flex: none;
  color: var(--jb-brand);
}
.token__remaining {
  margin-top: 6px;
  font-size: 12px;
  color: var(--jb-warn);
}
.token__meta {
  margin-top: 6px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.token__btns {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}
.token__fab {
  position: fixed;
  right: 16px;
  bottom: calc(24px + var(--jb-safe-bottom));
}
.token__tip {
  padding: 12px 20px 4px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.token__picker-bar {
  display: flex;
  justify-content: flex-end;
  padding: 8px 16px 0;
}
.token__created {
  padding: 0 20px 20px;
}
.token__created-label {
  font-size: 11px;
  letter-spacing: 1px;
  color: var(--jb-text-3);
}
.token__created-value {
  margin: 8px 0 14px;
  padding: 10px 12px;
  border-radius: 10px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  word-break: break-all;
  color: var(--jb-text);
  background: var(--jb-fill);
}
</style>

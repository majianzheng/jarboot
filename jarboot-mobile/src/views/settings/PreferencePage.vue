<template>
  <div class="pref">
    <van-form ref="formRef" @submit="save">
      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.pref.productName') }}</span>
      </div>
      <div class="jb-pad">
        <van-field
          v-model="form.productName"
          class="pref__name"
          name="productName"
          :placeholder="t('settings.pref.productNamePh')"
          :rules="[{ validator: notBlank, message: t('settings.pref.productNameRequired') }]"
          clearable
          maxlength="64"
        />
      </div>

      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.pref.preview') }}</span>
        <span class="jb-section__sub">PNG / ICO</span>
      </div>
      <div class="jb-pad">
        <div v-for="k in kinds" :key="k.kind" class="jb-card pref__item">
          <div class="pref__item-head">
            <div class="pref__item-text">
              <div class="pref__item-title">{{ t(`settings.pref.${k.label}`) }}</div>
              <div class="pref__item-sub">{{ t(`settings.pref.${k.tip}`) }}</div>
            </div>
            <van-image
              :src="previewOf(k)"
              width="64"
              height="64"
              fit="contain"
              radius="12"
              class="pref__img"
              @load="onImgLoad(k)"
              @error="onImgError(k)"
            >
              <template #error>
                <div class="pref__ph">{{ t('settings.pref.noImage') }}</div>
              </template>
              <template #loading>
                <div class="pref__ph"><van-loading size="16" /></div>
              </template>
            </van-image>
          </div>
          <div class="pref__item-foot">
            <div class="pref__pending">
              <template v-if="pending[k.kind]">{{ t('settings.pref.pending', { name: pending[k.kind]?.name }) }}</template>
              <template v-else-if="exists[k.kind]">
                <a :href="previewOf(k)" :download="k.kind" class="pref__link">{{ t('settings.pref.download') }}</a>
              </template>
            </div>
            <div class="pref__item-btns">
              <button
                v-if="k.kind === 'bg.png' && exists['bg.png']"
                type="button"
                class="jb-chip jb-chip--danger"
                @click="removeBg"
              >
                {{ t('settings.pref.deleteBg') }}
              </button>
              <button type="button" class="jb-chip pref__pick" @click="pick(k)">
                {{ pending[k.kind] ? t('settings.pref.replace') : t('settings.pref.choose') }}
              </button>
            </div>
          </div>
          <input
            :ref="el => setInput(k.kind, el as HTMLInputElement)"
            type="file"
            :accept="k.accept"
            hidden
            @change="onPick(k, $event)"
          />
        </div>
      </div>

      <div class="jb-pad pref__footer">
        <button class="jb-btn jb-btn--block" type="submit" :disabled="saving">
          {{ t('settings.pref.save') }}
        </button>
      </div>
    </van-form>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { closeToast, showConfirmDialog, showLoadingToast, showSuccessToast, showToast, type FormInstance } from 'vant';
import {
  deleteLoginBg,
  getProductName,
  prefImageUrl,
  setProductName,
  uploadPreferenceImage,
  type PrefImageKind,
} from '@/api/settings';

defineOptions({ name: 'PreferencePage' });
const { t } = useI18n();

interface Kind {
  kind: PrefImageKind;
  label: 'logo' | 'favicon' | 'loginBg';
  tip: 'logoTip' | 'faviconTip' | 'bgTip';
  accept: string;
  exts: string[];
}

const kinds: Kind[] = [
  { kind: 'logo.png', label: 'logo', tip: 'logoTip', accept: 'image/png', exts: ['.png'] },
  { kind: 'favicon.ico', label: 'favicon', tip: 'faviconTip', accept: '.ico,image/png,image/x-icon', exts: ['.ico', '.png'] },
  { kind: 'bg.png', label: 'loginBg', tip: 'bgTip', accept: 'image/png', exts: ['.png'] },
];

const formRef = ref<FormInstance>();
const form = reactive({ productName: '' });
/** 打开页面时的名称，用于判断「是否变动」 */
let original = '';

/** 三路待上传文件 */
const pending = reactive<Partial<Record<PrefImageKind, File>>>({});
/** 服务端已存在的图片（预览加载成功才算存在；不存在时服务端返回 JSON，图片会触发 error） */
const exists = reactive<Record<PrefImageKind, boolean>>({ 'logo.png': false, 'favicon.ico': false, 'bg.png': false });
/** 服务端预览破缓存时间戳 */
const ts = ref(Date.now());
const saving = ref(false);

const inputs: Partial<Record<PrefImageKind, HTMLInputElement>> = {};
function setInput(kind: PrefImageKind, el: HTMLInputElement | null) {
  if (el) inputs[kind] = el;
}

const notBlank = (v: string) => !!v && v.trim().length > 0;

function previewOf(k: Kind) {
  const f = pending[k.kind];
  // 本地选中的文件用 objectURL 预览
  return f ? URL.createObjectURL(f) : prefImageUrl(k.kind, ts.value);
}

function pick(k: Kind) {
  inputs[k.kind]?.click();
}

function onPick(k: Kind, e: Event) {
  const input = e.target as HTMLInputElement;
  const file = input.files?.[0];
  // 允许重复选择同一个文件
  input.value = '';
  if (!file) return;
  const lower = file.name.toLowerCase();
  if (!k.exts.some(ext => lower.endsWith(ext))) {
    showToast(t('settings.pref.fileTypeError', { types: t(`settings.pref.${k.tip}`) }));
    return;
  }
  pending[k.kind] = file;
  exists[k.kind] = true;
}

function onImgLoad(k: Kind) {
  if (!pending[k.kind]) exists[k.kind] = true;
}

function onImgError(k: Kind) {
  // 本地 objectURL 加载失败不影响「服务端是否存在」的判断
  if (!pending[k.kind]) exists[k.kind] = false;
}

async function removeBg() {
  try {
    await showConfirmDialog({ message: t('settings.pref.confirmDeleteBg') });
  } catch {
    return;
  }
  try {
    await deleteLoginBg();
    exists['bg.png'] = false;
    delete pending['bg.png'];
    ts.value = Date.now();
    showToast(t('settings.sc.deleted'));
  } catch {
    // 拦截器已提示
  }
}

const anyPending = computed(() => kinds.some(k => !!pending[k.kind]));

async function save() {
  if (saving.value) return;
  const name = form.productName.trim();
  if (!anyPending.value && name === original) {
    showToast(t('settings.pref.nothingToChange'));
    return;
  }
  saving.value = true;
  showLoadingToast({ message: t('settings.pref.uploading'), forbidClick: true, duration: 0 });
  try {
    // 先上传待传文件，再更新名称（与 PC 端保存顺序一致）
    for (const k of kinds) {
      const f = pending[k.kind];
      if (!f) continue;
      try {
        await uploadPreferenceImage(k.kind, f);
        delete pending[k.kind];
      } catch {
        showToast(t('settings.pref.uploadFailed', { name: t(`settings.pref.${k.label}`) }));
        return;
      }
    }
    if (name !== original) {
      await setProductName(name);
      original = name;
      document.title = name;
    }
    ts.value = Date.now();
    showSuccessToast(t('settings.pref.saved'));
  } catch {
    // 拦截器已提示
  } finally {
    closeToast();
    saving.value = false;
  }
}

getProductName()
  .then(name => {
    if (typeof name === 'string' && name) {
      form.productName = name;
      original = name;
    }
  })
  .catch(() => {
    /* 拦截器已提示 */
  });
</script>

<style scoped>
.pref {
  padding: 4px 0 8px;
}
.pref__name {
  border-radius: 14px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.pref__name :deep(.van-field__control) {
  font-weight: 600;
}
.pref__item + .pref__item {
  margin-top: 12px;
}
.pref__item {
  padding: 14px 14px 12px;
}
.pref__item-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.pref__item-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--jb-text);
}
.pref__item-sub {
  margin-top: 4px;
  font-size: 12px;
  color: var(--jb-text-3);
}
.pref__img {
  flex: none;
  background: var(--jb-fill);
}
.pref__ph {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  font-size: 11px;
  color: var(--jb-text-3);
}
.pref__item-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 12px;
}
.pref__pending {
  min-width: 0;
  font-size: 12px;
  color: var(--jb-text-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pref__link {
  color: var(--jb-brand);
  text-decoration: none;
}
.pref__item-btns {
  display: flex;
  gap: 8px;
  flex: none;
}
.pref__pick {
  color: var(--jb-brand);
  border-color: var(--jb-brand-soft);
}
.pref__footer {
  margin-top: 20px;
}
</style>

<template>
  <div class="sys">
    <van-form ref="formRef" @submit="submit">
      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.sys.workspace') }}</span>
        <span v-if="dirty" class="jb-pill sys__dirty">{{ t('settings.sys.modified') }}</span>
      </div>
      <van-cell-group inset>
        <van-field v-model="form.workspace" name="workspace" label-align="top" :placeholder="t('settings.sys.workspace')" />
      </van-cell-group>

      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.sys.defaultVmOptions') }}</span>
      </div>
      <van-cell-group inset>
        <van-field
          v-model="form.defaultVmOptions"
          name="defaultVmOptions"
          type="textarea"
          rows="2"
          autosize
          label-align="top"
          :placeholder="t('settings.sys.defaultVmOptionsPh')"
        />
      </van-cell-group>

      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.sys.jdkPath') }}</span>
      </div>
      <van-cell-group inset>
        <van-field v-model="form.jdkPath" name="jdkPath" clearable :placeholder="t('settings.sys.jdkPathPh')" />
      </van-cell-group>

      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.sys.servicesAutoStart') }}</span>
      </div>
      <van-cell-group inset>
        <van-cell center>
          <template #title>
            <span class="sys__label">{{ t('settings.sys.servicesAutoStart') }}</span>
          </template>
          <template #right-icon>
            <van-switch v-model="form.servicesAutoStart" size="22" />
          </template>
        </van-cell>
      </van-cell-group>

      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.sys.maxStartTime') }}</span>
      </div>
      <van-cell-group inset>
        <van-field
          v-model="form.maxStartTime"
          name="maxStartTime"
          type="digit"
          label-align="top"
          :rules="[{ validator: isInt, message: t('settings.sys.mustBeInt') }, minRule(1000)]"
        />
      </van-cell-group>

      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.sys.maxExitTime') }}</span>
      </div>
      <van-cell-group inset>
        <van-field
          v-model="form.maxExitTime"
          name="maxExitTime"
          type="digit"
          label-align="top"
          :rules="[{ validator: isInt, message: t('settings.sys.mustBeInt') }, minRule(1000)]"
        />
      </van-cell-group>

      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.sys.afterServerOfflineExec') }}</span>
      </div>
      <van-cell-group inset>
        <van-field
          v-model="form.afterServerOfflineExec"
          name="afterServerOfflineExec"
          type="textarea"
          rows="1"
          autosize
          label-align="top"
          :placeholder="t('settings.sys.afterServerOfflineExecPh')"
        />
      </van-cell-group>

      <div class="jb-section jb-pad">
        <span class="jb-section__title">{{ t('settings.sys.fileChangeShakeTime') }}</span>
      </div>
      <van-cell-group inset>
        <van-field
          v-model="form.fileChangeShakeTime"
          name="fileChangeShakeTime"
          type="digit"
          label-align="top"
          :rules="[{ validator: isInt, message: t('settings.sys.mustBeInt') }, minRule(3), maxRule(600)]"
        />
      </van-cell-group>

      <div class="sys__bar">
        <button type="button" class="jb-btn jb-btn--ghost" :disabled="loading || saving" @click="refresh(true)">
          {{ t('settings.sys.refresh') }}
        </button>
        <button type="submit" class="jb-btn jb-btn--block" :disabled="loading || saving">
          {{ t('settings.sys.submit') }}
        </button>
      </div>
    </van-form>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import { useI18n } from 'vue-i18n';
import { closeToast, showConfirmDialog, showLoadingToast, showSuccessToast, type FormInstance } from 'vant';
import { getGlobalSetting, saveGlobalSetting, type GlobalSetting } from '@/api/settings';

defineOptions({ name: 'SystemPage' });
const { t } = useI18n();

/** 表单里数值字段用字符串承载，便于 van-field 校验 */
type Form = Omit<GlobalSetting, 'maxStartTime' | 'maxExitTime' | 'fileChangeShakeTime'> & {
  maxStartTime: string;
  maxExitTime: string;
  fileChangeShakeTime: string;
};

const formRef = ref<FormInstance>();
const form = reactive<Form>(emptyForm());
const original = ref<Form>(emptyForm());
const loading = ref(false);
const saving = ref(false);

function emptyForm(): Form {
  return {
    workspace: '',
    defaultVmOptions: '',
    jdkPath: '',
    servicesAutoStart: false,
    maxStartTime: '120000',
    maxExitTime: '30000',
    afterServerOfflineExec: '',
    fileChangeShakeTime: '5',
  };
}

function fromSetting(s: GlobalSetting): Form {
  return {
    workspace: s.workspace ?? '',
    defaultVmOptions: s.defaultVmOptions ?? '',
    jdkPath: s.jdkPath ?? '',
    servicesAutoStart: !!s.servicesAutoStart,
    maxStartTime: String(s.maxStartTime ?? 120000),
    maxExitTime: String(s.maxExitTime ?? 30000),
    afterServerOfflineExec: s.afterServerOfflineExec ?? '',
    fileChangeShakeTime: String(s.fileChangeShakeTime ?? 5),
  };
}

const dirty = computed(() => JSON.stringify(form) !== JSON.stringify(original.value));

const isInt = (v: string) => /^\d+$/.test(String(v ?? '').trim());
const minRule = (min: number) => ({
  validator: (v: string) => !isInt(v) || Number(v) >= min,
  message: t('settings.sys.minValue', { min }),
});
const maxRule = (max: number) => ({
  validator: (v: string) => !isInt(v) || Number(v) <= max,
  message: t('settings.sys.maxValue', { max }),
});

async function load() {
  loading.value = true;
  try {
    const s = await getGlobalSetting();
    Object.assign(form, fromSetting(s ?? ({} as GlobalSetting)));
    original.value = { ...form };
    formRef.value?.resetValidation();
  } catch {
    /* 拦截器已提示 */
  } finally {
    loading.value = false;
  }
}

/** @param confirm 有未保存修改时先确认 */
async function refresh(confirm = false) {
  if (loading.value) return;
  if (confirm && dirty.value) {
    try {
      await showConfirmDialog({ message: t('settings.sys.confirmRefresh') });
    } catch {
      return;
    }
  }
  await load();
}

async function submit() {
  if (saving.value) return;
  saving.value = true;
  showLoadingToast({ forbidClick: true, duration: 0 });
  try {
    // 整个对象回传，包含未编辑的 workspace
    const setting: GlobalSetting = {
      ...form,
      maxStartTime: Number(form.maxStartTime),
      maxExitTime: Number(form.maxExitTime),
      fileChangeShakeTime: Number(form.fileChangeShakeTime),
    };
    await saveGlobalSetting(setting);
    original.value = { ...form };
    showSuccessToast(t('settings.sys.saved'));
  } catch {
    /* 拦截器已提示 */
  } finally {
    closeToast();
    saving.value = false;
  }
}

void load();
</script>

<style scoped>
.sys {
  padding: 4px 0 8px;
}
.sys__dirty {
  margin-left: 8px;
}
.sys__label {
  font-size: 15px;
  color: var(--jb-text);
}
.sys__bar {
  position: sticky;
  bottom: 0;
  display: flex;
  gap: 12px;
  padding: 12px 16px calc(12px + var(--jb-safe-bottom));
  background: var(--jb-fill);
}
.sys__bar .jb-btn--ghost {
  flex: none;
  width: 96px;
}
</style>

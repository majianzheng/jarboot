<template>
  <div class="jb-page cfg">
    <van-nav-bar :title="isNew ? t('svcCfg.titleNew') : t('svcCfg.titleEdit')" left-arrow fixed placeholder :border="false" @click-left="back">
      <template #right>
        <span class="cfg__save" :class="{ 'cfg__save--busy': saving }" @click="save">{{ t('svcCfg.save') }}</span>
      </template>
    </van-nav-bar>

    <div class="jb-page__body cfg__body">
      <van-loading v-if="loading" class="cfg__loading" size="22" vertical>{{ t('common.loading') }}</van-loading>

      <template v-else>
        <!-- 基础 -->
        <div class="cfg__section">{{ t('svcCfg.basic') }}</div>
        <van-cell-group inset>
          <van-field
            v-model="form.name"
            :label="t('svcCfg.name')"
            :placeholder="t('svcCfg.namePh')"
            :required="!isNew"
            clearable
            maxlength="32"
            autocapitalize="off"
            autocorrect="off"
          />
          <van-field v-model="form.group" :label="t('svcCfg.group')" :placeholder="t('svcCfg.groupPh')" clearable />
          <van-field
            :model-value="appTypeText"
            :label="t('svcCfg.appType')"
            is-link
            readonly
            required
            :right-icon="appTypeOpen ? 'arrow-up' : 'arrow-down'"
            @click="appTypeOpen = true"
          />
          <van-field
            v-model="form.command"
            :label="t('svcCfg.command')"
            :placeholder="t('svcCfg.commandPh')"
            type="textarea"
            rows="1"
            autosize
            required
            class="cfg__mono"
          />
        </van-cell-group>
        <div class="cfg__tip">{{ form.applicationType === 'java' ? t('svcCfg.commandExampleJava') : t('svcCfg.commandExampleShell') }}</div>

        <!-- Java 专属 -->
        <van-cell-group v-if="form.applicationType === 'java'" inset class="cfg__group">
          <van-field v-model="form.vm" :label="t('svcCfg.vm')" :placeholder="t('svcCfg.vmPh')" clearable class="cfg__mono">
            <template #button>
              <button class="jb-chip" @click="toggleVm">{{ vmOpen ? t('svcCfg.vmClose') : t('svcCfg.vmEdit') }}</button>
            </template>
          </van-field>
          <div v-if="vmOpen" class="cfg__vm">
            <div v-if="vmLoading" class="cfg__vm-loading"><van-loading size="16" />{{ t('svcCfg.vmLoading') }}</div>
            <textarea v-else v-model="form.vmContent" class="cfg__textarea" rows="8" spellcheck="false" :placeholder="t('svcCfg.vmContentPh')" />
          </div>
          <van-field v-model="form.jdkPath" :label="t('svcCfg.jdk')" :placeholder="t('svcCfg.jdkPh')" clearable class="cfg__mono" />
        </van-cell-group>

        <van-cell-group inset class="cfg__group">
          <van-field v-model="form.args" :label="t('svcCfg.args')" :placeholder="t('svcCfg.commandPh')" clearable class="cfg__mono" />
          <van-field v-model="form.workDirectory" :label="t('svcCfg.workDir')" clearable class="cfg__mono" />
        </van-cell-group>
        <div class="cfg__tip">{{ t('svcCfg.workDirTip') }}</div>

        <!-- 环境变量 -->
        <van-cell-group inset class="cfg__group">
          <van-field :model-value="envText" :label="t('svcCfg.env')" readonly is-link :placeholder="t('svcCfg.envEmpty')" @click="envOpen = true" />
        </van-cell-group>

        <!-- 运行计划 -->
        <div class="cfg__section">{{ t('svcCfg.scheduleType') }}</div>
        <van-cell-group inset>
          <van-field
            :model-value="scheduleText"
            :label="t('svcCfg.scheduleType')"
            is-link
            readonly
            @click="scheduleOpen = true"
          />
          <van-field
            v-if="isCron"
            v-model="form.cron"
            :label="isRestartCron ? t('svcCfg.restartCron') : t('svcCfg.cron')"
            :placeholder="t('svcCfg.cronPh')"
            required
            clearable
            class="cfg__mono"
          />
          <van-field v-if="showGuard" :label="t('svcCfg.daemon')" label-align="top">
            <template #input>
              <van-switch v-model="form.daemon" size="22" />
            </template>
          </van-field>
          <van-field v-if="showGuard" :label="t('svcCfg.fileWatch')" label-align="top">
            <template #input>
              <van-switch v-model="form.fileUpdateWatch" size="22" />
            </template>
          </van-field>
        </van-cell-group>

        <!-- 高级 -->
        <div class="cfg__section">{{ t('svcCfg.advanced') }}</div>
        <van-cell-group inset>
          <van-field :model-value="autoStartText" :label="t('svcCfg.autoStart')" is-link readonly @click="autoStartOpen = true" />
          <van-field v-model="priority" :label="t('svcCfg.priority')" type="digit" inputmode="numeric" class="cfg__mono" />
          <van-field :model-value="serviceDirText" :label="t('svcCfg.serviceDir')" readonly />
        </van-cell-group>
        <div class="cfg__tip">{{ t('svcCfg.priorityTip') }}</div>
      </template>
    </div>

    <!-- 底部保存 -->
    <div class="cfg__bar">
      <button class="jb-btn jb-btn--block" :disabled="saving || loading" @click="save">
        <van-loading v-if="saving" size="16" color="#fff" />
        {{ saving ? t('svcCfg.saving') : t('svcCfg.save') }}
      </button>
    </div>

    <!-- 选择器 -->
    <van-popup :show="appTypeOpen" position="bottom" round teleport="body" @update:show="appTypeOpen = $event">
      <van-picker
        :model-value="[form.applicationType]"
        :columns="appTypeColumns"
        :title="t('svcCfg.appType')"
        @confirm="onAppType"
        @cancel="appTypeOpen = false"
      />
    </van-popup>
    <van-popup :show="scheduleOpen" position="bottom" round teleport="body" @update:show="scheduleOpen = $event">
      <van-picker
        :model-value="[form.scheduleType]"
        :columns="scheduleColumns"
        :title="t('svcCfg.scheduleType')"
        @confirm="onSchedule"
        @cancel="scheduleOpen = false"
      />
    </van-popup>
    <van-popup :show="autoStartOpen" position="bottom" round teleport="body" @update:show="autoStartOpen = $event">
      <van-picker
            :model-value="[autoStartNum]"
        :columns="autoStartColumns"
        :title="t('svcCfg.autoStart')"
        @confirm="onAutoStart"
        @cancel="autoStartOpen = false"
      />
    </van-popup>

    <env-editor v-model:show="envOpen" v-model:envs="form.envs" />
  </div>
</template>

<script setup lang="ts">
  import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
  import { useRoute, useRouter } from 'vue-router';
  import { useI18n } from 'vue-i18n';
  import { showFailToast, showSuccessToast, showToast } from 'vant';
  import EnvEditor from '@/components/EnvEditor.vue';
  import { ServiceApi } from '@/api/services';
  import type { ServerSetting } from '@/api/services';
  import { useServiceStore } from '@/stores/services';
  import { useUserStore } from '@/stores/user';

  defineOptions({ name: 'ServiceConfigPage' });
  const { t } = useI18n();
  const route = useRoute();
  const router = useRouter();
  const store = useServiceStore();
  const user = useUserStore();

  const sid = computed(() => String(route.query.sid || ''));
  const isNew = computed(() => !sid.value);

  type Form = Omit<ServerSetting, 'autoStart' | 'group' | 'workDirectory' | 'cron'> & {
    autoStart: boolean | number | null;
    group: string;
    workDirectory: string;
    cron: string;
  };
  const form = reactive<Form>(defaults());

  function defaults(): Form {
    return {
      host: null,
      name: '',
      group: '',
      sid: '',
      lastModified: 0,
      applicationType: 'java',
      command: '',
      vm: 'boot.vmoptions',
      vmContent: '',
      args: '',
      jdkPath: '',
      workDirectory: '',
      envs: [],
      autoStart: -1,
      priority: 1,
      scheduleType: 'once',
      cron: '',
      daemon: true,
      fileUpdateWatch: true,
      workspace: '',
      serviceDir: null,
    };
  }

  const loading = ref(false);
  const saving = ref(false);
  const loadedHost = ref<string | null>(null);
  const priority = ref('1');

  const appTypeOpen = ref(false);
  const scheduleOpen = ref(false);
  const autoStartOpen = ref(false);
  const envOpen = ref(false);

  const appTypeColumns = computed(() => [
    { text: 'Java', value: 'java' },
    { text: 'Shell', value: 'shell' },
    { text: 'Executable', value: 'executable' },
  ]);
  const appTypeText = computed(() => appTypeColumns.value.find(c => c.value === form.applicationType)?.text || form.applicationType);

  const scheduleColumns = computed(() => [
    { text: t('svcCfg.once'), value: 'once' },
    { text: t('svcCfg.longTimes'), value: 'long-times' },
    { text: t('svcCfg.cron'), value: 'cron' },
    { text: t('svcCfg.restartCron'), value: 'restart-cron' },
  ]);
  const scheduleText = computed(() => scheduleColumns.value.find(c => c.value === form.scheduleType)?.text || form.scheduleType);
  const isCron = computed(() => form.scheduleType === 'cron' || form.scheduleType === 'restart-cron');
  const isRestartCron = computed(() => form.scheduleType === 'restart-cron');
  const showGuard = computed(() => form.scheduleType === 'long-times' || form.scheduleType === 'restart-cron');

  /** -1 跟随系统配置（保存为 null）/ false 不自动启动 / true 自动启动 */
  const autoStartNum = computed(() => (form.autoStart === true ? 1 : form.autoStart === false ? 0 : -1));
  const autoStartColumns = computed(() => [
    { text: t('svcCfg.followSystem'), value: -1 },
    { text: t('svcCfg.autoStartNo'), value: 0 },
    { text: t('svcCfg.autoStartYes'), value: 1 },
  ]);
  const autoStartText = computed(() => autoStartColumns.value.find(c => c.value === autoStartNum.value)?.text || t('svcCfg.followSystem'));

  const envText = computed(() => (form.envs?.length ? form.envs.join(', ') : ''));
  const serviceDirText = computed(() => {
    const dir = form.serviceDir?.name || form.serviceDir?.key;
    if (dir) return dir;
    const base = form.userDir || user.userDir || '';
    return `/${base}/${form.name || '…'}`.replace(/\/{2,}/g, '/');
  });

  // ---------- 读取 ----------
  async function load() {
    loading.value = true;
    try {
      if (!store.loaded) await store.reload();
      let inst = store.findBySid(sid.value);
      if (!inst) {
        // 树可能刚变化，强制刷新一次
        await store.reload();
        inst = store.findBySid(sid.value);
      }
      if (!inst) {
        showToast(t('svcCfg.notFound'));
        return;
      }
      const s = await ServiceApi.serviceSetting(inst);
      Object.assign(form, defaults(), s);
      if (form.autoStart === null || form.autoStart === undefined) form.autoStart = -1;
      form.envs = Array.isArray(s.envs) ? [...s.envs] : [];
      form.group = s.group ?? '';
      form.workDirectory = s.workDirectory ?? '';
      form.cron = s.cron ?? '';
      if (!form.vm) form.vm = 'boot.vmoptions';
      form.priority = Math.min(9999, Math.max(1, Number(s.priority) || 1));
      priority.value = String(form.priority);
      loadedHost.value = s.host ?? inst.host ?? null;
    } catch {
      showFailToast(t('svcCfg.loadFailed'));
    } finally {
      loading.value = false;
    }
  }

  onMounted(() => {
    if (isNew.value) {
      form.host = null;
    } else {
      void load();
    }
  });

  // ---------- VM 参数 ----------
  const vmOpen = ref(false);
  const vmLoading = ref(false);
  let vmSeq = 0;
  /** 读取 vm 文件内容（与 PC 端一致：文件名变化防抖 500ms 后拉取） */
  async function loadVmOptions() {
    if (!form.vm) return;
    const seq = ++vmSeq;
    vmLoading.value = true;
    try {
      const content = await ServiceApi.getVmOptions(toSetting());
      if (seq === vmSeq) form.vmContent = typeof content === 'string' ? content : '';
    } catch {
      // 拦截器已提示；保留现有内容
    } finally {
      if (seq === vmSeq) vmLoading.value = false;
    }
  }
  let vmTimer: ReturnType<typeof setTimeout> | null = null;
  watch(
    () => form.vm,
    () => {
      if (!vmOpen.value || !form.applicationType) return;
      if (vmTimer) clearTimeout(vmTimer);
      vmTimer = setTimeout(() => void loadVmOptions(), 500);
    },
  );
  function toggleVm() {
    if (form.applicationType !== 'java') return;
    vmOpen.value = !vmOpen.value;
    if (vmOpen.value) void loadVmOptions();
  }
  onUnmounted(() => {
    if (vmTimer) clearTimeout(vmTimer);
  });

  // ---------- 选择器 ----------
  function onAppType({ selectedValues }: { selectedValues: string[] }) {
    form.applicationType = (selectedValues[0] as Form['applicationType']) || 'java';
    if (form.applicationType !== 'java') vmOpen.value = false;
    appTypeOpen.value = false;
  }
  function onSchedule({ selectedValues }: { selectedValues: string[] }) {
    form.scheduleType = selectedValues[0] || 'once';
    if (!isCron.value) form.cron = '';
    scheduleOpen.value = false;
  }
  function onAutoStart({ selectedValues }: { selectedValues: number[] }) {
    const v = selectedValues[0];
    form.autoStart = v === 0 ? false : v === 1 ? true : -1;
    autoStartOpen.value = false;
  }

  // ---------- 保存 ----------
  function toSetting(): ServerSetting {
    const { autoStart, group, workDirectory, cron, ...rest } = form;
    return {
      ...rest,
      envs: [...(form.envs || [])],
      group: (group || '').trim() || null,
      workDirectory: (workDirectory || '').trim() || null,
      cron: isCron.value ? (cron || '').trim() || null : null,
      priority: Number(priority.value) || 1,
      // -1（跟随系统配置）保存为 null
      autoStart: autoStart === -1 ? null : autoStart,
    };
  }

  function validate(): string | null {
    const name = (form.name || '').trim();
    if (!name) return t('svcCfg.nameRequired');
    if (name.length > 32) return t('svcCfg.nameLength');
    if (!form.applicationType) return t('svcCfg.appTypeRequired');
    if (!(form.command || '').trim()) return t('svcCfg.commandRequired');
    if (isCron.value && !(form.cron || '').trim()) return t('svcCfg.cronRequired');
    const p = Number(priority.value);
    if (!Number.isInteger(p) || p < 1 || p > 9999) return t('svcCfg.priorityInvalid');
    return null;
  }

  async function save() {
    if (saving.value || loading.value) return;
    const err = validate();
    if (err) {
      showFailToast(err);
      return;
    }
    saving.value = true;
    try {
      const setting = toSetting();
      setting.name = setting.name.trim();
      if (!setting.host) setting.host = loadedHost.value ?? null;
      await ServiceApi.saveServiceSetting(setting);
      showSuccessToast(t('svcCfg.saved'));
      store.reload();
      back();
    } catch {
      // 拦截器已提示
    } finally {
      saving.value = false;
    }
  }

  function back() {
    if (window.history.state?.back) router.back();
    else router.replace('/services');
  }
</script>

<style scoped>
  .cfg__save {
    font-size: 15px;
    font-weight: 700;
    color: var(--jb-brand);
    cursor: pointer;
  }
  .cfg__save--busy {
    opacity: 0.5;
    pointer-events: none;
  }
  .cfg__body {
    padding: 4px 0 12px;
  }
  .cfg__loading {
    display: flex;
    justify-content: center;
    padding: 40px;
    color: var(--jb-text-3);
  }
  .cfg__section {
    padding: 16px 20px 8px;
    font-size: 13px;
    font-weight: 700;
    letter-spacing: 0.04em;
    text-transform: uppercase;
    color: var(--jb-text-3);
  }
  .cfg__group {
    margin-top: 12px;
  }
  .cfg__tip {
    padding: 8px 20px 0;
    font-size: 12px;
    line-height: 1.6;
    color: var(--jb-text-3);
  }
  .cfg__mono :deep(.van-field__control) {
    font-family: Menlo, Consolas, monospace;
    font-size: 13px;
  }
  .cfg__vm {
    padding: 0 16px 12px;
    background: var(--van-cell-group-background);
  }
  .cfg__vm-loading {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 8px;
    padding: 14px;
    border-radius: 12px;
    background: var(--jb-fill);
    font-size: 12px;
    color: var(--jb-text-3);
  }
  .cfg__textarea {
    display: block;
    width: 100%;
    box-sizing: border-box;
    padding: 10px 12px;
    border: none;
    border-radius: 12px;
    background: var(--jb-fill);
    color: var(--jb-text);
    font-family: Menlo, Consolas, monospace;
    font-size: 12px;
    line-height: 1.6;
    outline: none;
    resize: vertical;
  }
  .cfg__textarea::placeholder {
    color: var(--jb-text-3);
  }
  .cfg__bar {
    flex-shrink: 0;
    padding: 10px 16px calc(10px + var(--jb-safe-bottom));
    background: var(--jb-page-bg);
    box-shadow: 0 -8px 20px -12px rgba(29, 41, 66, 0.18);
  }
</style>

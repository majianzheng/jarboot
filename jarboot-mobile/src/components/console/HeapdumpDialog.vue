<template>
  <Popup :show="show" position="center" round class="heap" :close-on-click-overlay="!downloading" @update:show="onUpdateShow">
    <div class="heap__body">
      <div class="heap__icon">
        <Icon name="checked" size="26" />
      </div>
      <div class="heap__title">{{ t('consoleExt.heapdumpTitle') }}</div>
      <div class="heap__label">{{ t('consoleExt.heapdumpFile') }}</div>
      <div class="heap__file">{{ result?.dumpFile || t('consoleDash.na') }}</div>
      <div v-if="remoteHost" class="heap__remote">{{ t('consoleExt.heapdumpRemote', { host: remoteHost }) }}</div>
      <div v-else-if="canDownload" class="heap__hint">{{ t('consoleExt.heapdumpSizeHint') }}</div>
    </div>
    <div class="heap__footer">
      <button class="heap__btn" :disabled="downloading" @click="onUpdateShow(false)">{{ t('consoleExt.close') }}</button>
      <!--
        直接用同源 <a download> 导航到下载地址：点击即由浏览器开始下载（带进度、不占页面内存），
        不再走 XHR 把几百 MB 读进 Blob 后再模拟点击（手机上会被拦截或卡死）。
      -->
      <a v-if="canDownload" ref="anchorRef" class="heap__btn heap__btn--primary" :class="{ 'heap__btn--started': started }"
        :href="downloadUrl" :download="fileName" :aria-disabled="downloading ? 'true' : undefined" @click="onDownloadClick">
        <Loading v-if="downloading" size="16" color="#fff" />
        <Icon v-else :name="started ? 'checked' : 'down'" size="16" />
        <span>{{ started ? t('consoleExt.downloaded') : t('consoleExt.heapdumpDownload') }}</span>
      </a>
    </div>
  </Popup>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { showToast } from 'vant';
import { Icon, Loading, Popup } from 'vant';
import http from '@/api/request';
import type { HeapdumpResult } from '@/common/notice';
import { isLocalRemote } from '@/common/notice';

const props = defineProps<{
  show: boolean;
  result: HeapdumpResult | null;
  /** 服务所在集群主机（clusterHost），本机为空串 */
  clusterHost: string;
  /** 服务的 remote（ssh 主机），非空表示进程在远程机器上 */
  remote: string;
}>();
const emit = defineEmits<{ (e: 'update:show', v: boolean): void }>();
const { t } = useI18n();

/** 仅在不支持 download 属性的旧浏览器里走 XHR → Blob 兜底时为 true */
const downloading = ref(false);
/** 已触发下载（按钮变为“已开始下载”，不再显示转圈） */
const started = ref(false);
const anchorRef = ref<HTMLAnchorElement | null>(null);

const canDownload = computed(() => Boolean(props.result?.encrypted) && isLocalRemote(props.remote));
const remoteHost = computed(() => (isLocalRemote(props.remote) ? '' : props.remote));
const downloadUrl = computed(() => {
  const token = props.result?.encrypted;
  if (!token) return '';
  const qs = new URLSearchParams({ file: token, clusterHost: props.clusterHost || '' });
  return `/api/jarboot/cluster/manager/download?${qs.toString()}`;
});

watch(() => props.result, () => { started.value = false; });
watch(() => props.show, v => { if (!v) started.value = false; });

function onUpdateShow(v: boolean) {
  if (downloading.value) return;
  emit('update:show', v);
}

const fileName = computed<string>(() => {
  const f = props.result?.dumpFile || '';
  const base = f.split(/[\\/]/).pop();
  return base || 'heapdump.hprof';
});

/** 是否支持 <a download>（iOS 13+ / 主流安卓浏览器均支持） */
function supportsDownloadAttr(): boolean {
  return typeof document !== 'undefined' && 'download' in document.createElement('a');
}

function onDownloadClick(e: MouseEvent) {
  if (downloading.value) {
    e.preventDefault();
    return;
  }
  if (supportsDownloadAttr()) {
    // 让浏览器执行默认行为：同源 download 链接立即开始下载，进度在浏览器下载管理中查看
    started.value = true;
    showToast({ type: 'success', message: t('consoleExt.downloaded') });
    return;
  }
  e.preventDefault();
  void downloadByXhr();
}

/** 兜底：旧浏览器不支持 download 属性时，用 XHR 拉取 Blob 再保存（不限时，带进度提示） */
async function downloadByXhr() {
  const url = downloadUrl.value;
  if (!url || downloading.value) return;
  downloading.value = true;
  try {
    const resp = await http.get(url, {
      responseType: 'blob',
      silent: true,
      timeout: 0,
      onDownloadProgress: ev => {
        if (ev.total) showToast({ type: 'loading', message: `${t('consoleExt.downloading')} ${Math.round((ev.loaded / ev.total) * 100)}%`, duration: 0 });
      },
    });
    // 响应拦截器已把 AxiosResponse 解包为 data（这里是 Blob）
    const blob = resp as unknown as Blob;
    if (!(blob instanceof Blob)) throw new Error('not a blob');
    if (blob.type.includes('json')) {
      // 服务端以 JSON 返回错误（如文件不存在）
      const text = await blob.text();
      let msg = t('consoleExt.downloadFailed');
      try {
        const j = JSON.parse(text);
        if (j?.msg) msg = String(j.msg);
      } catch {
        /* ignore */
      }
      throw new Error(msg);
    }
    const objectUrl = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = objectUrl;
    a.download = fileName.value;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    setTimeout(() => URL.revokeObjectURL(objectUrl), 60_000);
    started.value = true;
    showToast({ type: 'success', message: t('consoleExt.downloaded') });
  } catch (e: unknown) {
    showToast({ type: 'fail', message: (e instanceof Error && e.message) || t('consoleExt.downloadFailed') });
  } finally {
    downloading.value = false;
  }
}

defineExpose({ downloadUrl });
</script>

<style scoped>
.heap {
  width: min(88vw, 360px);
  background: var(--jb-card-bg);
}
.heap__body {
  padding: 22px 20px 10px;
  text-align: center;
}
.heap__icon {
  width: 56px;
  height: 56px;
  margin: 0 auto 10px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: var(--jb-ok);
}
.heap__title {
  font-size: 17px;
  font-weight: 700;
  color: var(--jb-text);
}
.heap__label {
  margin-top: 12px;
  font-size: 11px;
  color: var(--jb-text-3);
}
.heap__file {
  margin-top: 4px;
  padding: 8px 10px;
  border-radius: 10px;
  background: var(--jb-fill);
  font-family: Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--jb-text);
  word-break: break-all;
  text-align: left;
}
.heap__hint {
  margin-top: 8px;
  font-size: 11px;
  line-height: 1.5;
  color: var(--jb-text-3);
  text-align: left;
}
.heap__remote {
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: 10px;
  background: rgba(245, 158, 11, 0.12);
  color: var(--jb-warn);
  font-size: 12px;
  line-height: 1.5;
  text-align: left;
  word-break: break-all;
}
.heap__footer {
  display: flex;
  gap: 10px;
  padding: 14px 20px 20px;
}
.heap__btn {
  flex: 1;
  height: 42px;
  border: 1px solid var(--jb-line);
  border-radius: 12px;
  background: var(--jb-fill);
  color: var(--jb-text-2);
  font-size: 14px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  cursor: pointer;
  text-decoration: none;
  -webkit-tap-highlight-color: transparent;
}
.heap__btn--primary {
  border: none;
  background: var(--jb-gradient);
  color: #fff;
}
.heap__btn--primary:active {
  opacity: 0.85;
}
.heap__btn--started {
  background: var(--jb-ok);
  color: #fff;
}
.heap__btn:disabled,
.heap__btn[aria-disabled='true'] {
  opacity: 0.6;
  pointer-events: none;
}
</style>

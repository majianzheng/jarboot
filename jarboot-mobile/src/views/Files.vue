<template>
  <div class="jb-page files">
    <van-nav-bar
      :title="preview ? previewName : t('files.title')"
      left-arrow
      fixed
      placeholder
      :border="false"
      @click-left="onBack"
    >
      <template #right>
        <template v-if="preview">
          <span class="files__nav-actions">
            <van-icon
              v-if="isTextFile(previewName)"
              name="edit"
              size="20"
              class="files__nav-icon"
              :aria-label="t('files.edit')"
              @click="editPreview"
            />
            <van-icon name="down" size="20" class="files__nav-icon" :aria-label="t('files.download')" @click="downloadPreview" />
          </span>
        </template>
        <span v-else class="files__nav-actions">
          <van-icon name="plus" size="22" class="files__nav-icon" :aria-label="t('files.add')" @click="addShow = true" />
          <van-icon name="replay" size="20" class="files__nav-icon" :aria-label="t('services.refresh')" @click="refresh" />
        </span>
      </template>
    </van-nav-bar>

    <template v-if="preview">
      <div class="files__preview-bar">
        <span class="files__preview-path">{{ previewPath }}</span>
        <span class="files__size">{{ formatSize(previewSize) }}</span>
      </div>
      <div ref="previewEl" class="files__preview-body">
        <van-loading v-if="previewLoading" class="files__center" size="24" vertical>{{ t('files.loading') }}</van-loading>
        <div v-else-if="previewError" class="files__center files__error">
          <span>{{ previewError }}</span>
          <van-button size="small" type="primary" plain @click="openPreview(previewNode!)">{{ t('files.retry') }}</van-button>
        </div>
        <pre v-else class="files__code">{{ previewContent }}</pre>
      </div>
    </template>

    <template v-else>
      <div v-if="hostOptions.length > 1" class="files__hosts">
        <van-tag
          v-for="h in hostOptions"
          :key="h.host"
          round
          size="large"
          :type="host === h.host ? 'primary' : 'default'"
          :plain="host !== h.host"
          class="files__host"
          @click="selectHost(h.host)"
        >{{ h.name }}</van-tag>
      </div>

      <div class="files__crumbs">
        <button
          v-for="(c, i) in crumbs"
          :key="i"
          type="button"
          class="files__crumb"
          :class="{ 'files__crumb--active': i === crumbs.length - 1 }"
          @click="goCrumb(i)"
        >
          {{ c.label }}
          <van-icon v-if="i < crumbs.length - 1" name="arrow" size="12" />
        </button>
      </div>

      <div class="files__body">
        <van-pull-refresh v-model="refreshing" @refresh="refresh">
          <div class="files__list-wrap">
            <div v-if="loading" class="files__center files__center--pad">
              <van-loading size="24" vertical>{{ t('files.loading') }}</van-loading>
            </div>
            <van-empty v-else-if="!nodes.length" image="search" :description="t('files.empty')" />
            <van-cell-group v-else inset class="files__group">
              <van-cell v-for="n in nodes" :key="n.name" clickable :is-link="!!n.directory" class="files__cell" @click="onClick(n)">
                <template #icon>
                  <svg v-if="n.directory" class="files__icon files__icon--dir" viewBox="0 0 24 24" aria-hidden="true">
                    <path fill="currentColor" d="M10 4H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-8l-2-2z" />
                  </svg>
                  <van-icon v-else name="description-o" size="20" class="files__icon" />
                </template>
                <template #title>
                  <span class="files__name">{{ n.name }}</span>
                </template>
                <template #label>
                  <span v-if="n.directory">{{ t('files.folder') }}</span>
                  <span v-else>{{ formatSize(n.size) }}{{ n.modifyTime ? ' · ' + formatTime(n.modifyTime) : '' }}</span>
                </template>
                <template #right-icon>
                  <van-icon name="ellipsis" size="20" class="files__more" :aria-label="t('files.more')" @click.stop="openNodeActions(n)" />
                </template>
              </van-cell>
            </van-cell-group>
          </div>
        </van-pull-refresh>
      </div>
    </template>

    <!-- 隐藏的原生文件选择框：由「上传文件」动作触发，支持一次选多个文件 -->
    <input ref="fileInput" class="files__file-input" type="file" multiple @change="onFilePicked" />

    <!-- 单个条目的更多操作 -->
    <van-action-sheet
      v-model:show="nodeActionShow"
      :actions="nodeActions"
      :cancel-text="t('common.cancel')"
      close-on-click-action
      @select="onNodeAction"
    />

    <!-- 右上角新建/上传入口 -->
    <van-action-sheet
      v-model:show="addShow"
      :actions="addActions"
      :cancel-text="t('common.cancel')"
      close-on-click-action
      @select="onAddAction"
    />

    <!-- 新建文件夹、新建文本文件、重命名共用名称输入面板 -->
    <van-popup
      v-model:show="nameSheet.show"
      position="bottom"
      round
      safe-area-inset-bottom
      :close-on-click-overlay="!nameSheet.busy"
    >
      <div class="files__sheet files__name-sheet">
        <div class="files__sheet-head">
          <span class="files__sheet-title">{{ nameSheetTitle }}</span>
        </div>
        <van-field
          v-model="nameSheet.value"
          :label="t('files.nameLabel')"
          :placeholder="t('files.namePlaceholder')"
          maxlength="120"
          clearable
          :disabled="nameSheet.busy"
          class="files__name-field"
        />
        <div v-if="nameSheet.error" class="files__field-error">{{ nameSheet.error }}</div>
        <div class="files__sheet-actions">
          <van-button block round plain :disabled="nameSheet.busy" @click="nameSheet.show = false">{{ t('common.cancel') }}</van-button>
          <van-button block round type="primary" :loading="nameSheet.busy" @click="submitName">{{ t('common.confirm') }}</van-button>
        </div>
      </div>
    </van-popup>

    <!-- 文本编辑面板（打开时加载完整内容，不受预览截断影响） -->
    <van-popup
      v-model:show="editor.show"
      position="bottom"
      round
      safe-area-inset-bottom
      :style="{ height: '82%' }"
      :close-on-click-overlay="!editor.saving"
      @closed="onEditorClosed"
    >
      <div class="files__editor">
        <div class="files__sheet-head">
          <span class="files__sheet-title">{{ t('files.editTitle') }}</span>
          <span class="files__editor-name">{{ editor.name }}</span>
        </div>
        <div v-if="editor.loading" class="files__editor-loading">
          <van-loading size="24" vertical>{{ t('files.loading') }}</van-loading>
        </div>
        <textarea
          v-else
          v-model="editor.value"
          class="files__editor-input"
          :placeholder="t('files.editPlaceholder')"
          spellcheck="false"
          autocapitalize="off"
          autocomplete="off"
          autocorrect="off"
        ></textarea>
        <div class="files__sheet-actions">
          <van-button block round plain :disabled="editor.saving" @click="editor.show = false">{{ t('common.cancel') }}</van-button>
          <van-button
            block
            round
            type="primary"
            :loading="editor.saving"
            :disabled="editor.loading"
            @click="saveEditor"
          >{{ t('files.save') }}</van-button>
        </div>
      </div>
    </van-popup>

    <!-- 上传进度浮层 -->
    <van-overlay :show="upload.show" :z-index="3000">
      <div class="files__upload-box" role="status" aria-live="polite">
        <div class="files__upload-title">{{ t('files.uploading') }}</div>
        <div class="files__upload-name">{{ upload.name }}</div>
        <van-progress :percentage="upload.percent" :stroke-width="8" color="var(--van-primary-color)" />
        <div class="files__upload-meta">
          <span>{{ t('files.uploadOf', { index: upload.index, total: upload.total }) }}</span>
          <span>{{ upload.percent }}%</span>
        </div>
      </div>
    </van-overlay>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog, showToast } from 'vant';
import { useUserStore } from '@/stores/user';
import { ServiceApi } from '@/api/services';
import { FileApi, joinPath } from '@/api/files';
import type { ClusterHost, FileNode } from '@/types';

defineOptions({ name: 'FilesPage' });
const router = useRouter();
const { t } = useI18n();
const user = useUserStore();

/** 根目录：与 PC 端文件管理一致，用户在 workspace 下的个人目录（可能为空 = workspace 根） */
const rootBase = computed(() => user.userDir || '');

/** 当前相对路径段（不含 rootBase）；[] = 根 */
const segments = ref<string[]>([]);
const nodes = ref<FileNode[]>([]);
const loading = ref(true);
const refreshing = ref(false);
const host = ref('');
const clusterHosts = ref<ClusterHost[]>([]);

const hostOptions = computed(() => {
  if (!clusterHosts.value.length) return [];
  return [{ host: '', name: t('terminal.localHost') }, ...clusterHosts.value.map(h => ({ host: h.host, name: h.name || h.host }))];
});

/** 当前绝对（相对 workspace）目录：rootBase + segments */
const currentDir = computed(() => joinPath(rootBase.value, ...segments.value));

interface Crumb {
  label: string;
  index: number; // segments 中的位置：-1 = 根
}
const crumbs = computed<Crumb[]>(() => {
  const list: Crumb[] = [{ label: rootBase.value || t('files.root'), index: -1 }];
  segments.value.forEach((s, i) => list.push({ label: s, index: i }));
  return list;
});

const textExtRe =
  /\.(txt|log|out|err|md|markdown|json|jsonc|json5|jsonp|xml|yml|yaml|properties|conf|cfg|ini|toml|env|sh|bash|zsh|bat|cmd|ps1|js|mjs|cjs|ts|jsx|tsx|vue|css|scss|sass|less|html|htm|xhtml|sql|java|kt|kts|groovy|gradle|py|go|rs|c|h|cc|cpp|hpp|cs|php|rb|lua|pl|r|swift|dart|dockerfile|gitignore|gitattributes|nginx|pem|pub|crt|cer|key|pom|lock|tpl|ftl|vm|jsp|ejs|pug|hbs|csv|tsv|dat)$/i;
const textNamesRe = /^(dockerfile|makefile|jenkinsfile|vagrantfile|procfile|gemfile|rakefile|license|notice|readme|changelog|authors|contributing|hosts|passwd|bashrc|profile|zshrc|gitignore|gitattributes|editorconfig|npmrc|yarnrc|babelrc|eslintrc|prettierrc)$/i;

function isTextFile(name: string) {
  return textExtRe.test(name) || textNamesRe.test(name) || !name.includes('.');
}

function formatSize(size?: number) {
  if (size === undefined || size === null || Number.isNaN(size)) return '';
  if (size < 1024) return `${size} B`;
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  if (size < 1024 * 1024 * 1024) return `${(size / 1024 / 1024).toFixed(1)} MB`;
  return `${(size / 1024 / 1024 / 1024).toFixed(2)} GB`;
}

function formatTime(tm?: string) {
  if (!tm) return '';
  const d = new Date(tm);
  if (Number.isNaN(d.getTime())) return tm;
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`;
}

let loadSeq = 0;
async function load() {
  const seq = ++loadSeq;
  loading.value = true;
  try {
    const r = await FileApi.list(currentDir.value, host.value || undefined);
    if (seq !== loadSeq) return;
    const arr = Array.isArray(r) ? r : [];
    // 目录在前、文件在后；各自按名称排序，便于触屏浏览
    nodes.value = arr.slice().sort((a, b) => {
      const da = a.directory ? 0 : 1;
      const db = b.directory ? 0 : 1;
      if (da !== db) return da - db;
      return a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: 'base' });
    });
  } catch {
    // 请求层已统一提示错误；保留上一次/置空列表
    if (seq === loadSeq) nodes.value = [];
  } finally {
    if (seq === loadSeq) {
      loading.value = false;
      refreshing.value = false;
    }
  }
}

function refresh() {
  load();
}

function selectHost(h: string) {
  if (h === host.value) return;
  host.value = h;
  segments.value = [];
  closePreview();
  load();
}

function onClick(n: FileNode) {
  if (n.directory) {
    segments.value = [...segments.value, n.name];
    load();
    return;
  }
  if (isTextFile(n.name)) {
    openPreview(n);
    return;
  }
  // 二进制/未知类型：直接下载，不做文本预览
  download(n);
}

function goCrumb(index: number) {
  // index: -1 根；0..n 对应的段
  const target = index < 0 ? [] : segments.value.slice(0, index + 1);
  if (target.length === segments.value.length) return;
  segments.value = target;
  closePreview();
  load();
}

function onBack() {
  if (preview.value) {
    closePreview();
    return;
  }
  if (segments.value.length) {
    segments.value = segments.value.slice(0, -1);
    load();
    return;
  }
  if (window.history.state?.back) router.back();
  else router.replace('/services');
}

/* ---------------- 文本预览 ---------------- */
const preview = ref(false);
const previewNode = ref<FileNode | null>(null);
const previewPath = ref('');
const previewName = ref('');
const previewSize = ref<number | undefined>(undefined);
const previewContent = ref('');
const previewError = ref('');
const previewLoading = ref(false);
const previewEl = ref<HTMLDivElement>();
let previewSeq = 0;
/** 移动端渲染超长文本会卡顿：超过该长度截断并提示 */
const MAX_PREVIEW_CHARS = 400 * 1024;

async function openPreview(n: FileNode) {
  const seq = ++previewSeq;
  preview.value = true;
  previewNode.value = n;
  previewName.value = n.name;
  previewPath.value = joinPath(currentDir.value, n.name);
  previewSize.value = n.size;
  previewContent.value = '';
  previewError.value = '';
  previewLoading.value = true;
  try {
    const r = await FileApi.text(previewPath.value, host.value || undefined);
    if (seq !== previewSeq) return;
    const text = typeof r === 'string' ? r : r == null ? '' : String(r);
    previewContent.value = buildPreviewText(text);
    previewEl.value && (previewEl.value.scrollTop = 0);
  } catch (e: any) {
    if (seq !== previewSeq) return;
    previewError.value = e?.msg || e?.message || t('files.loadFailed');
  } finally {
    if (seq === previewSeq) previewLoading.value = false;
  }
}

function closePreview() {
  previewSeq++;
  preview.value = false;
  previewNode.value = null;
  previewContent.value = '';
  previewError.value = '';
  previewLoading.value = false;
}

async function download(n: FileNode) {
  const full = joinPath(currentDir.value, n.name);
  try {
    await FileApi.download(full, n.name, host.value || undefined);
  } catch (e: any) {
    showToast(e?.message || t('files.downloadFailed'));
  }
}

function downloadPreview() {
  if (previewNode.value) download(previewNode.value);
}

/** 预览截断：只影响展示，编辑时重新读取完整内容 */
function buildPreviewText(raw: string) {
  if (raw.length > MAX_PREVIEW_CHARS) {
    return raw.slice(0, MAX_PREVIEW_CHARS) + '\n\n… ' + t('files.truncated', { size: formatSize(MAX_PREVIEW_CHARS) });
  }
  return raw;
}

/* ---------------- 文件管理写操作：新建 / 上传 / 重命名 / 删除 / 编辑 ---------------- */
interface ActionItem {
  key: string;
  name: string;
  subname?: string;
  color?: string;
}

function errorText(e: any, fallback: string): string {
  return e?.msg || e?.response?.data?.msg || fallback;
}

/* ---------- 条目更多操作 ---------- */
const nodeActionShow = ref(false);
const actionNode = ref<FileNode | null>(null);

function openNodeActions(n: FileNode) {
  actionNode.value = n;
  nodeActionShow.value = true;
}

const nodeActions = computed<ActionItem[]>(() => {
  const n = actionNode.value;
  if (!n) return [];
  const acts: ActionItem[] = [];
  if (n.directory) {
    acts.push({ key: 'open', name: t('files.open') });
  } else {
    if (isTextFile(n.name)) {
      acts.push({ key: 'preview', name: t('files.preview') }, { key: 'edit', name: t('files.edit') });
    }
    acts.push({ key: 'download', name: t('files.download') });
  }
  acts.push({ key: 'rename', name: t('files.rename') });
  acts.push({ key: 'delete', name: t('files.delete'), color: 'var(--van-danger-color)' });
  return acts;
});

function onNodeAction(action: any) {
  const n = actionNode.value;
  nodeActionShow.value = false;
  if (!n) return;
  const key = action?.key as string | undefined;
  if (key === 'open') {
    onClick(n);
  } else if (key === 'preview') {
    openPreview(n);
  } else if (key === 'edit') {
    openEditor(n);
  } else if (key === 'download') {
    void download(n);
  } else if (key === 'rename') {
    openNameSheet('rename', n);
  } else if (key === 'delete') {
    void confirmDelete(n);
  }
}

/* ---------- 右上角新建/上传 ---------- */
const addShow = ref(false);
const fileInput = ref<HTMLInputElement>();
const addActions = computed<ActionItem[]>(() => [
  { key: 'upload', name: t('files.upload'), subname: t('files.uploadHint') },
  { key: 'folder', name: t('files.newFolder') },
  { key: 'file', name: t('files.newFile') },
]);

function onAddAction(action: any) {
  addShow.value = false;
  const key = action?.key as string | undefined;
  if (key === 'upload') {
    fileInput.value?.click();
  } else if (key === 'folder' || key === 'file') {
    openNameSheet(key);
  }
}

/* ---------- 上传（多文件串行，显示当前文件进度与序号） ---------- */
const upload = reactive({ show: false, name: '', percent: 0, index: 0, total: 0 });

function onFilePicked(e: Event) {
  const input = e.target as HTMLInputElement;
  const files = input.files ? Array.from(input.files) : [];
  // 清空选择，允许连续选择同一个文件重新上传
  input.value = '';
  if (files.length) void uploadFiles(files);
}

async function uploadFiles(files: File[]) {
  upload.total = files.length;
  upload.index = 0;
  upload.percent = 0;
  upload.name = '';
  upload.show = true;
  let ok = 0;
  let failed = 0;
  let lastError = '';
  const dir = currentDir.value;
  const clusterHost = host.value || undefined;
  for (let i = 0; i < files.length; i++) {
    const file = files[i];
    upload.index = i + 1;
    upload.name = file.name;
    upload.percent = 0;
    try {
      await FileApi.upload(file, dir, clusterHost, p => {
        upload.percent = p;
      });
      upload.percent = 100;
      ok++;
    } catch (e: any) {
      failed++;
      lastError = errorText(e, t('files.uploadFailed'));
    }
  }
  upload.show = false;
  if (ok > 0) await load();
  if (failed === 0) {
    showToast(t('files.uploadDone'));
  } else if (ok === 0) {
    showToast(`${t('files.uploadFailed')}：${lastError}`);
  } else {
    showToast(t('files.uploadPartial', { ok, failed }));
  }
}

/* ---------- 新建文件夹 / 新建文本文件 / 重命名 ---------- */
type NameMode = 'folder' | 'file' | 'rename';
const nameSheet = reactive({
  show: false,
  mode: 'folder' as NameMode,
  value: '',
  error: '',
  busy: false,
  node: null as FileNode | null,
});
const INVALID_NAME_RE = /[<>:"\/\\|?*\u0000-\u001F]/;

const nameSheetTitle = computed(() => {
  if (nameSheet.mode === 'folder') return t('files.newFolderTitle');
  if (nameSheet.mode === 'file') return t('files.newFileTitle');
  return t('files.renameTitle');
});

function openNameSheet(mode: NameMode, node?: FileNode) {
  nameSheet.mode = mode;
  nameSheet.node = node ?? null;
  nameSheet.value = mode === 'rename' && node ? node.name : '';
  nameSheet.error = '';
  nameSheet.busy = false;
  nameSheet.show = true;
}

function validateName(raw: string): string {
  const name = raw.trim();
  if (!name) return t('files.nameRequired');
  if (name === '.' || name === '..' || name.endsWith('.') || INVALID_NAME_RE.test(name)) {
    return t('files.nameInvalid');
  }
  return '';
}

async function submitName() {
  if (nameSheet.busy) return;
  const name = nameSheet.value.trim();
  const invalid = validateName(name);
  if (invalid) {
    nameSheet.error = invalid;
    return;
  }
  nameSheet.busy = true;
  nameSheet.error = '';
  const clusterHost = host.value || undefined;
  try {
    if (nameSheet.mode === 'folder') {
      await FileApi.mkdir(joinPath(currentDir.value, name), clusterHost);
      showToast(t('files.createdFolder'));
    } else if (nameSheet.mode === 'file') {
      await FileApi.createFile(joinPath(currentDir.value, name), clusterHost, '');
      showToast(t('files.createdFile'));
    } else {
      const n = nameSheet.node;
      if (!n) {
        nameSheet.show = false;
        return;
      }
      if (name === n.name) {
        nameSheet.show = false;
        return;
      }
      await FileApi.rename(joinPath(currentDir.value, n.name), name, clusterHost);
      showToast(t('files.renamed'));
    }
    nameSheet.show = false;
    await load();
  } catch (e: any) {
    nameSheet.error = errorText(e, t('files.operationFailed'));
  } finally {
    nameSheet.busy = false;
  }
}

/* ---------- 删除（文件夹递归删除，先二次确认） ---------- */
async function confirmDelete(n: FileNode) {
  try {
    await showConfirmDialog({
      title: t('files.deleteTitle'),
      message: t('files.deleteConfirm', { name: n.name }),
      confirmButtonText: t('files.delete'),
      confirmButtonColor: '#ee0a24',
      cancelButtonText: t('common.cancel'),
    });
  } catch {
    // 用户取消
    return;
  }
  const path = joinPath(currentDir.value, n.name);
  try {
    await FileApi.remove(path, host.value || undefined);
    if (preview.value && previewPath.value === path) closePreview();
    showToast(t('files.deleted'));
    await load();
  } catch (e: any) {
    showToast(errorText(e, t('files.deleteFailed')));
  }
}

/* ---------- 文本编辑 ---------- */
const editor = reactive({
  show: false,
  loading: false,
  saving: false,
  value: '',
  name: '',
  path: '',
  node: null as FileNode | null,
});
let editorSeq = 0;

function openEditor(n: FileNode) {
  const seq = ++editorSeq;
  editor.node = n;
  editor.name = n.name;
  editor.path = joinPath(currentDir.value, n.name);
  editor.value = '';
  editor.loading = true;
  editor.saving = false;
  editor.show = true;
  // 编辑必须读取完整内容，不能复用可能已截断的预览文本
  FileApi.text(editor.path, host.value || undefined)
    .then(r => {
      if (seq !== editorSeq) return;
      editor.value = typeof r === 'string' ? r : r == null ? '' : String(r);
    })
    .catch((e: any) => {
      if (seq !== editorSeq) return;
      editor.show = false;
      showToast(errorText(e, t('files.loadFailed')));
    })
    .finally(() => {
      if (seq === editorSeq) editor.loading = false;
    });
}

function editPreview() {
  if (previewNode.value) openEditor(previewNode.value);
}

function onEditorClosed() {
  editorSeq++;
  editor.loading = false;
  if (!editor.saving) {
    editor.node = null;
    editor.value = '';
  }
}

async function saveEditor() {
  if (editor.saving || editor.loading || !editor.node) return;
  const node = editor.node;
  const path = editor.path;
  const content = editor.value;
  editor.saving = true;
  try {
    await FileApi.writeText(path, content, host.value || undefined);
    node.size = new Blob([content]).size;
    if (preview.value && previewPath.value === path) {
      previewContent.value = buildPreviewText(content);
      previewSize.value = node.size;
    }
    editor.show = false;
    showToast(t('files.saved'));
    await load();
  } catch (e: any) {
    showToast(errorText(e, t('files.saveFailed')));
  } finally {
    editor.saving = false;
  }
}

onMounted(async () => {
  load();
  try {
    const hs = await ServiceApi.getClusterHosts();
    clusterHosts.value = Array.isArray(hs) ? hs : [];
  } catch {
    clusterHosts.value = [];
  }
});
</script>

<style scoped>
.files {
  background: var(--jb-page-bg);
}
.files__hosts {
  display: flex;
  gap: 8px;
  padding: 4px 16px 8px;
  overflow-x: auto;
  flex-shrink: 0;
  scrollbar-width: none;
}
.files__hosts::-webkit-scrollbar {
  display: none;
}
.files__host {
  flex-shrink: 0;
  height: 30px;
  padding: 0 14px;
}
.files__crumbs {
  display: flex;
  align-items: center;
  gap: 2px;
  margin: 0 16px 6px;
  padding: 6px 6px;
  overflow-x: auto;
  white-space: nowrap;
  flex-shrink: 0;
  scrollbar-width: none;
  background: var(--jb-card-bg);
  border-radius: 12px;
}
.files__crumbs::-webkit-scrollbar {
  display: none;
}
.files__crumb {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
  height: 28px;
  padding: 0 10px;
  border: none;
  border-radius: 14px;
  background: transparent;
  color: var(--jb-brand);
  font-size: 13px;
  -webkit-tap-highlight-color: transparent;
}
.files__crumb--active {
  color: var(--jb-text);
  font-weight: 600;
  background: var(--jb-fill);
}
.files__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
  -webkit-overflow-scrolling: touch;
}
.files__list-wrap {
  min-height: 70vh;
  padding: 6px 0 20px;
}
.files__group {
  margin-top: 0;
}
.files__cell {
  align-items: center;
}
.files__icon {
  margin-right: 10px;
  color: var(--jb-text-3);
}
.files__icon--dir {
  width: 22px;
  height: 22px;
  color: #f5a623;
  flex-shrink: 0;
}
.files__name {
  font-size: 14px;
  word-break: break-all;
}
.files__nav-actions {
  display: inline-flex;
  align-items: center;
  height: 46px;
}
.files__nav-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 46px;
  color: var(--jb-text);
}
.files__more {
  color: var(--jb-text-2);
  padding: 10px;
  margin: -10px -4px -10px 0;
}
.files__file-input {
  display: none;
}
.files__center {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 32px 16px;
  color: var(--jb-text-2);
  font-size: 13px;
}
.files__error {
  color: var(--jb-danger);
}
.files__preview-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 16px 6px;
  padding: 8px 12px;
  background: var(--jb-card-bg);
  border-radius: 12px;
  font-size: 12px;
  color: var(--jb-text-2);
  flex-shrink: 0;
}
.files__preview-path {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  direction: rtl;
  text-align: left;
}
.files__size {
  flex-shrink: 0;
}
.files__preview-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  -webkit-overflow-scrolling: touch;
  margin: 0 16px;
  border-radius: 16px;
  background: var(--jb-card-bg);
  box-shadow: var(--jb-shadow);
}
.files__code {
  margin: 0;
  padding: 12px 14px calc(20px + env(safe-area-inset-bottom));
  font-family: Menlo, Consolas, 'DejaVu Sans Mono', 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.6;
  tab-size: 4;
  white-space: pre;
  color: var(--jb-text);
}

/* ---------- 底部面板：名称输入 / 文本编辑 ---------- */
.files__sheet {
  padding: 16px 16px calc(12px + env(safe-area-inset-bottom));
  box-sizing: border-box;
  background: var(--jb-card-bg);
}
.files__sheet-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding-bottom: 12px;
}
.files__name-sheet .files__sheet-head {
  justify-content: center;
}
.files__sheet-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--jb-text);
}
.files__name-field {
  padding-left: 0;
  padding-right: 0;
}
.files__field-error {
  padding: 6px 2px 0;
  font-size: 12px;
  line-height: 1.4;
  color: var(--jb-danger);
}
.files__sheet-actions {
  display: flex;
  gap: 10px;
  padding-top: 14px;
  flex-shrink: 0;
}
.files__sheet-actions .van-button {
  flex: 1;
  height: 44px;
  margin: 0;
  border-radius: 14px;
}
.files__editor {
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 16px 14px calc(12px + env(safe-area-inset-bottom));
  box-sizing: border-box;
  background: var(--jb-card-bg);
}
.files__editor-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-align: right;
  font-size: 12px;
  color: var(--jb-text-2);
}
.files__editor-loading {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}
.files__editor-input {
  flex: 1;
  min-height: 0;
  width: 100%;
  box-sizing: border-box;
  margin: 0;
  padding: 12px 14px;
  border: 1px solid var(--jb-line);
  border-radius: 14px;
  outline: none;
  resize: none;
  -webkit-appearance: none;
  background: var(--jb-page-bg);
  color: var(--jb-text);
  font-family: Menlo, Consolas, 'DejaVu Sans Mono', 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.6;
  tab-size: 4;
}
.files__editor-input:focus {
  border-color: var(--jb-brand);
}

/* ---------- 上传进度浮层 ---------- */
.files__upload-box {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  width: min(82vw, 360px);
  box-sizing: border-box;
  padding: 18px 16px;
  border-radius: 18px;
  background: var(--jb-card-bg);
  color: var(--jb-text);
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.25);
}
.files__upload-title {
  font-size: 15px;
  font-weight: 700;
  margin-bottom: 8px;
}
.files__upload-name {
  font-size: 13px;
  color: var(--jb-text-2);
  margin-bottom: 14px;
  word-break: break-all;
}
.files__upload-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  font-size: 12px;
  color: var(--jb-text-2);
}
</style>

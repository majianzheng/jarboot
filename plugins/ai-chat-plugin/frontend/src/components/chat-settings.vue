<template>
  <el-drawer
    :model-value="modelValue"
    title="AI 模型设置"
    size="640px"
    :z-index="2000"
    @update:model-value="$emit('update:modelValue', $event)"
    @closed="onClosed">
    <div v-if="!editProvider" class="settings-body">
      <div class="section-title">当前选用模型</div>
      <el-select v-model="draft.currentModel" placeholder="选择模型" style="width: 100%" @change="onModelChange">
        <el-option-group v-for="p in providersWithModels" :key="p.key" :label="p.label">
          <el-option v-for="m in p.models" :key="m" :label="p.label + ' / ' + modelLabel(p, m)" :value="m" />
        </el-option-group>
      </el-select>

      <div class="section-title">模型提供方</div>
      <div class="provider-list">
        <div v-for="p in draft.providers" :key="p.key" class="provider-card" :class="{ current: p.key === draft.currentProvider }">
          <div class="provider-name-wrap">
            <span class="dot" :class="p.configured ? 'dot-green' : 'dot-red'" />
            <span class="provider-name">{{ p.label }}</span>
            <span v-if="p.custom" class="badge-custom">自定义</span>
            <span v-if="p.key === draft.currentProvider" class="badge-active">使用中</span>
            <span class="provider-models">{{ p.models?.length ? p.models.length + ' 个模型' : p.custom ? '未添加模型' : '未获取模型' }}</span>
          </div>
          <div class="provider-actions">
            <el-button size="small" @click="edit(p)">编辑</el-button>
            <el-button v-if="p.custom" size="small" type="danger" plain @click="removeProvider(p.key)">删除</el-button>
          </div>
        </div>
      </div>
      <el-button class="add-provider" type="primary" plain @click="addProvider">+ 添加自定义提供方</el-button>

      <div class="section-title">工具列表</div>
      <div class="field-hint">逐个开关模型可调用的工具；关闭后该工具不会暴露给模型。</div>
      <div v-for="g in toolGroups" :key="g.category" class="tool-group">
        <div class="tool-group-title">{{ g.category }}</div>
        <div class="tool-list">
          <label v-for="tool in g.tools" :key="tool.name" class="tool-item">
            <input type="checkbox" :checked="!draft.disabledTools.includes(tool.name)" @change="toggleTool(tool.name, $event)" />
            <span class="tool-switch" :class="{ on: !draft.disabledTools.includes(tool.name) }" />
            <div class="tool-item-body">
              <div class="tool-item-name">{{ tool.label || tool.name }}</div>
              <div class="tool-item-desc">{{ tool.description }}</div>
            </div>
          </label>
        </div>
      </div>

      <div class="section-title">脚本设置</div>
      <el-select v-model="draft.scriptShell" style="width: 100%">
        <el-option label="自动（Windows 用 PowerShell，其它用 bash）" value="auto" />
        <el-option label="PowerShell" value="powershell" />
        <el-option label="Git Bash" value="gitbash" />
        <el-option label="WSL" value="wsl" />
        <el-option label="Bash" value="bash" />
      </el-select>
    </div>

    <!-- ================================================= 提供方编辑 ================================================= -->
    <div v-else class="settings-body">
      <div class="edit-head">
        <el-button text @click="editProvider = null"
          ><el-icon><ArrowLeft /></el-icon
        ></el-button>
        <span class="edit-title">{{ editProvider.label }}</span>
        <span v-if="editProvider.custom" class="badge-custom">自定义</span>
      </div>
      <div class="field">
        <span>API 密钥</span>
        <el-input
          v-model="editProvider.apiKey"
          type="password"
          show-password
          :placeholder="editProvider.configured ? '已配置——输入新值可替换' : '输入 API 密钥'" />
      </div>
      <template v-if="editProvider.custom">
        <div class="field">
          <span>显示名称</span>
          <el-input v-model="editProvider.displayName" @input="editProvider.label = editProvider.displayName" />
        </div>
      </template>
      <!-- API 地址：自定义提供方可编辑；官方提供方由所选协议决定，只读 -->
      <div class="field">
        <span>API 地址</span>
        <el-input v-if="editProvider.custom" v-model="editProvider.baseUrl" placeholder="https://api.example.com/v1" />
        <el-input v-else :model-value="editProvider.baseUrl" readonly />
      </div>

      <!-- 高级设置：API 协议 -->
      <div class="adv-toggle" @click="advOpen = !advOpen">
        <span>高级设置</span>
        <el-icon><ArrowUp v-if="advOpen" /><ArrowDown v-else /></el-icon>
      </div>
      <div v-if="advOpen" class="adv-body">
        <div class="field">
          <span>API 协议</span>
          <el-select v-model="editProvider.protocol" style="width: 100%" @change="onProtocolChange">
            <el-option v-for="p in protocolOptions" :key="p.value" :value="p.value" :label="p.label" />
          </el-select>
          <div class="field-hint">
            官方提供方只列出它官方支持的协议，切换协议时 API 地址自动换成官方对应地址；自定义提供方按网关实际支持的接口选择：绝大多数 OpenAI 兼容网关选「OpenAI 兼容」，提供方文档写明 Responses 接口（/responses）的选第二项，Claude 系列（/messages）选第三项。
          </div>
        </div>
      </div>

      <!-- 模型列表：由你维护，可手动添加 / 删除，也可从 /models 接口获取；每个模型一张卡片，单独配置参数 -->
      <div class="model-head">
        <span>模型列表</span>
        <div class="model-head-actions">
          <el-button text type="primary" @click="addModel">+ 添加模型</el-button>
          <el-button text type="primary" :loading="fetching" @click="fetch">获取可用模型</el-button>
        </div>
      </div>
      <div class="field-hint">
        「获取可用模型」从提供方的 /models 接口拉取并补进列表（已有的保留参数，删掉的不会再加回来）；提供方没有该接口时直接「添加模型」手填。每个模型可单独设置上下文窗口、最大输出、输入类型与推理等级。
      </div>
      <div v-if="!entries.length" class="model-chip empty">
        还没有模型：点右上角「获取可用模型」自动拉取，或「添加模型」手动填写
      </div>
      <div class="model-cards">
        <div v-for="m in entries" :key="m.key" class="model-card" :class="{ active: isCurrent(m) }">
          <div class="model-card-head">
            <el-input
              v-model="m.setting.model"
              class="model-id"
              placeholder="模型 ID，如 deepseek-v4-flash"
              @change="touch(m)" />
            <el-input v-model="m.setting.name" class="model-name" placeholder="显示名称（可留空）" @change="touch(m)" />
            <el-button text class="model-toggle" @click="toggleOpen(m)">
              {{ m.open ? '收起' : '参数配置' }}
              <el-icon><ArrowUp v-if="m.open" /><ArrowDown v-else /></el-icon>
            </el-button>
            <el-button text type="danger" title="从列表删除该模型" @click="removeModel(m)">
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
          <div v-if="m.open" class="model-card-body">
            <div class="model-grid">
              <label class="m-field">
                <span>上下文窗口</span>
                <el-input v-model="m.ctxText" placeholder="必填，如 128K / 200000" @change="touch(m)" />
              </label>
              <label class="m-field">
                <span>最大输出 token 数</span>
                <el-input v-model="m.maxText" placeholder="默认（32768）" @change="touch(m)" />
              </label>
            </div>
            <div class="m-field">
              <span>输入类型</span>
              <div class="m-checks">
                <label class="m-check">
                  <input v-model="m.setting.inputText" type="checkbox" @change="touch(m)" /> 文本
                </label>
                <label class="m-check">
                  <input v-model="m.setting.inputImage" type="checkbox" @change="touch(m)" /> 图片
                </label>
              </div>
            </div>
            <div class="m-field m-reasoning">
              <span>
                推理等级
                <el-tooltip content="开启后，对话输入框可按档位切换推理强度；每个档位对应的 API 参数值按提供方文档填写（如 reasoning_effort 的 low / medium / high，关闭思考填 off 或 none）。" placement="top">
                  <el-icon class="m-help"><QuestionFilled /></el-icon>
                </el-tooltip>
              </span>
              <label class="m-check m-switch">
                <input v-model="m.setting.reasoningEnabled" type="checkbox" @change="touch(m)" />
                <span class="tool-switch" :class="{ on: m.setting.reasoningEnabled }" />
              </label>
            </div>
            <div v-if="m.setting.reasoningEnabled" class="m-levels">
              <div class="m-level-head"><span>档位</span><span>API 参数值</span><span /></div>
              <div v-for="(lv, i) in m.setting.reasoningLevels || []" :key="i" class="m-level-row">
                <el-select v-model="lv.level" placeholder="档位" class="m-level" @change="onLevelChange(m, lv)">
                  <el-option v-for="opt in LEVEL_OPTIONS.filter(x => x === lv.level || !(m.setting.reasoningLevels || []).some(o => o !== lv && o.level === x))" :key="opt" :value="opt" :label="opt" />
                </el-select>
                <el-input v-model="lv.value" placeholder="如 low" class="m-value" @change="touch(m)" />
                <el-button text type="danger" title="删除该档位" @click="m.setting.reasoningLevels.splice(i, 1); touch(m)">
                  <el-icon><Delete /></el-icon>
                </el-button>
              </div>
              <el-button v-if="unusedLevels(m).length" text type="primary" size="small" @click="addLevel(m)">+ 添加档位</el-button>
            </div>
          </div>
        </div>
      </div>

    </div>

    <template #footer>
      <el-button @click="$emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" @click="save">保存</el-button>
    </template>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from '@/sdk';
import {
  fetchModels,
  type AiModelConfig,
  type AiModelSetting,
  type AiProvider,
  type AiReasoningLevel,
  type AiToolInfo,
} from '@/api/ai-chat';

const props = defineProps<{ modelValue: boolean; config: AiModelConfig | null; tools: AiToolInfo[] }>();
const emit = defineEmits<{ (e: 'update:modelValue', v: boolean): void; (e: 'save', cfg: AiModelConfig): void }>();

const PROTOCOLS = [
  { value: 'openai-completions', label: 'OpenAI 兼容（Chat Completions）' },
  { value: 'openai-responses', label: 'OpenAI Responses' },
  { value: 'anthropic', label: 'Anthropic Messages' },
];
/** 当前提供方可选的协议：官方提供方只列官方支持的；自定义提供方三种都可以 */
const protocolOptions = computed(() => {
  const endpoints = editProvider.value?.endpoints;
  if (!endpoints || !Object.keys(endpoints).length) return PROTOCOLS;
  return PROTOCOLS.filter((p) => p.value in endpoints);
});
/** 切换协议：官方提供方的 API 地址跟着换成官方对应地址 */
function onProtocolChange(protocol: string) {
  const p = editProvider.value;
  if (!p) return;
  const url = p.endpoints?.[protocol];
  if (url) p.baseUrl = url;
}
/** 推理档位的固定取值（是否推理由开关控制，档位里没有 off） */
const LEVEL_OPTIONS = ['low', 'medium', 'high', 'xhigh', 'max'];
/** 档位的默认 API 参数值：与档位同名 */
function defaultLevelValue(level: string) {
  return (level || '').trim().toLowerCase();
}
/** 还没用的档位（全部用完后就不再显示“添加档位”） */
function unusedLevels(m: ModelEntry): string[] {
  const used = new Set((m.setting.reasoningLevels || []).map(x => x.level));
  return LEVEL_OPTIONS.filter(x => !used.has(x));
}

/** 正在编辑的提供方的模型卡片（与 provider.modelSettings 解耦的草稿，保存时写回） */
interface ModelEntry {
  key: string;
  setting: AiModelSetting;
  open: boolean;
  dirty: boolean;
  ctxText: string;
  maxText: string;
}

const draft = ref<AiModelConfig>(JSON.parse(JSON.stringify(props.config || {})));
const editProvider = ref<AiProvider | null>(null);
const fetching = ref(false);
const advOpen = ref(false);
const entries = ref<ModelEntry[]>([]);
let entrySeq = 0;
/** 各提供方的模型卡片草稿：providerKey → entries（切回列表再进来不丢） */
const entryDrafts = reactive<Record<string, ModelEntry[]>>({});

watch(
  () => props.modelValue,
  v => {
    if (v) {
      draft.value = JSON.parse(JSON.stringify(props.config || {}));
      if (!draft.value.disabledTools) draft.value.disabledTools = [];
      if (!draft.value.providers) draft.value.providers = [];
      draft.value.providers.forEach(p => {
        if (!p.models) p.models = [];
        if (!p.modelSettings) p.modelSettings = [];
        if (!p.hiddenModels) p.hiddenModels = [];
      });
      editProvider.value = null;
      for (const k of Object.keys(entryDrafts)) delete entryDrafts[k];
    }
  }
);

const providersWithModels = computed(() => (draft.value.providers || []).filter(p => (p.models || []).length));
const toolGroups = computed(() => {
  const map: Record<string, AiToolInfo[]> = {};
  const order: string[] = [];
  for (const t of props.tools) {
    const cat = t.category?.trim() || '其他';
    if (!map[cat]) {
      map[cat] = [];
      order.push(cat);
    }
    map[cat].push(t);
  }
  return order.map(category => ({ category, tools: map[category] }));
});

function modelLabel(p: AiProvider, id: string) {
  const s = (p.modelSettings || []).find(x => x.model === id);
  // 有显示名只显示显示名，不再附加 (模型ID)
  return s?.name || id;
}

// ---------------------------------------------------------------- token 数字的 "300K / 1M" 写法
function parseTokens(text: string): number | null {
  if (!text || !text.trim()) return null;
  const m = /^\s*(\d+(?:\.\d+)?)\s*([kKmM]?)\s*$/.exec(text);
  if (!m) return null;
  const n = parseFloat(m[1]);
  const unit = m[2].toLowerCase();
  return Math.round(unit === 'k' ? n * 1000 : unit === 'm' ? n * 1000 * 1000 : n);
}
function formatTokens(n?: number | null): string {
  if (!n || n <= 0) return '';
  if (n >= 1000 * 1000 && n % (1000 * 1000) === 0) return `${n / (1000 * 1000)}M`;
  if (n % 1000 === 0) return `${n / 1000}K`;
  return String(n);
}

// ---------------------------------------------------------------- 模型卡片草稿
function defaultLevels(): AiReasoningLevel[] {
  return [
    { level: 'low', value: 'low' },
    { level: 'medium', value: 'medium' },
    { level: 'high', value: 'high' },
  ];
}
function newSetting(model: string, from?: AiModelSetting): AiModelSetting {
  return {
    model,
    name: from?.name ?? '',
    contextWindow: from?.contextWindow ?? null,
    maxOutputTokens: from?.maxOutputTokens ?? 32768,
    inputText: from?.inputText !== false,
    inputImage: from?.inputImage !== false,
    reasoningEnabled: !!from?.reasoningEnabled,
    reasoningLevels: from?.reasoningLevels ? JSON.parse(JSON.stringify(from.reasoningLevels)) : defaultLevels(),
  };
}
function toEntry(setting: AiModelSetting, open: boolean, dirty: boolean): ModelEntry {
  return {
    key: `e${++entrySeq}`,
    setting: reactive(setting),
    open,
    dirty,
    ctxText: formatTokens(setting.contextWindow),
    maxText: formatTokens(setting.maxOutputTokens),
  };
}
function buildEntries(p: AiProvider): ModelEntry[] {
  const saved = entryDrafts[p.key];
  if (saved) return saved;
  const out: ModelEntry[] = [];
  const settings = p.modelSettings || [];
  // 模型列表以 modelSettings 为准；旧配置只有 models 时按 ID 补成默认卡片
  const ids: string[] = settings.map(s => s.model).filter(Boolean);
  for (const id of p.models || []) {
    if (id && !ids.includes(id)) ids.push(id);
  }
  for (const id of ids) {
    const s = settings.find(x => x.model === id);
    out.push(toEntry(newSetting(id, s), false, false));
  }
  return out;
}
function isCurrent(m: ModelEntry) {
  return !!editProvider.value && editProvider.value.key === draft.value.currentProvider && m.setting.model === draft.value.currentModel;
}
function touch(m: ModelEntry) {
  m.dirty = true;
}
function toggleOpen(m: ModelEntry) {
  m.open = !m.open;
  if (m.open) m.dirty = true;
}
function addLevel(m: ModelEntry) {
  if (!m.setting.reasoningLevels) m.setting.reasoningLevels = [];
  // 按固定顺序补下一个没用过的档位，并同步填好默认参数值；都用完了就不再添加
  const level = unusedLevels(m)[0];
  if (!level) return;
  m.setting.reasoningLevels.push({ level, value: defaultLevelValue(level) });
  touch(m);
}
/** 选好档位后自动填充右侧 API 参数值；用户已手改过的值不覆盖 */
function onLevelChange(m: ModelEntry, lv: AiReasoningLevel) {
  const v = (lv.value || '').trim();
  const isDefault = !v || LEVEL_OPTIONS.includes(v) || v === lv.level.toLowerCase();
  if (isDefault) lv.value = defaultLevelValue(lv.level);
  touch(m);
}
function addModel() {
  const m = toEntry(newSetting('', undefined), true, true);
  entries.value.push(m);
}
function removeModel(m: ModelEntry) {
  const p = editProvider.value;
  const id = m.setting.model?.trim();
  // 记住删掉的模型：再次「获取可用模型」时不再加回来
  if (p && id) {
    p.hiddenModels = p.hiddenModels || [];
    if (!p.hiddenModels.includes(id)) p.hiddenModels.push(id);
  }
  entries.value = entries.value.filter(x => x !== m);
  if (draft.value.currentModel === m.setting.model) {
    draft.value.currentModel = '';
  }
}

/** 把卡片草稿写回提供方：模型列表 = 卡片；手动重新添加的模型从已删除列表里移除 */
function applyEntries(p: AiProvider) {
  const list = entries.value;
  const settings: AiModelSetting[] = [];
  for (const e of list) {
    const s = e.setting;
    s.model = (s.model || '').trim();
    if (!s.model) continue;
    if (settings.some(x => x.model === s.model)) continue;
    if (p.hiddenModels) p.hiddenModels = p.hiddenModels.filter(h => h !== s.model);
    const ctx = parseTokens(e.ctxText);
    const max = parseTokens(e.maxText);
    s.contextWindow = ctx && ctx > 0 ? ctx : null;
    s.maxOutputTokens = max && max > 0 ? max : null;
    s.inputText = s.inputText !== false;
    s.inputImage = s.inputImage !== false;
    s.reasoningLevels = (s.reasoningLevels || []).filter(l => l.level?.trim()).map(l => ({ level: l.level.trim(), value: (l.value || '').trim() }));
    s.reasoningEnabled = !!s.reasoningEnabled && s.reasoningLevels.length > 0;
    settings.push(s);
  }
  p.modelSettings = settings;
  p.models = settings.map(s => s.model);
  entryDrafts[p.key] = list;
}

// ---------------------------------------------------------------- 主列表
function onModelChange(model: string) {
  for (const p of draft.value.providers || []) {
    if ((p.models || []).includes(model)) {
      draft.value.currentProvider = p.key;
      break;
    }
  }
}
function toggleTool(name: string, e: Event) {
  const checked = (e.target as HTMLInputElement).checked;
  const list = draft.value.disabledTools || [];
  if (checked) draft.value.disabledTools = list.filter(x => x !== name);
  else if (!list.includes(name)) draft.value.disabledTools = [...list, name];
}
function edit(p: AiProvider) {
  if (editProvider.value && editProvider.value !== p) applyEntries(editProvider.value);
  editProvider.value = p;
  advOpen.value = !!p.protocol && p.protocol !== 'openai-completions';
  entries.value = buildEntries(p);
}
async function fetch() {
  const p = editProvider.value;
  if (!p) return;
  fetching.value = true;
  try {
    const list = await fetchModels(p.key, p.apiKey || '', p.custom ? p.baseUrl : '');
    p.configured = !!p.apiKey || (!!p.custom && !!p.baseUrl);
    // 拉到的模型补进卡片：已有的保留参数，用户删过的（hiddenModels）不再加回来
    const hidden = p.hiddenModels || [];
    let added = 0;
    for (const id of list || []) {
      if (hidden.includes(id) || entries.value.some(e => e.setting.model === id)) continue;
      entries.value.push(toEntry(newSetting(id, undefined), false, true));
      added++;
    }
    p.models = entries.value.map(e => e.setting.model).filter(Boolean);
    // 还没选当前模型时，默认选这个提供方的第一个
    if (p.models.length && (!draft.value.currentModel || !(draft.value.providers || []).some(x => x.key === draft.value.currentProvider && (x.models || []).includes(draft.value.currentModel)))) {
      draft.value.currentProvider = p.key;
      draft.value.currentModel = p.models[0];
    }
    ElMessage.success(`已获取 ${list?.length || 0} 个模型${added && added < (list?.length || 0) ? `，新增 ${added} 个` : ''}`);
  } catch (e: any) {
    ElMessage.error(e?.message || '获取失败');
  } finally {
    fetching.value = false;
  }
}
function addProvider() {
  const key = 'custom_' + Date.now().toString(36);
  const p: AiProvider = {
    key,
    label: '自定义提供方',
    custom: true,
    baseUrl: '',
    apiKey: '',
    protocol: 'openai-completions',
    displayName: '自定义提供方',
    models: [],
    modelSettings: [],
    hiddenModels: [],
    configured: false,
  };
  draft.value.providers = draft.value.providers || [];
  draft.value.providers.push(p);
  edit(p);
}
async function removeProvider(key: string) {
  try {
    await ElMessageBox.confirm('确定删除该提供方？', '提示', { type: 'warning' });
  } catch {
    return;
  }
  if (editProvider.value?.key === key) editProvider.value = null;
  delete entryDrafts[key];
  draft.value.providers = (draft.value.providers || []).filter(p => p.key !== key);
  if (draft.value.currentProvider === key) {
    draft.value.currentProvider = '';
    draft.value.currentModel = '';
  }
}
function save() {
  if (editProvider.value) {
    // 校验：模型 ID 必填、档位必须有参数值
    for (const e of entries.value) {
      if (!e.setting.model?.trim()) {
        ElMessage.warning('请填写模型 ID');
        return;
      }
      const bad = (e.setting.reasoningLevels || []).find(l => l.level?.trim() && !(l.value || '').trim());
      if (bad) {
        ElMessage.warning(`模型 ${e.setting.model} 的推理档位「${bad.level}」缺少 API 参数值`);
        return;
      }
      if (e.ctxText.trim() && parseTokens(e.ctxText) === null) {
        ElMessage.warning(`模型 ${e.setting.model} 的上下文窗口格式不正确（如 128000 或 128K）`);
        return;
      }
      if (e.maxText.trim() && parseTokens(e.maxText) === null) {
        ElMessage.warning(`模型 ${e.setting.model} 的最大输出 token 格式不正确`);
        return;
      }
    }
    applyEntries(editProvider.value);
  }
  // 其它提供方的草稿也写回
  for (const p of draft.value.providers || []) {
    if (entryDrafts[p.key] && p !== editProvider.value) {
      const backup = entries.value;
      entries.value = entryDrafts[p.key];
      applyEntries(p);
      entries.value = backup;
    }
    p.configured = !!(p.apiKey || (p.custom && p.baseUrl && (p.models || []).length));
  }
  // 当前模型不在列表里时清空，避免选到不存在的模型
  const cur = (draft.value.providers || []).find(p => p.key === draft.value.currentProvider);
  if (cur && !(cur.models || []).includes(draft.value.currentModel)) {
    draft.value.currentModel = '';
  }
  emit('save', JSON.parse(JSON.stringify(draft.value)));
  emit('update:modelValue', false);
}
function onClosed() {
  editProvider.value = null;
}
</script>

<style scoped lang="scss">
.settings-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.section-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-placeholder);
  letter-spacing: 0.05em;
  margin-top: 6px;
}
.provider-list {
  display: flex;
  flex-direction: column;
  gap: 9px;
}
.provider-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 15px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  background: var(--el-fill-color-lighter);
}
.provider-card.current {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}
.provider-name-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.provider-name {
  font-size: 14px;
  font-weight: 500;
}
.badge-custom {
  font-size: 10px;
  color: var(--el-text-color-secondary);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 4px;
  padding: 0 5px;
  line-height: 15px;
}
.badge-active {
  font-size: 10px;
  color: var(--el-color-primary);
  border: 1px solid var(--el-color-primary-light-5);
  border-radius: 4px;
  padding: 0 5px;
  line-height: 15px;
}
.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: none;
}
.dot-red {
  background: var(--el-color-danger);
}
.dot-green {
  background: var(--el-color-success);
}
.provider-models {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  margin-left: 2px;
  white-space: nowrap;
}
.provider-actions {
  display: flex;
  gap: 6px;
  flex: none;
}
.add-provider {
  width: 100%;
}
.field-hint {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  line-height: 1.6;
}
.tool-group {
  margin-bottom: 8px;
}
.tool-group-title {
  font-size: 11.5px;
  font-weight: 600;
  color: var(--el-text-color-placeholder);
  margin: 2px 0 5px;
  letter-spacing: 0.04em;
}
.tool-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.tool-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 9px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
  cursor: pointer;
}
.tool-item:hover {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-bg-color);
}
.tool-item input {
  display: none;
}
.tool-switch {
  position: relative;
  width: 34px;
  height: 20px;
  flex: none;
  margin-top: 2px;
  border-radius: 20px;
  background: var(--el-border-color);
  transition: background 0.18s;
  cursor: pointer;
}
.tool-switch::after {
  content: '';
  position: absolute;
  width: 14px;
  height: 14px;
  left: 3px;
  top: 3px;
  background: #fff;
  border-radius: 50%;
  transition: transform 0.18s;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.25);
}
.tool-switch.on {
  background: linear-gradient(135deg, #3d7bff, #8b5cf6);
}
.tool-switch.on::after {
  transform: translateX(14px);
}
.tool-item-body {
  min-width: 0;
}
.tool-item-name {
  font-size: 13px;
  font-weight: 500;
}
.tool-item-desc {
  font-size: 11.5px;
  color: var(--el-text-color-placeholder);
  line-height: 1.55;
  margin-top: 1px;
}
.edit-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.edit-title {
  font-size: 15px;
  font-weight: 600;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  font-size: 12.5px;
  color: var(--el-text-color-regular);
}
.adv-toggle {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 9px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
  font-size: 12.5px;
  font-weight: 600;
  color: var(--el-text-color-regular);
  cursor: pointer;
  user-select: none;
}
.adv-toggle:hover {
  border-color: var(--el-color-primary-light-5);
}
.adv-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-top: none;
  border-radius: 0 0 10px 10px;
  background: var(--el-fill-color-lighter);
}
.model-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}
.model-head-actions {
  display: flex;
  align-items: center;
  gap: 2px;
}
.model-chip.empty {
  display: inline-flex;
  align-items: center;
  padding: 6px 10px;
  border-radius: 10px;
  border: 1px dashed var(--el-border-color);
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}
.model-cards {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.model-card {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  background: var(--el-fill-color-lighter);
  overflow: hidden;
  transition: border-color 0.18s;
}
.model-card.active {
  border-color: var(--el-color-primary-light-5);
}
.model-card-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
}
.model-id {
  flex: 1 1 40%;
  min-width: 0;
}
.model-id :deep(.el-input__inner) {
  font-family: ui-monospace, Consolas, monospace;
  font-weight: 600;
}
.model-name {
  flex: 1 1 35%;
  min-width: 0;
}
.model-toggle {
  flex: none;
  font-size: 12px;
}
.model-card-body {
  padding: 4px 12px 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  border-top: 1px solid var(--el-border-color-lighter);
  background: var(--el-bg-color);
}
.model-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}
.m-field {
  display: flex;
  flex-direction: column;
  gap: 5px;
  font-size: 12px;
  color: var(--el-text-color-regular);
}
.m-checks {
  display: flex;
  gap: 14px;
}
.m-check {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  cursor: pointer;
  user-select: none;
}
.m-check input {
  width: 15px;
  height: 15px;
  accent-color: var(--el-color-primary);
  cursor: pointer;
}
.m-check.m-switch input {
  display: none;
}
.m-reasoning {
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
  padding-top: 2px;
}
.m-reasoning > span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
}
.m-help {
  color: var(--el-text-color-placeholder);
  cursor: help;
}
.m-levels {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px;
  border-radius: 10px;
  background: var(--el-fill-color-lighter);
}
.m-level-head,
.m-level-row {
  display: grid;
  grid-template-columns: 1fr 1fr 28px;
  gap: 8px;
  align-items: center;
}
.m-level-head {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
}
</style>

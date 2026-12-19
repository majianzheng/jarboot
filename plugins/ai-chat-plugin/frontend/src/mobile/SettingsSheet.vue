<template>
  <Popup class="aset-pop" :show="show" :lazy-render="false" :duration="0.2" position="bottom" round :style="{ maxHeight: '92vh', height: '92vh' }" safe-area-inset-bottom @update:show="v => emit('update:show', v)">
    <div class="aset">
      <div class="aset__head">
        <button v-if="editProvider" class="aset__back" type="button" aria-label="返回" @click="backToList">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 18l-6-6 6-6" /></svg>
        </button>
        <b class="aset__title">{{ editProvider ? editProvider.label : 'AI 设置' }}</b>
        <span v-if="editProvider && editProvider.custom" class="badge-custom">自定义</span>
        <button class="aset__close" type="button" aria-label="关闭" @click="emit('update:show', false)">×</button>
      </div>

      <div v-if="!draft" class="aset__empty">配置加载中…</div>

      <!-- ================================================= 主列表 ================================================= -->
      <div v-else-if="!editProvider" class="aset__body">
        <!-- 当前模型 -->
        <div class="sec-title">当前模型</div>
        <template v-for="p in providersWithModels" :key="p.key">
          <div class="mm-group">{{ p.displayName || p.label }}</div>
          <button
            v-for="id in p.models"
            :key="id"
            class="mm-item"
            :class="{ active: p.key === draft.currentProvider && id === draft.currentModel }"
            type="button"
            @click="draft.currentProvider = p.key; draft.currentModel = id">
            <span class="mm-item__main">
              <span class="mm-item__name">{{ modelLabel(p, id) }}</span>
              <small v-if="modelLabel(p, id) !== id">{{ id }}</small>
            </span>
            <svg v-if="p.key === draft.currentProvider && id === draft.currentModel" class="mm-item__check" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12l5 5L20 7" /></svg>
          </button>
        </template>
        <div v-if="!providersWithModels.length" class="aset__hint">还没有可用的模型：先在下方「服务商」里填写 API 密钥并「获取模型」。</div>

        <!-- 推理等级 -->
        <div class="sec-title">推理等级</div>
        <template v-if="draftReasoningLevels.length">
          <div class="aset__hint aset__hint--tight">切换后下一次回答生效</div>
          <button
            v-for="lv in draftReasoningLevels"
            :key="lv.level"
            class="mm-item"
            :class="{ active: lv.level === draft.currentReasoningLevel }"
            type="button"
            @click="draft.currentReasoningLevel = lv.level">
            <span class="mm-item__main">
              <span class="mm-item__name">{{ levelLabel(lv.level) }}</span>
              <small v-if="lv.value && lv.value !== lv.level">API 参数：{{ lv.value }}</small>
            </span>
            <svg v-if="lv.level === draft.currentReasoningLevel" class="mm-item__check" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12l5 5L20 7" /></svg>
          </button>
        </template>
        <div v-else class="aset__hint">当前模型未启用推理等级。可在「服务商 → 编辑 → 模型 → 推理等级」里开启并配置档位。</div>

        <!-- 服务商 -->
        <div class="sec-title">服务商</div>
        <div class="prov-list">
          <div v-for="p in draft.providers" :key="p.key" class="prov" :class="{ current: p.key === draft.currentProvider }">
            <button class="prov__main" type="button" @click="edit(p)">
              <span class="dot" :class="p.configured ? 'dot-green' : 'dot-red'" />
              <span class="prov__text">
                <span class="prov__name">
                  {{ p.label }}
                  <span v-if="p.custom" class="badge-custom">自定义</span>
                  <span v-if="p.key === draft.currentProvider" class="badge-active">使用中</span>
                </span>
                <small>{{ p.models?.length ? p.models.length + ' 个模型' : p.custom ? '未添加模型' : '未获取模型' }}</small>
              </span>
            </button>
            <button class="prov__btn" type="button" @click="edit(p)">编辑</button>
            <button v-if="p.custom" class="prov__btn prov__btn--danger" type="button" @click="removeProvider(p.key)">删除</button>
          </div>
        </div>
        <button class="add-btn" type="button" @click="addProvider">+ 添加自定义服务商</button>

        <!-- 工具列表（与 PC 版一致：逐个开关模型可调用的工具） -->
        <div class="sec-title">工具列表</div>
        <div class="aset__hint aset__hint--tight">逐个开关模型可调用的工具；关闭后该工具不会暴露给模型。</div>
        <div v-for="g in toolGroups" :key="g.category" class="tgroup">
          <div class="tgroup__title">{{ g.category }}</div>
          <label v-for="tool in g.tools" :key="tool.name" class="tool">
            <input type="checkbox" :checked="!draft.disabledTools.includes(tool.name)" @change="toggleTool(tool.name, $event)" />
            <span class="switch" :class="{ on: !draft.disabledTools.includes(tool.name) }"><i /></span>
            <span class="tool__body">
              <span class="tool__name">{{ tool.label || tool.name }}</span>
              <small class="tool__desc">{{ tool.description }}</small>
            </span>
          </label>
        </div>
        <div v-if="toolsLoading" class="aset__hint">工具列表加载中…</div>
        <div v-else-if="!toolGroups.length" class="aset__hint">暂无可用工具</div>

        <!-- 脚本设置（与 PC 版一致） -->
        <div class="sec-title">脚本设置</div>
        <div class="fcard">
          <label class="frow">
            <span class="frow__label">执行 Shell</span>
            <span class="frow__ctl">
              <select v-model="draft.scriptShell" class="sf-input sf-select">
                <option value="auto">自动（Windows 用 PowerShell，其它用 bash）</option>
                <option value="powershell">PowerShell</option>
                <option value="gitbash">Git Bash</option>
                <option value="wsl">WSL</option>
                <option value="bash">Bash</option>
              </select>
            </span>
          </label>
        </div>
      </div>

      <!-- ================================================= 服务商编辑 ================================================= -->
      <div v-else class="aset__body">
        <div class="fcard">
          <label class="frow">
            <span class="frow__label">API 密钥</span>
            <span class="frow__ctl frow__ctl--pw">
              <input v-model="editProvider.apiKey" class="sf-input" :type="showKey ? 'text' : 'password'" autocapitalize="off" autocomplete="off" spellcheck="false" :placeholder="editProvider.configured ? '已配置，输入新值可替换' : '输入 API 密钥'" />
              <button class="pw-eye" type="button" :aria-label="showKey ? '隐藏密钥' : '显示密钥'" @click="showKey = !showKey">{{ showKey ? '隐藏' : '显示' }}</button>
            </span>
          </label>
          <template v-if="editProvider.custom">
            <label class="frow">
              <span class="frow__label">显示名称</span>
              <span class="frow__ctl"><input v-model="editProvider.displayName" class="sf-input" placeholder="如 我的网关" @input="editProvider.label = editProvider.displayName" /></span>
            </label>
          </template>
          <!-- API 地址：自定义提供方可编辑；官方提供方由所选协议决定，只读 -->
          <label class="frow">
            <span class="frow__label">API 地址</span>
            <span class="frow__ctl">
              <input v-if="editProvider.custom" v-model="editProvider.baseUrl" class="sf-input" inputmode="url" autocapitalize="off" autocomplete="off" spellcheck="false" placeholder="https://api.example.com/v1" />
              <input v-else :value="editProvider.baseUrl" class="sf-input" readonly />
            </span>
          </label>
        </div>

        <!-- 高级设置：API 协议 -->
        <button class="adv-toggle" type="button" @click="advOpen = !advOpen">
          <span>高级设置</span>
          <svg :class="{ open: advOpen }" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 6l6 6-6 6" /></svg>
        </button>
        <div v-if="advOpen" class="fcard">
          <label class="frow">
            <span class="frow__label">API 协议</span>
            <span class="frow__ctl">
              <select v-model="editProvider.protocol" class="sf-input sf-select" @change="onProtocolChange">
                <option v-for="p in protocolOptions" :key="p.value" :value="p.value">{{ p.label }}</option>
              </select>
            </span>
          </label>
          <p class="fhint">官方提供方只列出它官方支持的协议，切换协议时 API 地址自动换成官方对应地址；自定义提供方按网关实际支持的接口选择。</p>
        </div>

        <!-- 模型列表 -->
        <div class="mhead">
          <span class="sec-title sec-title--inline">模型列表</span>
          <span class="mhead__acts">
            <button class="link-btn" type="button" @click="addModel">+ 添加模型</button>
            <button class="link-btn" type="button" :disabled="fetching" @click="fetch">{{ fetching ? '获取中…' : '获取模型' }}</button>
          </span>
        </div>
        <p class="fhint">「获取模型」从提供方的 /models 接口拉取并补进列表（已有的保留参数，删掉的不会再加回来）；提供方没有该接口时直接「添加模型」手填。每个模型可单独设置显示名、上下文窗口、最大输出、输入类型与推理等级。</p>

        <div v-if="!entries.length" class="aset__hint">还没有模型：点右上角「获取模型」自动拉取，或「添加模型」手动填写</div>
        <div v-for="m in entries" :key="m.key" class="mcard" :class="{ active: isCurrent(m) }">
          <div class="mcard__row">
            <input v-model="m.setting.model" class="sf-input mc-id" placeholder="模型 ID，如 deepseek-v4-flash" autocapitalize="off" autocomplete="off" spellcheck="false" @change="touch(m)" />
            <button class="mc-toggle" type="button" @click="toggleOpen(m)">{{ m.open ? '收起' : '参数配置' }}</button>
            <button class="mc-del" type="button" aria-label="删除该模型" @click="removeModel(m)">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M3 6h18M8 6V4h8v2M19 6l-1 14H6L5 6M10 11v6M14 11v6" /></svg>
            </button>
          </div>
          <label class="mcard__row mcard__row--sub">
            <span class="mc-label">显示名称</span>
            <input v-model="m.setting.name" class="sf-input" placeholder="显示名称（可留空）" @change="touch(m)" />
          </label>

          <div v-if="m.open" class="mcard__body">
            <label class="frow">
              <span class="frow__label">上下文窗口</span>
              <span class="frow__ctl"><input v-model="m.ctxText" class="sf-input" inputmode="text" placeholder="必填，如 128K / 200000" @change="touch(m)" /></span>
            </label>
            <label class="frow">
              <span class="frow__label">最大输出 token 数</span>
              <span class="frow__ctl"><input v-model="m.maxText" class="sf-input" inputmode="text" placeholder="默认（32768）" @change="touch(m)" /></span>
            </label>

            <div class="frow">
              <span class="frow__label">输入类型</span>
              <span class="frow__ctl frow__ctl--checks">
                <label class="mcheck">
                  <input v-model="m.setting.inputText" type="checkbox" @change="touch(m)" />
                  <span class="switch" :class="{ on: m.setting.inputText !== false }"><i /></span>
                  文本
                </label>
                <label class="mcheck">
                  <input v-model="m.setting.inputImage" type="checkbox" @change="touch(m)" />
                  <span class="switch" :class="{ on: m.setting.inputImage !== false }"><i /></span>
                  图片
                </label>
              </span>
            </div>

            <div class="frow">
              <span class="frow__label">推理等级</span>
              <button class="switch" :class="{ on: m.setting.reasoningEnabled }" type="button" role="switch" :aria-checked="!!m.setting.reasoningEnabled" @click="m.setting.reasoningEnabled = !m.setting.reasoningEnabled; touch(m)"><i /></button>
            </div>
            <div v-if="m.setting.reasoningEnabled" class="levels">
              <div class="levels__head"><span>档位</span><span>API 参数值</span><span /></div>
              <div v-for="(lv, i) in m.setting.reasoningLevels || []" :key="i" class="level">
                <select class="sf-input sf-select lv-level" :value="lv.level" @change="onLevelChange(m, lv, ($event.target as HTMLSelectElement).value)">
                  <option v-for="opt in levelChoices(m, lv)" :key="opt" :value="opt">{{ levelLabel(opt) }}</option>
                </select>
                <input v-model="lv.value" class="sf-input" placeholder="如 low" autocapitalize="off" autocomplete="off" spellcheck="false" @change="touch(m)" />
                <button class="mc-del" type="button" aria-label="删除该档位" @click="removeLevel(m, i)">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M3 6h18M8 6V4h8v2M19 6l-1 14H6L5 6M10 11v6M14 11v6" /></svg>
                </button>
              </div>
              <div class="chips">
                <button v-for="opt in unusedLevels(m)" :key="opt" class="chip" type="button" @click="addLevel(m, opt)">+ {{ opt }}</button>
              </div>
              <button v-if="unusedLevels(m).length" class="link-btn" type="button" @click="addLevel(m)">+ 添加档位</button>
              <p class="fhint">档位固定为 low / medium / high / xhigh / max，按需增删；每个档位对应的 API 参数值按提供方文档填写（如 reasoning_effort 的 low / medium / high）。不想思考时关闭上方开关即可。</p>
            </div>
          </div>
        </div>
      </div>

      <div v-if="draft" class="aset__foot">
        <button class="foot-btn" type="button" @click="emit('update:show', false)">取消</button>
        <button class="foot-btn foot-btn--primary" type="button" :disabled="saving" @click="save">{{ saving ? '保存中…' : '保存' }}</button>
      </div>
    </div>
  </Popup>
</template>

<script setup lang="ts">
/**
 * 移动端 AI 设置：与 PC 版 chat-settings.vue 同一套字段、同一个 /config 接口，只是换成底部弹层的移动端样式。
 * 内容：当前模型 / 推理等级 / 服务商（添加、编辑、删除、API 密钥、API 地址、API 协议）/ 模型列表（获取模型、添加、删除、显示名、上下文窗口、最大输出、输入类型、推理档位）/ 工具列表 / 脚本设置。
 */
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import { Popup, showConfirmDialog, showToast } from 'vant';
import { fetchModels, listTools, saveConfig, type AiModelConfig, type AiModelSetting, type AiProvider, type AiReasoningLevel, type AiToolInfo } from './api';

const props = defineProps<{ show: boolean; config: AiModelConfig | null }>();
const emit = defineEmits<{ (e: 'update:show', v: boolean): void; (e: 'saved', cfg: AiModelConfig): void }>();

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
function onProtocolChange() {
  const p = editProvider.value;
  if (!p) return;
  const url = p.endpoints?.[p.protocol as string];
  if (url) p.baseUrl = url;
}
/** 推理档位固定为这 5 档（有序）；开/关由「推理等级」开关控制，不再是档位 */
const LEVEL_OPTIONS = ['low', 'medium', 'high', 'xhigh', 'max'];
/** 新增模型时最大输出 token 的默认值（与后端默认一致） */
const DEFAULT_MAX_OUTPUT_TOKENS = 32768;

/** 档位的默认 API 参数值：与档位同名 */
function defaultLevelValue(level: string) {
  const l = (level || '').trim();
  return LEVEL_OPTIONS.includes(l) ? l : l.toLowerCase();
}

/** 正在编辑的服务商的模型卡片（与 provider.modelSettings 解耦的草稿，保存时写回） */
interface ModelEntry {
  key: string;
  setting: AiModelSetting;
  open: boolean;
  dirty: boolean;
  ctxText: string;
  maxText: string;
}

const draft = ref<AiModelConfig | null>(null);
const tools = ref<AiToolInfo[]>([]);
const toolsLoading = ref(false);
const editProvider = ref<AiProvider | null>(null);
const fetching = ref(false);
const saving = ref(false);
const advOpen = ref(false);
const showKey = ref(false);
const entries = ref<ModelEntry[]>([]);
let entrySeq = 0;
/** 各服务商的模型卡片草稿：providerKey → entries（切回列表再进来不丢） */
const entryDrafts = reactive<Record<string, ModelEntry[]>>({});

/** 从当前配置复制一份草稿（弹层里所有编辑都落在草稿上，保存才生效） */
function buildDraft() {
  draft.value = JSON.parse(JSON.stringify(props.config || {}));
  if (!draft.value.providers) draft.value.providers = [];
  if (!draft.value.disabledTools) draft.value.disabledTools = [];
  draft.value.providers.forEach(p => {
    if (!p.models) p.models = [];
    if (!p.modelSettings) p.modelSettings = [];
    if (!p.hiddenModels) p.hiddenModels = [];
  });
}

// 配置一到就先建草稿：弹层是常驻挂载的（lazy-render=false），这样正文在页面加载时就已经渲染好，
// 点开「AI 设置」只是切换显示，不用在点击后才现挂载整张表单（手机上首开能省掉一大段卡顿）
/**
 * 布局预热：弹层第一次显示时浏览器要为整张表单做一次性的样式/字体/布局初始化（中端手机上约 100ms+，
 * 4x 节流量测约 400ms），会把第一次点「AI 设置」卡住。这里在页面加载后的空闲时间先把这一步做掉
 * （visibility:hidden 显示一帧、强制布局、再藏回去），之后点开只剩切换显示。
 */
function warmLayout() {
  // Vant Popup 的根是 Fragment（遮罩 + 弹层），模板 ref 的 $el 只是锚点，按弹层自身的 class 找元素
  const el = document.querySelector<HTMLElement>('.aset-pop');
  if (!(el instanceof HTMLElement) || el.style.display !== 'none') return;
  el.style.visibility = 'hidden';
  el.style.transition = 'none';
  el.style.display = 'block';
  el.getBoundingClientRect();
  el.style.display = 'none';
  el.style.visibility = '';
  el.style.transition = '';
}
// 首帧画完后立刻做（双 rAF）：requestIdleCallback 在后台/节流下可能很久才触发，用户一点就撞上冷启动
const whenIdle = (fn: () => void) => requestAnimationFrame(() => requestAnimationFrame(fn));

watch(
  () => props.config,
  cfg => {
    if (!cfg) return;
    buildDraft();
    // 草稿渲染出来后预热一次布局（只做一次）
    nextTick(() => whenIdle(warmLayout));
  },
  { immediate: true },
);

watch(
  () => props.show,
  v => {
    if (v) {
      buildDraft();
      editProvider.value = null;
      for (const k of Object.keys(entryDrafts)) delete entryDrafts[k];
      loadTools();
    }
  },
);
onMounted(() => loadTools());

const providersWithModels = computed(() => (draft.value?.providers || []).filter(p => (p.models || []).length));

/** 工具列表按分类分组（与 PC 版一致） */
const toolGroups = computed(() => {
  const map: Record<string, AiToolInfo[]> = {};
  const order: string[] = [];
  for (const t of tools.value) {
    const cat = t.category?.trim() || '其他';
    if (!map[cat]) {
      map[cat] = [];
      order.push(cat);
    }
    map[cat].push(t);
  }
  return order.map(category => ({ category, tools: map[category] }));
});
let toolsLoaded = false;
async function loadTools() {
  if (toolsLoaded) return;
  toolsLoading.value = true;
  try {
    tools.value = (await listTools()) || [];
    toolsLoaded = true;
  } catch {
    /* 请求层已提示 */
  } finally {
    toolsLoading.value = false;
  }
}
function toggleTool(name: string, ev: Event) {
  if (!draft.value) return;
  const checked = !!(ev.target as HTMLInputElement | null)?.checked;
  const list = draft.value.disabledTools || [];
  if (checked) draft.value.disabledTools = list.filter(x => x !== name);
  else if (!list.includes(name)) draft.value.disabledTools = [...list, name];
}

/** 当前模型配置的推理等级档位（未启用推理等级时为空） */
const draftReasoningLevels = computed<AiReasoningLevel[]>(() => {
  const cfg = draft.value;
  if (!cfg) return [];
  const p = (cfg.providers || []).find(x => x.key === cfg.currentProvider);
  const s = (p?.modelSettings || []).find(x => x.model === cfg.currentModel);
  return s?.reasoningEnabled ? s.reasoningLevels || [] : [];
});

function modelLabel(p: AiProvider, id: string) {
  const s = (p.modelSettings || []).find(x => x.model === id);
  return s?.name || id;
}
function levelLabel(level: string) {
  if (!level) return '';
  return level.charAt(0).toUpperCase() + level.slice(1);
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
/** 已保存的档位归一化：丢掉已不存在的档位（off / minimal）、按固定顺序排列；全部无效时回退到默认三档 */
function normalizeLevels(levels?: AiReasoningLevel[] | null): AiReasoningLevel[] {
  if (!levels || !levels.length) return defaultLevels();
  const out = levels
    .filter(l => LEVEL_OPTIONS.includes((l?.level || '').trim()))
    .map(l => ({ level: l.level.trim(), value: l.value || '' }));
  if (!out.length) return defaultLevels();
  out.sort((a, b) => LEVEL_OPTIONS.indexOf(a.level) - LEVEL_OPTIONS.indexOf(b.level));
  return out;
}
function newSetting(model: string, from?: AiModelSetting): AiModelSetting {
  return {
    model,
    name: from?.name ?? '',
    contextWindow: from?.contextWindow ?? null,
    maxOutputTokens: from ? from.maxOutputTokens ?? null : DEFAULT_MAX_OUTPUT_TOKENS,
    inputText: from?.inputText !== false,
    inputImage: from?.inputImage !== false,
    reasoningEnabled: !!from?.reasoningEnabled,
    reasoningLevels: normalizeLevels(from?.reasoningLevels),
  };
}
function toEntry(setting: AiModelSetting, open: boolean, dirty: boolean): ModelEntry {
  return {
    key: `e${++entrySeq}`,
    setting: reactive(setting) as AiModelSetting,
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
  return !!editProvider.value && editProvider.value.key === draft.value?.currentProvider && m.setting.model === draft.value?.currentModel;
}
function touch(m: ModelEntry) {
  m.dirty = true;
}
function toggleOpen(m: ModelEntry) {
  m.open = !m.open;
  if (m.open) m.dirty = true;
}
function unusedLevels(m: ModelEntry): string[] {
  const used = new Set((m.setting.reasoningLevels || []).map(x => x.level));
  return LEVEL_OPTIONS.filter(x => !used.has(x));
}
/** 某一行档位下拉可选的值：本行当前值 + 还没用过的档位（按固定顺序） */
function levelChoices(m: ModelEntry, lv: AiReasoningLevel): string[] {
  const used = new Set((m.setting.reasoningLevels || []).map(x => x.level));
  return LEVEL_OPTIONS.filter(x => x === lv.level || !used.has(x));
}
function addLevel(m: ModelEntry, level: string) {
  if (!m.setting.reasoningLevels) m.setting.reasoningLevels = [];
  // 未指定档位时取第一个还没用过的；按固定顺序插入到对应位置，行序始终是 low → max
  const lv = LEVEL_OPTIONS.includes(level) ? level : unusedLevels(m)[0];
  if (!lv) return;
  const row: AiReasoningLevel = { level: lv, value: defaultLevelValue(lv) };
  const idx = LEVEL_OPTIONS.indexOf(lv);
  const at = m.setting.reasoningLevels.findIndex(x => LEVEL_OPTIONS.indexOf(x.level) > idx);
  if (at < 0) m.setting.reasoningLevels.push(row);
  else m.setting.reasoningLevels.splice(at, 0, row);
  touch(m);
}
function removeLevel(m: ModelEntry, i: number) {
  if (m.setting.reasoningLevels) m.setting.reasoningLevels.splice(i, 1);
  touch(m);
}
/** 选好档位后自动填充右侧 API 参数值（值为空或仍等于上一个档位的默认值时）；用户已手改过的值不覆盖 */
function onLevelChange(m: ModelEntry, lv: AiReasoningLevel, next: string) {
  const v = (lv.value || '').trim();
  const isDefault = !v || v === 'none' || v === lv.level.toLowerCase();
  lv.level = next;
  if (isDefault) lv.value = defaultLevelValue(next);
  touch(m);
}
function addModel() {
  entries.value.push(toEntry(newSetting('', undefined), true, true));
}
function removeModel(m: ModelEntry) {
  const p = editProvider.value;
  const id = m.setting.model?.trim();
  // 记住删掉的模型：再次「获取模型」时不再加回来
  if (p && id) {
    p.hiddenModels = p.hiddenModels || [];
    if (!p.hiddenModels.includes(id)) p.hiddenModels.push(id);
  }
  entries.value = entries.value.filter(x => x !== m);
  if (draft.value && draft.value.currentModel === m.setting.model) {
    draft.value.currentModel = '';
  }
}

/** 把卡片草稿写回服务商：模型列表 = 卡片；手动重新添加的模型从已删除列表里移除 */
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
    s.contextWindow = ctx && ctx > 0 ? ctx : null;
    const max = parseTokens(e.maxText);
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

// ---------------------------------------------------------------- 服务商
function edit(p: AiProvider) {
  if (editProvider.value && editProvider.value !== p) applyEntries(editProvider.value);
  editProvider.value = p;
  advOpen.value = !!p.protocol && p.protocol !== 'openai-completions';
  showKey.value = false;
  entries.value = buildEntries(p);
}
/** 返回主列表：卡片草稿写回服务商（整体仍以「保存」为准，取消则丢弃） */
function backToList() {
  if (editProvider.value) applyEntries(editProvider.value);
  editProvider.value = null;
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
    const cfg = draft.value;
    // 还没选当前模型时，默认选这个服务商的第一个
    if (cfg && p.models.length && (!cfg.currentModel || !(cfg.providers || []).some(x => x.key === cfg.currentProvider && (x.models || []).includes(cfg.currentModel)))) {
      cfg.currentProvider = p.key;
      cfg.currentModel = p.models[0];
    }
    showToast(`已获取 ${list?.length || 0} 个模型${added && added < (list?.length || 0) ? `，新增 ${added} 个` : ''}`);
  } catch (e: any) {
    showToast(e?.message || e?.msg || '获取失败');
  } finally {
    fetching.value = false;
  }
}
function addProvider() {
  const key = 'custom_' + Date.now().toString(36);
  const p: AiProvider = {
    key,
    label: '自定义服务商',
    custom: true,
    baseUrl: '',
    apiKey: '',
    protocol: 'openai-completions',
    displayName: '自定义服务商',
    models: [],
    modelSettings: [],
    hiddenModels: [],
    configured: false,
  };
  if (!draft.value) return;
  draft.value.providers = draft.value.providers || [];
  draft.value.providers.push(p);
  edit(p);
}
async function removeProvider(key: string) {
  try {
    await showConfirmDialog({ title: '删除服务商', message: '确定删除该服务商？', confirmButtonText: '删除', confirmButtonColor: '#ee0a24', cancelButtonText: '取消' });
  } catch {
    return;
  }
  if (!draft.value) return;
  if (editProvider.value?.key === key) editProvider.value = null;
  delete entryDrafts[key];
  draft.value.providers = (draft.value.providers || []).filter(p => p.key !== key);
  if (draft.value.currentProvider === key) {
    draft.value.currentProvider = '';
    draft.value.currentModel = '';
  }
}

// ---------------------------------------------------------------- 保存
async function save() {
  const cfg = draft.value;
  if (!cfg) return;
  if (editProvider.value) {
    // 校验：模型 ID 必填、档位必须有参数值
    for (const e of entries.value) {
      if (!e.setting.model?.trim()) {
        showToast('请填写模型 ID');
        return;
      }
      const bad = (e.setting.reasoningLevels || []).find(l => l.level?.trim() && !(l.value || '').trim());
      if (bad) {
        showToast(`模型 ${e.setting.model} 的推理档位「${bad.level}」缺少 API 参数值`);
        return;
      }
      if (e.ctxText.trim() && parseTokens(e.ctxText) === null) {
        showToast(`模型 ${e.setting.model} 的上下文窗口格式不正确（如 128000 或 128K）`);
        return;
      }
      if (e.maxText.trim() && parseTokens(e.maxText) === null) {
        showToast(`模型 ${e.setting.model} 的最大输出 token 格式不正确（如 4096 或 8K）`);
        return;
      }
    }
    applyEntries(editProvider.value);
  }
  // 其它服务商的草稿也写回
  for (const p of cfg.providers || []) {
    if (entryDrafts[p.key] && p !== editProvider.value) {
      const backup = entries.value;
      entries.value = entryDrafts[p.key];
      applyEntries(p);
      entries.value = backup;
    }
    p.configured = !!(p.apiKey || (p.custom && p.baseUrl && (p.models || []).length));
  }
  // 当前模型不在列表里时清空，避免选到不存在的模型
  const cur = (cfg.providers || []).find(p => p.key === cfg.currentProvider);
  if (cur && !(cur.models || []).includes(cfg.currentModel)) {
    cfg.currentModel = '';
  }
  saving.value = true;
  try {
    const saved = await saveConfig(JSON.parse(JSON.stringify(cfg)));
    emit('saved', saved || cfg);
    emit('update:show', false);
    showToast('配置已保存');
  } catch {
    /* 请求层已提示 */
  } finally {
    saving.value = false;
  }
}
</script>

<style scoped>
.aset {
  --acm-text: var(--jb-text, #1b2430);
  --acm-text-2: var(--jb-text-2, #5f6b7a);
  --acm-text-3: var(--jb-text-3, #8a93a3);
  --acm-card: var(--jb-card-bg, #ffffff);
  --acm-border: var(--jb-line, #dfe4ec);
  --acm-fill: var(--jb-fill, #f2f4f7);
  --acm-accent: var(--jb-brand, #3d7bff);
  --acm-accent-2: var(--jb-brand-2, #8b5cf6);
  --acm-gradient: var(--jb-gradient, linear-gradient(135deg, #3d7bff, #6a5cf6));
  display: flex;
  flex-direction: column;
  height: 100%;
  max-height: inherit;
  background: var(--acm-card);
  color: var(--acm-text);
  font-family: -apple-system, BlinkMacSystemFont, 'Helvetica Neue', 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
.aset__head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 14px 12px 10px 16px;
  border-bottom: 1px solid var(--acm-border);
}
.aset__title {
  flex: 1;
  min-width: 0;
  font-size: 16px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.aset__back {
  width: 32px;
  height: 32px;
  margin-left: -8px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  color: var(--acm-text);
  border-radius: 10px;
  cursor: pointer;
}
.aset__back svg {
  width: 22px;
  height: 22px;
}
.aset__close {
  width: 30px;
  height: 30px;
  flex-shrink: 0;
  border-radius: 50%;
  border: none;
  background: var(--acm-fill);
  color: var(--acm-text-2);
  font-size: 20px;
  line-height: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  padding: 0;
}
.aset__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
  padding: 0 14px 12px;
}
.aset__empty {
  flex: 1;
  padding: 40px 16px;
  text-align: center;
  font-size: 14px;
  color: var(--acm-text-3);
}
.aset__hint {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--acm-text-3);
}
.aset__hint--tight {
  margin-top: -4px;
}
.aset__foot {
  flex-shrink: 0;
  display: flex;
  gap: 10px;
  padding: 10px 14px 6px;
  border-top: 1px solid var(--acm-border);
}
.foot-btn {
  flex: 1;
  height: 42px;
  border-radius: 21px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  color: var(--acm-text);
  font-size: 15px;
  font-weight: 500;
  font-family: inherit;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.foot-btn--primary {
  border: none;
  background: var(--acm-gradient);
  color: #fff;
  box-shadow: 0 4px 12px rgba(61, 123, 255, 0.25);
}
.foot-btn:disabled {
  opacity: 0.6;
}

.sec-title {
  margin: 14px 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--acm-text-3);
  letter-spacing: 0.05em;
}
.sec-title--inline {
  margin: 16px 0 6px;
}

/* 当前模型 / 推理等级 选项 */
.mm-group {
  padding: 8px 4px 6px;
  font-size: 12px;
  color: var(--acm-text-3);
}
.mm-item {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 11px 12px;
  margin-bottom: 4px;
  border-radius: 12px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  color: var(--acm-text);
  font-family: inherit;
  text-align: left;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.mm-item:active {
  background: var(--acm-fill);
}
.mm-item.active {
  border-color: var(--acm-accent);
  background: rgba(61, 123, 255, 0.08);
}
.mm-item__main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.mm-item__name {
  font-size: 14.5px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mm-item.active .mm-item__name {
  color: var(--acm-accent);
}
.mm-item small {
  font-size: 12px;
  color: var(--acm-text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mm-item__check {
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  color: var(--acm-accent);
}

/* 服务商列表 */
.prov-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.prov {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 8px 8px 12px;
  border: 1px solid var(--acm-border);
  border-radius: 12px;
  background: var(--acm-card);
}
.prov.current {
  border-color: rgba(61, 123, 255, 0.5);
  background: rgba(61, 123, 255, 0.06);
}
.prov__main {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  border: none;
  background: transparent;
  color: inherit;
  text-align: left;
  font-family: inherit;
  padding: 0;
  cursor: pointer;
}
.prov__text {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.prov__name {
  font-size: 14.5px;
  font-weight: 500;
  color: var(--acm-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.prov__text small {
  font-size: 12px;
  color: var(--acm-text-3);
}
.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}
.dot-green {
  background: #10b981;
}
.dot-red {
  background: #ef4444;
}
.badge-custom,
.badge-active {
  display: inline-block;
  vertical-align: 1px;
  margin-left: 4px;
  font-size: 10px;
  line-height: 15px;
  padding: 0 5px;
  border-radius: 4px;
  font-weight: 500;
}
.badge-custom {
  color: var(--acm-text-2);
  border: 1px solid var(--acm-border);
}
.badge-active {
  color: var(--acm-accent);
  border: 1px solid rgba(61, 123, 255, 0.45);
}
.prov__btn {
  flex-shrink: 0;
  height: 30px;
  padding: 0 11px;
  border-radius: 8px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  color: var(--acm-accent);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
}
.prov__btn--danger {
  color: #ee0a24;
}
.prov__btn:active {
  background: var(--acm-fill);
}
.add-btn {
  width: 100%;
  height: 40px;
  border-radius: 12px;
  border: 1px dashed rgba(61, 123, 255, 0.55);
  background: transparent;
  color: var(--acm-accent);
  font-size: 14px;
  font-weight: 500;
  font-family: inherit;
  cursor: pointer;
  margin-top: 2px;
}

/* 表单 */
.fcard {
  margin-top: 12px;
  padding: 0 12px;
  border: 1px solid var(--acm-border);
  border-radius: 14px;
  background: var(--acm-card);
}
.frow {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 0;
  border-bottom: 1px solid var(--acm-border);
}
.frow:last-child {
  border-bottom: none;
}
.frow__label {
  flex-shrink: 0;
  font-size: 14.5px;
  color: var(--acm-text);
}
.frow__ctl {
  flex: 1;
  min-width: 0;
  display: flex;
  justify-content: flex-end;
}
.frow__ctl--pw {
  gap: 6px;
}
.pw-eye {
  flex-shrink: 0;
  height: 38px;
  padding: 0 10px;
  border-radius: 10px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  color: var(--acm-accent);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
}
.fhint {
  margin: 8px 2px 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--acm-text-3);
}
/* 所有输入框：白底、1px 边框、深色文字、清晰占位符，16px 防 iOS 聚焦缩放 */
.sf-input {
  width: 100%;
  min-width: 0;
  height: 38px;
  box-sizing: border-box;
  border: 1px solid var(--acm-border);
  border-radius: 10px;
  background: var(--acm-card);
  color: var(--acm-text);
  -webkit-text-fill-color: var(--acm-text);
  caret-color: var(--acm-accent);
  font-family: inherit;
  font-size: 16px;
  padding: 0 10px;
  outline: none;
  opacity: 1;
  box-shadow: none;
  -webkit-appearance: none;
  appearance: none;
}
.sf-input::placeholder {
  color: var(--acm-text-3);
  -webkit-text-fill-color: var(--acm-text-3);
  opacity: 1;
}
.sf-input:focus {
  border-color: var(--acm-accent);
  box-shadow: 0 0 0 2px rgba(61, 123, 255, 0.15);
}
.sf-select {
  padding-right: 28px;
  background-image: url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='none' stroke='%238a93a3' stroke-width='2.2' stroke-linecap='round' stroke-linejoin='round'><path d='M6 9l6 6 6-6'/></svg>");
  background-repeat: no-repeat;
  background-position: right 8px center;
  background-size: 16px;
}
.adv-toggle {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  padding: 4px 2px;
  border: none;
  background: transparent;
  color: var(--acm-text-2);
  font-size: 13.5px;
  font-family: inherit;
  cursor: pointer;
}
.adv-toggle svg {
  width: 16px;
  height: 16px;
  transform: rotate(90deg);
  transition: transform 0.2s;
}
.adv-toggle svg.open {
  transform: rotate(270deg);
}

/* 模型卡片 */
.mhead {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  border-top: 1px solid var(--acm-border);
  margin-top: 14px;
}
.mhead .sec-title {
  margin: 0;
  padding-top: 12px;
}
.mhead__acts {
  display: flex;
  gap: 12px;
}
.link-btn {
  border: none;
  background: transparent;
  padding: 4px 0;
  color: var(--acm-accent);
  font-size: 13.5px;
  font-weight: 500;
  font-family: inherit;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.link-btn:disabled {
  opacity: 0.5;
}
.mcard {
  margin-top: 10px;
  padding: 8px 10px;
  border: 1px solid var(--acm-border);
  border-radius: 14px;
  background: var(--acm-card);
}
.mcard.active {
  border-color: rgba(61, 123, 255, 0.55);
  background: rgba(61, 123, 255, 0.05);
}
.mcard__row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.mcard__row--sub {
  margin-top: 6px;
}
.mc-label {
  flex-shrink: 0;
  width: 56px;
  font-size: 12.5px;
  color: var(--acm-text-3);
}
.mc-id {
  flex: 1;
  font-weight: 500;
}
.mc-toggle {
  flex-shrink: 0;
  height: 34px;
  padding: 0 8px;
  border: none;
  background: transparent;
  color: var(--acm-accent);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
}
.mc-del {
  flex-shrink: 0;
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  border-radius: 8px;
  background: transparent;
  color: var(--acm-text-3);
  cursor: pointer;
}
.mc-del:active {
  color: #ee0a24;
  background: rgba(238, 10, 36, 0.08);
}
.mc-del svg {
  width: 17px;
  height: 17px;
}
.mcard__body {
  margin-top: 6px;
  padding: 0 2px 4px;
  border-top: 1px solid var(--acm-border);
}
.levels__head {
  display: grid;
  grid-template-columns: 1fr 1fr 34px;
  gap: 8px;
  padding: 6px 0 4px;
  font-size: 12px;
  color: var(--acm-text-3);
}
.level {
  display: grid;
  grid-template-columns: 1fr 1fr 34px;
  gap: 8px;
  align-items: center;
  margin-bottom: 6px;
}
.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 4px 0 6px;
}
.chip {
  height: 28px;
  padding: 0 10px;
  border-radius: 14px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  color: var(--acm-text-2);
  font-size: 12.5px;
  font-family: inherit;
  cursor: pointer;
}
.chip:active {
  border-color: var(--acm-accent);
  color: var(--acm-accent);
}
.switch {
  position: relative;
  width: 46px;
  height: 27px;
  flex-shrink: 0;
  border-radius: 14px;
  border: none;
  background: #c8cdd6;
  cursor: pointer;
  transition: background 0.2s;
  padding: 0;
}
.switch i {
  position: absolute;
  top: 2.5px;
  left: 2.5px;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.2);
  transition: transform 0.2s;
}
.switch.on {
  background: var(--acm-accent);
}
.switch.on i {
  transform: translateX(19px);
}

/* ---------- 工具列表 ---------- */
.tgroup {
  margin-bottom: 10px;
}
.tgroup__title {
  padding: 6px 2px;
  font-size: 12.5px;
  color: var(--acm-text-3);
}
.tool {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 10px 12px;
  border-radius: 12px;
  border: 1px solid var(--acm-border);
  background: var(--acm-card);
  margin-bottom: 8px;
  cursor: pointer;
}
.tool > input,
.mcheck > input {
  position: absolute;
  width: 0;
  height: 0;
  opacity: 0;
  pointer-events: none;
}
.tool .switch {
  margin-top: 2px;
}
.tool__body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.tool__name {
  font-size: 14px;
  font-weight: 600;
  color: var(--acm-text);
}
.tool__desc {
  font-size: 12px;
  line-height: 1.4;
  color: var(--acm-text-2);
}
/* ---------- 输入类型勾选 ---------- */
.frow__ctl--checks {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 4px 0;
}
.mcheck {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--acm-text);
  cursor: pointer;
}
</style>

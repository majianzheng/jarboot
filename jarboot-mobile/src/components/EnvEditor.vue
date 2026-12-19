<template>
  <van-popup
    :show="show"
    position="bottom"
    round
    closeable
    :close-on-click-overlay="false"
    class="env"
    @update:show="emit('update:show', $event)"
  >
    <!-- 列表模式 -->
    <template v-if="editing < 0">
      <div class="env__head">
        <div class="env__title">{{ t('env.title') }}</div>
        <div class="env__count">{{ rows.length }}</div>
        <button class="env__add">
          <van-icon name="plus" size="14" />
          {{ t('env.add') }}
        </button>
      </div>
      <div class="env__body">
        <div v-if="!rows.length" class="env__empty">{{ t('env.empty') }}</div>
        <div v-for="(r, i) in rows" :key="i" class="env__row">
          <div class="env__kv">
            <div class="env__k">{{ r.key }}</div>
            <div class="env__v">{{ r.value || '—' }}</div>
          </div>
          <button class="env__act" :aria-label="t('env.remove')" @click="removeRow(i)">
            <van-icon name="delete-o" />
          </button>
          <button class="env__act" :aria-label="t('env.editTitle')" @click="editRow(i)">
            <van-icon name="edit" />
          </button>
        </div>
      </div>
      <div class="env__footer">
        <button class="jb-btn jb-btn--ghost" @click="close">{{ t('common.cancel') }}</button>
        <button class="jb-btn" @click="confirmAll">{{ t('common.confirm') }}</button>
      </div>
    </template>

    <!-- 新增 / 编辑模式 -->
    <template v-else>
      <div class="env__head">
        <div class="env__title">{{ editing === -2 ? t('env.addTitle') : t('env.editTitle') }}</div>
      </div>
      <div class="env__body env__body--form">
        <label class="env__field">
          <span class="env__label">{{ t('env.key') }}</span>
          <input v-model="draft.key" class="jb-input" :placeholder="t('env.keyPh')" autocapitalize="off" autocorrect="off" spellcheck="false" />
        </label>
        <label class="env__field">
          <span class="env__label">{{ t('env.value') }}</span>
          <input v-model="draft.value" class="jb-input" :placeholder="t('env.valuePh')" autocapitalize="off" autocorrect="off" spellcheck="false" />
        </label>
        <div v-if="dup" class="env__hint">{{ t('env.dupKey', { key: draft.key.trim() }) }}</div>
      </div>
      <div class="env__footer">
        <button class="jb-btn jb-btn--ghost" @click="editing = -1">{{ t('common.cancel') }}</button>
        <button class="jb-btn" :disabled="!draft.key.trim()" @click="confirmEdit">{{ t('common.confirm') }}</button>
      </div>
    </template>
  </van-popup>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';
import { showConfirmDialog } from 'vant';

/**
 * 环境变量编辑器（与 PC 端 env-dialog 同语义）：
 * 入参 envs 形如 ['K=V']，按首个 = 切分（值可含 =）；确认时回传 `${key}=${value}`[]，key 为空的行忽略。
 */
const props = defineProps<{ show: boolean; envs: string[] }>();
const emit = defineEmits<{
  (e: 'update:show', v: boolean): void;
  (e: 'update:envs', v: string[]): void;
}>();
const { t } = useI18n();

type Row = { key: string; value: string };
const rows = ref<Row[]>([]);
/** -1 列表模式，-2 新增，>=0 编辑该行 */
const editing = ref(-1);
const draft = ref<Row>({ key: '', value: '' });

const dup = computed(() => {
  const k = draft.value.key.trim();
  return !!k && rows.value.some((r, i) => i !== editing.value && r.key === k);
});

function parse(envs: string[]): Row[] {
  return (envs || [])
    .map(pair => {
      const [key = '', ...rest] = pair.split('=');
      return { key: key.trim(), value: rest.join('=').trim() };
    })
    .filter(r => r.key);
}

watch(
  () => props.show,
  open => {
    if (open) {
      rows.value = parse(props.envs);
      editing.value = -1;
    }
  },
);

function close() {
  emit('update:show', false);
}
function addRow() {
  editing.value = -2;
  draft.value = { key: '', value: '' };
}
function editRow(i: number) {
  editing.value = i;
  draft.value = { ...rows.value[i] };
}
async function removeRow(i: number) {
  try {
    await showConfirmDialog({ message: t('env.removeConfirm') });
  } catch {
    return;
  }
  rows.value.splice(i, 1);
}
function confirmEdit() {
  const key = draft.value.key.trim();
  if (!key) return;
  const row = { key, value: draft.value.value.trim() };
  const exist = rows.value.findIndex(r => r.key === key);
  if (editing.value >= 0 && exist === editing.value) rows.value[editing.value] = row;
  else if (exist >= 0) rows.value[exist] = row;
  else rows.value.push(row);
  editing.value = -1;
}
function confirmAll() {
  emit('update:envs', rows.value.map(r => `${r.key}=${r.value}`));
  close();
}
</script>

<style scoped>
.env {
  padding: 18px 16px calc(16px + var(--jb-safe-bottom));
  background: var(--jb-card-bg);
  color: var(--jb-text);
  max-height: 82vh;
  display: flex;
  flex-direction: column;
}
.env__head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-right: 32px;
  flex-shrink: 0;
}
.env__title {
  font-size: 17px;
  font-weight: 700;
}
.env__add {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 30px;
  padding: 0 12px;
  border: none;
  border-radius: 999px;
  background: var(--jb-brand-soft);
  color: var(--jb-brand);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.env__add:active {
  transform: scale(0.95);
}
.env__count {
  font-size: 12px;
  color: var(--jb-text-3);
  background: var(--jb-fill);
  border-radius: 999px;
  padding: 1px 8px;
}
.env__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
  margin-top: 12px;
}
.env__empty {
  text-align: center;
  color: var(--jb-text-3);
  font-size: 13px;
  padding: 28px 0;
}
.env__row {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 10px 10px 14px;
  border-radius: 14px;
  background: var(--jb-card-bg-2);
  box-shadow: inset 0 0 0 1px var(--jb-line);
}
.env__row + .env__row {
  margin-top: 8px;
}
.env__kv {
  flex: 1;
  min-width: 0;
}
.env__k {
  font-size: 14px;
  font-weight: 600;
  color: var(--jb-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: Menlo, Consolas, monospace;
}
.env__v {
  margin-top: 2px;
  font-size: 12px;
  color: var(--jb-text-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: Menlo, Consolas, monospace;
}
.env__act {
  width: 36px;
  height: 36px;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: var(--jb-text-2);
  font-size: 18px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  -webkit-tap-highlight-color: transparent;
}
.env__act:active {
  background: var(--jb-fill);
}
.env__body--form {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.env__field {
  display: block;
}
.env__label {
  display: block;
  font-size: 12px;
  color: var(--jb-text-3);
  margin-bottom: 6px;
}
.env__field .jb-input {
  width: 100%;
  font-family: Menlo, Consolas, monospace;
}
.env__hint {
  font-size: 12px;
  color: var(--jb-warn);
}
.env__footer {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  margin-top: 14px;
  flex-shrink: 0;
}
</style>

<template>
  <van-popup
    :show="show"
    position="bottom"
    round
    closeable
    safe-area-inset-bottom
    :close-on-click-overlay="!busy"
    class="sp"
    @update:show="emits('update:show', $event)"
  >
    <div class="sp__title">{{ title }}</div>
    <div class="sp__body">
      <slot />
    </div>
    <div v-if="$slots.footer" class="sp__footer">
      <slot name="footer" />
    </div>
  </van-popup>
</template>

<script setup lang="ts">
/**
 * 设置模块通用底部弹层：标题 + 内容区 + 底部按钮区（footer 插槽）。
 * busy 为 true 时禁止点遮罩关闭，避免提交中途丢失表单。
 */
defineOptions({ name: 'SettingsPopup' });
withDefaults(defineProps<{ show: boolean; title?: string; busy?: boolean }>(), { title: '', busy: false });
const emits = defineEmits<{ (e: 'update:show', v: boolean): void }>();
</script>

<style scoped>
.sp {
  max-height: 90%;
}
.sp__title {
  padding: 20px 48px 8px 20px;
  font-size: 17px;
  font-weight: 700;
  color: var(--jb-text);
}
.sp__body {
  max-height: 62vh;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
}
.sp__footer {
  display: flex;
  gap: 12px;
  padding: 12px 16px 8px;
}
.sp__footer :deep(.jb-btn) {
  flex: 1;
}
</style>

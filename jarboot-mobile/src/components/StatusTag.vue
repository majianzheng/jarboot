<template>
  <van-tag :type="type" size="medium" round>{{ label }}</van-tag>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { useI18n } from 'vue-i18n';
import { statusKey, statusType } from '@/common/status';

const props = defineProps<{ status?: string }>();
const { t, te } = useI18n();
const type = computed(() => statusType(props.status));
const label = computed(() => {
  const key = statusKey(props.status);
  return te(key) ? t(key) : props.status || '-';
});
</script>

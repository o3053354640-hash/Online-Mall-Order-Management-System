<script setup lang="ts">
import { computed } from 'vue'
import { ORDER_STATUS, AFTER_SALE_STATUS } from '../utils/format'

const props = defineProps<{
  status: string
  kind?: 'order' | 'aftersale'
}>()

const meta = computed(() => {
  const dict = props.kind === 'aftersale' ? AFTER_SALE_STATUS : ORDER_STATUS
  return dict[props.status] || { label: props.status, type: 'info' as const }
})
</script>

<template>
  <el-tag :type="meta.type" size="small">{{ meta.label }}</el-tag>
</template>

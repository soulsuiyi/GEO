<script setup>
import { ElPagination } from 'element-plus'

defineProps({ page: Number, size: Number, total: Number, disabled: Boolean })
defineEmits(['change'])
</script>

<template>
  <ElPagination
    v-if="total > 0"
    class="list-pagination"
    layout="total, prev, pager, next"
    :current-page="page"
    :page-size="size"
    :total="total"
    :disabled="disabled"
    @current-change="$emit('change', $event)"
  />
</template>

<style scoped>
.list-pagination { margin: 12px 0; }
</style>

<script setup>
import { ElOption } from 'element-plus'
import WorkspaceSelect from './WorkspaceSelect.vue'

defineProps({ brands: Array, modelValue: String, disabled: Boolean })
defineEmits(['change'])
</script>

<template>
  <label class="toolbar-field brand-select">品牌
    <WorkspaceSelect :model-value="modelValue" :disabled="disabled" aria-label="品牌" @change="$emit('change', $event)">
      <ElOption value="" label="请选择品牌" />
      <ElOption v-for="item in brands" :key="item.id" :value="String(item.id)" :label="item.name" />
    </WorkspaceSelect>
  </label>
</template>

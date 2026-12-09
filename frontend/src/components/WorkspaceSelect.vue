<script setup>
import { computed, ref } from 'vue'
import { ElSelect } from 'element-plus'
import 'element-plus/theme-chalk/el-popper.css'
import 'element-plus/theme-chalk/el-scrollbar.css'
import 'element-plus/theme-chalk/el-select.css'

const props = defineProps({
  modelValue: [String, Number, Array],
  ariaLabel: String,
  placeholder: { type: String, default: '请选择' },
  multiple: Boolean,
  filterable: Boolean,
  disabled: Boolean,
  required: Boolean,
})
const emit = defineEmits(['update:modelValue', 'change'])
const control = ref(null)
const attemptedSubmit = ref(false)
const hasValue = computed(() => Array.isArray(props.modelValue)
  ? props.modelValue.length > 0
  : props.modelValue != null && props.modelValue !== '')
const invalid = computed(() => attemptedSubmit.value && !hasValue.value)

function showRequired() {
  attemptedSubmit.value = true
  control.value?.focus()
}

function keepFocusOnTagRemoval(event) {
  // 等关闭按钮完成点击后再由 ElSelect 恢复焦点，避免滚动让指针落到别处。
  if (event.target.closest('.el-tag__close')) event.preventDefault()
}
</script>

<template>
  <div class="workspace-select" :class="{ 'is-required-invalid': invalid }" @mousedown="keepFocusOnTagRemoval">
    <ElSelect
      ref="control"
      :model-value="modelValue"
      :aria-label="ariaLabel"
      :aria-required="required || undefined"
      :aria-invalid="invalid || undefined"
      :placeholder="placeholder"
      :multiple="multiple"
      :filterable="filterable || multiple"
      :disabled="disabled"
      :empty-values="required ? [null, undefined, ''] : [null, undefined]"
      :fallback-placements="['top-start', 'bottom-start']"
      :offset="8"
      popper-class="workspace-select-menu"
      no-data-text="暂无选项"
      no-match-text="没有匹配的选项"
      @update:model-value="emit('update:modelValue', $event)"
      @change="emit('change', $event)"
    >
      <slot />
    </ElSelect>
    <!-- 自定义下拉仍参与原生表单的必填校验。 -->
    <input v-if="required" class="workspace-select-validation" tabindex="-1" aria-hidden="true"
      required :disabled="disabled" :value="hasValue ? 'selected' : ''" @invalid.prevent="showRequired">
    <span v-if="invalid" class="workspace-select-error" role="alert">请选择{{ ariaLabel || '一项' }}。</span>
  </div>
</template>

<style scoped>
.workspace-select {
  position: relative;
  min-width: 138px;
  max-width: 100%;
  --el-color-primary: #315bbd;
}

.workspace-select :deep(.el-select__wrapper) {
  min-height: 38px;
  padding: 6px 11px;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 0 0 1px #cdd8e9 inset;
}

.workspace-select :deep(.el-select__wrapper:hover:not(.is-disabled)) {
  box-shadow: 0 0 0 1px #8fa7d3 inset;
}

.workspace-select :deep(.el-select__wrapper.is-focused) {
  box-shadow: 0 0 0 1px #315bbd inset, 0 0 0 3px #315bbd22;
}

.workspace-select :deep(.el-select__wrapper.is-disabled) { background: #f1f4f9; }
.workspace-select :deep(.el-select__placeholder) { color: #172238; }
.workspace-select :deep(.el-select__placeholder.is-transparent) { color: #536782; }
.workspace-select :deep(.el-select__caret) { color: #4e6485; }
.workspace-select :deep(.el-select__tags-text) { color: #234584; }
.workspace-select :deep(.el-tag) { background: #edf3ff; }
.workspace-select.is-required-invalid :deep(.el-select__wrapper) { box-shadow: 0 0 0 1px #b63449 inset; }

.workspace-select-validation {
  position: absolute;
  inset: 0 auto auto 0;
  width: 1px;
  height: 1px;
  min-height: 0;
  padding: 0;
  opacity: 0;
  pointer-events: none;
}

.workspace-select-error { display: block; margin-top: 4px; color: #9b1c30; font-size: 12px; }

:global(.workspace-select-menu.el-popper) {
  --el-popper-bg-color-light: #fff;
  max-width: calc(100vw - 24px);
  border: 1px solid #dbe4f1;
  border-radius: 10px;
  background: #fff;
  box-shadow: 0 7px 24px #17223820;
}

:global(.workspace-select-menu .el-select-dropdown) {
  max-width: calc(100vw - 26px);
}

:global(.workspace-select-menu .el-select-dropdown__wrap) {
  max-height: min(260px, 40dvh);
  overscroll-behavior: contain;
}

:global(.workspace-select-menu .el-select-dropdown__item) {
  margin: 2px 5px;
  padding: 0 10px;
  border-radius: 6px;
  color: #324666;
}

:global(.workspace-select-menu .el-select-dropdown__item.is-hovering) { background: #f0f4fc; }
:global(.workspace-select-menu .el-select-dropdown__item.is-selected) { background: #e8efff; color: #254caa; }
</style>

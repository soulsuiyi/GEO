<script setup>
import { ElPagination } from 'element-plus'
import 'element-plus/theme-chalk/el-pagination.css'

defineProps({ page: Number, size: Number, total: Number, disabled: Boolean })
defineEmits(['change'])
</script>

<template>
  <div v-if="total > 0" class="list-pagination" role="navigation" aria-label="列表分页">
    <div class="pagination-bar">
      <span class="pagination-total">共 <strong>{{ total }}</strong> 条<span class="compact-page">
        · 第 {{ page }} / {{ Math.ceil(total / size) }} 页
      </span></span>
      <ElPagination
        class="pagination-controls"
        layout="prev, pager, next"
        prev-text="上一页"
        next-text="下一页"
        :pager-count="5"
        :current-page="page"
        :page-size="size"
        :total="total"
        :disabled="disabled"
        @current-change="$emit('change', $event)"
      />
    </div>
  </div>
</template>

<style scoped>
.list-pagination {
  margin: 12px 0;
  container-type: inline-size;
}

.pagination-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  padding: 10px 14px;
  border: 1px solid #e0e7f1;
  border-radius: 10px;
  background: #f9fbfe;
}

.pagination-total {
  color: #50637f;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.pagination-total strong { color: #172238; }
.compact-page { display: none; }

.pagination-controls {
  --el-pagination-font-size: 13px;
  --el-pagination-hover-color: #254caa;
  display: flex;
  flex-wrap: nowrap;
  gap: 5px;
  padding: 0;
}

.pagination-controls :deep(.el-pager) { gap: 5px; }

.pagination-controls :deep(:is(.btn-prev, .btn-next, .el-pager li)) {
  min-width: 34px;
  height: 34px;
  padding: 0 8px;
  margin: 0;
  border: 1px solid #dbe3ef;
  border-radius: 7px;
  background: #fff;
  color: #324666;
  white-space: nowrap;
}

.pagination-controls :deep(:is(.btn-prev, .btn-next, .el-pager li):not(:disabled, .is-disabled, .is-active):hover) {
  border-color: #a9bdeb;
  background: #edf3ff;
  color: #254caa;
}

.pagination-controls :deep(.el-pager li.is-active) {
  border-color: #315bbd;
  background: #315bbd;
  color: #fff;
}

.pagination-controls :deep(:is(button, .el-pager li):focus-visible) {
  outline: 2px solid #3863d6;
  outline-offset: 2px;
}

.pagination-controls :deep(:is(button:disabled, .el-pager.is-disabled li:not(.is-active))) {
  border-color: #e0e7f1;
  background: #f1f4f9;
  color: #667892;
  cursor: not-allowed;
}

@container (max-width: 360px) {
  .pagination-bar { padding: 8px 10px; }
  .compact-page { display: inline; }
  .pagination-controls :deep(.el-pager) { display: none; }
}
</style>

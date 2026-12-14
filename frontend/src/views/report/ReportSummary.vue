<script setup>
import { ref } from 'vue'
import { ElButton, ElTag } from 'element-plus'
import ChannelComparisonWorkspace from './ChannelComparisonWorkspace.vue'

defineProps({
  isApiReport: Boolean, summary: Array, failures: Array, brand: String,
  detail: Object, evidence: Array, webBatches: Array, config: Object,
})
const failurePanel = ref(null)
const failureHeading = ref(null)
const statuses={SUCCEEDED:'成功',PARTIAL:'部分失败',FAILED:'失败'}
const statusTypes = { SUCCEEDED: 'success', PARTIAL: 'warning', FAILED: 'danger' }
const failureLabels={LEASE_EXPIRED:'执行租约超时，未收到完成回执',API_CHANNEL_DISABLED:'渠道已停用或已更换采集实现',API_KEY_MISSING:'未配置平台密钥',API_TIMEOUT:'调用超时',API_EMPTY_ANSWER:'平台未返回回答',API_RESPONSE_ERROR:'响应格式异常',API_NETWORK_ERROR:'连接异常',API_ENDPOINT_INVALID:'端点配置无效',API_CONFIGURATION_INVALID:'接口配置无效',API_INTERRUPTED:'调用中断',API_HTTP_401:'鉴权失败',API_HTTP_429:'平台限流',API_PLAN_PAUSED:'计划已暂停',API_BATCH_TIMEOUT:'达到批次时限'}
const pct=value=>value===null || value===undefined ? '无样本' : value+'%'

function showFailures() {
  if (!failurePanel.value) return
  failurePanel.value.open = true
  failureHeading.value?.focus({ preventScroll: true })
  failureHeading.value?.scrollIntoView({ block: 'start' })
}

const failureReason = code => failureLabels[code] || code || '未记录原因'
const requestDuration = milliseconds => milliseconds == null ? '未记录耗时'
  : milliseconds < 1000 ? milliseconds + ' 毫秒' : (milliseconds / 1000).toFixed(3) + ' 秒'
</script>

<template>
  <section v-if="isApiReport" class="capture-summary" aria-label="采集结果">
    <h3>采集结果</h3>
    <ul class="capture-summary-list">
      <li v-for="row in summary" :key="row.platform + row.layer" class="capture-summary-row">
        <div class="capture-summary-platform">
          <strong>{{ row.platform }}</strong>
          <span>{{ row.layer }}</span>
        </div>
        <dl class="capture-counts">
          <div><dt>题目</dt><dd>{{ row.samples }}</dd></div>
          <div><dt>成功</dt><dd class="capture-success">{{ row.succeeded }}</dd></div>
          <div><dt>失败</dt><dd :class="{ 'capture-failure': row.failed > 0 }">{{ row.failed }}</dd></div>
        </dl>
        <div class="capture-summary-status">
          <ElTag :type="statusTypes[row.status] || 'info'">{{ statuses[row.status] || row.status }}</ElTag>
          <ElButton v-if="row.failed > 0 && failures.length" link type="primary" @click="showFailures">
            查看失败明细
          </ElButton>
        </div>
      </li>
    </ul>
    <p class="capture-summary-note">{{ evidence.length ? '已保存回答原文。下方按平台展示核验进度和评分。' : '本批次暂无成功回答。' }}</p>
  </section>
  <ChannelComparisonWorkspace v-if="isApiReport" :key="brand + ':' + detail.id" :brand-id="brand"
    :api-report="detail" :api-evidence="evidence" :web-batches="webBatches" :config="config" />
  <div v-else class="table-wrap"><table>
    <thead><tr><th>平台</th><th>来源层</th><th>问题数</th><th>提及率</th><th>推荐率</th><th>事实准确率</th><th>引用有效率</th><th>诊断</th></tr></thead>
    <tbody><tr v-for="row in summary" :key="row.platform+row.layer">
      <td>{{ row.platform }}</td><td>{{ row.layer }}</td><td>{{ row.samples }}</td><td>{{ pct(row.mentioned) }}</td>
      <td>{{ pct(row.recommended) }}</td><td>{{ pct(row.accuracy) }}</td><td>{{ pct(row.citationValidity) }}</td>
      <td>{{ row.score===null ? '无样本' : row.score+' · '+row.grade }}</td>
    </tr></tbody>
  </table></div>
  <details v-if="failures.length" ref="failurePanel" class="failure-panel">
    <summary ref="failureHeading" class="failure-heading">失败明细（{{ failures.length }} 条）</summary>
    <ul class="failure-list">
      <li v-for="row in failures" :key="row.taskId" class="failure-card">
        <strong class="failure-question">{{ row.question || '未记录题目快照' }}</strong>
        <header class="failure-meta">
          <span>{{ row.platform }} / {{ row.sourceLayer }}</span>
          <span>任务 {{ row.taskId }}</span>
          <ElTag type="warning" size="small">{{ failureReason(row.failureCode) }}</ElTag>
          <span>重试 {{ row.retryCount == null ? '未记录' : row.retryCount + ' 次' }}</span>
        </header>
        <details v-if="row.attempts?.length" class="failure-requests">
          <summary>请求记录（{{ row.attempts.length }} 次）</summary>
          <div class="table-wrap failure-attempts">
          <table>
            <thead><tr><th>请求</th><th>结果</th><th>耗时</th></tr></thead>
            <tbody>
              <tr v-for="attempt in row.attempts" :key="attempt.attemptNo">
                <td>{{ attempt.attemptNo === 1 ? '首次请求' : '第 ' + (attempt.attemptNo - 1) + ' 次重试' }}</td>
                <td>{{ failureReason(attempt.failureCode) }}</td>
                <td>{{ requestDuration(attempt.durationMs) }}</td>
              </tr>
            </tbody>
          </table>
          </div>
        </details>
        <p v-else class="failure-no-attempts">暂无请求记录</p>
      </li>
    </ul>
  </details>
</template>

<style scoped>
.capture-summary-status { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; }
.capture-summary { margin-bottom: 16px; border: 1px solid #e0e7f1; border-radius: 10px; background: #fff; }
.capture-summary h3 { margin: 0; padding: 13px 16px; border-bottom: 1px solid #edf1f7; font-size: 15px; }
.capture-summary-list { margin: 0; padding: 0; list-style: none; }
.capture-summary-row {
  display: grid;
  grid-template-columns: minmax(96px, 1fr) 2fr minmax(104px, 1fr);
  align-items: center;
  gap: 12px 16px;
  padding: 13px 16px;
}
.capture-summary-row + .capture-summary-row { border-top: 1px solid #edf1f7; }
.capture-summary-platform { display: grid; gap: 4px; overflow-wrap: anywhere; }
.capture-summary-platform span, .capture-counts dt { color: #536782; font-size: 12px; }
.capture-counts { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; margin: 0; }
.capture-counts dd { margin: 2px 0 0; font-size: 20px; font-weight: 650; font-variant-numeric: tabular-nums; }
.capture-success { color: #226343; }
.capture-failure { color: #9b293e; }
.capture-summary-status :deep(.el-button) { margin: 0; }
.capture-summary-note {
  margin: 0;
  padding: 10px 16px;
  border-top: 1px solid #edf1f7;
  border-radius: 0 0 10px 10px;
  background: #f9fbfe;
  color: #536782;
  font-size: 13px;
}
.failure-panel { margin: 16px 0; border: 1px solid #e0e7f1; border-radius: 10px; background: #fff; }
.failure-heading { padding: 10px 14px; scroll-margin-top: 16px; cursor: pointer; font-weight: 600; }
.failure-list { margin: 0; padding: 0; list-style: none; }
.failure-card { min-width: 0; padding: 10px 14px; border-top: 1px solid #e0e7f1; }
.failure-question { overflow-wrap: anywhere; }
.failure-meta { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 10px; margin-top: 4px; }
.failure-meta > span:not(.el-tag), .failure-no-attempts { color: #536782; font-size: 13px; }
.failure-requests { margin-top: 4px; }
.failure-requests > summary { width: fit-content; color: #2850a4; cursor: pointer; font-size: 13px; }
.failure-attempts { margin: 6px 0 0; }
.failure-no-attempts { margin: 4px 0 0; }
@media (max-width: 700px) {
  .capture-summary-row { grid-template-columns: minmax(0, 1fr); }
}
</style>

<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElButton, ElTag } from 'element-plus'
import { formatBeijingTime } from '../../beijingTime.js'

const props = defineProps({ api: Object, monitoring: Boolean, writer: Boolean, busy: Boolean })
const emit = defineEmits(['report', 'completed'])
const labels = {
  PENDING: '等待执行', RUNNING: '执行中', PAUSED: '已暂停', CANCELLED: '已取消',
  SUCCEEDED: '全部成功', PARTIAL: '部分失败', FAILED: '全部失败',
}
const types = { SUCCEEDED: 'success', PARTIAL: 'warning', FAILED: 'danger', RUNNING: 'primary', PAUSED: 'warning' }
const active = row => ['PENDING', 'RUNNING', 'PAUSED'].includes(row.status)
const finished = row => row.succeeded + row.failed + row.cancelled
const rows = ref([])
const error = ref('')
const changing = ref(false)
const expanded = ref(false)
let timer
let generation = 0
let disposed = false

// 切换品牌会卸载组件，旧请求和较慢的响应均不得覆盖新进度。
async function refresh() {
  if (disposed) return
  const current = ++generation
  clearTimeout(timer)
  try {
    const { data } = await props.api.batches(props.monitoring)
    if (disposed || current !== generation) return
    const completed = data.some(row => row.reportId && rows.value.some(old => old.batchId === row.batchId && !old.reportId))
    rows.value = data
    error.value = ''
    if (completed) emit('completed')
  } catch {
    if (current === generation) error.value = '暂时无法获取采集进度，请刷新重试。'
  } finally {
    if (!disposed && current === generation) {
      timer = setTimeout(refresh, rows.value.some(active) ? 2500 : 30000)
    }
  }
}

async function control(row, action) {
  if (action === 'CANCEL' && !window.confirm('确定取消批次 ' + row.batchId + '？已发出的请求可能产生费用，本批次不再生成报告。')) return
  changing.value = true
  try {
    await props.api.control(row.batchId, action)
    await refresh()
  } catch {
    await refresh()
    error.value = '操作未完成，请确认权限和批次状态。'
  } finally {
    changing.value = false
  }
}

onMounted(refresh)
onBeforeUnmount(() => { disposed = true; clearTimeout(timer) })
defineExpose({ refresh })
</script>

<template>
  <section v-if="rows.length || error" aria-label="API 采集进度">
    <header class="workspace-toolbar workspace-toolbar--center">
      <h2>API 采集进度</h2>
      <ElButton link type="primary" @click="refresh">刷新</ElButton>
      <ElButton v-if="rows.length > 3" link @click="expanded = !expanded">{{ expanded ? '收起' : '展开列表' }}</ElButton>
    </header>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <div v-if="rows.length" class="table-wrap">
      <table>
        <thead><tr><th>批次</th><th>任务进度</th><th>结果</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="row in expanded ? rows : rows.slice(0, 3)" :key="row.batchId">
            <td>#{{ row.batchId }}<span v-if="row.planId"> · 计划 {{ row.planId }}</span>
              <small>{{ formatBeijingTime(row.createdAt) }}</small></td>
            <td><progress :value="finished(row)" :max="row.total" aria-label="已结束任务"></progress>
              {{ finished(row) }} / {{ row.total }}</td>
            <td>成功 {{ row.succeeded }} · 失败 {{ row.failed }}
              <small v-if="row.cancelled">取消 {{ row.cancelled }}</small>
              <small v-else-if="active(row)">执行中 {{ row.running }} · 待重试 {{ row.retrying }}</small></td>
            <td><ElTag :type="types[row.status] || 'info'">{{ labels[row.status] }}</ElTag>
              <small v-if="row.planPaused && active(row)">所属计划已暂停</small></td>
            <td>
              <ElButton v-if="row.reportId" type="primary" :disabled="busy" @click="emit('report', row.reportId)">查看报告</ElButton>
              <template v-else-if="writer && active(row)">
                <ElButton :disabled="changing || busy" @click="control(row, row.status === 'PAUSED' ? 'RESUME' : 'PAUSE')">
                  {{ row.status === 'PAUSED' ? '恢复' : '暂停' }}
                </ElButton>
                <ElButton type="danger" :disabled="changing || busy" @click="control(row, 'CANCEL')">取消</ElButton>
              </template>
              <span v-else>—</span>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>

<style scoped>
h2 { margin: 4px auto 12px 0; }
header { padding-bottom: 6px; }
small { display: block; color: var(--muted); margin-top: 3px; }
progress { display: block; width: 100%; min-width: 92px; height: 8px; accent-color: var(--primary); }
td { white-space: nowrap; }
</style>

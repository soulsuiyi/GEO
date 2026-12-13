<script setup>
import { formatBeijingTime } from '../../beijingTime.js'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { ElButton, ElOption } from 'element-plus'
import { request } from '../../api/request.js'
import { channelLabel } from '../../collectionChannels.js'

const props = defineProps({ brandId: String, apiReport: Object, webBatches: Array, apiEvidence: Array, config: Object })
const webBatch = ref(props.apiReport.webBatchId ?? '')
const comparison = ref(null)
const evidence = ref(null)
const screenshot = ref('')
let mounted = true
const busy = ref(false)
const error = ref('')
const pct = n => n == null ? '待核验' : n + '%'
const states = {
  SUCCEEDED: '成功', FAILED: '失败', PENDING: '待领取', RUNNING: '执行中',
  CANCELLED: '已取消', RETRY_WAIT: '待重试', PAUSED: '暂停',
}
const state = sample => sample ? [states[sample.status] ?? sample.status, sample.failure].filter(Boolean).join(' · ') : '无对应样本'

async function run(action) {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try {
    await action()
  } catch (failure) {
    error.value = failure.response?.status === 404 ? '网页批次已不可用。' : '无法加载对照，请稍后重试。'
  } finally {
    busy.value = false
  }
}

function load() {
  if (!webBatch.value) return
  run(async () => {
    closeEvidence()
    const path = '/brands/' + props.brandId + '/monitoring/reports/' + props.apiReport.id + '/channel-comparison'
    comparison.value = (await request.get(path, { ...props.config, params: { webBatchId: webBatch.value } })).data
  })
}

function closeEvidence() {
  if (screenshot.value) URL.revokeObjectURL(screenshot.value)
  screenshot.value = ''
  evidence.value = null
}

function viewEvidence(pair, channel) {
  closeEvidence()
  if (channel === 'API') {
    const result = props.apiEvidence.find(item => item.id === pair.api.resultId)
    if (result) {
      evidence.value = { channel, answer: result.answerFullText, citations: result.sourceUrl
        ? [{ url: result.sourceUrl, snippet: result.citedSnippet }] : [] }
    }
    return
  }
  run(async () => {
    const path = '/brands/' + props.brandId + '/device-collection-batches/' + comparison.value.webBatchId
      + '/results/' + pair.web.resultId
    const data = (await request.get(path, props.config)).data
    if (!mounted) return
    evidence.value = { channel, ...data }
    if (data.screenshot) {
      const image = await request.get(path + '/screenshot', { ...props.config, responseType: 'blob' })
      if (mounted) screenshot.value = URL.createObjectURL(image.data)
    }
  })
}

onMounted(() => { if (webBatch.value) load() })
onBeforeUnmount(() => { mounted = false; closeEvidence() })
</script>

<template>
  <section class="channel-comparison">
    <h3>API 与网页同题对照</h3>
    <div class="workspace-toolbar">
      <label class="toolbar-field">网页批次
        <WorkspaceSelect v-model="webBatch" :disabled="busy" @change="comparison = null; closeEvidence()" aria-label="网页批次">
          <ElOption value="" label="请选择" />
          <ElOption v-if="apiReport.webBatchId && !webBatches.some(b => b.id === apiReport.webBatchId)" :value="apiReport.webBatchId" :label="`关联批次 ${apiReport.webBatchId}`" />
          <ElOption v-for="batch in webBatches" :key="batch.id" :value="batch.id" :label="`批次 ${batch.id} · ${formatBeijingTime(batch.createdAt)}（北京时间）`" />
        </WorkspaceSelect>
      </label>
      <ElButton :disabled="busy || !webBatch" @click="load">查看对照</ElButton>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <template v-if="comparison">
      <p>指标取自两端都有回答的同题样本。尚无核验依据的指标显示为待核验。</p>
      <div class="table-wrap"><table>
        <thead><tr><th>平台 / 渠道</th><th>任务 / 成功 / 失败 / 待完成</th><th>已配对</th><th>提及率</th><th>推荐率</th><th>事实准确率</th><th>引用有效率</th><th>诊断</th></tr></thead>
        <tbody><tr v-for="row in comparison.channels" :key="row.platform + row.channel">
          <td>{{ row.platform }} / {{ channelLabel(row.channel) }}</td>
          <td>{{ row.tasks }} / {{ row.succeeded }} / {{ row.failed }} / {{ row.pending }}</td>
          <td>{{ row.paired }}</td><td>{{ pct(row.mentioned) }}</td><td>{{ pct(row.recommended) }}</td>
          <td>{{ pct(row.accuracy) }}</td><td>{{ pct(row.citationValidity) }}</td>
          <td>{{ row.score == null ? '待核验' : row.score + ' · ' + row.grade }}</td>
        </tr></tbody>
      </table></div>
      <div class="table-wrap"><table>
        <thead><tr><th>日期（北京时间）</th><th>平台 / 题目</th><th>API</th><th>网页端</th></tr></thead>
        <tbody><tr v-for="(pair, index) in comparison.pairs" :key="index">
          <td>{{ pair.day }}</td><td>{{ pair.platform }} / {{ pair.question || '问题 #' + pair.questionId }}<small v-if="!pair.paired"> · 未配对</small></td>
          <td>{{ state(pair.api) }} <ElButton v-if="pair.api?.resultId" link :disabled="busy" @click="viewEvidence(pair, 'API')">证据</ElButton></td>
          <td>{{ state(pair.web) }} <ElButton v-if="pair.web?.resultId" link :disabled="busy" @click="viewEvidence(pair, 'WEB')">证据</ElButton></td>
        </tr></tbody>
      </table></div>
      <section v-if="evidence">
        <h4>{{ channelLabel(evidence.channel) }}回答与引用</h4>
        <p class="answer">{{ evidence.answer }}</p>
        <ul v-if="evidence.citations.length"><li v-for="link in evidence.citations" :key="link.url">
          {{ link.url }} <span v-if="link.snippet">· {{ link.snippet }}</span>
        </li></ul>
        <img v-if="screenshot" :src="screenshot" alt="网页回答截图">
        <ElButton text :disabled="busy" @click="closeEvidence">关闭证据</ElButton>
      </section>
    </template>
  </section>
</template>

<style scoped>
.channel-comparison { margin: 16px 0; }
.channel-comparison .table-wrap { margin-top: 8px; overflow-x: auto; }
.answer { white-space: pre-wrap; overflow-wrap: anywhere; }
.channel-comparison img { max-width: 100%; }
</style>

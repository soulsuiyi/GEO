<script setup>
import WorkspaceSelect from './WorkspaceSelect.vue'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElButton, ElOption } from 'element-plus'
import { request } from '../api/request.js'
import { useListPage } from '../api/listPage.js'
import ListPagination from './ListPagination.vue'
import { captureDiagnosticLabel, channelLabel, channelStatusLabel, isChannelReady } from '../collectionChannels.js'
import PlatformChannelCards from './PlatformChannelCards.vue'

const props = defineProps({ brand: String, channels: Array, admin: Boolean, config: Object })
const emit = defineEmits(['batches-updated'])
const base = '/brands/' + props.brand + '/device-collection-batches'
const list = useListPage()
const { rows: batches, page, total, size } = list
const questions = ref([])
const selectedQuestions = ref([])
const selectedChannels = ref([])
const batchId = ref(null)
const rows = ref([])
const result = ref(null)
const image = ref('')
const error = ref('')
const busy = ref(false)
let mounted = true
const statuses = {
  PENDING: '待领取', RUNNING: '采集中', SUCCEEDED: '成功', FAILED: '失败',
  RETRY_WAIT: '等待重试', PAUSED: '已暂停', CANCELLED: '已取消',
}
const outcomes = {
  LOGIN_REQUIRED: '登录失效', TEMPORARY_FAILURE: '暂时无法采集',
  PERMANENT_FAILURE: '本次采集失败', LEASE_EXPIRED: '设备执行超时',
}
const deviceChannels = computed(() => props.channels.filter(channel =>
  channel.channelCode === 'DESKTOP_WINDOWS'
    || (['WEB', 'APP_ANDROID', 'APP_IOS'].includes(channel.channelCode) && channel.platformCode === 'DEEPSEEK')))
const summaries = computed(() => {
  const groups = new Map()
  for (const row of rows.value) {
    const key = row.platformCode + ' ' + channelLabel(row.channelCode)
    const counts = groups.get(key) ?? { key, total: 0, done: 0, failed: 0 }
    counts.total++
    if (row.status === 'SUCCEEDED') counts.done++
    if (row.status === 'FAILED') counts.failed++
    groups.set(key, counts)
  }
  return [...groups.values()]
})

async function run(action) {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try {
    await action()
  } catch (failure) {
    error.value = ({
      400: '请检查所选题目和渠道。',
      401: '登录已过期，请重新登录。',
      403: '当前用户无权执行此操作。',
      404: '批次或证据不存在。',
      409: '所选渠道缺少可用的已授权设备会话，请刷新渠道状态后重试。',
    })[failure.response?.status] ?? '操作失败，请稍后重试。'
  } finally {
    busy.value = false
  }
}

function closeResult() {
  if (image.value) URL.revokeObjectURL(image.value)
  image.value = ''
  result.value = null
}

async function loadBatches() {
  const [, options] = await Promise.all([
    loadPage(),
    request.get(base, props.config),
  ])
  emit('batches-updated', options.data)
}

function loadPage(number = page.value) {
  return list.load(base + '/page', props.config, {}, number)
}

defineExpose({ refreshBatches: () => run(loadBatches) })

async function loadBatch(id) {
  const response = await request.get(base + '/' + id, props.config)
  closeResult()
  batchId.value = id
  rows.value = response.data
}

function submit() {
  run(async () => {
    const { data } = await request.post(base, {
      questionIds: selectedQuestions.value,
      channelIds: selectedChannels.value,
    }, props.config)
    await Promise.all([loadBatches(), loadBatch(data.batchId)])
  })
}

function showResult(row) {
  run(async () => {
    const path = base + '/' + batchId.value + '/results/' + row.resultId
    closeResult()
    result.value = (await request.get(path, props.config)).data
    if (result.value.screenshot) {
      const { data } = await request.get(path + '/screenshot', { ...props.config, responseType: 'blob' })
      if (mounted) image.value = URL.createObjectURL(data)
    }
  })
}

onMounted(() => run(async () => {
  await loadBatches()
  if (props.admin) {
    const { data } = await request.get('/brands/' + props.brand + '/questions', props.config)
    questions.value = data.filter(row => row.status === 'ACTIVE' && row.confirmedAt)
  }
}))
onBeforeUnmount(() => {
  mounted = false
  closeResult()
})
</script>

<template>
  <details class="device-collection">
    <summary>真实端采集与渠道结果</summary>
    <p v-if="error" role="alert">{{ error }}</p>
    <form v-if="admin" class="capture-form" @submit.prevent="submit">
      <fieldset class="choice-group" :disabled="busy">
        <legend>采集渠道</legend>
        <PlatformChannelCards v-if="deviceChannels.length" :channels="deviceChannels" v-slot="{ channels }">
          <div class="choice-list choice-list--stack">
            <label v-for="channel in channels" :key="channel.channelId" class="choice-option">
              <input v-model="selectedChannels" type="checkbox" :value="channel.channelId" :disabled="!isChannelReady(channel)">
              <span>{{ channelLabel(channel.channelCode) }}
                <small v-if="!isChannelReady(channel)">{{ channelStatusLabel(channel) }}</small>
              </span>
            </label>
          </div>
        </PlatformChannelCards>
        <p v-else>暂无支持设备采集的渠道。</p>
      </fieldset>
      <div class="capture-form-actions workspace-toolbar">
        <label class="toolbar-field">已确认问题
          <WorkspaceSelect v-model="selectedQuestions" multiple :disabled="busy" required aria-label="采集问题">
            <ElOption v-for="question in questions" :key="question.id" :value="question.id" :label="question.questionText" />
          </WorkspaceSelect>
        </label>
        <ElButton type="primary" native-type="submit" :disabled="busy || !selectedChannels.length || !selectedQuestions.length">
          创建采集批次
        </ElButton>
      </div>
    </form>
    <div class="capture-actions workspace-toolbar workspace-toolbar--center workspace-toolbar--split">
      <strong>采集批次</strong>
      <ElButton :disabled="busy" @click="run(async () => { await loadBatches(); if (batchId) await loadBatch(batchId) })">刷新</ElButton>
    </div>
    <ul v-if="batches.length">
      <li v-for="batch in batches" :key="batch.id">
        <ElButton link type="primary" :disabled="busy" @click="run(() => loadBatch(batch.id))">批次 {{ batch.id }}</ElButton>
        {{ batch.createdAt.replace('T', ' ') }} · {{ batch.total }} 条，成功 {{ batch.succeeded }}，失败 {{ batch.failed }}
      </li>
    </ul>
    <p v-else>暂无真实端采集批次。</p>
    <ListPagination :page="page" :total="total" :size="size" :disabled="busy" @change="run(() => loadPage($event))" />
    <section v-if="batchId">
      <h3>批次 {{ batchId }} 的渠道结果</h3>
      <ul>
        <li v-for="group in summaries" :key="group.key">
          {{ group.key }} · {{ group.total }} 条，成功 {{ group.done }}，失败 {{ group.failed }}
        </li>
      </ul>
      <table v-if="rows.length">
        <thead><tr><th>平台与渠道</th><th>问题</th><th>状态</th><th>证据</th></tr></thead>
        <tbody><tr v-for="row in rows" :key="row.taskId">
          <td>{{ row.platformCode }} {{ channelLabel(row.channelCode) }}
            <small v-if="row.captureMethod === 'MANUAL'"> · 人工采样</small>
          </td>
          <td>{{ row.question }}</td>
          <td>{{ statuses[row.status] }}<small v-if="outcomes[row.outcomeCode]"> · {{ outcomes[row.outcomeCode] }}</small>
            <small v-if="row.diagnostic"> · {{ captureDiagnosticLabel(row.diagnostic) }}</small></td>
          <td><ElButton v-if="row.resultId" link type="primary" :disabled="busy" @click="showResult(row)">查看</ElButton></td>
        </tr></tbody>
      </table>
    </section>
    <section v-if="result" class="capture-evidence">
      <div class="capture-actions workspace-toolbar workspace-toolbar--center workspace-toolbar--split"><h3 class="toolbar-title">回答与证据</h3><ElButton @click="closeResult">关闭</ElButton></div>
      <p class="capture-answer">{{ result.answer }}</p>
      <ul v-if="result.citations.length">
        <li v-for="citation in result.citations" :key="citation.url">
          <a :href="citation.url" target="_blank" rel="noopener noreferrer">{{ citation.snippet || citation.url }}</a>
        </li>
      </ul>
      <img v-if="image" :src="image" alt="本轮采集的回答截图">
    </section>
  </details>
</template>

<style scoped>
.device-collection { margin: 0 0 14px; padding: 10px 12px; border: 1px solid #d6deeb; }
.capture-form, .capture-actions { margin-top: 12px; }
.capture-form fieldset { margin-inline: 0; }
.capture-form-actions { margin-top: 12px; }
.capture-form-actions .toolbar-field { flex: 1 1 240px; }
.capture-evidence { margin-top: 12px; }
.capture-answer { white-space: pre-wrap; overflow-wrap: anywhere; }
.capture-evidence img { max-width: 100%; }
</style>

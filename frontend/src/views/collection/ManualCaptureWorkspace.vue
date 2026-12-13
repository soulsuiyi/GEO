<script setup>
import { beijingNowInput, formatBeijingTime } from '../../beijingTime.js'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElButton, ElOption } from 'element-plus'
import { request } from '../../api/request.js'
import { useListPage } from '../../api/listPage.js'
import ListPagination from '../../components/ListPagination.vue'
import { channelLabel } from '../../collectionChannels.js'

const props = defineProps({ brand: String, channels: Array, submitter: Boolean, reviewer: Boolean, config: Object })
const emit = defineEmits(['published'])
const path = '/brands/' + props.brand + '/manual-captures'
const list = useListPage()
const { rows, page, total, size } = list
const questions = ref([])
const status = ref('PENDING_REVIEW')
const detail = ref(null)
const image = ref('')
const note = ref('')
const busy = ref(false)
const error = ref('')
const showForm = ref(false)
const form = reactive({ questionId: '', channelId: '', capturedAt: '', answer: '', sources: '' })
const screenshot = ref(null)
let mounted = true

const states = { PENDING_REVIEW: '待审核', APPROVED: '已通过', REJECTED: '已驳回' }

async function run(action) {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try {
    await action()
  } catch (failure) {
    error.value = ({
      400: '请检查采样时间、回答或证据。驳回时须填写原因。',
      401: '登录已过期，请重新登录。',
      403: '当前角色无权执行此操作。',
      404: '采样单、题目或品牌不存在。',
      409: '采样单已审核，请刷新列表。',
    })[failure.response?.status] ?? '操作未完成，请稍后重试。'
  } finally {
    busy.value = false
  }
}

function close() {
  if (image.value) URL.revokeObjectURL(image.value)
  image.value = ''
  detail.value = null
  note.value = ''
}

function refresh(number = page.value) {
  const params = status.value ? { status: status.value } : {}
  return list.load(path + '/page', props.config, params, number)
}

function toggleForm() {
  showForm.value = !showForm.value
  if (showForm.value && !form.capturedAt) {
    form.capturedAt = beijingNowInput()
  }
}

function selectFile(event) {
  const file = event.target.files[0]
  screenshot.value = null
  if (!file) return
  if (file.type !== 'image/png' || file.size > 1_048_576) {
    error.value = '截图须为 1 MiB 以内的 PNG。'
    event.target.value = ''
    return
  }
  error.value = ''
  screenshot.value = file
}

function pngBase64(file) {
  if (!file) return Promise.resolve(null)
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(reader.result.split(',')[1])
    reader.onerror = reject
    reader.readAsDataURL(file)
  })
}

function submit() {
  const urls = form.sources.split(/\r?\n/).map(value => value.trim()).filter(Boolean)
  if (!urls.length && !screenshot.value) {
    error.value = '请提供至少一个引用链接或一张截图。'
    return
  }
  run(async () => {
    await request.post(path, {
      questionId: form.questionId, channelId: form.channelId,
      capturedAt: new Date(form.capturedAt + '+08:00').toISOString(), answer: form.answer,
      citations: [...new Set(urls)].map(url => ({ url })),
      screenshotPng: await pngBase64(screenshot.value),
    }, props.config)
    Object.assign(form, { questionId: '', channelId: '', capturedAt: '', answer: '', sources: '' })
    screenshot.value = null
    showForm.value = false
    status.value = 'PENDING_REVIEW'
    await refresh(1)
  })
}

function open(row) {
  run(async () => {
    close()
    const url = path + '/' + row.id
    const { data } = await request.get(url, props.config)
    if (!mounted) return
    detail.value = { ...row, ...data }
    if (data.screenshot) {
      const response = await request.get(url + '/screenshot', { ...props.config, responseType: 'blob' })
      if (mounted) image.value = URL.createObjectURL(response.data)
    }
  })
}

function review(decision) {
  if (decision === 'REJECTED' && !note.value.trim()) {
    error.value = '驳回时须填写原因。'
    return
  }
  run(async () => {
    await request.put(path + '/' + detail.value.id + '/review', { decision, note: note.value }, props.config)
    close()
    if (decision === 'APPROVED') emit('published')
    await refresh()
  })
}

onMounted(() => run(async () => {
  await refresh()
  if (props.submitter) {
    const { data } = await request.get('/brands/' + props.brand + '/questions', props.config)
    questions.value = data.filter(question => question.status === 'ACTIVE' && question.confirmedAt)
  }
}))

onBeforeUnmount(() => {
  mounted = false
  close()
})
</script>

<template>
  <details class="manual-captures">
    <summary>人工采样登记与审核</summary>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <div class="manual-actions workspace-toolbar workspace-toolbar--split workspace-toolbar--surface">
      <ElButton v-if="submitter" :type="showForm ? 'default' : 'primary'" :disabled="busy" @click="toggleForm">{{ showForm ? '收起表单' : '登记采样' }}</ElButton>
      <div class="toolbar-group">
        <label class="toolbar-field">审核状态
          <WorkspaceSelect v-model="status" :disabled="busy" @change="run(() => refresh(1))" aria-label="审核状态">
            <ElOption value="" label="全部" />
            <ElOption v-for="(label, key) in states" :key="key" :value="key" :label="label" />
          </WorkspaceSelect>
        </label>
        <ElButton :disabled="busy" @click="run(refresh)">刷新</ElButton>
      </div>
    </div>
    <form v-if="showForm && submitter" class="manual-form" @submit.prevent="submit">
      <label>已确认问题
        <WorkspaceSelect v-model="form.questionId" required aria-label="已确认问题">
          <ElOption v-for="question in questions" :key="question.id" :value="question.id" :label="question.questionText" />
        </WorkspaceSelect>
      </label>
      <label>真实端渠道
        <WorkspaceSelect v-model="form.channelId" required aria-label="真实端渠道">
          <ElOption v-for="channel in channels" :key="channel.channelId" :value="channel.channelId"
            :label="channel.platformName + ' ' + channelLabel(channel.channelCode)" />
        </WorkspaceSelect>
      </label>
      <label>实际采样时间（北京时间） <input v-model="form.capturedAt" type="datetime-local" required></label>
      <label>回答原文 <textarea v-model="form.answer" rows="5" maxlength="200000" required></textarea></label>
      <label>引用链接（每行一个） <textarea v-model="form.sources" rows="2"></textarea></label>
      <label>PNG 截图（最多 1 MiB） <input type="file" accept="image/png" @change="selectFile"></label>
      <div><ElButton type="primary" native-type="submit" :loading="busy">提交审核</ElButton></div>
    </form>
    <div class="manual-table" v-if="rows.length">
      <table>
        <thead><tr><th>采样单</th><th>平台 / 渠道</th><th>问题</th><th>采样时间（北京时间）</th><th>审核结果</th><th>操作</th></tr></thead>
        <tbody><tr v-for="row in rows" :key="row.id">
          <td>{{ row.id }}</td><td>{{ row.platform }} / {{ channelLabel(row.channelCode) }}</td>
          <td>{{ row.question }}</td><td>{{ formatBeijingTime(row.capturedAt) }}</td>
          <td>{{ states[row.status] }} <span v-if="row.reviewNote">· {{ row.reviewNote }}</span>
            <small v-if="row.batchId"> · 批次 {{ row.batchId }}</small>
          </td>
          <td><ElButton link type="primary" :disabled="busy" @click="open(row)">查看证据</ElButton></td>
        </tr></tbody>
      </table>
    </div>
    <p v-else>暂无对应状态的采样单。</p>
    <ListPagination :page="page" :total="total" :size="size" :disabled="busy" @change="run(() => refresh($event))" />
    <section v-if="detail">
      <div class="manual-actions workspace-toolbar workspace-toolbar--center workspace-toolbar--split"><h3 class="toolbar-title">采样单 {{ detail.id }} 的证据</h3><ElButton :disabled="busy" @click="close">关闭</ElButton></div>
      <p class="manual-answer">{{ detail.answer }}</p>
      <ul v-if="detail.citations.length"><li v-for="citation in detail.citations" :key="citation.url">{{ citation.url }}</li></ul>
      <img v-if="image" :src="image" alt="人工采样截图">
      <div v-if="reviewer && detail.status === 'PENDING_REVIEW'" class="manual-actions workspace-toolbar">
        <label class="toolbar-field">审核意见 <input v-model="note" maxlength="1000" placeholder="驳回时必填"></label>
        <ElButton type="primary" :disabled="busy" @click="review('APPROVED')">通过并发布</ElButton>
        <ElButton type="danger" :disabled="busy" @click="review('REJECTED')">驳回</ElButton>
      </div>
    </section>
  </details>
</template>

<style scoped>
.manual-captures { margin: 0 0 14px; padding: 10px 12px; border: 1px solid #d6deeb; }
.manual-actions { margin: 12px 0; }
.manual-form { display: grid; gap: 8px; margin-bottom: 12px; }
.manual-form label { display: grid; gap: 4px; }
.manual-table { overflow-x: auto; }
.manual-answer { white-space: pre-wrap; overflow-wrap: anywhere; }
.manual-captures img { max-width: 100%; }
</style>

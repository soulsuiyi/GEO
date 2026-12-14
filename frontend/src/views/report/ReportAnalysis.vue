<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElButton, ElTag } from 'element-plus'
import { formatBeijingTime } from '../../beijingTime.js'
import CitationEvidenceList from '../../components/CitationEvidenceList.vue'
import AnswerReview from './AnswerReview.vue'

const props = defineProps({ api: Object, report: Number, evidence: Array, canReview: Boolean, gapWriter: Boolean })
const emit = defineEmits(['gap', 'updated'])
const opened = ref(new Set())
const analysis = ref(null)
const error = ref('')
const saving = ref(false)
const running = ref(false)
const progress = ref('')
const preview = ref(false)
const candidates = computed(() => visible.value.filter(row => eligible(row.id)))
const eligible = id => {
  const review = byResult.value.get(id)
  return review && !review.reviewedAt && review.suggestion?.model === 'LOCAL'
}
let stop = false
let mounted = true
onBeforeUnmount(() => { mounted = false; stop = true })

async function suggest(rows) {
  if (!props.canReview || running.value || saving.value || !rows.length) return
  if (!window.confirm('将向配置的核验模型发送 ' + rows.length + ' 条回答及相关品牌、问题、事实和引用片段，可能产生费用。确认分析？')) return
  running.value = true
  stop = false
  error.value = ''
  let success = 0
  let failed = 0
  try {
    // 逐条串行提交。离开报告或停止后不再发送下一条，已完成的建议可继续读取。
    for (const row of rows) {
      if (stop) break
      progress.value = '分析中 ' + (success + failed + 1) + ' / ' + rows.length
      try {
        await props.api.suggest(props.report, row.id)
        success++
      } catch (e) {
        failed++
        if (![409, 413].includes(e.response?.status)) {
          error.value = '分析服务不可用或证据校验失败，已停止后续请求。'
          break
        }
      }
    }
    if (stop && !mounted) return
    const failure = error.value
    await load()
    if (failure) error.value = failure
    preview.value = true
    progress.value = '已生成 ' + success + ' 条 · 未生成 ' + failed + ' 条 · 未执行 ' + (rows.length - success - failed) + ' 条'
  } finally {
    running.value = false
  }
}
const pendingOnly = ref(false)
const search = ref('')
const byResult = computed(() => new Map(analysis.value?.reviews?.map(row => [row.resultId, row])))
const pending = review => !review?.reviewedAt || review.facts.some(f => f.verdict === 'PENDING')
  || review.citations.some(c => c.status === 'PENDING')
const visible = computed(() => props.evidence.filter(row => (!pendingOnly.value || pending(byResult.value.get(row.id)))
  && [row.platform, row.questionSnapshot, row.answerFullText].some(text => text?.includes(search.value.trim()))))
const metrics = [
  ['提及率', 'mentionRate', 'mentioned', 'questions'], ['推荐率', 'recommendationRate', 'recommended', 'questions'],
  ['事实准确率', 'accuracy', 'correct', 'facts'], ['引用有效率', 'validity', 'valid', 'citations'],
]
async function load() {
  error.value = ''
  try {
    analysis.value = (await props.api.analysis(props.report)).data
  } catch {
    error.value = '分析暂时不可用，仍可查阅原文。'
  }
}
async function save(id, data) {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try {
    await props.api.review(props.report, id, data)
    const [stats, daily] = await Promise.all([props.api.analysis(props.report), props.api.trends()])
    analysis.value = stats.data
    // 引用序号与原文接口按同一顺序返回，核验只更新状态，避免重新下载整批回答。
    const rows = props.evidence.map(row => {
      const checked = byResult.value.get(row.id)?.citations
      if (!checked?.length) return row
      return { ...row, citations: row.citations.map((item, i) =>
        ({ ...item, verificationStatus: checked[i]?.status ?? item.verificationStatus })) }
    })
    emit('updated', rows, daily.data)
  } catch (e) {
    error.value = e.response?.status === 409 ? '核验记录已更新，请刷新报告后重试。' : '无法保存或刷新核验，请重新打开报告核对。'
  } finally {
    saving.value = false
  }
}
onMounted(load)
</script>

<template>
  <section class="analysis">
    <h3>GEO 诊断评分</h3>
    <div v-if="analysis?.preliminary" class="tools">
      <ElButton :type="preview ? 'default' : 'primary'" @click="preview = false">人工核验</ElButton>
      <ElButton :type="preview ? 'primary' : 'default'" @click="preview = true">自动初评</ElButton>
      <small v-if="preview">识别目标「{{ analysis.target }}」 · 人工结论优先，其余使用 AI 建议或本地匹配。初评不写入正式趋势。</small>
    </div>
    <article v-for="m in (preview ? analysis?.preliminary : analysis?.platforms)" :key="m.platform" class="metrics">
      <header><strong>{{ m.platform }} · {{ m.layer }}</strong>
        <ElTag v-if="m.pending + m.pendingFacts + m.pendingCitations" type="warning">待核验</ElTag>
        <span v-if="m.score == null">暂缺{{ !m.facts && !m.citations ? '事实和引用' : !m.facts ? '事实' : '引用' }}样本</span>
        <strong v-else>{{ preview ? '初评' : m.pending + m.pendingFacts + m.pendingCitations ? '暂定' : '评分' }} {{ m.score }} 分 · {{ m.grade }}</strong>
      </header>
      <div class="rates">
        <div v-for="[label, rate, hits, total] in metrics" :key="rate">
          {{ label }}<strong>{{ m[rate] == null ? '无样本' : m[rate] + '%' }}</strong>
          <small>{{ m[hits] }} / {{ m[total] }}</small>
        </div>
      </div>
      <footer>失败 {{ m.failed }} 题 · 待核验回答 {{ m.pending }} 条 · 待核验事实 {{ m.pendingFacts }} 条 · 待核验引用 {{ m.pendingCitations }} 条 · 已覆盖 {{ m.categories }} 类问题</footer>
    </article>
    <details><summary>统计口径与评分规则 · {{ analysis?.version }}</summary>
      <p>提及、推荐按全部监测题去重，含失败题。事实和引用按全部快照项计算，待核验项也计入分母。缺少任一分母时暂不评分。</p>
      <p>品牌认知占 20%（提及率、有已核验的有效引用得 100 分），决策获客占 40%（推荐率、事实准确率），场景转化占 40%（引用有效率、成功回答每类 25 分，最高 100 分）。各维度内两项等权。</p>
    </details>
    <h3>回答与引用证据 · {{ visible.length }} / {{ evidence.length }}</h3>
    <div class="tools"><input v-model="search" type="search" aria-label="检索证据" placeholder="搜索平台、问题或回答">
      <ElButton :type="pendingOnly ? 'primary' : 'default'" :aria-pressed="pendingOnly" @click="pendingOnly = !pendingOnly">仅看待核验</ElButton>
    </div>
    <div v-if="canReview && analysis" class="tools">
      <ElButton v-if="running" @click="stop = true">停止后续分析</ElButton>
      <ElButton v-else-if="analysis.aiEnabled" type="primary" :disabled="!candidates.length || saving"
        @click="suggest(candidates)">AI 分析筛选结果（{{ candidates.length }}）</ElButton>
      <small v-else>当前使用本地匹配。独立核验模型未启用。</small>
      <span role="status">{{ progress }}</span>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-if="!visible.length" class="empty">没有符合条件的回答</p>
    <details v-for="row in visible" :key="row.id" class="answer" @toggle="$event.target.open && opened.add(row.id)">
      <summary>{{ row.platform }} · {{ row.questionSnapshot }}
        <ElTag v-if="byResult.has(row.id)" :type="pending(byResult.get(row.id)) ? 'warning' : 'success'">
          {{ pending(byResult.get(row.id)) ? '待核验' : '已核验' }}
        </ElTag>
      </summary>
      <small>回答 #{{ row.id }} · {{ row.modelVersion }} · {{ formatBeijingTime(row.capturedAt) }}</small>
      <p class="original">{{ row.answerFullText }}</p>
      <ElButton v-if="canReview && analysis?.aiEnabled && eligible(row.id)" :disabled="running || saving"
        @click="suggest([row])">AI 分析此回答</ElButton>
      <AnswerReview v-if="opened.has(row.id) && byResult.has(row.id)" :key="byResult.get(row.id).reviewedAt || 'new'"
        :review="byResult.get(row.id)" :sources="row.citations || []" :editable="canReview" :busy="saving || running"
        @save="save(row.id, $event)" />
      <CitationEvidenceList v-else-if="!byResult.has(row.id)" :citations="row.citations || []" />
      <ElButton v-if="gapWriter" @click="emit('gap', row)">记录缺口</ElButton>
    </details>
  </section>
</template>

<style scoped>
.analysis { display: grid; gap: 10px; margin: 16px 0; min-width: 0; }
.metrics,.answer { padding: 14px 16px; background: white; border: 1px solid #dae4f2; border-radius: 10px; overflow-wrap: anywhere; }
.metrics header,.tools { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.metrics header strong:last-child { margin-left:auto; color:#2455b6; }
.rates { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(142px,100%),1fr)); gap:10px; margin:14px 0; }
.rates div { padding:12px; background:#f5f8fd; border-radius:8px; }
.rates strong { display:block; font-size:20px; color:#142949; }
footer,small,.rates div { color:#526682; font-size:13px; }
summary { cursor:pointer; font-weight:600; }
.answer[open] summary { margin-bottom:12px; }
.original { white-space:pre-wrap; max-height:360px; overflow:auto; line-height:1.7; }
.tools input { max-width:100%; }
</style>

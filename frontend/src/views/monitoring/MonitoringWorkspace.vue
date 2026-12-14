<script setup>
import ApiBatchProgress from './ApiBatchProgress.vue'
import BrandSelect from '../../components/BrandSelect.vue'
import DiagnosisForm from '../diagnosis/DiagnosisForm.vue'
import { formatBeijingTime } from '../../beijingTime.js'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'
import { computed, onMounted, ref } from 'vue'
import { ElButton, ElTag, ElOption } from 'element-plus'
import { listBrands } from '../../api/brands.js'
import { monitoringApi } from '../../api/monitoring.js'
import { useListPage } from '../../api/listPage.js'
import ListPagination from '../../components/ListPagination.vue'
import { channelLabel, channelStatusLabel, isChannelReady } from '../../collectionChannels.js'
import PlatformChannelCards from '../../components/PlatformChannelCards.vue'
import CitationEvidenceList from '../../components/CitationEvidenceList.vue'
import DeviceCaptureWorkspace from '../collection/DeviceCaptureWorkspace.vue'
import ManualCaptureWorkspace from '../collection/ManualCaptureWorkspace.vue'
import ReportAnalysis from '../report/ReportAnalysis.vue'
import AutoReviewControl from './AutoReviewControl.vue'
import ReportSummary from '../report/ReportSummary.vue'

const props=defineProps({kind:String,role:String,config:Object})
const brands=ref([])
const brand=ref('')
const reportList = useListPage()
const { rows: reports, page: reportPage, total: reportTotal, size: reportSize } = reportList
const plans=ref([])
const trends=ref([])
const detail=ref(null)
const progress = ref(null)

async function showRun(data) {
  if (data.batchId) {
    detail.value = null
    await progress.value?.refresh()
    plans.value = (await api.value.plans()).data
    return
  }
  await load()
  await open(data.reportId)
}
const options=ref({mode:'DISABLED',platforms:[]})
const realChannels=ref([])
const deviceCapture=ref(null)
const webBatches=ref([])
const sameQuestionsBatch=ref('')
const platformIds=ref([])
const questionLimit=ref(1)
const failures=ref([])
const failureView = ref(0)
const evidence=ref([])
const gaps=ref([])
const gapForm=ref(null)
const form=ref(null)
const busy=ref(false)
const error=ref('')
const writer=computed(()=>['ENTERPRISE_ADMIN','OPERATOR'].includes(props.role))
const captureReviewer=computed(()=>['ENTERPRISE_ADMIN','REVIEWER'].includes(props.role))
const gapWriter=computed(()=>writer.value || props.role==='REVIEWER')
const gapTypes={NOT_SEEN:'没看见',NOT_UNDERSTOOD:'没看懂',NOT_TRUSTED:'不相信',NOT_ANSWERED:'不是答案'}
const api = computed(() => monitoringApi(brand.value, props.config))
const isDiagnosis=computed(()=>props.kind==='diagnosis')
const selectedBrand=computed(()=>brands.value.find(item=>String(item.id)===brand.value))
const summary=computed(()=>detail.value?.metricsSnapshot ? JSON.parse(detail.value.metricsSnapshot) : [])
const isApiReport=computed(()=>detail.value?.ruleVersion==='API-CAPTURE-V1')
const pct=value=>value===null || value===undefined ? '无样本' : value+'%'
async function run(action) {
  if(busy.value)return
  busy.value=true
  error.value=''
  try{ await action() }
  catch(failure){
    error.value=({
      401:'登录已失效，请重新登录。',403:'当前角色无权执行此操作。',404:'记录不存在或品牌不可用。',
      409:'请检查题集、渠道和计划状态，已有批次执行时请勿重复启动。',
      503:'当前采集模式未启用。',400:'请核对所选平台、题量或监控计划配置。',
    })[failure.response?.status] || '服务暂不可用，请稍后重试。'
  } finally {busy.value=false}
}
async function load(resetOptions=false){
  if(!brand.value) return
  if(resetOptions){
    const [diagnosis, availability] = await api.value.options()
    options.value=diagnosis.data
    realChannels.value=availability.data
    platformIds.value=[]
    questionLimit.value=1
    sameQuestionsBatch.value=''
  }
  const data=await Promise.all([
    api.value.plans(),
    api.value.trends(),
    loadReports(),
  ])
  plans.value=data[0].data
  trends.value=data[1].data
}
function loadReports(number = reportPage.value) {
  return reportList.load(api.value.reportPage, props.config, { monitoring: !isDiagnosis.value }, number)
}
async function open(id){
  const data=await api.value.report(id)
  detail.value=data[0].data
  evidence.value=data[1].data
  gaps.value=data[2].data
  failures.value=data[3].data
  failureView.value++
  gapForm.value=null
}

const citationsFor = row => row.citations ?? (row.sourceUrl || row.citedSnippet
  ? [{ url: row.sourceUrl, snippet: row.citedSnippet }] : [])
function selectBrand(value){
  run(async()=>{
    brand.value=value
    webBatches.value=[]
    detail.value=null
    evidence.value=[]
    gaps.value=[]
    failures.value=[]
    gapForm.value=null
    reportList.reset()
    plans.value=[]
    trends.value=[]
    form.value=null
    await load(true)
  })
}
function diagnose(){
  run(async()=>{
    const response=await api.value.diagnose({
      platformIds:platformIds.value,
      questionLimit:options.value.mode==='API' && !sameQuestionsBatch.value ? questionLimit.value : null,
      webBatchId:sameQuestionsBatch.value || null,
    })
    await showRun(response.data)
  })
}
function startPlan(reportId){
  form.value={name:reportId ? '诊断报告 '+reportId+' 持续监测' : '',sourceReportId:reportId,intervalDays:1,platformIds:[],questionLimit:1}
}
function savePlan(){
  run(async()=>{
    await api.value.createPlan(form.value)
    form.value=null
    await load()
  })
}
function toggle(plan){
  run(async()=>{
    await api.value.changeStatus(plan.id, plan.status === 'ACTIVE' ? 'PAUSED' : 'ACTIVE')
    await progress.value?.refresh()
    await load()
  })
}
function runPlan(plan){
  run(async()=>{
    const result=await api.value.runPlan(plan.id)
    await showRun(result.data)
  })
}

function recordGap(row){
  gapForm.value={resultId:row.id,gapType:'NOT_SEEN',description:'',evidenceExcerpt:row.answerFullText.slice(0,240)}
}

function saveGap(){
  run(async()=>{
    await api.value.addGap(detail.value.id, gapForm.value)
    await open(detail.value.id)
  })
}
onMounted(()=>run(async()=>{
  brands.value=(await listBrands(props.config)).data
  brand.value=String(brands.value.find(b=>b.status==='ACTIVE')?.id ?? '')
  await load(true)
}))
</script>

<template>
  <div class="page-heading workspace-toolbar workspace-toolbar--center">
    <h1>{{ isDiagnosis ? 'AI 可见度诊断' : 'GEO 效果监测' }}</h1>
    <BrandSelect :brands="brands" :model-value="brand" :disabled="busy" @change="selectBrand" />
  </div>
  <p v-if="error" class="error" role="alert">{{ error }}</p>
  <p v-if="!brand">请先创建或选择品牌。</p>
  <template v-else>
    <section class="diagnosis-card">
      <div class="toolbar workspace-toolbar workspace-toolbar--center">
        <p v-if="isDiagnosis && (selectedBrand?.domain || selectedBrand?.mainBusiness || selectedBrand?.mainRegion)">
          {{ [selectedBrand.domain, selectedBrand.mainBusiness, selectedBrand.mainRegion].filter(Boolean).join(' · ') }}
        </p>
        <ElTag v-if="options.mode==='SIMULATED'" type="warning">模拟采集</ElTag>
        <ElTag v-else-if="options.mode==='API'" type="success">真实 API 采集</ElTag>
        <ElTag v-else type="info">采集未启用</ElTag>
        <AutoReviewControl v-if="role === 'ENTERPRISE_ADMIN' && options.mode === 'API'"
          :key="brand" :api="api" :brand-name="selectedBrand?.name" />
        <ElButton v-if="writer && !isDiagnosis" type="primary" :disabled="busy || !options.platforms.length" @click="startPlan(null)">创建监控计划</ElButton>
      </div>
      <DiagnosisForm v-if="writer && isDiagnosis && options.platforms.length" :busy="busy" :options="options"
        :web-batches="webBatches" v-model:platform-ids="platformIds" v-model:question-limit="questionLimit"
        v-model:same-questions-batch="sameQuestionsBatch" @diagnose="diagnose" />
    </section>
    <ApiBatchProgress ref="progress" :key="brand" :api="api" :monitoring="!isDiagnosis" :writer="writer"
      :busy="busy" @report="id => run(() => open(id))" @completed="run(() => loadReports(1))" />
    <details v-if="realChannels.length" class="platform-options">
      <summary>真实端渠道准备状态</summary>
      <PlatformChannelCards :channels="realChannels" v-slot="{ channels }">
        <ul class="channel-status-list">
          <li v-for="channel in channels" :key="channel.channelId">
            <strong>{{ channelLabel(channel.channelCode) }}</strong>
            <span :class="{ 'channel-ready': isChannelReady(channel) }">{{ channelStatusLabel(channel) }}</span>
          </li>
        </ul>
      </PlatformChannelCards>
    </details>
    <ManualCaptureWorkspace v-if="writer || captureReviewer" :key="brand" :brand="brand" :channels="realChannels"
      :submitter="writer" :reviewer="captureReviewer" :config="config" @published="deviceCapture?.refreshBatches()" />
    <DeviceCaptureWorkspace ref="deviceCapture" :key="brand" :brand="brand" :channels="realChannels"
      :admin="role === 'ENTERPRISE_ADMIN'" :config="config" @batches-updated="webBatches = $event.filter(batch => batch.web)" />
    <form v-if="form" class="editor" @submit.prevent="savePlan">
      <label>计划名称<input v-model="form.name" maxlength="150" required></label>
      <label>间隔天数<input v-model.number="form.intervalDays" type="number" min="1" max="30" required></label>
      <p v-if="form.sourceReportId">沿用诊断报告中的题集与渠道。</p>
      <fieldset v-else class="platform-options choice-group" :disabled="busy">
        <legend>检测平台</legend>
        <div class="choice-list">
          <label v-for="platform in options.platforms" :key="platform.id" class="choice-option">
            <input v-model="form.platformIds" type="checkbox" :value="platform.id">
            <span>{{ platform.name }}</span>
          </label>
        </div>
        <label v-if="options.mode==='API'">本轮题量
          <input v-model.number="form.questionLimit" type="number" min="1" max="100" required>
        </label>
      </fieldset>
      <div class="actions"><ElButton native-type="submit" type="primary" :loading="busy" :disabled="!form.sourceReportId && !form.platformIds.length">保存计划</ElButton><ElButton @click="form=null">取消</ElButton></div>
    </form>
    <template v-if="!isDiagnosis">
      <h2>监控计划</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>名称</th><th>间隔</th><th>下次运行（北京时间）</th><th>状态</th><th v-if="writer">操作</th></tr></thead>
        <tbody>
          <tr v-for="plan in plans" :key="plan.id"><td>{{ plan.name }}</td><td>{{ plan.intervalDays }} 天</td><td>{{ formatBeijingTime(plan.nextRunAt) }}</td><td>{{ plan.status==='ACTIVE'?'启用':'暂停' }}</td>
            <td v-if="writer"><ElButton text :disabled="busy" @click="toggle(plan)">{{ plan.status==='ACTIVE'?'暂停':'启用' }}</ElButton>
              <ElButton v-if="plan.status==='ACTIVE'" text :disabled="busy" @click="runPlan(plan)">立即运行</ElButton></td></tr>
          <tr v-if="!plans.length"><td colspan="5" class="empty">暂无监控计划</td></tr>
        </tbody>
      </table></div>
      <h2>近 30 天指标趋势</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>日期（北京时间）</th><th>平台</th><th>来源层</th><th>问题数</th><th>提及率</th><th>推荐率</th><th>待核验回答</th></tr></thead>
        <tbody><tr v-for="row in trends" :key="row.day+row.platform+row.sourceLayer+row.simulated">
          <td>{{ row.day }}</td><td>{{ row.platform }}</td><td>{{ row.simulated ? "模拟 · " : "真实 · " }}{{ row.sourceLayer }}</td><td>{{ row.samples }}</td>
          <td>{{ pct(row.samples ? Math.round(row.mentioned*10000/row.samples)/100 : null) }}</td>
          <td>{{ pct(row.samples ? Math.round(row.recommended*10000/row.samples)/100 : null) }}</td>
          <td>{{ row.simulated ? '—' : row.pending }}</td>
        </tr><tr v-if="!trends.length"><td colspan="7" class="empty">暂无趋势数据</td></tr></tbody>
      </table></div>
    </template>
    <h2>{{ isDiagnosis ? '诊断历史' : '监测报告' }}</h2>
    <div class="table-wrap"><table>
      <thead><tr><th>编号</th><th>采集批次</th><th>生成时间（北京时间）</th><th>操作</th></tr></thead>
      <tbody><tr v-for="row in reports" :key="row.id">
        <td>{{ row.id }}</td><td>{{ row.batchId }}</td><td>{{ formatBeijingTime(row.createdAt) }}</td>
        <td><ElButton text :disabled="busy" @click="run(()=>open(row.id))">查看报告</ElButton></td>
      </tr><tr v-if="!reports.length"><td colspan="4" class="empty">暂无报告</td></tr></tbody>
    </table></div>
    <ListPagination :page="reportPage" :total="reportTotal" :size="reportSize" :disabled="busy" @change="run(() => loadReports($event))" />
    <section v-if="detail">
      <div class="page-heading workspace-toolbar workspace-toolbar--center">
        <div class="report-heading">
          <h2>报告 {{ detail.id }}</h2>
          <ElTag :type="isApiReport ? 'success' : 'warning'">{{ isApiReport ? '真实 API 采集' : '模拟采集' }}</ElTag>
        </div>
        <ElButton v-if="writer && !detail.planId" :disabled="busy" @click="startPlan(detail.id)">转为持续监控</ElButton>
      </div>
      <ReportSummary :key="failureView" :is-api-report="isApiReport" :summary="summary" :failures="failures"
        :brand="brand" :detail="detail" :evidence="evidence" :web-batches="webBatches" :config="config" />
      <ReportAnalysis v-if="isApiReport" :key="failureView" :api="api" :report="detail.id"
        :evidence="evidence" :can-review="['ENTERPRISE_ADMIN','REVIEWER'].includes(role)" :gap-writer="gapWriter"
        @gap="recordGap" @updated="(rows, daily) => { evidence = rows; trends = daily }" />
      <template v-else>
      <h2>回答与引用证据</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>平台 / 来源</th><th>问题与回答</th><th>引用片段</th><th v-if="gapWriter">操作</th></tr></thead>
        <tbody><tr v-for="row in evidence" :key="row.id"><td>{{ row.platform }} / {{ row.sourceLayer }}</td>
          <td><strong>{{ row.questionSnapshot }}</strong><p>{{ row.answerFullText }}</p></td>
          <td><CitationEvidenceList :citations="citationsFor(row)" /></td>
          <td v-if="gapWriter"><ElButton text :disabled="busy" @click="recordGap(row)">记录缺口</ElButton></td></tr>
          <tr v-if="!evidence.length"><td :colspan="gapWriter ? 4 : 3" class="empty">本批次暂无成功回答</td></tr>
        </tbody>
      </table></div>
      </template>
      <form v-if="gapForm" class="editor" @submit.prevent="saveGap">
        <label>缺口类型<WorkspaceSelect v-model="gapForm.gapType" aria-label="缺口类型">
          <ElOption v-for="(name,key) in gapTypes" :key="key" :value="key" :label="name" />
        </WorkspaceSelect></label>
        <label>说明<input v-model="gapForm.description" maxlength="4000" required></label>
        <label>原文摘录<input v-model="gapForm.evidenceExcerpt" maxlength="4000" required></label>
        <div class="actions"><ElButton native-type="submit" type="primary" :loading="busy">保存缺口</ElButton><ElButton @click="gapForm=null">取消</ElButton></div>
      </form>
      <h2 v-if="gaps.length">缺口记录</h2>
      <p v-for="gap in gaps" :key="gap.id">
        {{ gapTypes[gap.gapType] }} · {{ gap.description }} · {{ gap.evidenceExcerpt }}
      </p>
    </section>
  </template>
</template>

<style scoped>
.toolbar { margin-bottom: 16px; }
h2 { font-size:17px; margin:16px 0 10px; }
td p { margin:6px 0 0; color:#526686; overflow-wrap:anywhere; }
.platform-options { margin: 0 0 14px; }
.platform-options:not(.choice-group) { padding: 8px 12px; border: 1px solid #d6deeb; }
.channel-status-list { margin: 0; padding: 0; list-style: none; }
.channel-status-list li { display: grid; gap: 2px; padding: 6px 0; font-size: 13px; }
.channel-status-list li + li { border-top: 1px solid #edf1f7; }
.channel-status-list strong { color: #324666; font-weight: 500; }
.channel-status-list span { color: #536782; font-size: 12px; }
.channel-status-list .channel-ready { color: #206243; }
.report-heading { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; }
.report-heading h2 { margin: 0; }
</style>

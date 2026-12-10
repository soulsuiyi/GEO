<script setup>
import { formatBeijingTime } from '../beijingTime.js'
import WorkspaceSelect from './WorkspaceSelect.vue'
import { computed, onMounted, ref } from 'vue'
import { ElButton, ElTag, ElOption } from 'element-plus'
import { request } from '../api/request.js'
import { useListPage } from '../api/listPage.js'
import ListPagination from './ListPagination.vue'
import { channelLabel, channelStatusLabel, isChannelReady } from '../collectionChannels.js'
import PlatformChannelCards from './PlatformChannelCards.vue'
import CitationEvidenceList from './CitationEvidenceList.vue'
import DeviceCaptureWorkspace from './DeviceCaptureWorkspace.vue'
import ManualCaptureWorkspace from './ManualCaptureWorkspace.vue'
import ChannelComparisonWorkspace from './ChannelComparisonWorkspace.vue'

const props=defineProps({kind:String,role:String,config:Object})
const brands=ref([])
const brand=ref('')
const reportList = useListPage()
const { rows: reports, page: reportPage, total: reportTotal, size: reportSize } = reportList
const plans=ref([])
const trends=ref([])
const detail=ref(null)
const options=ref({mode:'DISABLED',platforms:[]})
const realChannels=ref([])
const deviceCapture=ref(null)
const webBatches=ref([])
const sameQuestionsBatch=ref('')
const platformIds=ref([])
const questionLimit=ref(1)
const failures=ref([])
const failurePanel = ref(null)
const failureHeading = ref(null)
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
const base=computed(()=>'/brands/'+brand.value+'/monitoring')
const params=computed(()=>({...props.config,timeout:180000}))
const isDiagnosis=computed(()=>props.kind==='diagnosis')
const selectedBrand=computed(()=>brands.value.find(item=>String(item.id)===brand.value))
const summary=computed(()=>detail.value?.metricsSnapshot ? JSON.parse(detail.value.metricsSnapshot) : [])
const isApiReport=computed(()=>detail.value?.ruleVersion==='API-CAPTURE-V1')
const invalidQuestionLimit=computed(()=>options.value.mode==='API' && !sameQuestionsBatch.value &&
  (!Number.isInteger(questionLimit.value) || questionLimit.value<1 || questionLimit.value>10))
const statuses={SUCCEEDED:'成功',PARTIAL:'部分失败',FAILED:'失败'}
const statusTypes = { SUCCEEDED: 'success', PARTIAL: 'warning', FAILED: 'danger' }
const failureLabels={API_CHANNEL_DISABLED:'渠道已停用或已更换采集实现',API_KEY_MISSING:'未配置平台密钥',API_TIMEOUT:'调用超时',API_EMPTY_ANSWER:'平台未返回回答',API_RESPONSE_ERROR:'响应格式异常',API_NETWORK_ERROR:'连接异常',API_ENDPOINT_INVALID:'端点配置无效',API_CONFIGURATION_INVALID:'接口配置无效',API_INTERRUPTED:'调用中断',API_HTTP_401:'鉴权失败',API_HTTP_429:'平台限流',API_PLAN_PAUSED:'计划已暂停',API_BATCH_TIMEOUT:'达到批次时限'}
const pct=value=>value===null || value===undefined ? '无样本' : value+'%'

async function run(action) {
  if(busy.value)return
  busy.value=true
  error.value=''
  try{ await action() }
  catch(failure){
    error.value=({
      401:'登录已失效，请重新登录。',403:'当前角色无权执行此操作。',404:'记录不存在或品牌不可用。',
      409:'未找到可执行的题集，或计划已暂停。请检查问题库与计划状态。',
      503:'当前采集模式未启用。',400:'请核对所选平台、题量或监控计划配置。',
    })[failure.response?.status] || '服务暂不可用，请稍后重试。'
  } finally {busy.value=false}
}
async function load(resetOptions=false){
  if(!brand.value) return
  if(resetOptions){
    const [diagnosis, availability] = await Promise.all([
      request.get(base.value+'/diagnosis-options',props.config),
      request.get('/brands/'+brand.value+'/collection-channel-availability',props.config),
    ])
    options.value=diagnosis.data
    realChannels.value=availability.data
    platformIds.value=[]
    questionLimit.value=1
    sameQuestionsBatch.value=''
  }
  const data=await Promise.all([
    request.get(base.value+'/plans',props.config),
    request.get(base.value+'/trends',props.config),
    loadReports(),
  ])
  plans.value=data[0].data
  trends.value=data[1].data
}
function loadReports(number = reportPage.value) {
  return reportList.load(base.value + '/reports/page', props.config, { monitoring: !isDiagnosis.value }, number)
}
async function open(id){
  const data=await Promise.all([
    request.get(base.value+'/reports/'+id,props.config),
    request.get(base.value+'/reports/'+id+'/results',props.config),
    request.get(base.value+'/reports/'+id+'/gaps',props.config),
    request.get(base.value+'/reports/'+id+'/failures',props.config),
  ])
  detail.value=data[0].data
  evidence.value=data[1].data
  gaps.value=data[2].data
  failures.value=data[3].data
  failureView.value++
  gapForm.value=null
}

function showFailures() {
  if (!failurePanel.value) return
  failurePanel.value.open = true
  failureHeading.value?.focus({ preventScroll: true })
  failureHeading.value?.scrollIntoView({ block: 'start' })
}

const failureReason = code => failureLabels[code] || code || '未记录原因'
const citationsFor = row => row.citations ?? (row.sourceUrl || row.citedSnippet
  ? [{ url: row.sourceUrl, snippet: row.citedSnippet }] : [])
const requestDuration = milliseconds => milliseconds == null ? '未记录耗时'
  : milliseconds < 1000 ? milliseconds + ' 毫秒' : (milliseconds / 1000).toFixed(3) + ' 秒'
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
    const response=await request.post(base.value+'/diagnoses',{
      platformIds:platformIds.value,
      questionLimit:options.value.mode==='API' && !sameQuestionsBatch.value ? questionLimit.value : null,
      webBatchId:sameQuestionsBatch.value || null,
    },params.value)
    await load()
    await open(response.data.reportId)
  })
}
function startPlan(reportId){
  form.value={name:reportId ? '诊断报告 '+reportId+' 持续监测' : '',sourceReportId:reportId,intervalDays:1,platformIds:[],questionLimit:1}
}
function savePlan(){
  run(async()=>{
    await request.post(base.value+'/plans',form.value,props.config)
    form.value=null
    await load()
  })
}
function toggle(plan){
  run(async()=>{
    await request.patch(base.value+'/plans/'+plan.id+'/status',{status:plan.status==='ACTIVE'?'PAUSED':'ACTIVE'},props.config)
    await load()
  })
}
function runPlan(plan){
  run(async()=>{
    const result=await request.post(base.value+'/plans/'+plan.id+'/runs',{},params.value)
    await load()
    await open(result.data.reportId)
  })
}

function recordGap(row){
  gapForm.value={resultId:row.id,gapType:'NOT_SEEN',description:'',evidenceExcerpt:row.answerFullText.slice(0,240)}
}

function saveGap(){
  run(async()=>{
    await request.post(base.value+'/reports/'+detail.value.id+'/gaps',gapForm.value,props.config)
    await open(detail.value.id)
  })
}
onMounted(()=>run(async()=>{
  brands.value=(await request.get('/brands',props.config)).data
  brand.value=String(brands.value.find(b=>b.status==='ACTIVE')?.id ?? '')
  await load(true)
}))
</script>

<template>
  <div class="page-heading workspace-toolbar workspace-toolbar--center">
    <h1>{{ isDiagnosis ? 'AI 可见度诊断' : 'GEO 效果监测' }}</h1>
    <label class="toolbar-field">品牌<WorkspaceSelect :model-value="brand" :disabled="busy" @change="selectBrand" aria-label="品牌">
      <ElOption value="" label="请选择品牌" /><ElOption v-for="item in brands" :key="item.id" :value="String(item.id)" :label="item.name" />
    </WorkspaceSelect></label>
  </div>
  <p v-if="error" class="error" role="alert">{{ error }}</p>
  <p v-if="!brand">请先创建或选择品牌。</p>
  <template v-else>
    <p v-if="isDiagnosis && (selectedBrand?.domain || selectedBrand?.mainBusiness || selectedBrand?.mainRegion)">
      {{ [selectedBrand.domain, selectedBrand.mainBusiness, selectedBrand.mainRegion].filter(Boolean).join(' · ') }}
    </p>
    <div class="toolbar workspace-toolbar workspace-toolbar--center">
      <ElTag v-if="options.mode==='SIMULATED'" type="warning">模拟采集</ElTag>
      <ElTag v-else-if="options.mode==='API'" type="success">真实 API 采集</ElTag>
      <ElTag v-else type="info">采集未启用</ElTag>
      <ElButton v-if="writer && isDiagnosis" type="primary" :loading="busy" :disabled="!platformIds.length || invalidQuestionLimit" @click="diagnose">发起诊断</ElButton>
      <ElButton v-if="writer && !isDiagnosis" type="primary" :disabled="busy || !options.platforms.length" @click="startPlan(null)">创建监控计划</ElButton>
    </div>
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
    <fieldset v-if="writer && isDiagnosis && options.platforms.length" class="platform-options choice-group" :disabled="busy">
      <legend>检测平台</legend>
      <div class="choice-list">
        <label v-for="platform in options.platforms" :key="platform.id" class="choice-option">
          <input v-model="platformIds" type="checkbox" :value="platform.id">
          <span>{{ platform.name }}</span>
        </label>
      </div>
      <label v-if="options.mode==='API' && webBatches.length">题集
        <WorkspaceSelect v-model="sameQuestionsBatch" aria-label="网页同题批次">
          <ElOption value="" label="选取题量" />
          <ElOption v-for="batch in webBatches" :key="batch.id" :value="batch.id" :label="`网页批次 ${batch.id} 的同题`" />
        </WorkspaceSelect>
      </label>
      <label v-if="options.mode==='API' && !sameQuestionsBatch">本轮题量
        <input v-model.number="questionLimit" type="number" min="1" max="10" required>
      </label>
    </fieldset>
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
          <input v-model.number="form.questionLimit" type="number" min="1" max="10" required>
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
      <h2>近 30 天模拟指标趋势</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>日期（北京时间）</th><th>平台</th><th>来源层</th><th>问题数</th><th>提及率</th><th>推荐率</th></tr></thead>
        <tbody><tr v-for="row in trends" :key="row.day+row.platform+row.sourceLayer">
          <td>{{ row.day }}</td><td>{{ row.platform }}</td><td>{{ row.sourceLayer }}</td><td>{{ row.samples }}</td>
          <td>{{ pct(row.samples ? Math.round(row.mentioned*10000/row.samples)/100 : null) }}</td>
          <td>{{ pct(row.samples ? Math.round(row.recommended*10000/row.samples)/100 : null) }}</td>
        </tr><tr v-if="!trends.length"><td colspan="6" class="empty">暂无趋势数据</td></tr></tbody>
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
        <p class="capture-summary-note">{{ evidence.length ? '真实回答已保存，指标待核验。' : '本批次暂无成功回答。' }}</p>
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
      <details v-if="failures.length" :key="failureView" ref="failurePanel" class="failure-panel">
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
.platform-options > label { display:inline-flex; gap:5px; margin:8px 16px 0 0; align-items:center; }
.platform-options input[type="number"] { width:5em; }
.channel-status-list { margin: 0; padding: 0; list-style: none; }
.channel-status-list li { display: grid; gap: 2px; padding: 6px 0; font-size: 13px; }
.channel-status-list li + li { border-top: 1px solid #edf1f7; }
.channel-status-list strong { color: #324666; font-weight: 500; }
.channel-status-list span { color: #536782; font-size: 12px; }
.channel-status-list .channel-ready { color: #206243; }
.report-heading, .capture-summary-status { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; }
.report-heading h2 { margin: 0; }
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

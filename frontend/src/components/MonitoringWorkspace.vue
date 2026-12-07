<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElButton, ElTag } from 'element-plus'
import { request } from '../api/request.js'

const props=defineProps({kind:String,role:String,config:Object})
const brands=ref([])
const brand=ref('')
const reports=ref([])
const plans=ref([])
const trends=ref([])
const detail=ref(null)
const evidence=ref([])
const gaps=ref([])
const gapForm=ref(null)
const form=ref(null)
const busy=ref(false)
const error=ref('')
const writer=computed(()=>['ENTERPRISE_ADMIN','OPERATOR'].includes(props.role))
const gapWriter=computed(()=>writer.value || props.role==='REVIEWER')
const gapTypes={NOT_SEEN:'没看见',NOT_UNDERSTOOD:'没看懂',NOT_TRUSTED:'不相信',NOT_ANSWERED:'不是答案'}
const base=computed(()=>'/brands/'+brand.value+'/monitoring')
const params=computed(()=>({...props.config,timeout:60000}))
const isDiagnosis=computed(()=>props.kind==='diagnosis')
const selectedBrand=computed(()=>brands.value.find(item=>String(item.id)===brand.value))
const summary=computed(()=>detail.value?.metricsSnapshot ? JSON.parse(detail.value.metricsSnapshot) : [])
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
      503:'后端尚未开启模拟采集。',400:'请核对计划名称与执行间隔。',
    })[failure.response?.status] || '服务暂不可用，请稍后重试。'
  } finally {busy.value=false}
}
async function load(){
  if(!brand.value) return
  const data=await Promise.all([
    request.get(base.value+'/reports',props.config),
    request.get(base.value+'/plans',props.config),
    request.get(base.value+'/trends',props.config),
  ])
  reports.value=data[0].data
  plans.value=data[1].data
  trends.value=data[2].data
}
async function open(id){
  const data=await Promise.all([
    request.get(base.value+'/reports/'+id,props.config),
    request.get(base.value+'/reports/'+id+'/results',props.config),
    request.get(base.value+'/reports/'+id+'/gaps',props.config),
  ])
  detail.value=data[0].data
  evidence.value=data[1].data
  gaps.value=data[2].data
  gapForm.value=null
}
function select(event){
  run(async()=>{
    brand.value=event.target.value
    detail.value=null
    evidence.value=[]
    gaps.value=[]
    gapForm.value=null
    reports.value=[]
    plans.value=[]
    trends.value=[]
    form.value=null
    await load()
  })
}
function diagnose(){
  run(async()=>{
    const response=await request.post(base.value+'/diagnoses',{},params.value)
    await load()
    await open(response.data.reportId)
  })
}
function startPlan(reportId){
  form.value={name:reportId ? '诊断报告 '+reportId+' 持续监测' : '',sourceReportId:reportId,intervalDays:1}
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
  await load()
}))
</script>

<template>
  <div class="page-heading">
    <h1>{{ isDiagnosis ? 'AI 可见度诊断' : 'GEO 效果监测' }}</h1>
    <label>品牌<select :value="brand" :disabled="busy" @change="select">
      <option value="">请选择品牌</option><option v-for="item in brands" :key="item.id" :value="String(item.id)">{{ item.name }}</option>
    </select></label>
  </div>
  <p v-if="error" class="error" role="alert">{{ error }}</p>
  <p v-if="!brand">请先创建或选择品牌。</p>
  <template v-else>
    <p v-if="isDiagnosis && (selectedBrand?.domain || selectedBrand?.mainBusiness || selectedBrand?.mainRegion)">
      {{ [selectedBrand.domain, selectedBrand.mainBusiness, selectedBrand.mainRegion].filter(Boolean).join(' · ') }}
    </p>
    <div class="toolbar">
      <ElTag type="warning">模拟采集</ElTag>
      <ElButton v-if="writer && isDiagnosis" type="primary" :loading="busy" @click="diagnose">发起诊断</ElButton>
      <ElButton v-if="writer && !isDiagnosis" type="primary" :disabled="busy" @click="startPlan(null)">创建监控计划</ElButton>
    </div>
    <form v-if="form" class="editor" @submit.prevent="savePlan">
      <label>计划名称<input v-model="form.name" maxlength="150" required></label>
      <label>间隔天数<input v-model.number="form.intervalDays" type="number" min="1" max="30" required></label>
      <p v-if="form.sourceReportId">沿用诊断报告中的题集与渠道。</p>
      <div class="actions"><ElButton native-type="submit" type="primary" :loading="busy">保存计划</ElButton><ElButton @click="form=null">取消</ElButton></div>
    </form>
    <template v-if="!isDiagnosis">
      <h2>监控计划</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>名称</th><th>间隔</th><th>下次运行（UTC）</th><th>状态</th><th v-if="writer">操作</th></tr></thead>
        <tbody>
          <tr v-for="plan in plans" :key="plan.id"><td>{{ plan.name }}</td><td>{{ plan.intervalDays }} 天</td><td>{{ plan.nextRunAt }}</td><td>{{ plan.status==='ACTIVE'?'启用':'暂停' }}</td>
            <td v-if="writer"><ElButton text :disabled="busy" @click="toggle(plan)">{{ plan.status==='ACTIVE'?'暂停':'启用' }}</ElButton>
              <ElButton v-if="plan.status==='ACTIVE'" text :disabled="busy" @click="runPlan(plan)">立即运行</ElButton></td></tr>
          <tr v-if="!plans.length"><td colspan="5" class="empty">暂无监控计划</td></tr>
        </tbody>
      </table></div>
      <h2>近 30 天趋势</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>日期（UTC）</th><th>平台</th><th>来源层</th><th>问题数</th><th>提及率</th><th>推荐率</th></tr></thead>
        <tbody><tr v-for="row in trends" :key="row.day+row.platform+row.sourceLayer">
          <td>{{ row.day }}</td><td>{{ row.platform }}</td><td>{{ row.sourceLayer }}</td><td>{{ row.samples }}</td>
          <td>{{ pct(row.samples ? Math.round(row.mentioned*10000/row.samples)/100 : null) }}</td>
          <td>{{ pct(row.samples ? Math.round(row.recommended*10000/row.samples)/100 : null) }}</td>
        </tr><tr v-if="!trends.length"><td colspan="6" class="empty">暂无趋势数据</td></tr></tbody>
      </table></div>
    </template>
    <h2>{{ isDiagnosis ? '诊断历史' : '监测报告' }}</h2>
    <div class="table-wrap"><table>
      <thead><tr><th>编号</th><th>采集批次</th><th>生成时间（UTC）</th><th>操作</th></tr></thead>
      <tbody><tr v-for="row in reports.filter(item => isDiagnosis ? !item.planId : item.planId)" :key="row.id">
        <td>{{ row.id }}</td><td>{{ row.batchId }}</td><td>{{ row.createdAt }}</td>
        <td><ElButton text :disabled="busy" @click="run(()=>open(row.id))">查看报告</ElButton></td>
      </tr><tr v-if="!reports.some(item => isDiagnosis ? !item.planId : item.planId)"><td colspan="4" class="empty">暂无报告</td></tr></tbody>
    </table></div>
    <section v-if="detail">
      <div class="page-heading"><h2>报告 {{ detail.id }}</h2>
        <ElButton v-if="writer && !detail.planId" :disabled="busy" @click="startPlan(detail.id)">转为持续监控</ElButton>
      </div>
      <div class="table-wrap"><table>
        <thead><tr><th>平台</th><th>来源层</th><th>问题数</th><th>提及率</th><th>推荐率</th><th>事实准确率</th><th>引用有效率</th><th>诊断</th></tr></thead>
        <tbody><tr v-for="row in summary" :key="row.platform+row.layer">
          <td>{{ row.platform }}</td><td>{{ row.layer }}</td><td>{{ row.samples }}</td><td>{{ pct(row.mentioned) }}</td>
          <td>{{ pct(row.recommended) }}</td><td>{{ pct(row.accuracy) }}</td><td>{{ pct(row.citationValidity) }}</td>
          <td>{{ row.score===null ? '无样本' : row.score+' · '+row.grade }}</td>
        </tr></tbody>
      </table></div>
      <h2>回答与引用证据</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>平台 / 来源</th><th>问题与回答</th><th>引用片段</th><th v-if="gapWriter">操作</th></tr></thead>
        <tbody><tr v-for="row in evidence" :key="row.id"><td>{{ row.platform }} / {{ row.sourceLayer }}</td>
          <td><strong>{{ row.questionSnapshot }}</strong><p>{{ row.answerFullText }}</p></td>
          <td>{{ row.citedSnippet || '无引用' }}</td>
          <td v-if="gapWriter"><ElButton text :disabled="busy" @click="recordGap(row)">记录缺口</ElButton></td></tr></tbody>
      </table></div>
      <form v-if="gapForm" class="editor" @submit.prevent="saveGap">
        <label>缺口类型<select v-model="gapForm.gapType">
          <option v-for="(name,key) in gapTypes" :key="key" :value="key">{{ name }}</option>
        </select></label>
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
.toolbar { display:flex; align-items:center; gap:12px; margin-bottom:16px; }
h2 { font-size:17px; margin:16px 0 10px; }
td p { margin:6px 0 0; color:#526686; overflow-wrap:anywhere; }
</style>

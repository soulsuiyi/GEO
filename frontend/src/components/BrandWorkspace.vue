<script setup>
import { beijingInputToUtc, toBeijingInput } from '../beijingTime.js'
import WorkspaceSelect from './WorkspaceSelect.vue'
import { computed, ref, watch } from 'vue'
import { ElButton, ElTag, ElOption } from 'element-plus'
import { request } from '../api/request.js'
import { useListPage } from '../api/listPage.js'
import ListPagination from './ListPagination.vue'

const props = defineProps({ kind: String, role: String, config: Object })
const allBrands = ref([])
const brandId = ref('')
const page = ref('overview')
const list = useListPage()
const { rows, page: currentPage, total, size } = list
const facts = ref([])
const history = ref(null)
const candidates = ref([])
const importSummary = ref(null)
const editor = ref(null)
const reviewing = ref(null)
const busy = ref(false)
const error = ref('')
const canEdit = computed(() => ['ENTERPRISE_ADMIN', 'OPERATOR'].includes(props.role))
const canReview = computed(() => ['ENTERPRISE_ADMIN', 'REVIEWER'].includes(props.role))
const isKnowledge = computed(() => props.kind === 'knowledge')
const base = computed(() => '/brands/' + brandId.value + (isKnowledge.value ? '/knowledge' : '/questions'))
const labels = { DRAFT:'草稿', PENDING:'待审核', APPROVED:'已通过', REJECTED:'已驳回', ACTIVE:'已启用', DISABLED:'已停用' }
const categories = { BRAND:'品牌认知', PRODUCT:'产品咨询', PURCHASE:'购买决策', CORRECTION:'纠错' }
const perspectives = { DECIDER:'决策者', USER:'使用者', COMPARER:'对比者' }
const intents = { LEARN:'了解', COMPARE:'比较', VERIFY:'验证', AVOID:'避坑', BUY:'购买' }
const filters = ref({ category:'', userPerspective:'', intentType:'' })

async function run(operation) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try { await operation() }
  catch (failure) {
    error.value = ({
      400:'输入或关联不符合要求。', 401:'登录已失效，请重新登录。', 403:'当前角色没有操作权限。',
      404:'当前品牌或记录不可用。', 409:'记录状态已变化，请刷新后重试。',
    })[failure.response?.status] || '无法读取或保存，请稍后重试。'
  } finally { busy.value = false }
}

async function load(number = currentPage.value) {
  if (!brandId.value) return
  const params = isKnowledge.value ? { overview: page.value === 'overview' } : filters.value
  await list.load(base.value + '/page', props.config, params, number)
}

function selectView(value) {
  run(async() => {
    page.value = value
    editor.value = null
    history.value = null
    reviewing.value = null
    candidates.value = []
    importSummary.value = null
    list.reset()
    await load(1)
  })
}

function selectBrand(value) {
  brandId.value = value
  selectView(isKnowledge.value ? page.value : 'questions')
}

function editFact(row, mode) {
  reviewing.value=null
  history.value=null
  editor.value={mode, row, data:{factContent:row?.factContent || '', evidenceUrl:row?.evidenceUrl || '',
    effectiveAt:toBeijingInput(row?.effectiveAt),expiresAt:toBeijingInput(row?.expiresAt)}}
}

function saveFact() {
  run(async() => {
    const {mode,row,data:raw}=editor.value
    const data={...raw,effectiveAt:beijingInputToUtc(raw.effectiveAt)?.slice(0, -1) ?? null,
      expiresAt:beijingInputToUtc(raw.expiresAt)?.slice(0, -1) ?? null}
    if (mode==='new') await request.post(base.value,data,props.config)
    if (mode==='revise') await request.post(base.value+'/'+row.id+'/revisions',data,props.config)
    if (mode==='submit') await request.post(base.value+'/'+row.id+'/revisions/'+row.revisionId+'/submit',data,props.config)
    editor.value=null
    await load()
  })
}

function loadHistory(row) {
  run(async() => {
    const [versions,reviews]=await Promise.all([
      request.get(base.value+'/'+row.id+'/revisions',props.config),
      request.get(base.value+'/'+row.id+'/reviews',props.config),
    ])
    history.value={versions:versions.data,reviews:reviews.data}
  })
}

function review(row) {
  editor.value=null
  reviewing.value={row,decision:'APPROVED',reason:''}
}

function saveReview() {
  run(async() => {
    const {row,decision,reason}=reviewing.value
    await request.post(base.value+'/'+row.id+'/revisions/'+row.revisionId+'/review',{decision,reason},props.config)
    reviewing.value=null
    await load()
  })
}

function editQuestion(row) {
  run(async() => {
    const [options,selected] = await Promise.all([
      request.get('/brands/'+brandId.value+'/knowledge/overview',props.config),
      row ? request.get(base.value+'/'+row.id+'/facts',props.config) : Promise.resolve({data:[]}),
    ])
    facts.value=options.data
    editor.value={row, data: {
      category:row?.category || 'BRAND', userPerspective:row?.userPerspective || 'DECIDER',
      intentType:row?.intentType || 'LEARN', priority:row?.priority || 'GENERAL',
      questionText:row?.questionText || '', standardAnswer:row?.standardAnswer || '',
      sourceType:row?.sourceType || 'MANUAL', factIds:selected.data,
    }}
  })
}

function saveQuestion() {
  run(async() => {
    const {row,data}=editor.value
    if (row) await request.put(base.value+'/'+row.id,data,props.config)
    else await request.post(base.value,data,props.config)
    editor.value=null
    await load()
  })
}

function questionStatus(row, status) {
  run(async() => {
    await request.patch(base.value+'/'+row.id+'/status',{status},props.config)
    await load()
  })
}

function showCandidates() {
  run(async () => {
    candidates.value = (await request.post(base.value+'/candidates',{},props.config)).data
  })
}

function useCandidate(candidate) {
  facts.value = []
  editor.value = { row:null, data:{...candidate} }
  candidates.value = []
}

function spreadsheetUrl() {
  return '/brands/'+brandId.value+'/spreadsheets/'+(isKnowledge.value ? 'knowledge' : 'questions')
}

function downloadSheet() {
  run(async () => {
    const response=await request.get(spreadsheetUrl(),{...props.config,responseType:'blob'})
    const url=URL.createObjectURL(response.data)
    const link=document.createElement('a')
    link.href=url
    link.download=isKnowledge.value?'knowledge.xlsx':'questions.xlsx'
    link.click()
    setTimeout(()=>URL.revokeObjectURL(url),1000)
  })
}

function importSheet(event) {
  const file=event.target.files[0]
  event.target.value=''
  if (!file) return
  run(async()=>{
    const formData=new FormData()
    formData.append('file',file)
    importSummary.value=(await request.post(spreadsheetUrl(),formData,props.config)).data
    if (isKnowledge.value) page.value='facts'
    await load(1)
  })
}

watch(() => props.kind, () => {
  run(async() => {
    allBrands.value=(await request.get('/brands',props.config)).data
    brandId.value=String(allBrands.value.find(brand=>brand.status==='ACTIVE')?.id ?? '')
    page.value=isKnowledge.value ? 'overview' : 'questions'
    await load()
  })
}, { immediate:true })
</script>

<template>
  <div class="page-heading workspace-toolbar workspace-toolbar--center">
    <h1>{{ isKnowledge ? '云知识库' : '问题库' }}</h1>
    <label class="toolbar-field">品牌<WorkspaceSelect :model-value="brandId" :disabled="busy" @change="selectBrand" aria-label="品牌">
      <ElOption value="" label="请选择品牌" />
      <ElOption v-for="brand in allBrands" :key="brand.id" :value="String(brand.id)" :label="brand.name" />
    </WorkspaceSelect></label>
  </div>
  <p v-if="error" class="error" role="alert">{{ error }}</p>
  <p v-if="!brandId">请先创建或选择品牌。</p>
  <template v-else>
    <div v-if="isKnowledge" class="workspace-tools workspace-toolbar">
      <ElButton :type="page === 'overview' ? 'primary' : 'default'" :disabled="busy" @click="selectView('overview')">资料总览</ElButton>
      <ElButton :type="page === 'facts' ? 'primary' : 'default'" :disabled="busy" @click="selectView('facts')">事实条目</ElButton>
      <ElButton v-if="canEdit && page==='facts'" :disabled="busy" @click="editFact(null,'new')">新增事实</ElButton>
    </div>
    <div v-else class="workspace-tools workspace-toolbar">
      <WorkspaceSelect v-model="filters.category" aria-label="问题分类" :disabled="busy" @change="run(() => load(1))">
        <ElOption value="" label="全部分类" /><ElOption v-for="(label,key) in categories" :key="key" :value="key" :label="label" />
      </WorkspaceSelect>
      <WorkspaceSelect v-model="filters.userPerspective" aria-label="用户视角" :disabled="busy" @change="run(() => load(1))">
        <ElOption value="" label="全部视角" /><ElOption v-for="(label,key) in perspectives" :key="key" :value="key" :label="label" />
      </WorkspaceSelect>
      <WorkspaceSelect v-model="filters.intentType" aria-label="问题意图" :disabled="busy" @change="run(() => load(1))">
        <ElOption value="" label="全部意图" /><ElOption v-for="(label,key) in intents" :key="key" :value="key" :label="label" />
      </WorkspaceSelect>
      <ElButton v-if="canEdit" :disabled="busy" @click="editQuestion(null)">新增问题</ElButton>
      <ElButton v-if="canEdit" :disabled="busy" @click="showCandidates">模拟辅助出题</ElButton>
    </div>
    <div class="workspace-tools workspace-toolbar">
      <ElButton :disabled="busy" @click="downloadSheet">导出 Excel</ElButton>
      <label v-if="canEdit" class="toolbar-field">导入 Excel<input type="file" accept=".xlsx" :disabled="busy" @change="importSheet"></label>
    </div>
    <div v-if="importSummary" role="status">
      已导入 {{ importSummary.inserted }} 条草稿。
      <p v-for="item in importSummary.errors" :key="item.row">第 {{ item.row }} 行 · {{ item.message }}</p>
    </div>
    <div v-if="candidates.length" class="history">
      <h2>模拟候选题</h2>
      <p v-for="candidate in candidates" :key="candidate.questionText">
        {{ candidate.questionText }} <ElButton :disabled="busy" @click="useCandidate(candidate)">录为草稿</ElButton>
      </p>
    </div>
    <form v-if="isKnowledge && editor" class="editor" @submit.prevent="saveFact">
      <label>事实内容<textarea v-model="editor.data.factContent" maxlength="12000" required></textarea></label>
      <label>证据链接<input v-model="editor.data.evidenceUrl" type="url"></label>
      <label>生效时间（北京时间）<input v-model="editor.data.effectiveAt" type="datetime-local"></label>
      <label>失效时间（北京时间）<input v-model="editor.data.expiresAt" type="datetime-local"></label>
      <div class="actions"><ElButton native-type="submit" type="primary" :loading="busy">{{ editor.mode==='submit' ? '送审' : '保存草稿' }}</ElButton><ElButton @click="editor=null">取消</ElButton></div>
    </form>
    <form v-if="reviewing" class="editor" @submit.prevent="saveReview">
      <label>审核结论<WorkspaceSelect v-model="reviewing.decision" aria-label="审核结论"><ElOption value="APPROVED" label="通过" /><ElOption value="REJECTED" label="驳回" /></WorkspaceSelect></label>
      <label>审核原因<input v-model="reviewing.reason" :required="reviewing.decision==='REJECTED'" maxlength="1000"></label>
      <div class="actions"><ElButton native-type="submit" type="primary" :loading="busy">提交审核结果</ElButton><ElButton @click="reviewing=null">取消</ElButton></div>
    </form>
    <form v-if="!isKnowledge && editor" class="editor" @submit.prevent="saveQuestion">
      <label>问题<textarea v-model="editor.data.questionText" maxlength="4000" required></textarea></label>
      <label>标准答案<textarea v-model="editor.data.standardAnswer" maxlength="12000"></textarea></label>
      <label>分类<WorkspaceSelect v-model="editor.data.category" aria-label="分类"><ElOption v-for="(label,key) in categories" :key="key" :value="key" :label="label" /></WorkspaceSelect></label>
      <label>视角<WorkspaceSelect v-model="editor.data.userPerspective" aria-label="视角"><ElOption v-for="(label,key) in perspectives" :key="key" :value="key" :label="label" /></WorkspaceSelect></label>
      <label>意图<WorkspaceSelect v-model="editor.data.intentType" aria-label="意图"><ElOption v-for="(label,key) in intents" :key="key" :value="key" :label="label" /></WorkspaceSelect></label>
      <label>优先级<WorkspaceSelect v-model="editor.data.priority" aria-label="优先级"><ElOption value="GENERAL" label="一般" /><ElOption value="CORE" label="核心" /></WorkspaceSelect></label>
      <label>关联生效事实<WorkspaceSelect v-model="editor.data.factIds" multiple aria-label="关联生效事实"><ElOption v-for="fact in facts" :key="fact.id" :value="fact.id" :label="fact.factContent.slice(0,90)" /></WorkspaceSelect></label>
      <div class="actions"><ElButton native-type="submit" type="primary" :loading="busy">保存草稿</ElButton><ElButton @click="editor=null">取消</ElButton></div>
    </form>
    <div class="table-wrap">
      <table>
        <thead><tr><th>{{ isKnowledge ? '事实' : '问题' }}</th><th>{{ isKnowledge ? '证据' : '分类 / 优先级' }}</th><th>状态</th><th v-if="!isKnowledge || page==='facts'">操作</th></tr></thead>
        <tbody>
          <tr v-for="row in rows" :key="row.id">
            <td>{{ row.factContent || row.questionText }}</td>
            <td v-if="isKnowledge"><a v-if="/^https?:\/\//.test(row.evidenceUrl || '')" :href="row.evidenceUrl" target="_blank" rel="noopener noreferrer">查看证据</a><span v-else>—</span></td>
            <td v-else>{{ categories[row.category] }} / {{ row.priority==='CORE' ? '核心' : '一般' }}</td>
            <td><ElTag :type="['APPROVED','ACTIVE'].includes(row.status) ? 'success' : 'info'">{{ labels[row.status] }}</ElTag></td>
            <td v-if="isKnowledge && page==='facts'">
              <ElButton text :disabled="busy" @click="loadHistory(row)">历史</ElButton>
              <ElButton v-if="canEdit && row.status==='DRAFT'" text :disabled="busy" @click="editFact(row,'submit')">编辑并送审</ElButton>
              <ElButton v-if="canEdit && ['APPROVED','REJECTED'].includes(row.status)" text :disabled="busy" @click="editFact(row,'revise')">新版本</ElButton>
              <ElButton v-if="canReview && row.status==='PENDING'" text :disabled="busy" @click="review(row)">审核</ElButton>
            </td>
            <td v-if="!isKnowledge">
              <ElButton v-if="canEdit" text :disabled="busy" @click="editQuestion(row)">编辑</ElButton>
              <ElButton v-if="canEdit && row.status!=='ACTIVE'" text :disabled="busy" @click="questionStatus(row,'ACTIVE')">确认启用</ElButton>
              <ElButton v-if="canEdit && row.status==='ACTIVE'" text :disabled="busy" @click="questionStatus(row,'DISABLED')">停用</ElButton>
            </td>
          </tr>
          <tr v-if="!rows.length"><td colspan="4" class="empty">暂无记录</td></tr>
        </tbody>
      </table>
    </div>
    <ListPagination :page="currentPage" :total="total" :size="size" :disabled="busy" @change="run(() => load($event))" />
    <section v-if="history" class="history">
      <h2>版本与审核记录</h2>
      <p v-for="version in history.versions" :key="version.id">第 {{ version.revisionNo }} 版 · {{ labels[version.status] }} · {{ version.factContent }}</p>
      <p v-for="(entry,i) in history.reviews" :key="i">{{ labels[entry.decision] }}{{ entry.reason ? ' · '+entry.reason : '' }}</p>
      <ElButton @click="history=null">关闭历史</ElButton>
    </section>
  </template>
</template>

<style scoped>
.workspace-tools { margin-bottom: 14px; }
textarea { min-height:80px; resize:vertical; padding:8px; border:1px solid #c9d4e4; border-radius:6px; font:inherit; }
.history { background:white; padding:16px; border:1px solid #e0e7f1; border-radius:10px; overflow-wrap:anywhere; }
td:first-child { max-width:540px; overflow-wrap:anywhere; }
</style>

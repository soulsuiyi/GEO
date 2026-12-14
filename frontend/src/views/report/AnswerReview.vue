<script setup>
import { ref } from 'vue'
import { ElButton, ElOption } from 'element-plus'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'
import CitationEvidenceList from '../../components/CitationEvidenceList.vue'
import { formatBeijingTime } from '../../beijingTime.js'

const props = defineProps({ review: Object, sources: Array, editable: Boolean, busy: Boolean })
const emit = defineEmits(['save'])
const decision = ref(props.review.mentioned == null ? '' :
  props.review.recommended ? 'recommend' : props.review.mentioned ? 'mention' : 'absent')
const facts = ref(Object.fromEntries(props.review.facts.map(f => [f.id, f.verdict])))
const citations = ref(Object.fromEntries(props.review.citations.map(c => [c.sequence, c.status])))
const verdicts = { PENDING: '待核验', CORRECT: '正确', INCORRECT: '错误', UNDETERMINED: '无法判断' }
const statuses = { PENDING: '待核验', VALID: '有效', INVALID: '无效' }
function submit() {
  if (!decision.value || !props.editable || props.busy) return
  emit('save', {
    mentioned: decision.value !== 'absent', recommended: decision.value === 'recommend',
    previousReview: props.review.reviewedAt, facts: facts.value, citations: citations.value,
  })
}
</script>

<template>
  <form class="review" @submit.prevent="submit">
    <label>品牌判定
      <WorkspaceSelect v-model="decision" aria-label="品牌判定" placeholder="待核验" :disabled="!editable || busy">
        <ElOption value="absent" label="未提及" /><ElOption value="mention" label="提及但未推荐" />
        <ElOption value="recommend" label="提及并推荐" />
      </WorkspaceSelect>
    </label>
    <h4>采集时的事实版本 · {{ review.facts.length }}</h4>
    <small v-if="!review.facts.length">本题未保存关联事实版本。</small>
    <div v-for="f in review.facts" :key="f.id" class="check">
      <span>修订 #{{ f.id }} · {{ f.text }}</span>
      <WorkspaceSelect v-model="facts[f.id]" :aria-label="'事实核验 ' + f.id" :disabled="!editable || busy">
        <ElOption v-for="(label, code) in verdicts" :key="code" :value="code" :label="label" />
      </WorkspaceSelect>
    </div>
    <h4>引用证据 · {{ sources.length }}</h4>
    <small v-if="!sources.length">本回答未提取到引用。</small>
    <div v-for="(c, i) in review.citations" :key="c.sequence" class="check">
      <CitationEvidenceList :citations="sources[i] ? [sources[i]] : []" />
      <WorkspaceSelect v-model="citations[c.sequence]" :aria-label="'引用核验 ' + c.sequence" :disabled="!editable || busy">
        <ElOption v-for="(label, code) in statuses" :key="code" :value="code" :label="label" />
      </WorkspaceSelect>
    </div>
    <small v-if="review.reviewedAt">审核人 #{{ review.reviewer }} · {{ formatBeijingTime(review.reviewedAt) }}</small>
    <ElButton v-if="editable" native-type="submit" :disabled="!decision || busy" type="primary">保存核验</ElButton>
  </form>
</template>

<style scoped>
.review { display:grid; gap:10px; padding:14px; background:#f6f9fe; border-radius:8px; margin:12px 0; }
.review h4 { margin:6px 0 0; }
.review small { color:#536782; }
.review label,.check { display:grid; grid-template-columns:minmax(0,1fr) 160px; align-items:center; gap:10px; }
.check { border-top:1px solid #dee6f3; padding-top:10px; overflow-wrap:anywhere; }
.review .el-button { justify-self:start; }
@media (max-width:680px) { .review label,.check { grid-template-columns:minmax(0,1fr); } }
</style>

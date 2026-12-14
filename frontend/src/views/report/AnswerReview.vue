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
function fill() {
  const guess = props.review.suggestion
  if (!guess || props.review.reviewedAt || props.busy || !props.editable) return
  decision.value = guess.recommended ? 'recommend' : guess.mentioned ? 'mention' : 'absent'
  for (const [id, item] of Object.entries(guess.facts)) facts.value[id] = item.verdict
  for (const [id, item] of Object.entries(guess.citations)) citations.value[id] = item.verdict
}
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
    <section v-if="review.suggestion" class="suggestion">
      <strong>{{ review.suggestion.model === 'LOCAL' ? '本地匹配' : 'AI 建议 · ' + review.suggestion.model }}</strong>
      <span>目标「{{ review.suggestion.brand }}」 · {{ review.suggestion.recommended ? '提及并推荐' : review.suggestion.mentioned ? '提及但未推荐' : '未识别到提及' }}</span>
      <blockquote v-if="review.suggestion.excerpt">{{ review.suggestion.excerpt }}</blockquote>
      <ElButton v-if="editable && !review.reviewedAt" size="small" :disabled="busy" @click="fill">填入建议</ElButton>
      <small>{{ review.reviewedAt ? '已采用人工核验结论' : '填入后请核对原文，再保存核验。' }}</small>
    </section>
    <label>品牌判定
      <WorkspaceSelect v-model="decision" aria-label="品牌判定" placeholder="待核验" :disabled="!editable || busy">
        <ElOption value="absent" label="未提及" /><ElOption value="mention" label="提及但未推荐" />
        <ElOption value="recommend" label="提及并推荐" />
      </WorkspaceSelect>
    </label>
    <h4>采集时的事实版本 · {{ review.facts.length }}</h4>
    <small v-if="!review.facts.length">本题未保存关联事实版本。</small>
    <div v-for="f in review.facts" :key="f.id" class="check">
      <div>修订 #{{ f.id }} · {{ f.text }}
        <p v-if="review.suggestion?.facts[f.id]" class="hint">建议 · {{ verdicts[review.suggestion.facts[f.id].verdict] }}
          {{ review.suggestion.facts[f.id].excerpt }}</p>
      </div>
      <WorkspaceSelect v-model="facts[f.id]" :aria-label="'事实核验 ' + f.id" :disabled="!editable || busy">
        <ElOption v-for="(label, code) in verdicts" :key="code" :value="code" :label="label" />
      </WorkspaceSelect>
    </div>
    <h4>引用证据 · {{ sources.length }}</h4>
    <small v-if="!sources.length">本回答未提取到引用。</small>
    <div v-for="(c, i) in review.citations" :key="c.sequence" class="check">
      <div><CitationEvidenceList :citations="sources[i] ? [sources[i]] : []" />
        <p v-if="review.suggestion?.citations[c.sequence]" class="hint">建议 · {{ statuses[review.suggestion.citations[c.sequence].verdict] }}
          {{ review.suggestion.citations[c.sequence].excerpt }}</p>
      </div>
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
.suggestion { display:flex; flex-wrap:wrap; align-items:center; gap:8px 14px; padding:12px; border-radius:8px; background:#e9f2ff; }
.suggestion strong,.hint { color:#234f9c; }
.hint { font-size:13px; margin:6px 0 0; }
blockquote { margin:0; flex-basis:100%; padding-left:10px; border-left:3px solid #8eb1ef; }
</style>

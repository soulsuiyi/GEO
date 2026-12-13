<script setup>
import { computed } from 'vue'
import { ElButton, ElOption } from 'element-plus'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'

const props = defineProps({ options: Object, busy: Boolean, webBatches: Array })
defineEmits(['diagnose'])
const platformIds = defineModel('platformIds')
const questionLimit = defineModel('questionLimit')
const sameQuestionsBatch = defineModel('sameQuestionsBatch')
const invalidQuestionLimit=computed(()=>props.options.mode==='API' && !sameQuestionsBatch.value &&
  (!Number.isInteger(questionLimit.value) || questionLimit.value<1 || questionLimit.value>100))
</script>

<template>
  <fieldset class="platform-options choice-group" :disabled="busy">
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
      <input v-model.number="questionLimit" type="number" min="1" max="100" required>
    </label>
    <small v-if="options.mode==='API' && !sameQuestionsBatch">每个平台最多 100 题，按实际可用题量执行，可能产生费用。</small>
    <ElButton type="primary" :loading="busy" :disabled="!platformIds.length || invalidQuestionLimit"
      @click="$emit('diagnose')">发起诊断</ElButton>
  </fieldset>
</template>

<style scoped>
.platform-options { margin: 0; background: white; padding: 0; border: 0; }
legend { margin-bottom: 8px; }
.platform-options > label { display: inline-flex; vertical-align: middle; align-items: center; gap: 8px; margin: 12px 16px 0 0; }
input[type="number"] { width: 6em; }
small { margin-right: 16px; vertical-align: middle; color: var(--muted); }
.el-button { vertical-align: middle; margin: 12px 0 0; min-height: 36px; }
</style>

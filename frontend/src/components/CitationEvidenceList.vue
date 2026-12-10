<script setup>
import { computed, ref } from 'vue'
import { ElTag } from 'element-plus'

const props = defineProps({ citations: { type: Array, default: () => [] } })
const expanded = ref(false)
const visible = computed(() => expanded.value ? props.citations : props.citations.slice(0, 1))
const origins = {
  API_STRUCTURED: 'API 结构化引用',
  MODEL_TEXT: '模型正文引用',
  MANUAL: '人工采样引用',
  DEVICE_PAGE: '设备页面引用',
  SIMULATED: '模拟引用',
}
const verification = {
  PENDING: { label: '待核验', type: 'warning' },
  VALID: { label: '核验有效', type: 'success' },
  INVALID: { label: '核验无效', type: 'danger' },
}
const clickable = url => /^https?:\/\//i.test(url || '')
</script>

<template>
  <span v-if="!citations.length">无引用</span>
  <template v-else>
    <ul class="citations">
      <li v-for="(citation, index) in visible" :key="index">
        <div class="citation-meta">
          <span>{{ origins[citation.origin] || '来源未记录' }}</span>
          <ElTag v-if="verification[citation.verificationStatus]" :type="verification[citation.verificationStatus].type">
            {{ verification[citation.verificationStatus].label }}
          </ElTag>
        </div>
        <a v-if="clickable(citation.url)" :href="citation.url" target="_blank" rel="noopener noreferrer">{{ citation.url }}</a>
        <span v-else-if="citation.url">{{ citation.url }}</span>
        <p v-if="citation.snippet">{{ citation.snippet }}</p>
        <span v-else class="citation-empty">无引用片段</span>
      </li>
    </ul>
    <button v-if="citations.length > 1" type="button" class="citation-toggle" :aria-expanded="expanded"
      @click="expanded = !expanded">
      {{ expanded ? '收起引用' : '查看全部 ' + citations.length + ' 条引用' }}
    </button>
  </template>
</template>

<style scoped>
.citations { display: grid; gap: 9px; margin: 0; padding: 0; list-style: none; }
.citations li { min-width: 0; overflow-wrap: anywhere; }
.citations li + li { padding-top: 8px; border-top: 1px solid #edf1f7; }
.citations a, .citation-toggle { color: #2850a4; }
.citations p { margin: 4px 0 0; }
.citation-meta { display: flex; flex-wrap: wrap; align-items: center; gap: 5px; margin-bottom: 4px; font-size: 12px; }
.citation-empty { display: block; color: #536782; font-size: 12px; }
.citation-toggle { margin-top: 6px; padding: 3px 7px; border: 1px solid #c4d5f6; border-radius: 4px; background: #edf3ff; cursor: pointer; font: inherit; }
</style>

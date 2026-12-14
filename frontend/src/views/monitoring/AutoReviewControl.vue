<script setup>
import { onMounted, ref } from 'vue'
import { ElButton } from 'element-plus'

const props = defineProps({ api: Object, brandName: String })
const setting = ref(null)
const busy = ref(false)
const error = ref('')

async function refresh() {
  try {
    setting.value = (await props.api.autoReview()).data
    error.value = ''
  } catch {
    error.value = '自动分析状态读取失败'
  }
}
async function change() {
  if (busy.value || !setting.value) return
  const enabled = !setting.value.enabled
  const message = enabled
    ? '为「' + props.brandName + '」开启自动分析？此后完成的真实 API 诊断和监测会自动向平台核验模型发送品牌、问题、回答、关联事实和引用片段。调用和重试可能产生费用。'
    : '关闭「' + props.brandName + '」的自动分析？未完成的分析将停止，已发出的请求仍可能计费。'
  if (!window.confirm(message)) return
  busy.value = true
  try {
    await props.api.setAutoReview(enabled)
    await refresh()
  } catch {
    error.value = '操作失败，请检查权限和核验模型配置'
  } finally {
    busy.value = false
  }
}
onMounted(refresh)
</script>

<template>
  <div class="auto-control">
    <ElButton v-if="setting" :disabled="busy || (!setting.enabled && !setting.modelReady)"
      :type="setting.enabled ? 'primary' : 'default'" plain @click="change">
      {{ setting.enabled ? '关闭自动分析' : '开启自动分析' }}
    </ElButton>
    <small v-if="error" role="alert">{{ error }}</small>
    <small v-else-if="setting && !setting.modelReady">核验模型不可用</small>
  </div>
</template>

<style scoped>
.auto-control { display:flex; flex-wrap:wrap; gap:8px; align-items:center; color:#526682; }
</style>

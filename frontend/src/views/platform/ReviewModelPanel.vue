<script setup>
import { computed, ref, watch } from 'vue'
import { ElButton, ElOption, ElTag } from 'element-plus'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'

const props = defineProps({ api: Object, platforms: Array })
const current = ref(null)
const draft = ref(null)
const error = ref('')
const busy = ref(false)
const choices = computed(() => props.platforms.filter(p => p.enabled).flatMap(p =>
  p.channels.filter(c => c.enabled && c.code === 'API' && c.adapterCode)
    .map(c => ({ id: c.id, platformId: p.id, label: p.name + ' · API' }))))
const activeLabel = computed(() => choices.value.find(c => c.id === current.value?.channelId)?.label ?? '渠道不可用')
const selected = computed(() => choices.value.find(c => c.id === draft.value?.channelId))
const keepKey = computed(() => current.value?.hasKey && current.value.channelId === draft.value?.channelId)
const status = computed(() => !current.value?.enabled ? '未启用' : current.value.ready ? '已配置' : '渠道或密钥不可用')

async function refresh() {
  try {
    current.value = (await props.api.reviewModel()).data
    error.value = ''
  } catch {
    current.value = null
    draft.value = null
    error.value = '无法读取核验模型配置，请刷新页面。'
  }
}
watch(() => props.platforms, refresh, { immediate: true })
defineExpose({ refresh })

function edit() {
  const value = current.value
  draft.value = {
    channelId: value.channelId ?? choices.value[0]?.id,
    modelName: value.modelName || '', timeoutMs: value.timeoutMs || 15000,
    mode: value.useChannelKey ? 'shared' : 'independent', key: '',
    state: value.configured && value.enabled ? 'enabled' : 'disabled',
  }
  error.value = ''
}
async function perform(action) {
  if (busy.value) return
  if (action === 'reset' && !window.confirm('删除后台配置及独立密钥，并恢复环境配置？如果环境已启用核验，模型将立即切换。')) return
  if (action === 'save' && !selected.value) return
  if (action === 'save' && current.value.hasKey && (!keepKey.value || draft.value.mode === 'shared')
    && !window.confirm('切换后将移除原独立核验密钥，确认保存？')) return
  busy.value = true
  error.value = ''
  try {
    if (action === 'save') {
      const d = draft.value
      await props.api.saveReviewModel({
        platformId: selected.value.platformId, channelId: d.channelId, modelName: d.modelName.trim(),
        timeoutMs: d.timeoutMs, enabled: d.state === 'enabled', useChannelKey: d.mode === 'shared',
        key: d.mode === 'independent' ? d.key.trim() : null,
      })
    } else if (action === 'disable') await props.api.disableReviewModel()
    else await props.api.resetReviewModel()
    draft.value = null
    await refresh()
  } catch (e) {
    error.value = ({
      400: '请核对渠道启用状态、模型名称和超时范围。',
      403: '仅平台管理员可配置核验模型。',
      409: '请先在渠道保存 API Key，或输入独立密钥。',
      503: '请先配置渠道密钥加密主密钥。',
    })[e.response?.status] || '保存失败，请检查渠道和密钥配置。'
  } finally {
    if (draft.value) draft.value.key = ''
    busy.value = false
  }
}
</script>

<template>
  <section class="model">
    <header>
      <strong>AI 核验模型</strong>
      <ElTag v-if="current" :type="current.ready ? 'success' : 'info'">{{ status }}</ElTag>
      <span v-if="current">{{ current.configured ? activeLabel + ' · ' + current.modelName + ' · ' + current.timeoutMs + ' 毫秒 · ' + (current.useChannelKey ? '渠道密钥' : '独立密钥') : '沿用环境配置' }}</span>
      <ElButton v-if="!draft" :disabled="busy || !current" type="primary" plain @click="edit">配置核验模型</ElButton>
    </header>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <form v-if="draft" @submit.prevent="perform('save')">
      <p>全平台共用。启用后，审核人员可将回答、问题、品牌、事实和引用片段发送至所选模型。模型调用可能产生费用。</p>
      <div class="inputs">
        <label>API 渠道<WorkspaceSelect v-model="draft.channelId" aria-label="核验渠道" required
          :disabled="busy" @change="draft.key = ''; draft.modelName = ''">
          <ElOption v-for="c in choices" :key="c.id" :value="c.id" :label="c.label" />
        </WorkspaceSelect></label>
        <label>模型名称<input v-model.trim="draft.modelName" required maxlength="128" placeholder="填写供应商模型 ID" :disabled="busy"></label>
        <label>超时（毫秒）<input v-model.number="draft.timeoutMs" type="number" required min="100" max="15000" :disabled="busy"></label>
        <label>核验状态<WorkspaceSelect v-model="draft.state" aria-label="核验状态" :disabled="busy">
          <ElOption value="disabled" label="停用" /><ElOption value="enabled" label="启用" />
        </WorkspaceSelect></label>
        <label>密钥来源<WorkspaceSelect v-model="draft.mode" aria-label="核验密钥来源" :disabled="busy" @change="draft.key = ''">
          <ElOption value="shared" label="复用渠道密钥" /><ElOption value="independent" label="独立核验密钥" />
        </WorkspaceSelect></label>
        <label v-if="draft.mode === 'independent'">独立核验密钥<input v-model="draft.key" type="password" autocomplete="new-password"
          :required="!keepKey" maxlength="1024" :disabled="busy" :placeholder="keepKey ? '留空保留现有密钥' : '输入新的 API Key'"></label>
      </div>
      <p v-if="!selected">请选择已启用并绑定实现的 API 渠道。</p>
      <p v-else-if="draft.mode === 'shared'">使用所选渠道已保存的 API Key。更换或清除渠道密钥后，核验同步生效。</p>
      <div class="buttons">
        <ElButton type="primary" native-type="submit" :disabled="busy || !selected">保存核验配置</ElButton>
        <ElButton :disabled="busy" @click="draft = null">关闭配置</ElButton>
        <ElButton v-if="current.configured && current.enabled" :disabled="busy" @click="perform('disable')">立即停用</ElButton>
        <ElButton v-if="current.configured" :disabled="busy" @click="perform('reset')">恢复环境配置</ElButton>
      </div>
    </form>
  </section>
</template>

<style scoped>
.model { border:1px solid #dce5f4; border-radius:10px; background:white; padding:14px 16px; margin-bottom:16px; }
header,.buttons { display:flex; align-items:center; flex-wrap:wrap; gap:10px; }
header span,form p { font-size:13px; color:#536782; overflow-wrap:anywhere; }
header .el-button { margin-left:auto; }
.inputs { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(240px,100%),1fr)); gap:14px; }
.inputs label { display:grid; gap:6px; min-width:0; }
.inputs input { width:100%; min-width:0; }
.buttons { margin-top:16px; }
.buttons :deep(.el-button + .el-button) { margin-left:0; }
</style>

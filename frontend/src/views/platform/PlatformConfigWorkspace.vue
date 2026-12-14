<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElButton, ElOption, ElTag } from 'element-plus'
import { platformApi } from '../../api/platform.js'
import { channelLabel } from '../../collectionChannels.js'
import ReviewModelPanel from './ReviewModelPanel.vue'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'

const props = defineProps({ config: Object })
const api = platformApi(props.config)
const platforms = ref([])
const adapters = ref([])
const activeId = ref(null)
const platformForm = ref(null)
const channelForm = ref(null)
const keyForm = ref(null)
const modelPanel = ref(null)
const busy = ref(false)
const error = ref('')
const active = computed(() => platforms.value.find(platform => platform.id === activeId.value))
const channelTypes = ['API', 'WEB', 'APP_ANDROID', 'APP_IOS', 'DESKTOP_WINDOWS']
const limits = [
  { key: 'apiTimeoutMs', label: '单次超时（毫秒）', min: 100, max: 15000, fallback: 15000 },
  { key: 'apiRetries', label: '最大重试次数', min: 0, max: 3, fallback: 1 },
  { key: 'apiConcurrency', label: '并发上限', min: 1, max: 32, fallback: 2 },
  { key: 'apiIntervalMs', label: '请求间隔（毫秒）', min: 0, max: 60000, fallback: 500 },
]
const keyStatuses = {
  CONFIGURED: { type: 'success', label: '渠道已配置密钥' },
  CLEARED: { type: 'warning', label: '密钥已清除，环境变量回退已关闭' },
  ENVIRONMENT_FALLBACK: { type: 'info', label: '沿用服务端环境配置' },
}
const typeName = code => ({ API: 'API 接口', REAL: '模拟采集' })[code] ?? channelLabel(code)
const adapterName = code => adapters.value.find(option => option.code === code)?.name ?? code ?? '无自动实现'
const options = computed(() => adapters.value.filter(option => option.channelCode === channelForm.value?.code &&
  (!option.platformCode || option.platformCode === active.value?.code)))

async function run(action) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await action()
  } catch (failure) {
    error.value = ({
      400: '请检查编码、显示顺序和采集实现的适用范围。',
      403: '当前账号无权管理平台和渠道。',
      404: '平台或渠道不存在。',
      409: '编码已存在，或渠道已启用。修改实现前请先停用渠道。',
      503: '请先在后端配置渠道密钥加密主密钥。',
    })[failure.response?.status] ?? '暂时无法读取或保存配置。'
  } finally {
    busy.value = false
  }
}

async function load() {
  platforms.value = (await api.platforms()).data
  if (!active.value) activeId.value = platforms.value[0]?.id ?? null
}

function choose(id) {
  activeId.value = id
  channelForm.value = null
  platformForm.value = null
  keyForm.value = null
}

function editPlatform(item) {
  channelForm.value = null
  keyForm.value = null
  platformForm.value = item ? { ...item, status: item.enabled ? 'ACTIVE' : 'DISABLED' }
    : { code: '', name: '', displayOrder: 0, status: 'DISABLED' }
}

function editChannel(item) {
  platformForm.value = null
  keyForm.value = null
  channelForm.value = item ? { ...item, adapterCode: item.adapterCode ?? '', status: item.enabled ? 'ACTIVE' : 'DISABLED' }
    : { code: '', adapterCode: '', displayOrder: 0, status: 'DISABLED' }
  channelForm.value.apiSettings = { ...item?.apiSettings }
}

function editKey(channel) {
  run(async () => {
    const path = api.keyPath(activeId.value, channel.id)
    const { data } = await api.keyStatus(path)
    platformForm.value = null
    channelForm.value = null
    keyForm.value = { channel, path, status: data.status, value: '', confirmClear: false }
  })
}

function updateKey(clear = false) {
  const entry = keyForm.value
  run(async () => {
    try {
      if (clear) await api.clearKey(entry.path)
      else await api.saveKey(entry.path, entry.value)
      await modelPanel.value?.refresh()
      entry.status = clear ? 'CLEARED' : 'CONFIGURED'
      entry.confirmClear = false
    } finally {
      entry.value = ''
    }
  })
}

function savePlatform() {
  run(async () => {
    const { id, code, name, status, displayOrder } = platformForm.value
    const input = { code, name, enabled: status === 'ACTIVE', displayOrder }
    const response = await api.savePlatform(id, input)
    if (!id) activeId.value = response.data.id
    platformForm.value = null
    await load()
  })
}

function saveChannel() {
  run(async () => {
    const { id, code, adapterCode, status, displayOrder } = channelForm.value
    const input = { code, adapterCode: adapterCode || null, enabled: status === 'ACTIVE', displayOrder }
    if (code === 'API') {
      input.apiSettings = Object.fromEntries(limits.map(({ key }) => {
        const value = channelForm.value.apiSettings[key]
        return [key, value === '' ? null : value ?? null]
      }))
    }
    await api.saveChannel(activeId.value, id, input)
    channelForm.value = null
    await load()
  })
}

onMounted(() => run(async () => {
  adapters.value = (await api.adapters()).data
  await load()
}))
</script>

<template>
  <header class="page-heading workspace-toolbar workspace-toolbar--center">
    <h1>平台与渠道配置</h1>
    <ElButton type="primary" :disabled="busy" @click="editPlatform()">新增平台</ElButton>
  </header>
  <p v-if="error" class="error" role="alert">{{ error }}</p>
  <ReviewModelPanel ref="modelPanel" :api="api" :platforms="platforms" />
  <div class="table-wrap">
    <table>
      <thead><tr><th>平台</th><th>编码</th><th>顺序</th><th>状态</th><th>操作</th></tr></thead>
      <tbody>
        <tr v-for="platform in platforms" :key="platform.id">
          <td>{{ platform.name }}</td><td>{{ platform.code }}</td><td>{{ platform.displayOrder }}</td>
          <td><ElTag :type="platform.enabled ? 'success' : 'info'">{{ platform.enabled ? '启用' : '停用' }}</ElTag></td>
          <td><ElButton link :type="platform.id === activeId ? 'primary' : 'info'" :disabled="busy" @click="choose(platform.id)">渠道</ElButton>
            <ElButton link :disabled="busy" @click="editPlatform(platform)">编辑</ElButton></td>
        </tr>
      </tbody>
    </table>
  </div>
  <form v-if="platformForm" class="editor" @submit.prevent="savePlatform">
    <label>平台编码<input v-model.trim="platformForm.code" required pattern="[A-Z0-9_]{1,48}" :disabled="!!platformForm.id"></label>
    <label>平台名称<input v-model.trim="platformForm.name" required maxlength="100"></label>
    <label>显示顺序<input v-model.number="platformForm.displayOrder" required type="number" min="0" max="9999"></label>
    <label>状态<WorkspaceSelect v-model="platformForm.status" aria-label="平台状态">
      <ElOption value="ACTIVE" label="启用" /><ElOption value="DISABLED" label="停用" />
    </WorkspaceSelect></label>
    <div class="actions">
      <ElButton type="primary" native-type="submit" :loading="busy">保存平台</ElButton>
      <ElButton @click="platformForm = null">取消</ElButton>
    </div>
  </form>
  <section v-if="active">
    <header class="page-heading workspace-toolbar workspace-toolbar--center">
      <h2 class="toolbar-title">{{ active.name }}的渠道</h2>
      <ElButton :disabled="busy" @click="editChannel()">新增渠道</ElButton>
    </header>
    <div class="table-wrap">
      <table>
        <thead><tr><th>渠道</th><th>采集实现</th><th>执行要求</th><th>顺序</th><th>状态</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="channel in active.channels" :key="channel.id">
            <td>{{ typeName(channel.code) }}</td><td>{{ adapterName(channel.adapterCode) }}</td>
            <td>{{ channel.adapterCode && channel.deviceType ? '已授权设备会话' : channel.code === 'API' ? '供应商凭据' : '—' }}</td>
            <td>{{ channel.displayOrder }}</td>
            <td><ElTag :type="channel.enabled ? 'success' : 'info'">{{ channel.enabled ? '启用' : '停用' }}</ElTag></td>
            <td>
                <ElButton :disabled="busy" @click="editChannel(channel)">编辑</ElButton>
                <ElButton v-if="channel.sourceLayer === 'API' && channel.adapterCode" type="primary"
                  :disabled="busy" @click="editKey(channel)">API Key</ElButton>
            </td>
          </tr>
          <tr v-if="!active.channels.length"><td class="empty" colspan="6">暂无配置的渠道</td></tr>
        </tbody>
      </table>
    </div>
    <form v-if="keyForm" class="editor key-editor" @submit.prevent="updateKey()">
      <div class="key-heading">
        <label for="channel-api-key">{{ adapterName(keyForm.channel.adapterCode) }} 的 API Key</label>
        <span role="status">
          <ElTag v-if="keyStatuses[keyForm.status]" :type="keyStatuses[keyForm.status].type">
            {{ keyStatuses[keyForm.status].label }}
          </ElTag>
        </span>
      </div>
      <input id="channel-api-key" v-model="keyForm.value" type="password" autocomplete="new-password"
        required maxlength="1024" placeholder="输入新的 API Key">
      <div class="actions">
        <ElButton type="primary" native-type="submit" :loading="busy">保存密钥</ElButton>
        <ElButton v-if="keyForm.status !== 'CLEARED' && !keyForm.confirmClear" :disabled="busy"
          @click="keyForm.confirmClear = true">清除密钥</ElButton>
        <ElButton v-if="keyForm.confirmClear" type="danger" :disabled="busy"
          @click="updateKey(true)">确认清除并停止回退</ElButton>
        <ElButton :disabled="busy" @click="keyForm = null">关闭</ElButton>
      </div>
    </form>
    <form v-if="channelForm" class="editor" @submit.prevent="saveChannel">
      <label>渠道类型<WorkspaceSelect v-model="channelForm.code" aria-label="渠道类型" required
        :disabled="!!channelForm.id" @change="channelForm.adapterCode = ''">
        <ElOption v-if="channelForm.code === 'REAL'" value="REAL" label="模拟采集" />
        <ElOption v-for="code in channelTypes" :key="code" :value="code" :label="typeName(code)" />
      </WorkspaceSelect></label>
      <label>采集实现<WorkspaceSelect v-model="channelForm.adapterCode" aria-label="采集实现"
        :disabled="!channelForm.code || active.channels.some(item => item.id === channelForm.id && item.enabled)">
        <ElOption value="" label="无自动实现" />
        <ElOption v-for="option in options" :key="option.code" :value="option.code" :label="option.name" />
      </WorkspaceSelect></label>
      <label>显示顺序<input v-model.number="channelForm.displayOrder" required type="number" min="0" max="9999"></label>
      <label>状态<WorkspaceSelect v-model="channelForm.status" aria-label="渠道状态">
        <ElOption value="ACTIVE" label="启用" /><ElOption value="DISABLED" label="停用" />
      </WorkspaceSelect></label>
      <fieldset v-if="channelForm.code === 'API'" class="api-settings">
        <legend>API 请求设置</legend>
        <p>留空继承服务端配置。保存后从下一次领取任务开始生效，重试可能产生额外费用。</p>
        <div class="api-limits">
          <label v-for="field in limits" :key="field.key">{{ field.label }}
            <input v-model.number="channelForm.apiSettings[field.key]" type="number" step="1"
              :min="field.min" :max="field.max" :placeholder="'系统默认 ' + field.fallback">
            <small>{{ field.min }} – {{ field.max }}</small>
          </label>
        </div>
        <ElButton size="small" @click="channelForm.apiSettings = {}">全部恢复继承</ElButton>
      </fieldset>
      <div class="actions">
        <ElButton type="primary" native-type="submit" :loading="busy">保存渠道</ElButton>
        <ElButton @click="channelForm = null">取消</ElButton>
      </div>
    </form>
  </section>
</template>

<style scoped>
.key-editor { grid-template-columns: minmax(0, 1fr); gap: 12px; }
.key-heading { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; }
.key-heading label { margin: 0; font-weight: 600; }
.key-editor > input { width: 100%; max-width: 480px; }
.key-editor .actions { flex-wrap: wrap; }
.key-editor .actions :deep(.el-button + .el-button) { margin-inline-start: 0; }
.api-settings { grid-column: 1 / -1; min-width: 0; padding: 14px 16px; margin: 0; border: 1px solid #dce5f4; border-radius: 10px; background: #f8faff; }
.api-settings legend { padding: 0 6px; font-weight: 600; }
.api-settings p, .api-settings small { color: #526682; font-size: 12px; margin: 0; }
.api-limits { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(168px, 100%), 1fr)); gap: 14px; margin: 12px 0; }
.api-limits input { width: 100%; min-width: 0; }
</style>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElButton, ElOption, ElTag } from 'element-plus'
import { request } from '../api/request.js'
import { channelLabel } from '../collectionChannels.js'
import WorkspaceSelect from './WorkspaceSelect.vue'

const props = defineProps({ config: Object })
const base = '/platform/collection'
const platforms = ref([])
const adapters = ref([])
const activeId = ref(null)
const platformForm = ref(null)
const channelForm = ref(null)
const keyForm = ref(null)
const busy = ref(false)
const error = ref('')
const active = computed(() => platforms.value.find(platform => platform.id === activeId.value))
const channelTypes = ['API', 'WEB', 'APP_ANDROID', 'APP_IOS', 'DESKTOP_WINDOWS']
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
  platforms.value = (await request.get(base + '/platforms', props.config)).data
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
}

function editKey(channel) {
  run(async () => {
    const path = base + '/platforms/' + activeId.value + '/channels/' + channel.id + '/api-key'
    const { data } = await request.get(path, props.config)
    platformForm.value = null
    channelForm.value = null
    keyForm.value = { channel, path, status: data.status, value: '', confirmClear: false }
  })
}

function updateKey(clear = false) {
  const entry = keyForm.value
  run(async () => {
    try {
      if (clear) await request.delete(entry.path, props.config)
      else await request.put(entry.path, { key: entry.value }, props.config)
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
    const path = base + '/platforms'
    if (id) await request.put(path + '/' + id, input, props.config)
    else activeId.value = (await request.post(path, input, props.config)).data.id
    platformForm.value = null
    await load()
  })
}

function saveChannel() {
  run(async () => {
    const { id, code, adapterCode, status, displayOrder } = channelForm.value
    const input = { code, adapterCode: adapterCode || null, enabled: status === 'ACTIVE', displayOrder }
    const path = base + '/platforms/' + activeId.value + '/channels'
    if (id) await request.put(path + '/' + id, input, props.config)
    else await request.post(path, input, props.config)
    channelForm.value = null
    await load()
  })
}

onMounted(() => run(async () => {
  adapters.value = (await request.get(base + '/adapters', props.config)).data
  await load()
}))
</script>

<template>
  <header class="page-heading workspace-toolbar workspace-toolbar--center">
    <h1>平台与渠道配置</h1>
    <ElButton type="primary" :disabled="busy" @click="editPlatform()">新增平台</ElButton>
  </header>
  <p v-if="error" class="error" role="alert">{{ error }}</p>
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
              <div class="channel-actions">
                <ElButton size="small" :disabled="busy" @click="editChannel(channel)">编辑</ElButton>
                <ElButton v-if="channel.sourceLayer === 'API' && channel.adapterCode" size="small" type="primary" plain
                  :disabled="busy" @click="editKey(channel)">API Key</ElButton>
              </div>
            </td>
          </tr>
          <tr v-if="!active.channels.length"><td class="empty" colspan="6">暂无配置的渠道</td></tr>
        </tbody>
      </table>
    </div>
    <form v-if="keyForm" class="editor" @submit.prevent="updateKey()">
      <label>{{ adapterName(keyForm.channel.adapterCode) }} 的 API Key<input v-model="keyForm.value" type="password" autocomplete="new-password"
        required maxlength="1024" placeholder="输入新的 API Key"></label>
      <div>
        <p role="status">{{ {
          CONFIGURED: '渠道已配置密钥',
          CLEARED: '密钥已清除，环境变量回退已关闭',
          ENVIRONMENT_FALLBACK: '渠道未保存密钥，沿用服务端环境配置',
        }[keyForm.status] }}</p>
      </div>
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
      <div class="actions">
        <ElButton type="primary" native-type="submit" :loading="busy">保存渠道</ElButton>
        <ElButton @click="channelForm = null">取消</ElButton>
      </div>
    </form>
  </section>
</template>

<style scoped>
.channel-actions { display: inline-flex; align-items: center; gap: 8px; white-space: nowrap; }
.channel-actions :deep(.el-button) { min-width: 74px; height: 32px; margin: 0; border-radius: 8px; }
</style>

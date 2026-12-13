<script setup>
import { formatBeijingTime } from '../../beijingTime.js'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElButton, ElTag, ElOption } from 'element-plus'
import { request } from '../../api/request.js'
import { captureDiagnosticLabel, channelLabel } from '../../collectionChannels.js'

const props = defineProps({ config: { type: Object, required: true } })
const base = '/collection-accounts'
const accounts = ref([])
const channels = ref([])
const devices = ref([])
const brands = ref([])
const detail = ref(null)
const busy = ref(false)
const error = ref('')
const editing = ref(false)
const showDevice = ref(false)
const issuedCredential = ref(null)
const filter = reactive({ platform: '', status: '' })
const form = reactive({ platformId: '', alias: '', maskedIdentifier: '', status: 'ACTIVE' })
const binding = reactive({ channelId: '', deviceId: '', sessionRef: '' })
const deviceForm = reactive({ deviceCode: '', deviceType: 'PC' })
const brandId = ref('')
const loginLabels = { PENDING: '待确认', MANUAL_CONFIRMED: '人工已确认', VERIFIED: '设备已验证', REAUTH_REQUIRED: '待重新授权' }
const deviceLabels = { PC: '电脑', ANDROID: 'Android', IOS: 'iOS' }
const path = computed(() => base + '/' + detail.value.account.id)
const platforms = computed(() => [...new Map(channels.value.map(c => [c.platformId, c.platformName]))])
const filtered = computed(() => accounts.value.filter(a =>
  (!filter.platform || a.platformId === filter.platform) && (!filter.status || a.status === filter.status)))
const accountChannels = computed(() => channels.value.filter(c => c.platformId === detail.value?.account.platformId))
const enabledDevices = computed(() => devices.value.filter(d => d.status === 'ENABLED' &&
  d.deviceType === channels.value.find(c => c.id === binding.channelId)?.deviceType))
const availableBrands = computed(() => brands.value.filter(b => b.status === 'ACTIVE' && !detail.value?.brandIds.includes(b.id)))
const platformName = id => platforms.value.find(([platformId]) => platformId === id)?.[1] ?? '平台 #' + id
const channelName = id => channelLabel(channels.value.find(c => c.id === id)?.code ?? '渠道 #' + id)
const deviceName = id => devices.value.find(d => d.id === id)?.deviceCode ?? '设备 #' + id
const brandName = id => brands.value.find(b => b.id === id)?.name ?? '品牌 #' + id

async function run(action) {
  busy.value = true
  error.value = ''
  try {
    await action()
  } catch (failure) {
    error.value = ({
      400: '请检查必填字段、渠道和设备类型。', 401: '登录已过期，请重新登录。',
      403: '当前用户无权管理采集账号。', 404: '记录不存在或已变更。',
      409: '当前操作与设备或会话状态冲突。',
    })[failure.response?.status] ?? '操作失败，请稍后重试。'
  } finally {
    busy.value = false
  }
}

async function refreshAccounts() {
  const result = await request.get(base, props.config)
  accounts.value = result.data.map(({ account, brandIds, confirmedChannelIds }) => ({
    ...account, brandIds, confirmedChannelIds,
  }))
}

async function refreshDetail(id = detail.value?.account.id) {
  if (id) detail.value = (await request.get(base + '/' + id, props.config)).data
}

function edit(row) {
  Object.assign(form, row ? {
    platformId: row.platformId, alias: row.alias, maskedIdentifier: row.maskedIdentifier ?? '', status: row.status,
  } : { platformId: '', alias: '', maskedIdentifier: '', status: 'ACTIVE' })
  editing.value = row ? row.id : 'new'
}

function save() {
  run(async () => {
    const result = editing.value === 'new' ? await request.post(base, form, props.config)
      : await request.patch(base + '/' + editing.value, form, props.config)
    editing.value = false
    await refreshAccounts()
    await refreshDetail(result.data.id)
  })
}

function open(id) {
  brandId.value = ''
  Object.assign(binding, { channelId: '', deviceId: '', sessionRef: '' })
  run(() => refreshDetail(id))
}

function updateDetail(action) {
  run(async () => {
    await action()
    await Promise.all([refreshDetail(), refreshAccounts()])
  })
}

function grant() {
  updateDetail(async () => {
    await request.put(path.value + '/brands/' + brandId.value, null, props.config)
    brandId.value = ''
  })
}

function bind() {
  updateDetail(async () => {
    await request.post(path.value + '/sessions', binding, props.config)
    Object.assign(binding, { channelId: '', deviceId: '', sessionRef: '' })
  })
}

function sessionAction(session, action) {
  const url = path.value + '/sessions/' + session.id
  updateDetail(() => action ? request.put(url + '/' + action, null, props.config) : request.delete(url, props.config))
}

function requestProbe(session) {
  const device = devices.value.find(item => item.id === session.deviceId)
  if (!device?.credentialConfigured) {
    error.value = '请先为绑定设备签发采集凭据。'
    return
  }
  updateDetail(() => request.post(path.value + '/sessions/' + session.id + '/login-probe', null, props.config))
}

async function refreshDevices() {
  devices.value = (await request.get('/collection-devices', props.config)).data
}

function changeCredential(device, revoke = false) {
  if (device.credentialConfigured && !window.confirm(
    revoke ? '撤销后，当前采集进程将无法连接。确认撤销？' : '重新签发将使当前凭据失效。确认继续？',
  )) return
  run(async () => {
    issuedCredential.value = null
    const endpoint = '/collection-devices/' + device.id + '/agent-credential'
    if (revoke) {
      await request.delete(endpoint, props.config)
    } else {
      issuedCredential.value = (await request.post(endpoint, null, props.config)).data
    }
    await refreshDevices()
  })
}

function register() {
  run(async () => {
    await request.post('/collection-devices', deviceForm, props.config)
    await refreshDevices()
    deviceForm.deviceCode = ''
  })
}

onMounted(() => run(async () => {
  await Promise.all([
    refreshAccounts(),
    request.get('/collection-channels', props.config).then(result => { channels.value = result.data }),
    refreshDevices(),
    request.get('/brands', props.config).then(result => { brands.value = result.data }),
  ])
}))
</script>

<template>
  <section class="collection">
    <header class="workspace-toolbar workspace-toolbar--center">
      <h1>采集账号</h1>
      <ElButton :disabled="busy" @click="showDevice = !showDevice; issuedCredential = null">设备管理</ElButton>
      <ElButton type="primary" :disabled="busy" @click="edit()">新增账号</ElButton>
    </header>
    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <form v-if="showDevice" class="collection-form workspace-toolbar" @submit.prevent="register">
      <label>设备编码 <input v-model.trim="deviceForm.deviceCode" required maxlength="100" pattern="[a-zA-Z0-9_-]+"></label>
      <label>设备类型 <WorkspaceSelect v-model="deviceForm.deviceType" aria-label="设备类型">
        <ElOption v-for="(name, code) in deviceLabels" :key="code" :value="code" :label="name" />
      </WorkspaceSelect></label>
      <ElButton native-type="submit" :disabled="busy">保存设备</ElButton>
      <ElButton :disabled="busy" @click="showDevice = false; issuedCredential = null">关闭</ElButton>
    </form>
    <template v-if="showDevice">
      <div class="table-wrap" v-if="devices.length"><table>
        <thead><tr><th>设备</th><th>类型</th><th>采集凭据</th><th>操作</th></tr></thead>
        <tbody><tr v-for="device in devices" :key="device.id">
          <td>{{ device.deviceCode }}</td><td>{{ deviceLabels[device.deviceType] ?? device.deviceType }}</td>
          <td>{{ device.credentialConfigured ? '已签发' : '未签发' }}</td>
          <td>
            <ElButton link type="primary" :disabled="busy || device.status !== 'ENABLED'" @click="changeCredential(device)">
              {{ device.credentialConfigured ? '重新签发' : '签发凭据' }}
            </ElButton>
            <ElButton v-if="device.credentialConfigured" link type="danger" :disabled="busy" @click="changeCredential(device, true)">撤销</ElButton>
          </td>
        </tr></tbody>
      </table></div>
      <div v-if="issuedCredential" class="collection-form" role="status">
        <span>设备 ID {{ issuedCredential.deviceId }}。凭据只显示一次，请保存到对应采集进程。</span>
        <code>{{ issuedCredential.token }}</code>
        <ElButton @click="issuedCredential = null">隐藏凭据</ElButton>
      </div>
    </template>

    <form v-if="editing" class="collection-form workspace-toolbar" @submit.prevent="save">
      <label>平台 <WorkspaceSelect v-model="form.platformId" :disabled="editing !== 'new'" required aria-label="平台">
        <ElOption v-for="[id, name] in platforms" :key="id" :value="id" :label="name" />
      </WorkspaceSelect></label>
      <label>别名 <input v-model.trim="form.alias" required maxlength="100"></label>
      <label>脱敏标识 <input v-model.trim="form.maskedIdentifier" maxlength="80" placeholder="如 ****1234"></label>
      <label v-if="editing !== 'new'">状态 <WorkspaceSelect v-model="form.status" aria-label="状态">
        <ElOption value="ACTIVE" label="启用" /><ElOption value="DISABLED" label="停用" />
      </WorkspaceSelect></label>
      <ElButton type="primary" native-type="submit" :disabled="busy">保存账号</ElButton>
      <ElButton :disabled="busy" @click="editing = false">取消</ElButton>
    </form>

    <div class="workspace-toolbar workspace-toolbar--surface">
      <label class="toolbar-field">平台 <WorkspaceSelect v-model="filter.platform" aria-label="筛选平台">
        <ElOption value="" label="全部" />
        <ElOption v-for="[id, name] in platforms" :key="id" :value="id" :label="name" />
      </WorkspaceSelect></label>
      <label class="toolbar-field">状态 <WorkspaceSelect v-model="filter.status" aria-label="筛选状态">
        <ElOption value="" label="全部" /><ElOption value="ACTIVE" label="启用" /><ElOption value="DISABLED" label="停用" />
      </WorkspaceSelect></label>
    </div>
    <div class="table-wrap"><table>
      <thead><tr><th>平台</th><th>别名</th><th>脱敏标识</th><th>状态</th><th>已确认渠道</th><th>授权品牌</th><th>操作</th></tr></thead>
      <tbody>
        <tr v-for="row in filtered" :key="row.id">
          <td>{{ platformName(row.platformId) }}</td><td>{{ row.alias }}</td><td>{{ row.maskedIdentifier || '—' }}</td>
          <td>{{ row.status === 'ACTIVE' ? '启用' : '停用' }}</td>
          <td>{{ row.status === 'ACTIVE' ? row.confirmedChannelIds.map(channelName).join('、') || '—' : '—' }}</td>
          <td>{{ row.brandIds?.map(brandName).join('、') || '—' }}</td>
          <td><ElButton link type="primary" :disabled="busy" @click="open(row.id)">详情</ElButton>
            <ElButton link :disabled="busy" @click="edit(row)">编辑</ElButton></td>
        </tr>
        <tr v-if="!filtered.length"><td colspan="7">{{ busy ? '正在加载…' : '没有匹配的采集账号' }}</td></tr>
      </tbody>
    </table></div>

    <section v-if="detail" class="collection-detail">
      <header class="workspace-toolbar workspace-toolbar--center"><h2>{{ detail.account.alias }}</h2>
        <ElButton :disabled="busy" @click="updateDetail(() => {})">刷新</ElButton>
        <ElButton :disabled="busy" @click="detail = null">关闭详情</ElButton>
      </header>
      <h3>登录会话</h3>
      <p>请先在目标设备登录平台。会话标识填写设备侧配置的名称，账号密码和验证码在目标平台输入。</p>
      <form class="collection-form workspace-toolbar" @submit.prevent="bind">
        <label>渠道 <WorkspaceSelect v-model="binding.channelId" required @change="binding.deviceId = ''" aria-label="渠道">
          <ElOption v-for="c in accountChannels" :key="c.id" :value="c.id" :label="channelLabel(c.code)" />
        </WorkspaceSelect></label>
        <label>设备 <WorkspaceSelect v-model="binding.deviceId" required aria-label="设备">
          <ElOption v-for="d in enabledDevices" :key="d.id" :value="d.id" :label="d.deviceCode" />
        </WorkspaceSelect></label>
        <label>会话标识 <input v-model.trim="binding.sessionRef" required maxlength="100" pattern="[a-zA-Z0-9_-]+"></label>
        <ElButton native-type="submit" :disabled="busy">绑定会话</ElButton>
      </form>
      <div class="table-wrap"><table>
        <thead><tr><th>渠道</th><th>设备</th><th>登录状态</th><th>最近确认（北京时间）</th><th>失败代码</th><th>操作</th></tr></thead>
        <tbody>
          <tr v-for="s in detail.sessions" :key="s.id">
            <td>{{ channelName(s.channelId) }}</td><td>{{ deviceName(s.deviceId) }}</td>
            <td><ElTag>{{ loginLabels[s.loginStatus] ?? s.loginStatus }}</ElTag>
              <small v-if="s.probeRequestedAt"> · {{ formatBeijingTime(s.probeRequestedAt) }}（北京时间） 已申请验证</small>
            </td>
            <td>{{ formatBeijingTime(s.verifiedAt) }}</td><td>{{ captureDiagnosticLabel(s.lastFailureCode) || '—' }}</td>
            <td><ElButton link type="primary" :disabled="busy" @click="requestProbe(s)">设备验证</ElButton>
              <ElButton link :disabled="busy" @click="sessionAction(s, 'manual-confirmation')">人工确认登录</ElButton>
              <ElButton link :disabled="busy" @click="sessionAction(s, 'reauthorization')">标记需重新授权</ElButton>
              <ElButton link type="danger" :disabled="busy" @click="sessionAction(s)">解绑</ElButton></td>
          </tr>
          <tr v-if="!detail.sessions.length"><td colspan="6">暂无登录会话</td></tr>
        </tbody>
      </table></div>
      <h3>品牌授权</h3>
      <form class="collection-form workspace-toolbar" @submit.prevent="grant">
        <label>添加品牌 <WorkspaceSelect v-model="brandId" required aria-label="添加品牌">
          <ElOption v-for="b in availableBrands" :key="b.id" :value="b.id" :label="b.name" />
        </WorkspaceSelect></label>
        <ElButton native-type="submit" :disabled="busy">授权</ElButton>
      </form>
      <ul v-if="detail.brandIds.length">
        <li v-for="id in detail.brandIds" :key="id">{{ brandName(id) }}
          <ElButton type="danger" link :disabled="busy" @click="updateDetail(() => request.delete(path + '/brands/' + id, props.config))">撤销授权</ElButton>
        </li>
      </ul>
      <p v-else>暂无品牌授权</p>
      <h3>最近采集记录</h3>
      <div class="table-wrap" v-if="detail.attempts.length"><table>
        <thead><tr><th>批次 / 任务</th><th>品牌</th><th>渠道</th><th>设备</th><th>状态</th><th>失败代码</th><th>开始时间（北京时间）</th></tr></thead>
        <tbody><tr v-for="a in detail.attempts" :key="a.id">
          <td>{{ a.batchId }} / {{ a.taskId }}</td><td>{{ a.brandName }}</td><td>{{ channelLabel(a.channelCode) }}</td>
          <td>{{ a.deviceCode }}</td><td>{{ a.status }}</td>
          <td>{{ a.errorCode || '—' }}<small v-if="a.diagnosticCode"> · {{ captureDiagnosticLabel(a.diagnosticCode) }}</small></td>
          <td>{{ formatBeijingTime(a.startedAt) }}</td>
        </tr></tbody>
      </table></div>
      <p v-else>暂无采集记录</p>
    </section>
  </section>
</template>

<style scoped>
.collection { display: grid; grid-template-columns: minmax(0, 1fr); gap: 14px; }
.collection h1, .collection h2 { margin: 0 auto 0 0; }
.collection-form:not(.workspace-toolbar) { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; }
.collection-form { padding: 12px; border: 1px solid #d9e0eb; border-radius: 6px; }
.collection-form label { display: grid; gap: 5px; margin: 0; }
.collection-detail { min-width: 0; background: white; padding: 16px; border: 1px solid #d9e0eb; border-radius: 6px; }
.collection-detail table { margin-top: 10px; }
.collection table { width: 100%; }
.collection p { margin: 6px 0; }
</style>

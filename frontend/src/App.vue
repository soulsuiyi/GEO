<script setup>
import WorkspaceSelect from './components/WorkspaceSelect.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElButton, ElTag, ElOption } from 'element-plus'
import { request } from './api/request.js'
import BrandWorkspace from './components/BrandWorkspace.vue'
import MonitoringWorkspace from './components/MonitoringWorkspace.vue'
import CollectionAccountWorkspace from './components/CollectionAccountWorkspace.vue'
import PlatformConfigWorkspace from './components/PlatformConfigWorkspace.vue'

const profile = ref(null)
const accessToken = ref('')
const rows = ref([])
const page = ref('brands')
const busy = ref(false)
const restoring = ref(true)
const error = ref('')
const editing = ref(null)
const form = reactive({})
const login = reactive({ loginName: '', password: '' })
const roles = {
  PLATFORM_ADMIN: '平台管理员', ENTERPRISE_ADMIN: '企业管理员',
  OPERATOR: '运营', REVIEWER: '审核', VIEWER: '只读',
}
const memberRoles = ['VIEWER', 'OPERATOR', 'REVIEWER', 'ENTERPRISE_ADMIN']
const navigation = computed(() => {
  if (profile.value?.role === 'PLATFORM_ADMIN') return [
    { id: 'enterprises', name: '企业管理' }, { id: 'platform-config', name: '平台与渠道配置' },
  ]
  return [
    { id: 'diagnosis', name: 'AI 可见度诊断' },
    { id: 'monitoring', name: 'GEO 效果监测' },
    { id: 'knowledge', name: '云知识库' },
    { id: 'brands', name: '品牌管理' },
    { id: 'questions', name: '问题库' },
    ...(profile.value?.role === 'ENTERPRISE_ADMIN' ? [
      { id: 'collection-accounts', name: '采集账号' }, { id: 'members', name: '成员管理' },
    ] : []),
  ]
})
const title = computed(() => navigation.value.find(item => item.id === page.value)?.name)
const activeEnterprise = computed(() => profile.value?.memberships.find(item => item.id === profile.value.enterpriseId))
const canWrite = computed(() => page.value !== 'brands' || ['ENTERPRISE_ADMIN', 'OPERATOR'].includes(profile.value?.role))
const endpoint = computed(() => page.value === 'enterprises' ? '/platform/enterprises' : '/' + page.value)
const brandWorkspace = computed(() => ['knowledge', 'questions'].includes(page.value))
const monitoringWorkspace = computed(() => ['diagnosis', 'monitoring'].includes(page.value))

function authorized() {
  return { headers: { Authorization: 'Bearer ' + accessToken.value } }
}

async function loadRows() {
  if (brandWorkspace.value || monitoringWorkspace.value || ['collection-accounts', 'platform-config'].includes(page.value)) return
  rows.value = (await request.get(endpoint.value, authorized())).data
}

function clearSession() {
  accessToken.value = ''
  profile.value = null
  rows.value = []
  editing.value = null
}

async function launch(task) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await task()
  } catch (failure) {
    if (failure.response?.status === 401 && profile.value) clearSession()
    error.value = ({
      400: '请检查输入内容和密码长度。',
      401: '账号、密码或登录状态无效。',
      403: '当前账号无权执行此操作。',
      404: '记录不存在，或后端未启用 mysql 配置。',
      409: '账号或编码已存在，或当前操作与现有状态冲突。',
    })[failure.response?.status] || '服务暂不可用，请稍后重试。'
  } finally {
    busy.value = false
  }
}

async function acceptToken(response) {
  accessToken.value = response.data.accessToken
  profile.value = (await request.get('/auth/me', authorized())).data
  editing.value = null
  page.value = navigation.value[0].id
  await loadRows()
}

async function signIn() {
  await launch(async () => {
    try {
      await acceptToken(await request.post('/auth/login', login))
    } finally {
      login.password = ''
    }
  })
}

function switchEnterprise(enterpriseId) {
  if (enterpriseId === profile.value.enterpriseId) return
  launch(async () => acceptToken(await request.post('/auth/switch-enterprise', { enterpriseId }, authorized())))
}

function signOut() {
  launch(async () => {
    try {
      await request.post('/auth/logout', {}, authorized())
    } finally {
      clearSession()
    }
  })
}

function choose(id) {
  launch(async () => {
    page.value = id
    editing.value = null
    rows.value = []
    await loadRows()
  })
}

function startEdit(row) {
  editing.value = row?.id ?? 'new'
  Object.assign(form, { code: '', name: '', loginName: '', password: '', role: 'VIEWER', status: 'ACTIVE',
    domain: '', mainBusiness: '', mainRegion: '' }, row || {})
}

function save() {
  launch(async () => {
    const details = { domain: form.domain || '', mainBusiness: form.mainBusiness || '', mainRegion: form.mainRegion || '' }
    if (editing.value === 'new') {
      const payload = page.value === 'brands' ? { code: form.code, name: form.name, ...details }
        : page.value === 'members' ? { loginName: form.loginName, password: form.password, role: form.role }
          : { code: form.code, name: form.name, loginName: form.loginName, password: form.password }
      await request.post(endpoint.value, payload, authorized())
    } else {
      const payload = page.value === 'brands' ? { name: form.name, status: form.status, ...details }
        : page.value === 'members' ? { role: form.role, status: form.status } : { status: form.status }
      await request.patch(endpoint.value + '/' + editing.value, payload, authorized())
    }
    form.password = ''
    editing.value = null
    await loadRows()
  })
}

onMounted(async () => {
  try {
    await acceptToken(await request.post('/auth/refresh', {}, { headers: { 'X-GEO-Refresh': '1' } }))
  } catch {
    clearSession()
  } finally {
    restoring.value = false
  }
})
</script>

<template>
  <header class="header">
    <strong>GEO Monitor</strong>
    <div v-if="profile" class="account">
      <WorkspaceSelect v-if="profile.memberships.length > 1" aria-label="切换企业" :model-value="profile.enterpriseId" :disabled="busy" @change="switchEnterprise">
        <ElOption v-for="membership in profile.memberships" :key="membership.id" :value="membership.id" :label="membership.name" />
      </WorkspaceSelect>
      <span v-else-if="activeEnterprise">{{ activeEnterprise.name }}</span>
      <span>{{ roles[profile.role] }}</span>
      <ElButton :disabled="busy" @click="signOut">退出</ElButton>
    </div>
  </header>
  <main v-if="restoring" class="login" role="status">正在检查登录状态…</main>
  <main v-else-if="!profile" class="login">
    <h1>登录工作台</h1>
    <form @submit.prevent="signIn">
      <label>账号<input v-model="login.loginName" autocomplete="username" maxlength="128" required></label>
      <label>密码<input v-model="login.password" type="password" autocomplete="current-password" required></label>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <ElButton native-type="submit" type="primary" :loading="busy">登录</ElButton>
    </form>
  </main>
  <div v-else class="layout">
    <nav aria-label="工作台导航">
      <button v-for="item in navigation" :key="item.id" :aria-current="page === item.id ? 'page' : null" :disabled="busy" @click="choose(item.id)">{{ item.name }}</button>
    </nav>
    <main v-if="monitoringWorkspace" class="workspace">
      <MonitoringWorkspace :key="profile.enterpriseId + ':' + page" :kind="page" :role="profile.role" :config="authorized()" />
    </main>
    <main v-else-if="page === 'platform-config'" class="workspace">
      <PlatformConfigWorkspace :config="authorized()" />
    </main>
    <main v-else-if="page === 'collection-accounts'" class="workspace">
      <CollectionAccountWorkspace :key="profile.enterpriseId" :config="authorized()" />
    </main>
    <main v-else-if="brandWorkspace" class="workspace">
      <BrandWorkspace :key="profile.enterpriseId + ':' + page" :kind="page" :role="profile.role" :config="authorized()" />
    </main>
    <main v-else class="workspace">
      <div class="page-heading">
        <h1>{{ title }}</h1>
        <ElButton v-if="canWrite && editing === null" type="primary" :disabled="busy" @click="startEdit(null)">新增</ElButton>
      </div>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
      <form v-if="editing !== null" class="editor" @submit.prevent="save">
        <label v-if="page !== 'members' && (editing === 'new' || page === 'brands')">名称<input v-model="form.name" maxlength="150" required></label>
        <label v-if="editing === 'new' && page !== 'members'">编码<input v-model="form.code" maxlength="64" pattern="[a-zA-Z0-9_-]+" required></label>
        <label v-if="page === 'brands'">官网域名<input v-model="form.domain" maxlength="253"></label>
        <label v-if="page === 'brands'">主营业务<input v-model="form.mainBusiness" maxlength="300"></label>
        <label v-if="page === 'brands'">主营地域<input v-model="form.mainRegion" maxlength="150"></label>
        <label v-if="editing === 'new' && page !== 'brands'">{{ page === 'enterprises' ? '初始管理员账号' : '成员账号' }}<input v-model="form.loginName" autocomplete="off" maxlength="128" required></label>
        <label v-if="editing === 'new' && page !== 'brands'">初始密码<input v-model="form.password" type="password" autocomplete="new-password" minlength="12" required></label>
        <label v-if="page === 'members'">角色<WorkspaceSelect v-model="form.role" aria-label="角色">
          <ElOption v-for="role in memberRoles" :key="role" :value="role" :label="roles[role]" />
        </WorkspaceSelect></label>
        <label v-if="editing !== 'new'">状态<WorkspaceSelect v-model="form.status" aria-label="状态">
          <ElOption value="ACTIVE" label="启用" /><ElOption value="DISABLED" label="停用" />
        </WorkspaceSelect></label>
        <div class="actions">
          <ElButton type="primary" native-type="submit" :loading="busy">保存</ElButton>
          <ElButton :disabled="busy" @click="editing = null; form.password = ''">取消</ElButton>
        </div>
      </form>
      <div class="table-wrap">
        <table>
          <thead><tr><th>{{ page === 'members' ? '账号' : '名称' }}</th><th>{{ page === 'members' ? '角色' : '编码' }}</th><th>状态</th><th v-if="canWrite">操作</th></tr></thead>
          <tbody>
            <tr v-for="row in rows" :key="row.id">
              <td>{{ row.name || row.loginName }}</td>
              <td>{{ roles[row.role] || row.code }}</td>
              <td><ElTag :type="row.status === 'ACTIVE' ? 'success' : 'info'">{{ row.status === 'ACTIVE' ? '启用' : '停用' }}</ElTag></td>
              <td v-if="canWrite"><ElButton v-if="page !== 'members' || row.id !== profile.userId" text type="primary" :disabled="busy" @click="startEdit(row)">编辑</ElButton></td>
            </tr>
            <tr v-if="!rows.length"><td :colspan="canWrite ? 4 : 3" class="empty">暂无记录</td></tr>
          </tbody>
        </table>
      </div>
    </main>
  </div>
</template>

<style>
* { box-sizing: border-box; }
body { margin: 0; color: #172238; background: #f5f7fb; font: 15px system-ui, sans-serif; }
.header { height: 64px; padding: 0 28px; background: #101a30; color: #fff; display: flex; align-items: center; justify-content: space-between; }
.header strong { font-size: 19px; letter-spacing: -.02em; }
.account, .actions, .page-heading { display: flex; align-items: center; gap: 12px; }
.login { max-width: 440px; margin: 10vh auto; padding: 30px; background: white; border: 1px solid #e0e7f1; border-radius: 14px; }
h1 { margin: 0 0 18px; font-size: 25px; }
label { display: grid; gap: 6px; margin-bottom: 14px; color: #324666; font-size: 14px; }
input:not(.el-select__input, [type="checkbox"], [type="radio"]) { min-height: 36px; padding: 7px 10px; border: 1px solid #c9d4e4; border-radius: 6px; color: #172238; background: white; font: inherit; }
input:not(.el-select__input):focus-visible, button:focus-visible { outline: 2px solid #3863d6; outline-offset: 2px; }
.layout { display: grid; grid-template-columns: 206px minmax(0, 1fr); min-height: calc(100vh - 64px); }
nav { background: #14203a; padding: 20px 14px; }
nav button { text-align: left; width: 100%; padding: 11px 12px; border: 0; border-radius: 7px; margin: 3px 0; color: #dbe5f8; background: transparent; font: inherit; cursor: pointer; }
nav button[aria-current='page'] { background: #2d4783; color: white; }
.workspace { padding: 27px; }
.page-heading { justify-content: space-between; margin-bottom: 18px; }
.page-heading h1 { margin: 0; }
.editor, .table-wrap { margin-bottom: 16px; background: white; border: 1px solid #e0e7f1; border-radius: 10px; overflow: auto; }
.editor { padding: 18px; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px 16px; }
.actions { grid-column: 1 / -1; }
table { border-collapse: collapse; width: 100%; text-align: left; }
th, td { padding: 12px 16px; border-bottom: 1px solid #edf1f7; }
th { background: #f9fbfe; color: #3c506d; }
.empty { color: #60728d; text-align: center; padding: 25px; }
.error { color: #9b1c30; background: #fff0f1; padding: 10px; border-radius: 6px; }
</style>

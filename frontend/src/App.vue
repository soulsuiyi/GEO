<script setup>
import WorkspaceSelect from './components/WorkspaceSelect.vue'
import { computed, onMounted, ref } from 'vue'
import { ElButton, ElOption } from 'element-plus'
import { storeToRefs } from 'pinia'
import { useSession } from './stores/session.js'
import { sessionApi } from './api/session.js'
import { useDirectory } from './composables/useDirectory.js'
import { navigationFor, roles } from './router/navigation.js'
import SideNav from './components/layout/SideNav.vue'
import DirectoryPage from './views/admin/DirectoryPage.vue'
import LoginPage from './views/login/LoginPage.vue'
import BrandWorkspace from './views/content/BrandWorkspace.vue'
import MonitoringWorkspace from './views/monitoring/MonitoringWorkspace.vue'
import CollectionAccountWorkspace from './views/account/CollectionAccountWorkspace.vue'
import PlatformConfigWorkspace from './views/platform/PlatformConfigWorkspace.vue'

const session = useSession()
const { profile, accessToken } = storeToRefs(session)
const { authorized } = session
const page = ref('brands')
const busy = ref(false)
const restoring = ref(true)
const error = ref('')
const { rows, editing, form, canWrite, loadRows, reset, startEdit, save } = useDirectory(page, profile, launch, authorized)
const login = ref({ loginName: '', password: '' })
const navigation = computed(() => navigationFor(profile.value?.role))
const title = computed(() => navigation.value.find(item => item.id === page.value)?.name)
const activeEnterprise = computed(() => profile.value?.memberships.find(item => item.id === profile.value.enterpriseId))
const brandWorkspace = computed(() => ['knowledge', 'questions'].includes(page.value))
const monitoringWorkspace = computed(() => ['diagnosis', 'monitoring'].includes(page.value))

function clearSession() {
  session.clearSession()
  reset()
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
  profile.value = (await sessionApi.profile(authorized())).data
  reset()
  page.value = navigation.value[0].id
  await loadRows()
}

async function signIn() {
  await launch(async () => {
    try {
      await acceptToken(await sessionApi.login(login.value))
    } finally {
      login.value.password = ''
    }
  })
}

function switchEnterprise(enterpriseId) {
  if (enterpriseId === profile.value.enterpriseId) return
  launch(async () => acceptToken(await sessionApi.switchEnterprise(enterpriseId, authorized())))
}

function signOut() {
  launch(async () => {
    try {
      await sessionApi.logout(authorized())
    } finally {
      clearSession()
    }
  })
}

function choose(id) {
  launch(async () => {
    page.value = id
    reset()
    await loadRows()
  })
}

onMounted(async () => {
  try {
    await acceptToken(await sessionApi.refresh())
  } catch {
    clearSession()
  } finally {
    restoring.value = false
  }
})
</script>

<template>
  <main v-if="restoring" class="login-page" role="status">正在检查登录状态…</main>
  <LoginPage v-else-if="!profile" v-model="login" :error="error" :busy="busy" @submit="signIn" />
  <div v-else class="layout">
    <SideNav :navigation="navigation" :page="page" :busy="busy" @choose="choose" />
    <div class="content">
      <header class="header">
        <span class="breadcrumb">工作台 <span>/</span> {{ title }}</span>
        <div v-if="profile" class="account">
          <WorkspaceSelect v-if="profile.memberships.length > 1" aria-label="切换企业" :model-value="profile.enterpriseId" :disabled="busy" @change="switchEnterprise">
            <ElOption v-for="membership in profile.memberships" :key="membership.id" :value="membership.id" :label="membership.name" />
          </WorkspaceSelect>
          <span v-else-if="activeEnterprise">{{ activeEnterprise.name }}</span>
          <span>{{ roles[profile.role] }}</span>
          <ElButton :disabled="busy" @click="signOut">退出</ElButton>
        </div>
      </header>
      <p v-if="error" class="error" role="alert">{{ error }}</p>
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
        <DirectoryPage v-model:editing="editing" v-model:form="form" :rows="rows" :title="title" :page="page"
          :can-write="canWrite" :busy="busy" :profile="profile" @edit="startEdit" @save="save" />
      </main>
    </div>
  </div>
</template>

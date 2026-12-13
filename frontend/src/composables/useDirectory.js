import { computed, ref } from 'vue'
import { request } from '../api/request.js'

// 企业、成员与品牌共享列表流程，提交时按页面白名单组装字段。
export function useDirectory(page, profile, launch, authorized) {
  const rows = ref([])
  const editing = ref(null)
  const form = ref({})
  const canWrite = computed(() => page.value !== 'brands' || ['ENTERPRISE_ADMIN', 'OPERATOR'].includes(profile.value?.role))
  const endpoint = computed(() => page.value === 'enterprises' ? '/platform/enterprises' : '/' + page.value)
  async function loadRows() {
    if (!['enterprises', 'brands', 'members'].includes(page.value)) return
    rows.value = (await request.get(endpoint.value, authorized())).data
  }

  function startEdit(row) {
    editing.value = row?.id ?? 'new'
    form.value = Object.assign({}, { code: '', name: '', loginName: '', password: '', role: 'VIEWER', status: 'ACTIVE',
      domain: '', mainBusiness: '', mainRegion: '' }, row || {})
  }

  function save() {
    launch(async () => {
      const details = { domain: form.value.domain || '', mainBusiness: form.value.mainBusiness || '', mainRegion: form.value.mainRegion || '' }
      if (editing.value === 'new') {
        const payload = page.value === 'brands' ? { code: form.value.code, name: form.value.name, ...details }
          : page.value === 'members' ? { loginName: form.value.loginName, password: form.value.password, role: form.value.role }
            : { code: form.value.code, name: form.value.name, loginName: form.value.loginName, password: form.value.password }
        await request.post(endpoint.value, payload, authorized())
      } else {
        const payload = page.value === 'brands' ? { name: form.value.name, status: form.value.status, ...details }
          : page.value === 'members' ? { role: form.value.role, status: form.value.status } : { status: form.value.status }
        await request.patch(endpoint.value + '/' + editing.value, payload, authorized())
      }
      form.value.password = ''
      editing.value = null
      await loadRows()
    })
  }

  function reset() {
    editing.value = null
    form.value = {}
    rows.value = []
  }
  return { rows, editing, form, canWrite, loadRows, reset, startEdit, save }
}

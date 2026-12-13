<script setup>
import { ElButton, ElTag, ElOption } from 'element-plus'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'
import { memberRoles, roles } from '../../router/navigation.js'

defineProps({ page: String, title: String, busy: Boolean, profile: Object, canWrite: Boolean, rows: Array })
defineEmits(['save', 'edit'])
const editing = defineModel('editing')
const form = defineModel('form', { required: true })
</script>

<template>
  <div class="page-heading">
    <h1>{{ title }}</h1>
    <ElButton v-if="canWrite && editing === null" type="primary" :disabled="busy" @click="$emit('edit', null)">新增</ElButton>
  </div>

  <form v-if="editing !== null" class="editor" @submit.prevent="$emit('save')">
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
          <td v-if="canWrite"><ElButton v-if="page !== 'members' || row.id !== profile.userId" text type="primary" :disabled="busy" @click="$emit('edit', row)">编辑</ElButton></td>
        </tr>
        <tr v-if="!rows.length"><td :colspan="canWrite ? 4 : 3" class="empty">暂无记录</td></tr>
      </tbody>
    </table>
  </div>
</template>

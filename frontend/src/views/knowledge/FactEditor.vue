<script setup>
import { ElButton } from 'element-plus'

defineProps({ busy: Boolean })
defineEmits(['save'])
const editor = defineModel()
</script>

<template>
  <form class="editor" @submit.prevent="$emit('save')">
    <label>事实内容<textarea v-model="editor.data.factContent" maxlength="12000" required></textarea></label>
    <label>证据链接<input v-model="editor.data.evidenceUrl" type="url"></label>
    <label>生效时间（北京时间）<input v-model="editor.data.effectiveAt" type="datetime-local"></label>
    <label>失效时间（北京时间）<input v-model="editor.data.expiresAt" type="datetime-local"></label>
    <div class="actions"><ElButton native-type="submit" type="primary" :loading="busy">{{ editor.mode==='submit' ? '送审' : '保存草稿' }}</ElButton><ElButton @click="editor=null">取消</ElButton></div>
  </form>
</template>

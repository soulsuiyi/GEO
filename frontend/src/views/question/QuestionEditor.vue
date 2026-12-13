<script setup>
import { ElButton, ElOption } from 'element-plus'
import WorkspaceSelect from '../../components/WorkspaceSelect.vue'

defineProps({ busy: Boolean, facts: Array, categories: Object, perspectives: Object, intents: Object })
defineEmits(['save'])
const editor = defineModel()
</script>

<template>
  <form class="editor" @submit.prevent="$emit('save')">
    <label>问题<textarea v-model="editor.data.questionText" maxlength="4000" required></textarea></label>
    <label>标准答案<textarea v-model="editor.data.standardAnswer" maxlength="12000"></textarea></label>
    <label>分类<WorkspaceSelect v-model="editor.data.category" aria-label="分类"><ElOption v-for="(label,key) in categories" :key="key" :value="key" :label="label" /></WorkspaceSelect></label>
    <label>视角<WorkspaceSelect v-model="editor.data.userPerspective" aria-label="视角"><ElOption v-for="(label,key) in perspectives" :key="key" :value="key" :label="label" /></WorkspaceSelect></label>
    <label>意图<WorkspaceSelect v-model="editor.data.intentType" aria-label="意图"><ElOption v-for="(label,key) in intents" :key="key" :value="key" :label="label" /></WorkspaceSelect></label>
    <label>优先级<WorkspaceSelect v-model="editor.data.priority" aria-label="优先级"><ElOption value="GENERAL" label="一般" /><ElOption value="CORE" label="核心" /></WorkspaceSelect></label>
    <label>关联生效事实<WorkspaceSelect v-model="editor.data.factIds" multiple aria-label="关联生效事实"><ElOption v-for="fact in facts" :key="fact.id" :value="fact.id" :label="fact.factContent.slice(0,90)" /></WorkspaceSelect></label>
    <div class="actions"><ElButton native-type="submit" type="primary" :loading="busy">保存草稿</ElButton><ElButton @click="editor=null">取消</ElButton></div>
  </form>
</template>

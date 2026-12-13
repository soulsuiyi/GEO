<script setup>
import { ElButton } from 'element-plus'
import WordMark from '../../components/layout/WordMark.vue'

defineProps({ busy: Boolean, error: String })
defineEmits(['submit'])
const login = defineModel({ required: true })
</script>

<template>
  <main class="login-page">
    <section class="login">
      <WordMark />
      <h1>登录工作台</h1>
      <form @submit.prevent="$emit('submit')">
        <label>账号<input v-model="login.loginName" autocomplete="username" maxlength="128" required></label>
        <label>密码<input v-model="login.password" type="password" autocomplete="current-password" required></label>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <ElButton native-type="submit" type="primary" :loading="busy">登录</ElButton>
      </form>
    </section>
  </main>
</template>

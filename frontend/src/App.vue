<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElButton, ElTag } from 'element-plus'
import { request } from './api/request.js'

const checking = ref(false)
const connected = ref(false)
const status = computed(() => {
  if (checking.value) return '检测中'
  return connected.value ? '后端已连接' : '后端暂不可用'
})

async function checkConnection() {
  if (checking.value) return
  checking.value = true
  try {
    const response = await request.get('/health')
    connected.value = response.data?.code === 200 && response.data?.data?.status === 'UP'
  } catch {
    connected.value = false
  } finally {
    checking.value = false
  }
}

onMounted(checkConnection)
</script>

<template>
  <header class="header">GEO Monitor</header>
  <main class="main">
    <h1>开发工作台</h1>
    <section class="panel" aria-labelledby="connection-title">
      <div>
        <h2 id="connection-title">服务连接</h2>
        <p role="status"><ElTag :type="connected ? 'success' : 'info'">{{ status }}</ElTag></p>
      </div>
      <ElButton :loading="checking" @click="checkConnection">重新检测</ElButton>
    </section>
  </main>
</template>

<style>
body { margin: 0; background: #f6f8fb; color: #172238; font: 15px system-ui, sans-serif; }
.header { padding: 20px 32px; background: #101a30; color: white; font-size: 18px; font-weight: 700; }
.main { max-width: 960px; margin: auto; padding: 32px; }
h1 { margin: 0 0 20px; font-size: 28px; }
h2 { margin: 0 0 12px; font-size: 17px; }
p { margin: 0; }
.panel { display: flex; align-items: center; justify-content: space-between; gap: 16px;
  padding: 22px; border: 1px solid #e4e9f1; border-radius: 12px; background: white; }
</style>

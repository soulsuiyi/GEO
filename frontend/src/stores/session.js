import { defineStore } from 'pinia'
import { ref } from 'vue'

// 令牌只保存在当前页面内存，刷新时通过服务端会话恢复。
export const useSession = defineStore('session', () => {
  const profile = ref(null)
  const accessToken = ref('')
  function authorized() {
    return { headers: { Authorization: 'Bearer ' + accessToken.value } }
  }
  function clearSession() {
    accessToken.value = ''
    profile.value = null
  }
  return { profile, accessToken, authorized, clearSession }
})

import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

/** 学员端令牌单独存储，与管理后台互不影响（架构 3.4）。 */
const TOKEN_STORAGE_KEY = 'zhiduoxing.app.token'

export const useSessionStore = defineStore('session', () => {
  const token = ref<string | null>(localStorage.getItem(TOKEN_STORAGE_KEY))
  const isLoggedIn = computed(() => token.value !== null)

  function setToken(value: string) {
    token.value = value
    localStorage.setItem(TOKEN_STORAGE_KEY, value)
  }

  function clear() {
    token.value = null
    localStorage.removeItem(TOKEN_STORAGE_KEY)
  }

  return { token, isLoggedIn, setToken, clear }
})

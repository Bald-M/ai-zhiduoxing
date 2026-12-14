import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

/** 后台令牌单独存储，与学员端互不影响（架构 3.4）。 */
const TOKEN_STORAGE_KEY = 'zhiduoxing.admin.token'

/** 当前登录用户，M2 接入后由 ADM-03 填充 */
export interface AdminProfile {
  name: string
  roleNames: string[]
}

export const useSessionStore = defineStore('session', () => {
  const token = ref<string | null>(localStorage.getItem(TOKEN_STORAGE_KEY))
  const profile = ref<AdminProfile | null>(null)
  const isLoggedIn = computed(() => token.value !== null)

  function setToken(value: string) {
    token.value = value
    localStorage.setItem(TOKEN_STORAGE_KEY, value)
  }

  function clear() {
    token.value = null
    profile.value = null
    localStorage.removeItem(TOKEN_STORAGE_KEY)
  }

  return { token, profile, isLoggedIn, setToken, clear }
})

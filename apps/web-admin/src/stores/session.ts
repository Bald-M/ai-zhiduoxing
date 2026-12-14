import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { CurrentUser } from '@/api/auth'

/** 后台令牌单独存储，与学员端互不影响（架构 3.4）；存 localStorage，刷新页面后仍保持登录。 */
const TOKEN_STORAGE_KEY = 'zhiduoxing.admin.token'

export const useSessionStore = defineStore('session', () => {
  const token = ref<string | null>(localStorage.getItem(TOKEN_STORAGE_KEY))
  /** 当前用户只保存在内存中，刷新后由路由守卫调用 ADM-03 重新获取 */
  const user = ref<CurrentUser | null>(null)
  const isLoggedIn = computed(() => token.value !== null)
  /** 权限点，留给后续菜单和按钮的显隐使用 */
  const permissions = computed(() => user.value?.permissions ?? [])

  function signIn(newToken: string, currentUser: CurrentUser) {
    token.value = newToken
    user.value = currentUser
    localStorage.setItem(TOKEN_STORAGE_KEY, newToken)
  }

  function setUser(currentUser: CurrentUser) {
    user.value = currentUser
  }

  function clear() {
    token.value = null
    user.value = null
    localStorage.removeItem(TOKEN_STORAGE_KEY)
  }

  return { token, user, isLoggedIn, permissions, signIn, setUser, clear }
})

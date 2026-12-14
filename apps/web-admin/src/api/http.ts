import { createHttpClient } from '@zhiduoxing/shared'
import { ElMessage } from 'element-plus'
import router from '@/router'
import { pinia } from '@/stores'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore(pinia)

/** 令牌失效：清除登录态并跳转登录页，登录后回到当前页面。 */
function handleUnauthenticated() {
  session.clear()
  const current = router.currentRoute.value
  // 首次导航尚未完成时（matched 为空）由路由守卫负责跳转
  if (current.matched.length === 0 || current.name === 'login') return
  router.replace({ name: 'login', query: { redirect: current.fullPath } })
}

/** 管理后台统一请求客户端，各模块的接口调用都经由它发出。 */
export const http = createHttpClient({
  getToken: () => session.token,
  onUnauthenticated: handleUnauthenticated,
  notifyError: (error) => ElMessage.error(error.message),
})

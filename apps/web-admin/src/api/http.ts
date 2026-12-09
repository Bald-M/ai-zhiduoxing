import { createHttpClient } from '@zhiduoxing/shared'
import { ElMessage } from 'element-plus'
import { pinia } from '@/stores'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore(pinia)

/** 管理后台统一请求客户端，各模块的接口调用都经由它发出。 */
export const http = createHttpClient({
  getToken: () => session.token,
  // 令牌失效时清除本地登录状态；登录页随 M2 模块开发后在此跳转
  onUnauthenticated: () => session.clear(),
  notifyError: (error) => ElMessage.error(error.message),
})

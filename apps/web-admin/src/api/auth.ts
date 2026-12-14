import { http } from './http'

/** ADM-03 当前用户 */
export interface CurrentUser {
  id: number
  username: string
  realName: string
  roles: { roleId: number; name: string; code: string | null }[]
  superAdmin: boolean
  /** 权限点编码，如 course:update；超级管理员为全部权限点 */
  permissions: string[]
}

export interface LoginParams {
  username: string
  password: string
}

/** ADM-01 返回 */
export interface LoginResult {
  token: string
  expiresAt: string
  user: CurrentUser
}

/** ADM-01 后台登录；错误由登录页自行展示 */
export function login(params: LoginParams) {
  return http.post<LoginResult>('/admin/auth/login', params, { silent: true })
}

/** ADM-02 退出登录，吊销当前令牌 */
export function logout() {
  return http.post<null>('/admin/auth/logout', undefined, { silent: true })
}

/** ADM-03 当前用户、角色和权限点 */
export function fetchCurrentUser() {
  return http.get<CurrentUser>('/admin/auth/me')
}

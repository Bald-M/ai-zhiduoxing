import { http } from './http'

export type SysUserStatus = 'ENABLED' | 'DISABLED'

export interface RoleSummary {
  roleId: number
  name: string
  /** 预置角色编码，自定义角色为 null */
  code: string | null
}

/** ADM-67 系统用户列表项 */
export interface SysUserListItem {
  userId: number
  username: string
  realName: string
  /** 预置角色在前 */
  roles: RoleSummary[]
  status: SysUserStatus
  /** 从未登录为 null */
  lastLoginAt: string | null
  /** 是否当前登录用户 */
  self: boolean
}

export interface PageResult<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}

/** ADM-68 系统用户详情 */
export interface SysUserDetail {
  userId: number
  username: string
  realName: string
  status: SysUserStatus
  roleIds: number[]
  lastLoginAt: string | null
  createdAt: string
}

/** ADM-90 分配角色时的可选角色 */
export interface RoleOption {
  roleId: number
  /** 预置角色编码，自定义角色为 null */
  code: string | null
  name: string
  description: string | null
}

export interface SysUserCreateForm {
  username: string
  realName: string
  password: string
  roleIds: number[]
  status: SysUserStatus
}

export interface SysUserUpdateForm {
  username: string
  realName: string
  roleIds: number[]
}

/** 与后端校验一致（API 设计 2.2） */
export const USERNAME_PATTERN = /^[A-Za-z0-9_]{4,32}$/
export const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d).{8,64}$/

/** ADM-67 系统用户列表 */
export function fetchSysUsers(params: { page: number; pageSize: number }) {
  return http.get<PageResult<SysUserListItem>>('/admin/sys-users', { params })
}

/** ADM-68 系统用户详情；错误由弹窗自行展示 */
export function fetchSysUser(userId: number) {
  return http.get<SysUserDetail>(`/admin/sys-users/${userId}`, { silent: true })
}

/** ADM-90 可选角色；错误由弹窗自行展示 */
export function fetchRoleOptions() {
  return http.get<RoleOption[]>('/admin/sys-users/role-options', { silent: true })
}

/** ADM-69 新增系统用户；错误由弹窗自行展示 */
export function createSysUser(form: SysUserCreateForm) {
  return http.post<{ userId: number }>('/admin/sys-users', form, { silent: true })
}

/** ADM-70 编辑系统用户；错误由弹窗自行展示 */
export function updateSysUser(userId: number, form: SysUserUpdateForm) {
  return http.put<null>(`/admin/sys-users/${userId}`, form, { silent: true })
}

/** ADM-71 启用 / 停用 */
export function updateSysUserStatus(userId: number, status: SysUserStatus) {
  return http.patch<null>(`/admin/sys-users/${userId}/status`, { status })
}

/** ADM-72 重置密码；错误由弹窗自行展示 */
export function resetSysUserPassword(userId: number, newPassword: string) {
  return http.put<null>(`/admin/sys-users/${userId}/password`, { newPassword }, { silent: true })
}

/** ADM-73 删除（只能删除已停用的用户） */
export function deleteSysUser(userId: number) {
  return http.delete<null>(`/admin/sys-users/${userId}`)
}

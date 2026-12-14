import { http } from './http'

/** ADM-74 角色列表项 */
export interface RoleListItem {
  roleId: number
  /** 预置角色编码，自定义角色为 null */
  code: string | null
  name: string
  description: string | null
  isPreset: boolean
  /** 使用该角色的用户数，含已停用用户 */
  userCount: number
}

/** ADM-75 角色详情 */
export interface RoleDetail {
  roleId: number
  code: string | null
  name: string
  description: string | null
  isPreset: boolean
  /** 已授予的权限点；超级管理员角色为全部 */
  permissionIds: number[]
  users: { userId: number; realName: string }[]
}

export type PermissionAction = 'VIEW' | 'CREATE' | 'UPDATE' | 'DELETE' | 'TOGGLE' | 'IMPORT'

/** ADM-76 权限点矩阵中的一行菜单，只含该菜单有的操作 */
export interface PermissionMenu {
  menuCode: string
  menuName: string
  actions: { permissionId: number; code: string; action: PermissionAction }[]
}

export interface RoleForm {
  name: string
  description: string
}

/** 超级管理员角色拥有全部权限，由程序按编码识别 */
export const SUPER_ADMIN_ROLE_CODE = 'SUPER_ADMIN'

/** ADM-74 角色列表 */
export function fetchRoles() {
  return http.get<RoleListItem[]>('/admin/roles')
}

/** ADM-75 角色详情 */
export function fetchRole(roleId: number) {
  return http.get<RoleDetail>(`/admin/roles/${roleId}`)
}

/** ADM-76 权限点矩阵 */
export function fetchPermissionMatrix() {
  return http.get<PermissionMenu[]>('/admin/permissions')
}

/** ADM-77 新增角色；权限在创建后于矩阵中配置。错误由弹窗自行展示 */
export function createRole(form: RoleForm) {
  return http.post<{ roleId: number }>(
    '/admin/roles',
    { ...form, permissionIds: [] },
    { silent: true },
  )
}

/** ADM-78 编辑角色名称与说明；错误由弹窗自行展示 */
export function updateRole(roleId: number, form: RoleForm) {
  return http.put<null>(`/admin/roles/${roleId}`, form, { silent: true })
}

/** ADM-79 配置角色权限 */
export function updateRolePermissions(roleId: number, permissionIds: number[]) {
  return http.put<null>(`/admin/roles/${roleId}/permissions`, { permissionIds })
}

/** ADM-80 删除角色 */
export function deleteRole(roleId: number) {
  return http.delete<null>(`/admin/roles/${roleId}`)
}

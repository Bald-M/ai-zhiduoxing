import { http } from './http'
import type { PageResult } from './sysUser'

export type OperationType =
  'LOGIN' | 'CREATE' | 'UPDATE' | 'DELETE' | 'ENABLE' | 'DISABLE' | 'IMPORT' | 'RESET_PASSWORD'

export type OperationResult = 'SUCCESS' | 'FAILURE'

/** ADM-81 操作日志列表项 */
export interface OperationLogListItem {
  logId: number
  createdAt: string
  /** 登录失败且账号不存在时为 null */
  operatorId: number | null
  /** 操作人姓名快照；登录失败时为尝试的账号 */
  operatorName: string
  module: string
  /** 派生：菜单名称 */
  moduleName: string | null
  operationType: OperationType
  targetDesc: string | null
  result: OperationResult
  resultMessage: string | null
}

/** ADM-82 操作日志详情 */
export interface OperationLogDetail extends OperationLogListItem {
  targetType: string | null
  targetId: number | null
  /** 结构化明细（导入失败行、参数修改前后值等），结构因操作而异 */
  detail: unknown
  clientIp: string | null
}

export interface OperationLogQuery {
  operatorId?: number
  module?: string
  operationType?: OperationType
  result?: OperationResult
  /** ISO 8601 时间点 */
  startTime: string
  endTime: string
  page: number
  pageSize: number
}

/** ADM-88 系统用户选项（含已停用） */
export interface SysUserOption {
  userId: number
  realName: string
  username: string
}

/** ADM-89 日志模块选项 */
export interface ModuleOption {
  module: string
  name: string
}

export const OPERATION_TYPE_LABELS: Record<OperationType, string> = {
  LOGIN: '登录',
  CREATE: '新增',
  UPDATE: '编辑',
  DELETE: '删除',
  ENABLE: '启用',
  DISABLE: '停用',
  IMPORT: '导入',
  RESET_PASSWORD: '重置密码',
}

/** 学员管理的停用即"禁用学员"（原型 A15、API 设计 2.10） */
export function operationTypeLabel(type: OperationType, module: string) {
  if (type === 'DISABLE' && module === 'student') return '禁用'
  return OPERATION_TYPE_LABELS[type]
}

export const RESULT_LABELS: Record<OperationResult, string> = {
  SUCCESS: '成功',
  FAILURE: '失败',
}

/** ADM-81 操作日志查询 */
export function fetchOperationLogs(query: OperationLogQuery) {
  return http.get<PageResult<OperationLogListItem>>('/admin/operation-logs', { params: query })
}

/** ADM-82 操作日志详情；错误由抽屉自行展示 */
export function fetchOperationLog(logId: number) {
  return http.get<OperationLogDetail>(`/admin/operation-logs/${logId}`, { silent: true })
}

/** ADM-88 操作人选项 */
export function fetchSysUserOptions() {
  return http.get<SysUserOption[]>('/admin/options/sys-users', { silent: true })
}

/** ADM-89 模块选项 */
export function fetchModuleOptions() {
  return http.get<ModuleOption[]>('/admin/options/modules', { silent: true })
}

/** 操作对象类型（API 设计 2.10） */
export const TARGET_TYPE_LABELS: Record<string, string> = {
  STUDENT: '学员',
  SYS_USER: '系统用户',
  ROLE: '角色',
  SUBJECT: '学科',
  SUBJECT_STAGE: '学科阶段',
  COURSE: '课程',
  LESSON: '课时',
  PRACTICE_QUESTION: '刷题题目',
  INTERVIEW_QUESTION: '面试题',
  ROUTE: '学习路线',
  SYS_PARAM: '系统参数',
}

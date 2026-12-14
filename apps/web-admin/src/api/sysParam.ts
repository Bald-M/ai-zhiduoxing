import { http } from './http'

/** ADM-83 系统参数（当前参数均为整数，比例以百分数存储） */
export interface SysParam {
  paramKey: string
  paramName: string
  paramValue: number
  /** 单位：道、轮、次/天、小时、% */
  unit: string
  minValue: number
  maxValue: number
  description: string
  /** 派生分组："AI 模拟面试" 或 "刷题" */
  group: string
}

export interface SysParamChange {
  paramKey: string
  paramValue: number
}

/** ADM-85 最近修改记录 */
export interface SysParamRecentChange {
  /** 如"每日面试次数上限：2 → 3" */
  targetDesc: string
  operatorName: string
  createdAt: string
}

/** ADM-83 参数列表 */
export function fetchSysParams() {
  return http.get<SysParam[]>('/admin/sys-params')
}

/** ADM-84 保存参数：只提交修改过的项；字段错误由页面展示在对应参数下 */
export function updateSysParams(items: SysParamChange[]) {
  return http.patch<null>('/admin/sys-params', { items }, { silent: true })
}

/** ADM-85 参数最近修改记录 */
export function fetchSysParamRecentChanges(limit = 3) {
  return http.get<SysParamRecentChange[]>('/admin/sys-params/recent-changes', {
    params: { limit },
  })
}

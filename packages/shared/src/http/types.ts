/** 后端统一响应结构（API 设计 2.5）：成功时 code 为 OK。 */
export interface ApiResponse<T> {
  code: string
  message: string
  data: T
  /** 只在参数校验失败时出现 */
  errors?: ErrorItem[]
  traceId: string
}

/** 校验失败明细：字段错误带 field，Excel 导入错误带 row。 */
export interface ErrorItem {
  field?: string
  row?: number
  message: string
}

/** 分页响应（API 设计 2.6），页码从 1 开始。 */
export interface PageResult<T, S = unknown> {
  items: T[]
  total: number
  page: number
  pageSize: number
  summary?: S
}

export const SUCCESS_CODE = 'OK'

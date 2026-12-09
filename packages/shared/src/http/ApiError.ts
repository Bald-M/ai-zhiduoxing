import type { ErrorItem } from './types'

/** 网络不通、超时等没有拿到后端响应时使用的前端错误码。 */
export const NETWORK_ERROR = 'NETWORK_ERROR'

/** 请求失败：业务错误携带后端的 code、message；页面可按 code 分别处理。 */
export class ApiError<T = unknown> extends Error {
  constructor(
    readonly code: string,
    message: string,
    /** HTTP 状态码；网络错误时为 0 */
    readonly status: number,
    /** 个别错误携带的辅助数据（如进行中面试的 ID） */
    readonly data: T | null = null,
    readonly errors: ErrorItem[] = [],
    readonly traceId?: string,
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

import axios, { AxiosError, type AxiosRequestConfig } from 'axios'
import { ApiError, NETWORK_ERROR } from './ApiError'
import { SUCCESS_CODE, type ApiResponse } from './types'

declare module 'axios' {
  interface AxiosRequestConfig {
    /** 为 true 时不触发全局错误提示，由页面自行展示错误 */
    silent?: boolean
  }
}

export interface HttpClientOptions {
  /** 默认 /api，开发时由 Vite 代理到后端 */
  baseURL?: string
  timeout?: number
  /** 读取当前端的登录令牌；两端各自存储，互不通用 */
  getToken: () => string | null
  /** 401：令牌缺失、无效或已吊销 */
  onUnauthenticated: (error: ApiError) => void
  /** 全局错误提示，如 ElMessage.error */
  notifyError: (error: ApiError) => void
}

export interface HttpClient {
  get<T>(url: string, config?: AxiosRequestConfig): Promise<T>
  post<T>(url: string, body?: unknown, config?: AxiosRequestConfig): Promise<T>
  put<T>(url: string, body?: unknown, config?: AxiosRequestConfig): Promise<T>
  patch<T>(url: string, body?: unknown, config?: AxiosRequestConfig): Promise<T>
  delete<T>(url: string, config?: AxiosRequestConfig): Promise<T>
  /** 下载文件（如导入模板）；失败时后端仍返回统一 JSON，按普通错误处理 */
  download(url: string, config?: AxiosRequestConfig): Promise<DownloadedFile>
}

export interface DownloadedFile {
  blob: Blob
  /** 取自 Content-Disposition 的文件名；没有时为 null */
  fileName: string | null
}

const NETWORK_ERROR_MESSAGE = '网络异常，请检查网络后重试'
const TIMEOUT_MESSAGE = '请求超时，请稍后重试'
const UNKNOWN_ERROR_MESSAGE = '系统繁忙，请稍后重试'
const UNAUTHENTICATED_CODE = 'UNAUTHENTICATED'

function isApiResponse(body: unknown): body is ApiResponse<unknown> {
  return typeof body === 'object' && body !== null && 'code' in body && 'message' in body
}

/** 把 axios 错误转换为 ApiError：优先使用后端统一响应中的 code 和 message。 */
function toApiError(error: AxiosError): ApiError {
  const response = error.response
  if (!response) {
    const message = error.code === AxiosError.ECONNABORTED ? TIMEOUT_MESSAGE : NETWORK_ERROR_MESSAGE
    return new ApiError(NETWORK_ERROR, message, 0)
  }
  const body = response.data
  if (isApiResponse(body)) {
    return new ApiError(
      body.code,
      body.message,
      response.status,
      body.data,
      body.errors ?? [],
      body.traceId,
    )
  }
  return new ApiError('HTTP_' + response.status, UNKNOWN_ERROR_MESSAGE, response.status)
}

/** 下载请求失败时响应体是 Blob：是 JSON 时解析出统一错误结构 */
async function readBlobError(error: AxiosError): Promise<AxiosError> {
  const data = error.response?.data
  if (data instanceof Blob && data.type.includes('json')) {
    try {
      error.response!.data = JSON.parse(await data.text())
    } catch {
      // 解析失败按未知错误处理
    }
  }
  return error
}

/** 优先取 RFC 5987 的 filename*=UTF-8''...，其次 filename="..." */
function fileNameFrom(disposition: string | undefined): string | null {
  if (!disposition) return null
  const encoded = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (encoded) return decodeURIComponent(encoded[1]!)
  const plain = /filename="?([^";]+)"?/i.exec(disposition)
  return plain ? plain[1]! : null
}

/**
 * 创建对接后端统一响应结构的请求客户端：自动注入 Bearer 令牌，成功时直接返回 data，
 * 失败时抛出 ApiError；令牌失效（UNAUTHENTICATED）交给 onUnauthenticated，其余错误默认弹出全局提示（silent 可关闭）。
 */
export function createHttpClient(options: HttpClientOptions): HttpClient {
  const instance = axios.create({
    baseURL: options.baseURL ?? '/api',
    timeout: options.timeout ?? 15_000,
  })

  instance.interceptors.request.use((config) => {
    const token = options.getToken()
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  })

  /** 令牌失效走 onUnauthenticated；其余 401（如登录时账号或密码错误）按普通错误提示。 */
  function handleError(apiError: ApiError, silent: boolean | undefined): Promise<never> {
    if (apiError.code === UNAUTHENTICATED_CODE) {
      options.onUnauthenticated(apiError)
    } else if (!silent) {
      options.notifyError(apiError)
    }
    return Promise.reject(apiError)
  }

  instance.interceptors.response.use(
    (response) => {
      const body = response.data
      // HTTP 状态与 code 一致（API 设计 2.5），这里只做防御性检查
      if (isApiResponse(body) && body.code !== SUCCESS_CODE) {
        const apiError = new ApiError(
          body.code,
          body.message,
          response.status,
          body.data,
          body.errors ?? [],
          body.traceId,
        )
        return handleError(apiError, response.config.silent)
      }
      return response
    },
    async (error: AxiosError) =>
      handleError(toApiError(await readBlobError(error)), error.config?.silent),
  )

  async function send<T>(config: AxiosRequestConfig): Promise<T> {
    const response = await instance.request<ApiResponse<T>>(config)
    return response.data.data
  }

  return {
    get: (url, config) => send({ ...config, method: 'GET', url }),
    post: (url, body, config) => send({ ...config, method: 'POST', url, data: body }),
    put: (url, body, config) => send({ ...config, method: 'PUT', url, data: body }),
    patch: (url, body, config) => send({ ...config, method: 'PATCH', url, data: body }),
    delete: (url, config) => send({ ...config, method: 'DELETE', url }),
    download: async (url, config) => {
      const response = await instance.request<Blob>({
        ...config,
        method: 'GET',
        url,
        responseType: 'blob',
      })
      return {
        blob: response.data,
        fileName: fileNameFrom(response.headers['content-disposition'] as string | undefined),
      }
    },
  }
}

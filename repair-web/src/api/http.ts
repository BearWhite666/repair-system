import axios, { AxiosError } from 'axios'
import type { ApiResponse } from '@/types/auth'
import { showServerError } from '@/diagnostics/clientErrors'
import { isSameOriginApi, makeTraceparent, normalizedTraceId } from '@/diagnostics/trace'
import { TOKEN_KEY } from './sessionKey'

export { TOKEN_KEY }

/** API 错误保留可读消息、机器原因与关联编号。 */
export interface ApiError extends Error {
  status?: number
  code?: number
  reason?: string
  traceId?: string
}

const http = axios.create({
  baseURL: '/api',
  timeout: 15000,
})

http.interceptors.request.use((config) => {
  if (isSameOriginApi(config.baseURL ?? '', config.url ?? '', window.location.origin)) {
    const token = localStorage.getItem(TOKEN_KEY)
    if (token) config.headers.Authorization = `Bearer ${token}`
    if (typeof globalThis.crypto !== 'undefined') config.headers.set('traceparent', makeTraceparent())
  }
  return config
})

http.interceptors.response.use(
  (response) => response,
  async (error: AxiosError<ApiResponse<unknown> | Blob>) => {
    const status = error.response?.status
    let responseData = error.response?.data
    if (responseData instanceof Blob) {
      // CSV 下载失败时只读取有限大小的统一 JSON 错误回执，不读取或显示其他内容。
      const blob = responseData
      responseData = undefined
      if (/^application\/json(?:;|$)/i.test(blob.type) && blob.size <= 8192) {
        try {
          const parsed = JSON.parse(await blob.text())
          if (parsed && typeof parsed.code === 'number' && typeof parsed.message === 'string') {
            responseData = parsed as ApiResponse<unknown>
          }
        } catch {
          /* 保留通用错误提示。 */
        }
      }
    }
    const code = responseData?.code
    const raw = responseData?.message
    // 错误的旧密码只代表本次验证未通过，不能注销仍有效的会话。
    const wrongOldPassword = error.config?.url === '/auth/change-password' && /^BAD_CREDENTIALS:/.test(raw ?? '')
    if (status === 401 && !wrongOldPassword) {
      localStorage.removeItem(TOKEN_KEY)
      if (!window.location.pathname.startsWith('/login')) {
        window.location.assign('/login')
      }
    }
    if (code === 40302 && !window.location.pathname.startsWith('/change-password')) {
      window.location.assign('/change-password')
    }
    const traceId =
      normalizedTraceId(responseData?.traceId) ?? normalizedTraceId(error.response?.headers?.['x-request-id'])
    const backendUnavailable = status == null || (status >= 500 && typeof code !== 'number' && !raw && !traceId)
    const message = backendUnavailable
      ? '服务暂不可用'
      : raw
        ? raw.replace(/^[A-Z0-9_]+:\s*/, '')
        : '网络异常，请稍后重试'
    const rejected = new Error(message) as ApiError
    rejected.status = status
    rejected.code = code
    rejected.reason = backendUnavailable ? 'BACKEND_UNAVAILABLE' : raw?.match(/^([A-Z0-9_]+):/)?.[1]
    rejected.traceId = traceId
    // 网关或网络不可达由实际页面的空态处理，不再额外生成无效的全局诊断框。
    if (!backendUnavailable && status != null && status >= 500) showServerError(rejected, rejected.traceId)
    return Promise.reject(rejected)
  },
)

export default http

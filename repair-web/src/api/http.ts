import axios, { AxiosError } from 'axios'
import type { ApiResponse } from '@/types/auth'

export const TOKEN_KEY = 'bx_token'

/** API 错误保留可读消息、机器原因与关联编号。 */
export interface ApiError extends Error {
  code?: number
  reason?: string
  traceId?: string
}

const http = axios.create({
  baseURL: '/api',
  timeout: 15000,
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
  (response) => response,
  (error: AxiosError<ApiResponse<unknown>>) => {
    const status = error.response?.status
    const code = error.response?.data?.code
    if (status === 401) {
      localStorage.removeItem(TOKEN_KEY)
      if (!window.location.pathname.startsWith('/login')) {
        window.location.assign('/login')
      }
    }
    if (code === 40302 && !window.location.pathname.startsWith('/change-password')) {
      window.location.assign('/change-password')
    }
    const raw = error.response?.data?.message
    const message = raw ? raw.replace(/^[A-Z0-9_]+:\s*/, '') : '网络异常，请稍后重试'
    const rejected = new Error(message) as ApiError
    rejected.code = code
    rejected.reason = raw?.match(/^([A-Z0-9_]+):/)?.[1]
    rejected.traceId = error.response?.data?.traceId
    return Promise.reject(rejected)
  },
)

export default http

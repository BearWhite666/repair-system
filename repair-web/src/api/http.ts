import axios, { AxiosError } from 'axios'
import type { ApiResponse } from '@/types/auth'

export const TOKEN_KEY = 'bx_token'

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
    const rejected = new Error(message) as Error & { code?: number }
    rejected.code = code
    return Promise.reject(rejected)
  },
)

export default http

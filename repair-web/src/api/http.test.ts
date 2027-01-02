import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import http, { TOKEN_KEY } from '@/api/http'
import { dismissErrorNotice, errorNotice } from '@/diagnostics/clientErrors'

let captured: InternalAxiosRequestConfig | undefined

function respond(config: InternalAxiosRequestConfig) {
  captured = config
  return Promise.resolve({
    data: { code: 0 },
    status: 200,
    statusText: 'OK',
    headers: new AxiosHeaders(),
    config,
  })
}

describe('http 拦截器', () => {
  beforeEach(() => {
    localStorage.clear()
    captured = undefined
    http.defaults.adapter = respond
    vi.restoreAllMocks()
    dismissErrorNotice()
  })

  it('有 token 时给请求加 Bearer 头', async () => {
    localStorage.setItem(TOKEN_KEY, 'token-1')

    await http.get('/ping')

    expect(captured?.headers.get('Authorization')).toBe('Bearer token-1')
  })

  it('无 token 时不加 Authorization 头', async () => {
    await http.get('/ping')

    expect(captured?.headers.get('Authorization')).toBeUndefined()
  })

  it('后端不可达使用短空态标题且不生成无效全局诊断框', async () => {
    http.defaults.adapter = (config) => Promise.reject(new AxiosError('Network Error', 'ERR_NETWORK', config))
    await expect(http.get('/ping')).rejects.toMatchObject({
      message: '服务暂不可用',
      reason: 'BACKEND_UNAVAILABLE',
    })
    expect(errorNotice.value).toBeUndefined()

    http.defaults.adapter = (config) =>
      Promise.reject(
        new AxiosError('Proxy error', 'ERR_BAD_RESPONSE', config, undefined, {
          data: '',
          status: 500,
          statusText: 'Proxy error',
          headers: new AxiosHeaders(),
          config,
        }),
      )
    await expect(http.get('/ping')).rejects.toMatchObject({ reason: 'BACKEND_UNAVAILABLE' })
    expect(errorNotice.value).toBeUndefined()
  })

  it('真实服务器错误仍保留诊断追踪号', async () => {
    const traceId = '1234567890abcdef1234567890abcdef'
    http.defaults.adapter = (config) =>
      Promise.reject(
        new AxiosError('Internal error', 'ERR_BAD_RESPONSE', config, undefined, {
          data: { code: 50001, message: 'INTERNAL_ERROR: 请求失败', traceId },
          status: 500,
          statusText: 'Internal error',
          headers: new AxiosHeaders(),
          config,
        }),
      )
    await expect(http.get('/ping')).rejects.toMatchObject({ traceId, reason: 'INTERNAL_ERROR' })
    expect(errorNotice.value).toMatchObject({ id: traceId, status: 'server' })
  })

  it('401 时清 token，错误信息去掉前缀', async () => {
    localStorage.setItem(TOKEN_KEY, 'token-1')
    window.history.replaceState({}, '', '/login')
    http.defaults.adapter = (config) => {
      const response = {
        data: { code: 40101, message: 'BAD_CREDENTIALS: 用户名或密码错误' },
        status: 401,
        statusText: 'Unauthorized',
        headers: new AxiosHeaders(),
        config,
      }
      return Promise.reject(new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, undefined, response))
    }

    await expect(http.get('/secure')).rejects.toThrow('用户名或密码错误')

    expect(localStorage.getItem(TOKEN_KEY)).toBeNull()
  })

  it('仅改密接口旧密码错误不清除仍有效的 token', async () => {
    localStorage.setItem(TOKEN_KEY, 'token-1')
    window.history.replaceState({}, '', '/login')
    const reject401 = (reason: string) => (config: InternalAxiosRequestConfig) =>
      Promise.reject(
        new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, undefined, {
          data: { code: 40101, message: reason },
          status: 401,
          statusText: 'Unauthorized',
          headers: new AxiosHeaders(),
          config,
        }),
      )
    http.defaults.adapter = reject401('BAD_CREDENTIALS: 当前密码不正确')
    await expect(http.post('/auth/change-password')).rejects.toMatchObject({ reason: 'BAD_CREDENTIALS' })
    expect(localStorage.getItem(TOKEN_KEY)).toBe('token-1')

    http.defaults.adapter = reject401('TOKEN_INVALID: 登录已过期')
    await expect(http.post('/auth/change-password')).rejects.toMatchObject({ reason: 'TOKEN_INVALID' })
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull()
  })
})

import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'
import http, { TOKEN_KEY } from '@/api/http'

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
})

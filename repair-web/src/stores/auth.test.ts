import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { TOKEN_KEY } from '@/api/http'
import { changePasswordApi, loginApi, logoutApi, meApi } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'
import type { CurrentUser, LoginResult } from '@/types/auth'

vi.mock('@/api/auth', () => ({
  loginApi: vi.fn(),
  logoutApi: vi.fn(),
  meApi: vi.fn(),
  changePasswordApi: vi.fn(),
}))

const user: CurrentUser = {
  id: 1,
  username: 'reporter1',
  displayName: '报修人',
  roles: ['REPORTER'],
  permissions: [],
  mustChangePassword: false,
}

const loginResult: LoginResult = {
  token: 'token-1',
  tokenType: 'Bearer',
  expiresIn: 7200,
  user,
}

describe('useAuthStore', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('登录成功后写入 token、用户与 localStorage', async () => {
    vi.mocked(loginApi).mockResolvedValue(loginResult)
    const store = useAuthStore()

    await store.login('reporter1', 'Init#12345')

    expect(store.token).toBe('token-1')
    expect(store.user).toEqual(user)
    expect(store.isAuthenticated).toBe(true)
    expect(localStorage.getItem(TOKEN_KEY)).toBe('token-1')
    expect(store.loading).toBe(false)
  })

  it('登录失败后保留原状态并结束 loading', async () => {
    vi.mocked(loginApi).mockRejectedValue(new Error('用户名或密码错误'))
    const store = useAuthStore()

    await expect(store.login('reporter1', 'bad')).rejects.toThrow('用户名或密码错误')

    expect(store.token).toBe('')
    expect(store.user).toBeNull()
    expect(store.loading).toBe(false)
  })

  it('首登未改密时 mustChangePassword 为 true', async () => {
    vi.mocked(loginApi).mockResolvedValue({
      ...loginResult,
      user: { ...user, mustChangePassword: true },
    })
    const store = useAuthStore()

    await store.login('first1', 'Init#12345')

    expect(store.mustChangePassword).toBe(true)
  })

  it('fetchMe 在无 token 时直接返回 null，有 token 时更新用户', async () => {
    const store = useAuthStore()
    await expect(store.fetchMe()).resolves.toBeNull()
    expect(meApi).not.toHaveBeenCalled()

    store.token = 'token-1'
    vi.mocked(meApi).mockResolvedValue(user)

    await expect(store.fetchMe()).resolves.toEqual(user)
    expect(store.user).toEqual(user)
  })

  it('登出即使接口失败也会清理本地会话', async () => {
    vi.mocked(logoutApi).mockRejectedValue(new Error('network'))
    const store = useAuthStore()
    store.token = 'token-1'
    store.user = user
    localStorage.setItem(TOKEN_KEY, 'token-1')

    await expect(store.logout()).rejects.toThrow('network')

    expect(store.token).toBe('')
    expect(store.user).toBeNull()
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull()
  })

  it('改密成功后替换为新 token', async () => {
    vi.mocked(changePasswordApi).mockResolvedValue({ ...loginResult, token: 'token-2' })
    const store = useAuthStore()

    await store.changePassword('Init#12345', 'NewPass1!')

    expect(store.token).toBe('token-2')
    expect(localStorage.getItem(TOKEN_KEY)).toBe('token-2')
  })
})

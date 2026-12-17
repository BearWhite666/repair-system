import { describe, expect, it, vi } from 'vitest'
import { resolveNavigation, type NavigationAuth } from '@/router/guard'

function auth(overrides: Partial<NavigationAuth> = {}): NavigationAuth {
  return {
    token: '',
    user: null,
    mustChangePassword: false,
    fetchMe: vi.fn().mockResolvedValue(null),
    logout: vi.fn().mockResolvedValue(undefined),
    ...overrides,
  }
}

describe('resolveNavigation', () => {
  it('未登录访问受保护页面时去登录页并带 redirect', async () => {
    const result = await resolveNavigation({ meta: { requiresAuth: true }, name: 'home', fullPath: '/home' }, auth())

    expect(result).toEqual({ name: 'login', query: { redirect: '/home' } })
  })

  it('有 token 但未加载用户时先拉取用户', async () => {
    const fetchMe = vi.fn().mockResolvedValue({ id: 1 })
    const result = await resolveNavigation(
      { meta: { requiresAuth: true }, name: 'home', fullPath: '/home' },
      auth({ token: 't', fetchMe }),
    )

    expect(fetchMe).toHaveBeenCalledOnce()
    expect(result).toBe(true)
  })

  it('拉取用户失败时登出并回登录页', async () => {
    const logout = vi.fn().mockResolvedValue(undefined)
    const result = await resolveNavigation(
      { meta: { requiresAuth: true }, name: 'home', fullPath: '/home' },
      auth({ token: 't', fetchMe: vi.fn().mockRejectedValue(new Error('401')), logout }),
    )

    expect(logout).toHaveBeenCalledOnce()
    expect(result).toEqual({ name: 'login' })
  })

  it('首登未改密时只允许去改密页', async () => {
    const toHome = await resolveNavigation(
      { meta: { requiresAuth: true }, name: 'home', fullPath: '/home' },
      auth({ token: 't', user: { id: 1 }, mustChangePassword: true }),
    )
    const toChange = await resolveNavigation(
      { meta: { requiresAuth: true }, name: 'change-password', fullPath: '/change-password' },
      auth({ token: 't', user: { id: 1 }, mustChangePassword: true }),
    )

    expect(toHome).toEqual({ name: 'change-password' })
    expect(toChange).toBe(true)
  })

  it('已登录访问登录页时回首页', async () => {
    const result = await resolveNavigation(
      { meta: {}, name: 'login', fullPath: '/login' },
      auth({ token: 't', user: { id: 1 } }),
    )

    expect(result).toEqual({ name: 'home' })
  })
})

import { describe, expect, it, vi } from 'vitest'
import { resolveNavigation, routeRoleDenial, type NavigationAuth } from '@/router/guard'
import { landingRoute, loginDestination } from '@/router/landing'

function auth(overrides: Partial<NavigationAuth> = {}): NavigationAuth {
  return {
    token: 't',
    user: { roles: ['ADMIN'] },
    mustChangePassword: false,
    fetchMe: vi.fn(),
    logout: vi.fn().mockResolvedValue(undefined),
    ...overrides,
  }
}

function destination(name: string, meta: Record<string, unknown> = { requiresAuth: true }, fullPath = '/') {
  return { name, meta, fullPath }
}

describe('角色入口分流', () => {
  it.each([
    [['ADMIN'], 'admin-categories'],
    [['WORKER'], 'worker-tasks'],
    [['REPORTER'], 'user-home'],
    [['REPORTER', 'WORKER', 'ADMIN'], 'admin-categories'],
    [['REPORTER', 'WORKER'], 'worker-tasks'],
    [[], 'access-denied'],
  ])('角色 %j 进入 %s', (roles, name) => {
    expect(landingRoute({ roles })).toEqual({ name })
  })

  it.each(['https://example.com', '//example.com', '/\\example.com', '/login', '/change-password', '/', undefined])(
    '无效或认证中转地址 %s 使用角色入口',
    (value) => {
      expect(loginDestination(value, { roles: ['ADMIN'] })).toEqual({ name: 'admin-categories' })
    },
  )

  it('保留站内业务深链，由守卫验证权限', () => {
    expect(loginDestination('/admin/categories?page=2', { roles: ['ADMIN'] })).toBe('/admin/categories?page=2')
  })
})

describe('resolveNavigation', () => {
  it('未登录的业务导航回登录并保留来源', async () => {
    expect(
      await resolveNavigation(
        destination('admin-categories', { requiresAuth: true }, '/admin/categories'),
        auth({ token: '', user: null }),
      ),
    ).toEqual({ name: 'login', query: { redirect: '/admin/categories' } })
  })

  it('刷新时先恢复角色再分流', async () => {
    const session = auth({ user: null })
    session.fetchMe = vi.fn().mockImplementation(async () => {
      session.user = { roles: ['WORKER'] }
      return session.user
    })
    expect(await resolveNavigation(destination('entry'), session)).toEqual({ name: 'worker-tasks' })
    expect(session.fetchMe).toHaveBeenCalledOnce()
  })

  it('身份恢复失败仍清理会话，即使退出接口也失败', async () => {
    const session = auth({
      user: null,
      fetchMe: vi.fn().mockRejectedValue(new Error('401')),
      logout: vi.fn().mockRejectedValue(new Error('network')),
    })
    expect(await resolveNavigation(destination('entry'), session)).toEqual({ name: 'login' })
    expect(session.logout).toHaveBeenCalledOnce()
  })

  it('身份恢复未返回用户也不进入业务页', async () => {
    expect(await resolveNavigation(destination('entry'), auth({ user: null }))).toEqual({ name: 'login' })
  })

  it('首登限制优先于管理员角色分流', async () => {
    const session = auth({ mustChangePassword: true })
    expect(await resolveNavigation(destination('entry'), session)).toEqual({ name: 'change-password' })
    expect(await resolveNavigation(destination('admin-categories'), session)).toEqual({ name: 'change-password' })
    expect(await resolveNavigation(destination('change-password'), session)).toBe(true)
  })

  it.each(['entry', 'login', 'not-found', 'change-password'])('管理员访问 %s 直接进入后台', async (name) => {
    expect(await resolveNavigation(destination(name), auth())).toEqual({ name: 'admin-categories' })
  })

  it('管理员访问后台无需额外权限码', async () => {
    expect(
      await resolveNavigation(destination('admin-categories', { requiresAuth: true, requiresAdmin: true }), auth()),
    ).toBe(true)
  })

  it('非管理员越权后回到自己的工作区并保留提示', async () => {
    expect(
      await resolveNavigation(
        destination('admin-categories', { requiresAuth: true, requiresAdmin: true }),
        auth({ user: { roles: ['WORKER'] } }),
      ),
    ).toEqual({ name: 'worker-tasks', query: { denied: 'admin' } })
  })

  it('普通角色不能打开其他角色工作区', async () => {
    expect(
      await resolveNavigation(
        destination('worker-tasks', { requiresAuth: true, requiredRole: 'WORKER' }),
        auth({ user: { roles: ['REPORTER'] } }),
      ),
    ).toEqual({ name: 'user-home', query: { denied: 'workspace' } })
  })

  it.each([['ADMIN'], ['ADMIN', 'REPORTER']].map((roles) => ({ roles })))(
    '管理员 $roles 从用户端深链返回管理后台',
    async ({ roles }) => {
      const target = destination('user-help', { requiresAuth: true, requiredRole: 'REPORTER' }, '/user/help')
      expect(await resolveNavigation(target, auth({ user: { roles } }))).toEqual({
        name: 'admin-categories',
        replace: true,
      })
    },
  )

  it('报修人仍可打开帮助中心', async () => {
    const target = destination('user-help', { requiresAuth: true, requiredRole: 'REPORTER' }, '/user/help')
    expect(await resolveNavigation(target, auth({ user: { roles: ['REPORTER'] } }))).toBe(true)
  })

  it('实际维修工作区拒绝纯管理员伪造维修工身份，兼任WORKER仍按原角色进入', async () => {
    const meta = { requiresAuth: true, requiredRole: 'WORKER', workspace: 'worker' }
    const target = destination('worker-tasks', meta, '/worker/tasks')
    expect(routeRoleDenial(meta, { roles: ['ADMIN'] })).toBe('workspace')
    expect(await resolveNavigation(target, auth())).toEqual({
      name: 'admin-categories',
      query: { denied: 'workspace' },
    })
    expect(routeRoleDenial(meta, { roles: ['ADMIN', 'WORKER'] })).toBeUndefined()
    expect(await resolveNavigation(target, auth({ user: { roles: ['ADMIN', 'WORKER'] } }))).toBe(true)
    expect(await resolveNavigation(target, auth({ user: { roles: ['WORKER'] } }))).toBe(true)
  })

  it('模拟值班仍沿用原许可与管理员演练规则，不新增角色', async () => {
    const target = destination('duty-emergencies', { requiresAuth: true, workspace: 'worker', requiresDuty: true })
    expect(await resolveNavigation(target, auth())).toBe(true)
    expect(await resolveNavigation(target, auth({ user: { roles: ['WORKER'] } }))).toEqual({
      name: 'worker-tasks',
      query: { denied: 'workspace' },
    })
    expect(
      await resolveNavigation(target, auth({ user: { roles: ['WORKER'], permissions: ['emergency:handle'] } })),
    ).toBe(true)
  })
})

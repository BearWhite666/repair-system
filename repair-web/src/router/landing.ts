import type { RouteLocationRaw } from 'vue-router'

/** 路由入口只依赖服务端返回的角色。 */
export interface LandingUser {
  roles?: string[]
}

/** 多角色账号按 ADMIN、WORKER、REPORTER 的优先级进入各自工作区。 */
export function landingRoute(user: LandingUser | null): { name: string } {
  if (user?.roles?.includes('ADMIN')) return { name: 'admin-categories' }
  if (user?.roles?.includes('WORKER')) return { name: 'worker-tasks' }
  if (user?.roles?.includes('REPORTER')) return { name: 'user-report' }
  return { name: 'access-denied' }
}

/** 仅接受站内路径，并交给路由守卫复核页面权限。 */
export function loginDestination(redirect: unknown, user: LandingUser | null): RouteLocationRaw {
  if (
    typeof redirect === 'string' &&
    redirect.startsWith('/') &&
    !redirect.startsWith('//') &&
    !redirect.includes('\\')
  ) {
    const pathname = redirect.split(/[?#]/, 1)[0]
    if (pathname !== '/' && pathname !== '/login' && pathname !== '/change-password') return redirect
  }
  return landingRoute(user)
}

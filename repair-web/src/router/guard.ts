import type { RouteLocationNormalized } from 'vue-router'
import { landingRoute, type LandingUser } from '@/router/landing'

/** 导航守卫需要的最小认证状态。 */
export interface NavigationAuth {
  token: string
  user: (LandingUser & { id?: number }) | null
  mustChangePassword: boolean
  fetchMe: () => Promise<unknown>
  logout: () => Promise<void>
}

/** 先恢复身份与首登限制，再验证页面角色，最后分流角色入口。 */
export async function resolveNavigation(
  to: Pick<RouteLocationNormalized, 'meta' | 'name' | 'fullPath'>,
  auth: NavigationAuth,
) {
  if (to.meta.requiresAuth && !auth.token) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (auth.token && !auth.user) {
    try {
      await auth.fetchMe()
      if (!auth.user) throw new Error('当前用户未加载')
    } catch {
      await auth.logout().catch(() => undefined)
      return { name: 'login' }
    }
  }
  if (auth.mustChangePassword && to.name !== 'change-password') {
    return { name: 'change-password' }
  }
  const admin = auth.user?.roles?.includes('ADMIN')
  const role = typeof to.meta.requiredRole === 'string' ? to.meta.requiredRole : undefined
  if (admin && role === 'REPORTER') {
    return { ...landingRoute(auth.user), replace: true }
  }
  if ((to.meta.requiresAdmin && !admin) || (role && !admin && !auth.user?.roles?.includes(role))) {
    return { ...landingRoute(auth.user), query: { denied: to.meta.requiresAdmin ? 'admin' : 'workspace' } }
  }
  if (
    to.name === 'entry' ||
    (to.name === 'login' && auth.token) ||
    (to.name === 'change-password' && !auth.mustChangePassword) ||
    to.name === 'not-found'
  ) {
    return landingRoute(auth.user)
  }
  return true
}

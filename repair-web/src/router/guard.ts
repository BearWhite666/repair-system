import type { RouteLocationNormalized, RouteMeta } from 'vue-router'
import { landingRoute, type LandingUser } from '@/router/landing'

/** 导航守卫需要的最小认证状态。 */
export interface NavigationAuth {
  token: string
  user: (LandingUser & { id?: number; permissions?: string[] }) | null
  mustChangePassword: boolean
  fetchMe: () => Promise<unknown>
  logout: () => Promise<void>
}

/** 菜单和守卫共同使用服务端身份；不以菜单显示替代接口授权。 */
export function routeRoleDenial(meta: RouteMeta, user: NavigationAuth['user']) {
  const admin = user?.roles?.includes('ADMIN')
  if (meta.requiresDuty && !admin && !user?.permissions?.includes('emergency:handle')) return 'workspace'
  const role = typeof meta.requiredRole === 'string' ? meta.requiredRole : undefined
  if (admin && role === 'REPORTER') return 'reporter-admin'
  // 真实维修工作区要求实际 WORKER，不能通过管理员通用绕过伪造维修工身份。
  if (meta.workspace === 'worker' && role === 'WORKER' && !user?.roles?.includes('WORKER')) return 'workspace'
  if (meta.requiresAdmin && !admin) return 'admin'
  if (typeof meta.requiredPermission === 'string' && !user?.permissions?.includes(meta.requiredPermission))
    return 'workspace'
  if (role && !admin && !user?.roles?.includes(role)) return 'workspace'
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
  const denied = routeRoleDenial(to.meta, auth.user)
  if (denied === 'reporter-admin') return { ...landingRoute(auth.user), replace: true }
  if (denied) return { ...landingRoute(auth.user), query: { denied } }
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

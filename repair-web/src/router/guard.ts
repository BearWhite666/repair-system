import type { RouteLocationNormalized } from 'vue-router'

/** 导航守卫需要的最小认证状态。 */
export interface NavigationAuth {
  token: string
  user: unknown
  mustChangePassword: boolean
  fetchMe: () => Promise<unknown>
  logout: () => Promise<void>
}

/**
 * 解析一次导航：未登录去登录页；有 token 未加载用户先拉取；首登未改密去改密页；已登录访问登录页回首页。
 *
 * @param to 目标路由
 * @param auth 认证状态
 * @returns 重定向目标或 true
 */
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
    } catch {
      await auth.logout()
      return { name: 'login' }
    }
  }
  if (auth.mustChangePassword && to.name !== 'change-password') {
    return { name: 'change-password' }
  }
  if (to.name === 'login' && auth.token) {
    return { name: 'home' }
  }
  return true
}

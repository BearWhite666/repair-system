import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { resolveNavigation } from '@/router/guard'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      name: 'entry',
      component: { render: () => null },
      meta: { requiresAuth: true },
    },
    {
      path: '/admin',
      component: () => import('@/views/admin/AdminLayout.vue'),
      meta: { requiresAuth: true, requiresAdmin: true },
      children: [
        { path: '', redirect: { name: 'admin-categories' } },
        { path: 'categories', name: 'admin-categories', component: () => import('@/views/admin/CategoryView.vue') },
        { path: 'users', name: 'admin-users', component: () => import('@/views/admin/UserAdminView.vue') },
        {
          path: 'users/import',
          name: 'admin-users-import',
          component: () => import('@/views/admin/UserImportView.vue'),
        },
      ],
    },
    {
      path: '/worker/tasks',
      name: 'worker-tasks',
      component: () => import('@/views/UnavailableWorkspaceView.vue'),
      props: { workspace: 'worker' },
      meta: { requiresAuth: true, requiredRole: 'WORKER' },
    },
    {
      path: '/user',
      component: () => import('@/views/user/UserLayout.vue'),
      children: [
        { path: '', redirect: { name: 'user-home' } },
        { path: 'report', name: 'user-report', component: () => import('@/views/user/ReportView.vue') },
        { path: 'home', name: 'user-home', component: () => import('@/views/user/UserHomeView.vue') },
        { path: 'orders/:id?', name: 'user-orders', component: () => import('@/views/user/UserOrdersView.vue') },
        { path: 'help', name: 'user-help', component: () => import('@/views/user/UserHomeView.vue') },
        { path: 'ai', name: 'user-ai', component: () => import('@/views/user/UserHomeView.vue') },
        { path: 'messages', name: 'user-messages', component: () => import('@/views/user/UserHomeView.vue') },
        { path: 'me', name: 'user-me', component: () => import('@/views/user/UserHomeView.vue') },
      ],
      meta: { requiresAuth: true, requiredRole: 'REPORTER' },
    },
    {
      path: '/access-denied',
      name: 'access-denied',
      component: () => import('@/views/UnavailableWorkspaceView.vue'),
      props: { workspace: 'unassigned' },
      meta: { requiresAuth: true },
    },
    { path: '/login', name: 'login', component: () => import('@/views/auth/LoginView.vue') },
    {
      path: '/change-password',
      name: 'change-password',
      component: () => import('@/views/auth/ChangePasswordView.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: { render: () => null },
      meta: { requiresAuth: true },
    },
  ],
})

router.beforeEach((to) => resolveNavigation(to, useAuthStore()))

export default router

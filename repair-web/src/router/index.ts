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
      path: '/admin/categories',
      name: 'admin-categories',
      component: () => import('@/views/admin/CategoryView.vue'),
      meta: { requiresAuth: true, requiresAdmin: true },
    },
    {
      path: '/worker/tasks',
      name: 'worker-tasks',
      component: () => import('@/views/UnavailableWorkspaceView.vue'),
      props: { workspace: 'worker' },
      meta: { requiresAuth: true, requiredRole: 'WORKER' },
    },
    {
      path: '/user/report',
      name: 'user-report',
      component: () => import('@/views/UnavailableWorkspaceView.vue'),
      props: { workspace: 'reporter' },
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

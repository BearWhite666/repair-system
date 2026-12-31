import { simulation } from '@/api/emergencies'
import { getEmergencyCapability } from '@/api/productionEmergencies'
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
      meta: { requiresAuth: true, requiresAdmin: true, workspace: 'admin' },
      children: [
        { path: '', redirect: { name: 'admin-categories' } },
        {
          path: 'dashboard',
          name: 'admin-dashboard',
          meta: { requiresAdmin: true, requiredPermission: 'DASHBOARD_VIEW' },
          component: () => import('@/views/admin/AdminDashboardView.vue'),
        },
        {
          path: 'tickets/layout-preview',
          name: 'admin-tickets-layout-preview',
          component: () => import('@/views/admin/AdminTicketsLayoutPreview.vue'),
          beforeEnter: () => (import.meta.env.DEV ? true : { name: 'admin-categories' }),
        },
        {
          path: 'emergencies',
          name: 'admin-emergencies',
          component: () => import('@/views/EmergencyEntryView.vue'),
          beforeEnter: async () =>
            simulation || (await getEmergencyCapability())?.canManage === true || { name: 'admin-dispatch' },
        },
        {
          path: 'tickets/:id([0-9]+)?',
          name: 'admin-tickets',
          component: () => import('@/views/admin/AdminTicketsView.vue'),
        },
        { path: 'dispatch', name: 'admin-dispatch', component: () => import('@/views/admin/AdminDispatchView.vue') },
        {
          path: 'inventory',
          name: 'admin-inventory',
          component: () => import('@/views/admin/AdminInventoryView.vue'),
          meta: { requiredPermission: 'INVENTORY_MANAGE' },
          beforeEnter: () => !simulation || { name: 'admin-categories' },
        },
        {
          path: 'dispatch/workers',
          name: 'admin-dispatch-workers',
          component: () => import('@/views/admin/AdminDispatchWorkersView.vue'),
        },
        {
          path: 'dispatch/duty',
          name: 'admin-dispatch-duty',
          component: () => import('@/views/admin/AdminEmergencyDutyView.vue'),
          beforeEnter: async () =>
            (!simulation && (await getEmergencyCapability())?.canManage === true) || { name: 'admin-dispatch' },
        },
        { path: 'me', redirect: { name: 'admin-profile' } },
        {
          path: 'me/profile',
          name: 'admin-profile',
          component: () => import('@/views/profile/PersonalCenterView.vue'),
        },
        {
          path: 'me/security',
          name: 'admin-security',
          component: () => import('@/views/profile/PersonalCenterView.vue'),
        },
        {
          path: 'audit-logs',
          name: 'admin-audit-logs',
          meta: { requiresAdmin: true, requiredPermission: 'AUDIT_VIEW' },
          component: () => import('@/views/admin/AdminAuditView.vue'),
        },
        {
          path: 'assessment',
          name: 'admin-assessment',
          component: () => import('@/views/admin/AdminAssessmentView.vue'),
          meta: { requiresAdmin: true, requiredPermission: 'ASSESSMENT_VIEW' },
        },
        {
          path: 'knowledge',
          name: 'admin-knowledge',
          component: () => import('@/views/admin/AdminKnowledgeView.vue'),
          meta: { requiresAdmin: true, requiredPermission: 'KB_MANAGE' },
        },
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
      path: '/duty',
      component: () => import('@/views/admin/AdminLayout.vue'),
      meta: { requiresAuth: true, workspace: 'worker' },
      children: [
        { path: '', redirect: { name: 'entry' } },
        {
          path: 'emergencies',
          name: 'duty-emergencies',
          meta: { requiresAuth: true, requiresDuty: simulation, requiredRole: simulation ? undefined : 'WORKER' },
          component: () => import('@/views/EmergencyEntryView.vue'),
          beforeEnter: async () =>
            simulation || (await getEmergencyCapability())?.canDuty === true || { name: 'entry' },
        },
      ],
    },
    {
      path: '/worker',
      component: () => import('@/views/admin/AdminLayout.vue'),
      meta: { requiresAuth: true, workspace: 'worker' },
      children: [
        { path: '', redirect: { name: 'entry' } },
        {
          path: 'tasks',
          name: 'worker-tasks',
          component: () => import('@/views/worker/WorkerTasksView.vue'),
          meta: { requiresAuth: true, requiredRole: 'WORKER' },
        },
        {
          path: 'me',
          name: 'worker-me',
          component: () => import('@/views/profile/PersonalCenterView.vue'),
          meta: { requiredRole: 'WORKER' },
        },
        {
          path: 'me/profile',
          name: 'worker-profile',
          component: () => import('@/views/profile/PersonalCenterView.vue'),
          meta: { requiredRole: 'WORKER' },
        },
        {
          path: 'me/security',
          name: 'worker-security',
          component: () => import('@/views/profile/PersonalCenterView.vue'),
          meta: { requiredRole: 'WORKER' },
        },
        {
          path: 'me/history',
          name: 'worker-history',
          component: () => import('@/views/worker/WorkerTasksView.vue'),
          meta: { requiredRole: 'WORKER' },
          props: { history: true },
        },
      ],
    },
    {
      path: '/user',
      component: () => import('@/views/user/UserLayout.vue'),
      children: [
        { path: '', redirect: { name: 'user-home' } },
        { path: 'report', name: 'user-report', component: () => import('@/views/user/ReportView.vue') },
        { path: 'home', name: 'user-home', component: () => import('@/views/user/UserHomeView.vue') },
        { path: 'orders/:id?', name: 'user-orders', component: () => import('@/views/user/UserOrdersView.vue') },
        { path: 'help/:id?', name: 'user-help', component: () => import('@/views/user/FaqHelpView.vue') },
        { path: 'ai', name: 'user-ai', component: () => import('@/views/user/AssistantView.vue') },
        {
          path: 'messages',
          name: 'user-messages',
          redirect: (to) => ({ name: 'user-home', query: { ...to.query, notifications: 'open' } }),
        },
        {
          path: 'me',
          component: () => import('@/views/profile/UserPersonalLayout.vue'),
          children: [
            { path: '', name: 'user-me', component: () => import('@/views/profile/PersonalCenterView.vue') },
            {
              path: 'profile',
              name: 'user-profile',
              component: () => import('@/views/profile/PersonalCenterView.vue'),
            },
            {
              path: 'security',
              name: 'user-security',
              component: () => import('@/views/profile/PersonalCenterView.vue'),
            },
            {
              path: 'history/:id?',
              name: 'user-history',
              component: () => import('@/views/user/UserOrdersView.vue'),
              props: { history: true },
            },
          ],
        },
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

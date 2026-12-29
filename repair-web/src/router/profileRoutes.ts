import type { RouteLocationRaw } from 'vue-router'
import { reporterOrderStatus, type Order } from '@/api/progress'

export type PersonalWorkspace = 'user' | 'worker' | 'admin'

export const finishedTicket = (status: string | undefined) =>
  status === 'COMPLETED' || status === 'CANCELLED' || status === 'REJECTED'

export const reporterOrderInHistory = (row: Pick<Order, 'status' | 'pendingReview'>) =>
  finishedTicket(reporterOrderStatus(row))

export const userOrderRoute = (history: boolean) => (history ? 'user-history' : 'user-orders')
export const workerTaskRoute = (history: boolean) => (history ? 'worker-history' : 'worker-tasks')

export function personalLinks(workspace: PersonalWorkspace) {
  return [
    { name: workspace + '-profile', label: '个人资料', icon: 'ph:user-circle' },
    { name: workspace + '-security', label: '账号安全', icon: 'ph:lock-key' },
    ...(workspace === 'admin'
      ? []
      : [{ name: workspace + '-history', label: '历史工单', icon: 'ph:arrow-counter-clockwise' }]),
  ]
}

export function ticketLocation(
  workspace: 'user' | 'worker',
  history: boolean,
  id: string,
  chat = false,
): RouteLocationRaw {
  if (workspace === 'user') return { name: userOrderRoute(history), params: { id }, query: chat ? { chat: '1' } : {} }
  return { name: workerTaskRoute(history), query: { ticket: id, ...(chat ? { chat: '1' } : {}) } }
}

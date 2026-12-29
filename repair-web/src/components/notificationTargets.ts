import type { RouteLocationRaw } from 'vue-router'
import type { NotificationRow } from '@/stores/notificationFeed'
import { isTicketId } from '@/router/adminTicketDirectory'

export type NotificationRole = 'admin' | 'worker' | 'reporter'
export interface NoticeDestination {
  label: string
  to: RouteLocationRaw
}

/** 不采信消息中的任意地址，也不让聊天占位成为可点死链。 */
export function noticeDestination(row: NotificationRow, role: NotificationRole): NoticeDestination | null {
  const id = /^[1-9]\d*$/.test(row.ticketId) ? row.ticketId : undefined
  const caseId = row.caseId && /^[1-9]\d*$/.test(row.caseId) ? row.caseId : undefined
  const kind =
    row.targetKind ??
    (caseId && role !== 'reporter'
      ? 'EMERGENCY_CASE'
      : ['DISPATCH_ASSIGNED', 'TICKET_REWORK_REQUESTED', 'TICKET_CONFIRMED', 'TICKET_AUTO_CONFIRMED'].includes(
            row.type,
          ) && role === 'worker'
        ? 'WORKER_TASK'
        : row.type === 'DISPATCH_PENDING' && role === 'admin'
          ? 'ADMIN_DISPATCH'
          : ['REPAIR_COMPLETED', 'DISPATCH_ASSIGNED', 'TICKET_AUTO_CONFIRMED'].includes(row.type) && role === 'reporter'
            ? 'USER_ORDER'
            : 'NONE')
  if (kind === 'EMERGENCY_CASE' && caseId && role !== 'reporter')
    return {
      label: '查看险情',
      to: { name: role === 'admin' ? 'admin-emergencies' : 'duty-emergencies', query: { event: caseId } },
    }
  if (kind === 'ADMIN_DISPATCH' && id && role === 'admin' && row.type === 'TASK_REQUEST_CREATED') {
    const request = /^task-request:([1-9][0-9]{0,18}):created$/.exec(row.eventKey || '')?.[1]
    if (!request) return null
    return { label: '查看调度审批', to: { name: 'admin-dispatch', query: { ticket: id, request, view: 'approval' } } }
  }
  if (kind === 'ADMIN_DISPATCH' && id && role === 'admin')
    return { label: '查看工单', to: { name: 'admin-dispatch', query: { ticket: id } } }
  if (kind === 'ADMIN_TICKET' && role === 'admin' && isTicketId(id))
    return { label: '查看工单', to: { name: 'admin-tickets', params: { id } } }
  if (kind === 'WORKER_CHAT' && id && role === 'worker')
    return { label: '查看消息', to: { name: 'worker-tasks', query: { ticket: id, chat: '1' } } }
  if (kind === 'USER_CHAT' && id && role === 'reporter')
    return { label: '查看消息', to: { name: 'user-orders', params: { id }, query: { chat: '1' } } }
  if (kind === 'WORKER_TASK' && id && role === 'worker')
    return { label: '查看任务', to: { name: 'worker-tasks', query: { ticket: id } } }
  if (kind === 'USER_ORDER' && id && role === 'reporter')
    return { label: '查看工单', to: { name: 'user-orders', params: { id } } }
  return null
}

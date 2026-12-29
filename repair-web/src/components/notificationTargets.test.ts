import { describe, expect, it } from 'vitest'
import type { NotificationRow } from '@/stores/notificationFeed'
import { noticeDestination } from './notificationTargets'

const request: NotificationRow = {
  id: '42',
  type: 'TASK_REQUEST_CREATED',
  targetKind: 'ADMIN_DISPATCH',
  ticketId: '9007199254740993',
  ticketNo: 'FIXTURE-1',
  eventKey: 'task-request:9007199254740995:created',
  createdAt: '2026-12-28T00:00:00Z',
  read: false,
}

describe('任务申请通知深链', () => {
  it('只给管理员生成原工单和申请的精确链接，长整数保持原值', () => {
    expect(noticeDestination(request, 'admin')).toEqual({
      label: '查看调度审批',
      to: {
        name: 'admin-dispatch',
        query: { ticket: '9007199254740993', request: '9007199254740995', view: 'approval' },
      },
    })
    expect(noticeDestination(request, 'worker')).toBeNull()
    expect(noticeDestination(request, 'reporter')).toBeNull()
  })

  it.each(['', 'task-request:01:created', 'task-request:12:approved', '/admin/dispatch?request=12'])(
    '拒绝不匹配的申请键 %s，避免回退到其他审批',
    (eventKey) => {
      expect(noticeDestination({ ...request, eventKey }, 'admin')).toBeNull()
    },
  )
})

describe('维修超时通知深链', () => {
  const overdue: NotificationRow = { ...request, type: 'SLA_OVERDUE', targetKind: 'ADMIN_TICKET' }

  it('管理详情只使用精确的路径 id，保留长整数，并拒绝错误角色和无效编号', () => {
    expect(noticeDestination(overdue, 'admin')).toEqual({
      label: '查看工单',
      to: { name: 'admin-tickets', params: { id: '9007199254740993' } },
    })
    expect(noticeDestination(overdue, 'worker')).toBeNull()
    expect(noticeDestination(overdue, 'reporter')).toBeNull()
    expect(noticeDestination({ ...overdue, ticketId: '12345678901234567890' }, 'admin')).toBeNull()
  })

  it('有权限的维修工去本人任务，失权通知不提供链接', () => {
    expect(noticeDestination({ ...overdue, targetKind: 'WORKER_TASK' }, 'worker')).toEqual({
      label: '查看任务',
      to: { name: 'worker-tasks', query: { ticket: overdue.ticketId } },
    })
    expect(noticeDestination({ ...overdue, ticketId: '', targetKind: 'NONE' }, 'worker')).toBeNull()
  })
})

import http from './http'
import type { ApiResponse } from '@/types/auth'
import type { Priority } from './report'

export interface Order {
  id: string
  title?: string
  ticketNo: string
  building: string
  room: string
  categoryId: string
  categoryName: string
  priority: Priority
  status: string
  createdAt: string
}
export interface Detail extends Order {
  description: string
  slaDeadline: string
  assigneeName?: string
}
export interface Event {
  action: string
  fromStatus?: string
  toStatus: string
  createdAt: string
  actorName: string
  remark?: string
}
export interface Page {
  result: { items: Order[]; total: number; page: number; size: number }
  categories: { id: string; name: string }[]
}
export const labels: Record<string, string> = {
  PENDING: '待处理',
  PROCESSING: '维修中',
  IN_PROGRESS: '维修中',
  ASSIGNED: '已派单',
  PENDING_CONFIRM: '待确认',
  COMPLETED: '已完成',
  REJECTED: '已驳回',
  CANCELLED: '已取消',
  NEEDS_DISPATCH: '待派单',
  PENDING_APPROVAL: '待审批',
}
export const titleOf = (row: Order) => row.title?.trim() || row.categoryName + '报修'
export function formatTime(raw: string) {
  const d = new Date(raw)
  const today = new Date()
  const sameYear = today.getFullYear() === d.getFullYear()
  const time = d.toTimeString().slice(0, 5)
  if (today.toDateString() === d.toDateString()) return '今天 ' + time
  today.setDate(today.getDate() - 1)
  if (today.toDateString() === d.toDateString()) return '昨天 ' + time
  return (sameYear ? '' : d.getFullYear() + '年') + (d.getMonth() + 1) + '月' + d.getDate() + '日 ' + time
}
export function dateRange(day: string) {
  if (!day) return {}
  const start = new Date(day + 'T00:00:00')
  const end = new Date(start)
  end.setDate(end.getDate() + 1)
  return { from: start.toISOString(), to: end.toISOString() }
}
async function get<T>(path: string, params: object = {}) {
  return (await http.get<ApiResponse<T>>('/tickets' + path, { params: { ...params, scope: 'mine' } })).data.data
}
export const orders = (params: object) => get<Page>('', params)
export const orderDetails = (id: string) =>
  Promise.all([get<Detail>('/' + encodeURIComponent(id)), get<Event[]>('/' + encodeURIComponent(id) + '/timeline')])

export function tagType(status: string) {
  if (status === 'COMPLETED') return 'success'
  if (status === 'PENDING') return 'warning'
  if (status === 'PENDING_CONFIRM') return 'info'
  return 'primary'
}

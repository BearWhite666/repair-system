import http from './http'
import type { ReviewInput } from './ticketReviews'
import type { ApiResponse } from '@/types/auth'
import type { Priority } from './report'
import type { TicketPhoto } from './chat'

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
  version?: number
  confirmedAt?: string | null
  pendingReview?: boolean
  collaborator?: boolean
  emergencyPhase?: 'ROUTING' | 'REVIEW' | 'ALERT'
  emergencyCaseId?: string
  emergencyCaseVersion?: number
}
export interface Detail extends Order {
  description: string
  reporterName?: string
  photographs?: TicketPhoto[]
  chatAvailable?: boolean
  repairEvidenceEnabled?: boolean
  slaDeadline: string
  assigneeName?: string
  repairCompletedAt?: string | null
  confirmationDueAt?: string | null
  confirmationMethod?: 'MANUAL' | 'AUTO' | null
  confirmationPaused?: boolean
  canConfirm?: boolean
}
export interface Event {
  action: string
  fromStatus?: string
  toStatus: string
  createdAt: string
  actorName: string
  remark?: string
  repairEvidence?: { note: string | null; photographs: TicketPhoto[] }
  materials?: { name: string; spec: string; unit: string; quantity: number }[]
}
export interface Page {
  result: { items: Order[]; total: number; page: number; size: number }
  categories: { id: string; name: string }[]
}
export const pendingReviewStatus = 'PENDING_REVIEW'
/** 仅报修人展示层使用待评价，接口实际状态仍是已完成。 */
export const reporterOrderStatus = (row: Pick<Order, 'status' | 'pendingReview'>) =>
  row.status === 'COMPLETED' && row.pendingReview === true ? pendingReviewStatus : row.status

export const labels: Record<string, string> = {
  PENDING: '待处理',
  PROCESSING: '维修中',
  IN_PROGRESS: '维修中',
  ASSIGNED: '已派单',
  PENDING_CONFIRM: '待确认',
  [pendingReviewStatus]: '待评价',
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
export type OrderBucket = 'active' | 'history'
export const orders = (params: {
  page?: number
  size?: number
  status?: string
  categoryId?: string
  from?: string
  to?: string
  bucket?: OrderBucket
}) => get<Page>('', params)
export const orderDetail = (id: string) => get<Detail>('/' + encodeURIComponent(id))
export const orderDetails = (id: string) =>
  Promise.all([orderDetail(id), get<Event[]>('/' + encodeURIComponent(id) + '/timeline')])

export const confirmOrder = (id: string, version: number, review?: ReviewInput) =>
  http.post('/tickets/' + encodeURIComponent(id) + '/confirm', { version, ...(review ? { review } : {}) })

/** 上传本轮返工照片，临时编号仅可用于对应工单和验收版本。 */
export async function uploadReworkPhoto(id: string, version: number, file: File) {
  const body = new FormData()
  body.append('file', file)
  const response = await http.post<ApiResponse<{ id: string }>>(
    '/tickets/' + encodeURIComponent(id) + '/rework/uploads',
    body,
    { params: { version } },
  )
  const photoId = response.data.data.id
  if (!/^[1-9]\d*$/.test(photoId)) throw new Error('上传响应无效，请重试。')
  return photoId
}
export const reworkOrder = (id: string, version: number, reason: string, photoIds: string[] = []) =>
  http.post('/tickets/' + encodeURIComponent(id) + '/rework', {
    version,
    reason,
    ...(photoIds.length ? { photoIds } : {}),
  })

export function tagType(status: string) {
  if (status === 'COMPLETED') return 'success'
  if (status === 'PENDING') return 'warning'
  if (status === 'PENDING_CONFIRM') return 'info'
  if (status === pendingReviewStatus) return 'warning'
  return 'primary'
}

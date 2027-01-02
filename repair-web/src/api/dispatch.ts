import http from './http'
import type { DispatchLoad } from '@/utils/dispatchLoad'
import type { ApiResponse } from '@/types/auth'
import type { Detail, Event, OrderBucket, Page } from './progress'
import type { BuildingOption } from './users'
import type { InventoryMaterial } from './inventory'

export type Option = { id: string; label: string }
export type Worker = { id: string; name: string; active: boolean; onDuty: boolean; version: number; maxLoad: number }
export type Setup = { version: number; maxLoad: number; categoryIds: string[]; buildingCodes: string[] }
export type Duty = { onDuty: boolean; configured: boolean; version: number; maxLoad: number }
export type QueueRow = {
  id: string
  ticketNo: string
  title: string
  category: string
  building: string
  priority: string
  reason: string
  version: number
}
export type Candidate = {
  workerId: string
  name: string
  score: number
  load: number
  maxLoad: number
  buildingMatch: boolean
  historicalRating: string
  capacityPoints: number
  ratingPoints: number
  /** 满载人员及本轮退回原负责人仅可手动指定。 */
  manualOnly?: boolean
  returned?: boolean
}
export type Notice = {
  id: string
  ticketId: string
  ticketNo: string
  type:
    | 'DISPATCH_PENDING'
    | 'DISPATCH_ASSIGNED'
    | 'REPAIR_COMPLETED'
    | 'EMERGENCY_PRIMARY'
    | 'EMERGENCY_BACKUP'
    | 'EMERGENCY_UNCLAIMED'
    | 'EMERGENCY_HANDOVER'
    | 'EMERGENCY_SUPPLEMENT'
  caseId?: string
  read: boolean
  createdAt: string
}

export const reasons: Record<string, string> = {
  WAITING: '待派单',
  NO_CANDIDATE: '暂无合适维修工',
  FAILED: '派单失败',
}
export const priorities: Record<string, string> = { HIGH: '紧急', NORMAL: '普通', LOW: '低' }

export async function queue(params: { page: number; reason?: string; categoryId?: string }) {
  return (
    await http.get<ApiResponse<{ items: QueueRow[]; total: number; size: number }>>('/admin/dispatch/queue', { params })
  ).data.data
}
/** 精确读取通知指向的待派工单，不把当前队列第一页当作授权范围。 */
export async function queueTicket(id: string) {
  return (await http.get<ApiResponse<QueueRow>>('/admin/dispatch/queue/' + encodeURIComponent(id))).data.data
}
export async function candidates(id: string) {
  return (
    await http.get<ApiResponse<{ items: Candidate[]; reason: string; version: number }>>(
      '/admin/tickets/' + id + '/dispatch-candidates',
    )
  ).data.data
}
export async function assign(id: string, version: number, workerId?: string, confirmedLoad?: DispatchLoad) {
  return (
    await http.post<ApiResponse<{ status: string; reason: string; workerName?: string }>>(
      '/admin/tickets/' + id + '/dispatch',
      { version, workerId, confirmedLoad },
    )
  ).data.data
}
export async function workers(page: number, size?: number) {
  return (
    await http.get<
      ApiResponse<{ items: Worker[]; categories: Option[]; buildings: Array<Option & BuildingOption>; total: number }>
    >('/admin/dispatch/workers', { params: { page, size } })
  ).data.data
}
export async function setup(id: string) {
  return (await http.get<ApiResponse<Setup>>('/admin/dispatch/workers/' + id)).data.data
}
export async function saveSetup(id: string, data: Setup) {
  return (await http.put<ApiResponse<Setup>>('/admin/dispatch/workers/' + id, data)).data.data
}
export async function duty() {
  return (await http.get<ApiResponse<Duty>>('/worker/me/duty')).data.data
}
export async function changeDuty(onDuty: boolean) {
  return (await http.put<ApiResponse<Duty>>('/worker/me/duty', { onDuty })).data.data
}
export async function tasks(page: number, size?: number, bucket?: OrderBucket) {
  return (await http.get<ApiResponse<Page>>('/worker/tasks', { params: { page, size, bucket } })).data.data.result
}
/** 由后端重新检查维修工本人范围，不复用管理端或报修人授权。 */
export async function assignedTask(id: string) {
  return (await http.get<ApiResponse<Detail>>('/worker/tasks/' + encodeURIComponent(id))).data.data
}
export async function workerTimeline(id: string) {
  return (await http.get<ApiResponse<Event[]>>('/worker/tasks/' + encodeURIComponent(id) + '/timeline')).data.data
}
/** 完工照片临时绑定本轮工单版本，不与聊天或原报修附件混用。 */
export async function repairUpload(id: string, version: number, file: File) {
  const body = new FormData()
  body.append('file', file)
  return (
    await http.post<ApiResponse<{ id: string; url: string }>>(
      '/worker/tasks/' + encodeURIComponent(id) + '/repair/uploads',
      body,
      { params: { version } },
    )
  ).data.data
}
export async function completeTask(
  id: string,
  command: {
    version: number
    repairNote?: string
    photoIds?: string[]
    materials?: InventoryMaterial[]
  },
) {
  return (
    await http.post<ApiResponse<{ status: string; version: number; emergencyPhase: string }>>(
      '/worker/tasks/' + encodeURIComponent(id) + '/complete',
      command,
    )
  ).data.data
}
export async function notifications() {
  return (await http.get<ApiResponse<{ items: Notice[]; unread: number }>>('/notifications')).data.data
}
export async function readNotice(id: string, createdSeq?: string) {
  await http.put('/notifications/' + id + '/read', undefined, { params: createdSeq ? { createdSeq } : undefined })
}

export type DispatchDecision = {
  ticketId: string
  ticketNo: string
  title: string
  workerName: string
  mode: 'AUTO' | 'MANUAL'
  source?: 'SLA_REASSIGNMENT'
  score: number
  reason: string
  createdAt: string
}

export interface SlaPolicy {
  autoReassign: boolean
  effectiveFrom: string | null
  version: number
}

const slaPolicyPath = '/admin/dispatch/sla-policy'

export async function readSlaPolicy(): Promise<SlaPolicy | undefined> {
  return (await http.get<ApiResponse<SlaPolicy>>(slaPolicyPath)).data?.data
}

export async function saveSlaPolicy(autoReassign: boolean, version: number): Promise<SlaPolicy> {
  return (await http.put<ApiResponse<SlaPolicy>>(slaPolicyPath, { autoReassign, version })).data.data
}

export async function history() {
  return (await http.get<ApiResponse<DispatchDecision[]>>('/admin/dispatch/history')).data.data
}

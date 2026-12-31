import http from './http'
import type { ApiResponse } from '@/types/auth'
import type { Notice } from '@/api/dispatch'

export type Capability = {
  mode: 'PRODUCTION'
  available: boolean
  canManage: boolean
  canDuty: boolean
  canReport: boolean
  canAttachPhotos?: boolean
  manualReview: boolean
}

export async function getEmergencyCapability(): Promise<Capability | null> {
  try {
    const result = (await http.get<ApiResponse<Capability>>('/emergencies/capability')).data.data
    return result?.available && result.mode === 'PRODUCTION' ? result : null
  } catch {
    return null
  }
}

export type Shift = {
  id: string
  days: number[]
  start: string
  end: string
  primaryId: string
  primaryName: string | null
  primaryEligible: boolean
  backupId: string
  backupName: string | null
  backupEligible: boolean
  enabled: boolean
  version: number
}
export type DutyCommand = Pick<Shift, 'days' | 'start' | 'end' | 'primaryId' | 'backupId' | 'enabled'> & {
  version?: number
}
export type DutyWorker = { id: string; name: string }
export type Gap = { day: number; start: string; end: string }
export type DutyPage = { items: Shift[]; page: number; size: number; total: number; gaps: Gap[]; zone: string }

const scheduleBase = '/admin/dispatch/duty'
export async function dutyShifts(params: { page: number; size: number; enabled?: boolean; day?: number }) {
  return (await http.get<ApiResponse<DutyPage>>(scheduleBase, { params })).data.data
}
export async function dutyWorkers() {
  return (await http.get<ApiResponse<DutyWorker[]>>(scheduleBase + '/workers')).data.data
}
export async function saveDutyShift(id: string | undefined, command: DutyCommand) {
  return (
    await (id
      ? http.put<ApiResponse<Shift>>(scheduleBase + '/' + id, command)
      : http.post<ApiResponse<Shift>>(scheduleBase, command))
  ).data.data
}

export type Phase = 'ROUTING' | 'ALERT' | 'REVIEW' | 'NORMAL' | 'RESOLVED' | 'CLOSED_BY_REPAIR'
export type DutyState = 'ROUTING' | 'PRIMARY' | 'BACKUP' | 'CLAIMED' | 'UNCLAIMED' | 'HANDOVER' | 'CLOSED'
export type Action = 'claim' | 'review' | 'correct' | 'handover'
export type ProductionIncident = {
  id: string
  ticket: string
  confirmed?: boolean
  phase: Phase
  summary: string
  building?: string | null
  room?: string | null
  createdAt?: string | null
  descriptionExcerpt?: string | null
  ticketStatus?: string | null
  jobState?: string | null
  assigneeName?: string | null
  assignedAt?: string | null
  aiSummary?: string | null
  aiSummaryStale?: boolean
  dutyState: DutyState
  primaryId: string | null
  primaryName?: string | null
  backup: string | null
  backupName?: string | null
  owner: string | null
  ownerName?: string | null
  claimant: string | null
  claimantName?: string | null
  level: number
  deadline: string | null
  version: number
  notificationFailed: boolean
  /** 服务端实时资格计数；旧版未返回时不推断当前有可接管人员。 */
  claimableCount?: number
  actions: Action[]
}
export type ProductionReview = {
  incident: ProductionIncident
  descriptions: string[]
  photos?: ProductionPhoto[]
  reports?: { description: string; createdAt: string; photos: ProductionPhoto[] }[]
  ticket: {
    ticketNo: string
    building: string
    room: string
    category: string
    status: string
    jobState: string | null
    priority: number | null
    createdAt: string
    description?: string | null
    assigneeName?: string | null
    assignedAt?: string | null
  }
  history: { version: number; action: string; reason: string; actor: string | number | null; at: string }[]
  receipts: { kind: string; state: string; at: string; attempts: number }[]
  serverTime: string
}
export type ProductionPhoto = { id: string; url: string; name: string }

export async function productionPhoto(id: string) {
  const { data } = await http.get<Blob>('/files/' + encodeURIComponent(id), { responseType: 'blob' })
  return data
}
const base = '/admin/emergencies'
export async function productionIncidents(page = 1, worker = false) {
  return (
    await http.get<ApiResponse<ProductionIncident[]>>(worker ? '/worker/me/emergencies' : base, { params: { page } })
  ).data.data
}
export async function productionReview(id: string) {
  return (await http.get<ApiResponse<ProductionReview>>(base + '/' + id)).data.data
}
export async function productionAct(
  id: string,
  version: number,
  action: Action,
  reason = '',
  outcome = '',
  workerId = '',
) {
  return (
    await http.post<ApiResponse<ProductionIncident>>(base + '/' + id + '/' + action, {
      version,
      reason,
      outcome,
      workerId: workerId || undefined,
    })
  ).data.data
}
export async function handoverTargets(id: string) {
  return (await http.get<ApiResponse<DutyWorker[]>>(base + '/' + id + '/handover-targets')).data.data
}

export const phaseNames: Record<Phase, string> = {
  ROUTING: '待分流',
  ALERT: '疑似险情',
  REVIEW: '待人工核查',
  NORMAL: '已恢复普通排队',
  RESOLVED: '已结案',
  CLOSED_BY_REPAIR: '随工单完工关闭',
}
export const dutyNames: Record<DutyState, string> = {
  ROUTING: '等待分流',
  PRIMARY: '主岗待接管',
  BACKUP: '备岗待接管',
  CLAIMED: '已接管',
  UNCLAIMED: '无人接管',
  HANDOVER: '交接待确认',
  CLOSED: '已结束',
}
export const noticeNames: Record<string, string> = {
  REPAIR_COMPLETED: '维修完成，待确认',
  DISPATCH_ASSIGNED: '新任务',
  TASK_REQUEST_CREATED: '新的调度申请',
  TASK_REQUEST_APPROVED: '调度申请已通过',
  TASK_REQUEST_REJECTED: '调度申请已驳回',
  TASK_REASSIGNED_AWAY: '工单已改派给其他维修工',
  SLA_OVERDUE: '维修超时提醒',
  SLA_NO_CANDIDATE: '超时工单需人工协调',
  TASK_RETURNED: '工单已退回待派',
  TICKET_REWORK_REQUESTED: '工单返工',
  TICKET_CONFIRMED: '报修人已确认维修结果',
  TICKET_AUTO_CONFIRMED: '工单已自动确认',
  DISPATCH_PENDING: '工单暂无合适维修工',
  EMERGENCY_PRIMARY: '险情主岗待接管',
  EMERGENCY_BACKUP: '险情备岗待接管',
  EMERGENCY_UNCLAIMED: '险情无人接管',
  EMERGENCY_HANDOVER: '险情交接待确认',
  EMERGENCY_SUPPLEMENT: '险情有新动态，请查看',
}

export async function emergencyNotifications() {
  return (await http.get<ApiResponse<{ items: Notice[]; unread: number }>>(base + '/notifications')).data.data
}

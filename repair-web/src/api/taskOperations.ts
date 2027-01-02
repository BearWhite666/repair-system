import http from './http'
import type { DispatchLoad } from '@/utils/dispatchLoad'
import type { ApiResponse } from '@/types/auth'

export type RequestType = 'TRANSFER' | 'COLLABORATE'
export interface DispatchTicket {
  id: string
  ticketNo: string
  title?: string | null
  building: string
  room: string
  categoryName: string
  status: string
  version: number
  workerId: string
  workerName?: string | null
}
export interface TaskRequestRow {
  id: string
  ticketId: string
  ticketNo: string
  title?: string | null
  requesterId: string
  requesterName?: string | null
  targetId: string
  targetName?: string | null
  ticketVersion: number
  type: RequestType
  status: 'PENDING_APPROVAL' | 'APPROVED' | 'REJECTED'
  reason: string
  decisionReason?: string | null
  createdAt: string
}
export interface TaskCandidate {
  id: string
  name: string
  load: number
  maxLoad: number
  canTransfer: boolean
  canCollaborate: boolean
}
export interface WorkerSnapshot {
  name: string | null
  onDuty: boolean
  skillMatch: boolean
  load: number
  maxLoad: number
}
export interface TaskAssignment {
  ticket: DispatchTicket
  request?: TaskRequestRow | null
  candidates: TaskCandidate[]
  currentWorker?: WorkerSnapshot | null
  requestedWorker?: WorkerSnapshot | null
}
export interface TaskPage<T> {
  items: T[]
  total: number
  page: number
  size: number
}

async function get<T>(path: string, params?: object, signal?: AbortSignal) {
  return (await http.get<ApiResponse<T>>(path, { params, signal })).data.data
}
async function post<T>(path: string, body: object) {
  return (await http.post<ApiResponse<T>>(path, body)).data.data
}
export async function taskOperationsAvailable(role: 'admin' | 'worker') {
  try {
    const path = role === 'admin' ? '/admin/task-requests/capability' : '/worker/tasks/assignment/capability'
    return (await get<{ enabled: boolean }>(path))?.enabled === true
  } catch {
    return false
  }
}
const requestPath = '/admin/task-requests'
const reassignPath = '/admin/task-reassignments'
const workerPath = (id: string) => '/worker/tasks/' + encodeURIComponent(id)

export const approvals = (page: number, type?: RequestType, signal?: AbortSignal) =>
  get<TaskPage<TaskRequestRow>>(requestPath, { page, type }, signal)
export const approvalTarget = (id: string, signal?: AbortSignal) =>
  get<TaskAssignment>(requestPath + '/' + encodeURIComponent(id), undefined, signal)
export const reassignments = (page: number, signal?: AbortSignal) =>
  get<TaskPage<DispatchTicket>>(reassignPath, { page }, signal)
export const reassignTarget = (id: string, signal?: AbortSignal) =>
  get<TaskAssignment>(reassignPath + '/' + encodeURIComponent(id), undefined, signal)
export const decideRequest = (
  id: string,
  version: number,
  approved: boolean,
  reason?: string,
  confirmedLoad?: DispatchLoad,
) => post(requestPath + '/' + encodeURIComponent(id) + '/decision', { version, approved, reason, confirmedLoad })
export const reassignTicket = (
  id: string,
  version: number,
  targetId: string,
  reason: string,
  confirmedLoad?: DispatchLoad,
) => post(reassignPath + '/' + encodeURIComponent(id), { version, targetId, reason, confirmedLoad })
export const workerAssignment = (id: string, signal?: AbortSignal) =>
  get<TaskAssignment>(workerPath(id) + '/assignment', undefined, signal)
export const requestAssignment = (id: string, version: number, type: RequestType, targetId: string, reason: string) =>
  post<TaskRequestRow>(workerPath(id) + '/requests', { version, type, targetId, reason })
export const returnAssignment = (id: string, version: number, reason: string) =>
  post(workerPath(id) + '/return', { version, reason })
export async function uploadCollaboration(id: string, version: number, photo: File) {
  const body = new FormData()
  body.append('file', photo)
  return (
    await http.post<ApiResponse<{ id: string }>>(workerPath(id) + '/collaboration/uploads', body, {
      params: { version },
    })
  ).data.data.id
}
export const submitCollaboration = (id: string, version: number, photoIds: string[], note?: string) =>
  post(workerPath(id) + '/collaboration/evidence', { version, photoIds, note })

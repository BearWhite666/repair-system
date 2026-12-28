import http from './http'
import type { ApiResponse } from '@/types/auth'

export const simulation = import.meta.env.MODE === 'emergency-simulation'
export type Phase = 'ROUTING' | 'ALERT' | 'REVIEW' | 'NORMAL' | 'RESOLVED'
export interface Incident {
  id: number
  ticket: number
  phase: Phase
  summary: string
  primaryId: number
  backup: number
  supervisor: number
  owner: number
  claimant: number | null
  level: number
  deadline: string | null
  version: number
}
export interface Notice {
  caseId: number
  recipient: number
  kind: string
  at: string
}
export interface Review {
  capacity: { occupied: string | null; nextTicket: string | null }
  incident: Incident
  descriptions: string[]
  ticket: {
    ticketNo: string
    building: string
    room: string
    category: string
    status: string
    jobState: string | null
    priority: number | null
    createdAt: string
  }
  history: {
    version: number
    action: string
    reason: string
    actor: number | null
    at: string
    recipient: number | null
  }[]
  serverTime: string
}
export interface Registration {
  id: number | string
  ticketId: number | string
}
const base = '/admin/emergencies'
export async function registerEmergency(
  key: string,
  payload: { form: object } | { ticketId: string; description: string; attachmentIds?: string[] },
) {
  const response = await http.post<ApiResponse<Registration>>(
    '/emergencies',
    {
      eventKey: 'ticketId' in payload ? 'ticket-' + payload.ticketId : key,
      ...payload,
      ...(!simulation ? { urgentConfirmed: true } : {}),
    },
    { headers: { 'Idempotency-Key': key } },
  )
  return response.data.data
}
export async function uploadEmergencyPhoto(ticketId: string, file: File) {
  const data = new FormData()
  data.append('file', file)
  const response = await http.post<ApiResponse<{ id: string; url: string }>>(
    '/emergencies/tickets/' + encodeURIComponent(ticketId) + '/photos',
    data,
  )
  return response.data.data.id
}

export const incidents = async (page: number) =>
  (await http.get<ApiResponse<Incident[]>>(base, { params: { page } })).data.data
export const review = async (id: number) => (await http.get<ApiResponse<Review>>(base + '/' + id)).data.data
export const act = async (
  id: number,
  version: number,
  action: 'claim' | 'review' | 'correct',
  reason = '',
  outcome = '',
) => (await http.post<ApiResponse<Incident>>(base + '/' + id + '/' + action, { version, reason, outcome })).data.data
export const simulate = async (action: 'advance' | 'release') => http.post('/admin/simulation/' + action)

export const inbox = async () => (await http.get<ApiResponse<Notice[]>>(base + '/inbox')).data.data

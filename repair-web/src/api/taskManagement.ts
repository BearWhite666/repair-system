import http from './http'
import type { Detail, Event, Order } from './progress'
import type { ApiResponse } from '@/types/auth'

export interface ManagementRow extends Order {
  assigneeName?: string
  rework: boolean
  overdue: boolean
}
export interface DirectoryPage {
  result: { items: ManagementRow[]; total: number; page: number; size: number }
  categories: { id: string; name: string }[]
}
export interface ManagementDetail {
  ticket: Detail
  timeline: Event[]
  rework: boolean
  overdue: boolean
  dispatchable: boolean
  reassignable: boolean
}

/** 仅在匹配后端已具备只读目录能力时展示管理导航。 */
export async function hasManagementDirectory() {
  try {
    const result = await http.get<ApiResponse<{ enabled: boolean }>>('/tickets/management/capability')
    return result.data.data?.enabled === true
  } catch {
    return false
  }
}

export async function managementTickets(params: object, signal: AbortSignal) {
  return (await http.get<ApiResponse<DirectoryPage>>('/tickets/management', { params, signal })).data.data
}

export async function managementTicket(id: string, signal: AbortSignal) {
  return (await http.get<ApiResponse<ManagementDetail>>('/tickets/management/' + encodeURIComponent(id), { signal }))
    .data.data
}

import http from './http'
import type { ApiResponse } from '@/types/auth'
import { performancePage } from './assessment'
export type { PerformancePage, PerformanceRow } from './assessment'

export type DashboardQuery = { from: string; to: string; categoryId?: string; buildingCode?: string; workerId?: string }
export type DashboardOption = { value: string; label: string }
export type DashboardOptions = Record<'categories' | 'buildings' | 'workers', DashboardOption[]>
export type Count = { label: string; count: number }
export interface Overview {
  total: number
  pending: number
  processing: number
  confirming: number
  completedToday: number
  overdue: number
  avgProcessingHours: number | null
  satisfaction: number | null
  categories: Count[]
  trend: Count[]
  ratings: Count[]
}
export async function dashboardOptions(signal: AbortSignal) {
  return (await http.get<ApiResponse<DashboardOptions>>('/admin/dashboard/options', { signal })).data.data
}
export async function dashboardOverview(params: DashboardQuery, signal: AbortSignal) {
  return (await http.get<ApiResponse<Overview>>('/admin/dashboard', { params, signal })).data.data
}
/** 月度考核是唯一绩效权威，看板不从工单数字自行算分。 */
export async function dashboardPerformance(params: DashboardQuery, page: number, signal: AbortSignal) {
  return performancePage(params, page, 10, signal)
}
export async function downloadDashboard(params: DashboardQuery, format: 'csv' | 'xlsx', signal: AbortSignal) {
  const res = await http.get<Blob>('/admin/dashboard/export', {
    params: { ...params, format },
    responseType: 'blob',
    signal,
  })
  const type = String(res.headers['content-type'] ?? '').split(';')[0]
  if (type !== (format === 'csv' ? 'text/csv' : 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'))
    throw new Error('未收到工单文件，请重试')
  return res.data
}

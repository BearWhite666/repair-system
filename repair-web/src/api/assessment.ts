import http from './http'
import type { ApiResponse } from '@/types/auth'

export interface PerformanceRow {
  workerId: string
  workerName: string
  employeeNo: string
  assignedCount: number
  completedCount: number
  slaSampleCount: number
  overdueCount: number
  overdueRate: number | null
  reworkCount: number
  reworkRate: number | null
  reviewCount: number
  satisfaction: number | null
  timedRounds: number
  avgProcessingHours: number | null
  score: number | null
}

export interface PerformanceFilter {
  from: string
  to: string
  categoryId?: string
  buildingCode?: string
  workerId?: string
  q?: string
}

export interface PerformancePage {
  items: PerformanceRow[]
  total: number
  page: number
  pageSize: number
}

export async function performancePage(
  filters: PerformanceFilter,
  page: number,
  pageSize: number,
  signal?: AbortSignal,
) {
  return (
    await http.get<ApiResponse<PerformancePage>>('/admin/assessment/performance', {
      params: { ...filters, page, pageSize },
      signal,
    })
  ).data.data
}

export async function exportPerformance(filters: PerformanceFilter, signal?: AbortSignal) {
  return (await http.get<Blob>('/admin/assessment/export.csv', { params: filters, signal, responseType: 'blob' })).data
}

/** 项目月份从上海日历产生，不采用浏览器的本地时区。 */
export function shanghaiMonth(now = new Date()) {
  const parts = new Intl.DateTimeFormat('en', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
  }).formatToParts(now)
  return parts.find((part) => part.type === 'year')!.value + '-' + parts.find((part) => part.type === 'month')!.value
}

/** 共享 API 的末日为包含；闰日通过 UTC 日历计算。 */
export function monthRange(month: string) {
  if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(month)) return null
  const [year, number] = month.split('-').map(Number)
  if (year < 1970 || year > 9998) return null
  return { from: month + '-01', to: new Date(Date.UTC(year, number, 0)).toISOString().slice(0, 10) }
}

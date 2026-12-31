import http from './http'
import type { ApiResponse } from '@/types/auth'

/** 审计查询使用可选的安全筛选条件，业务 ID 保持字符串精度。 */
export interface AuditFilters {
  from?: string
  to?: string
  actorId?: string
  actorName?: string
  action?: string
  resourceType?: string
  resourceId?: string
  result?: string
  traceId?: string
}

export interface AuditRow {
  id: string
  occurredAt: string
  actorKind: string
  actorId: string | null
  actorDisplayName?: string | null
  action: string
  resourceType: string
  resourceId: string | null
  result: string
  traceId: string | null
}

export interface AuditDetail extends AuditRow {
  before: Record<string, string | number | boolean | null> | null
  after: Record<string, string | number | boolean | null> | null
  roleSnapshot: string[]
  reasonCode: string | null
}

export interface AuditPage {
  rows: AuditRow[]
  total: number
  page: number
  size: number
}

export interface DiagnosticEvent {
  kind: string
  routeCode: string
  occurredAt: string
}

export interface DiagnosticResult {
  traceId: string
  auditRows: AuditRow[]
  clientErrors: DiagnosticEvent[]
  serverErrors: DiagnosticEvent[]
  logStatus: string
  traceStatus: string
}

/** 获取稳定分页的只读审计摘要。 */
export async function loadAudit(filters: AuditFilters, page: number, size: number, signal: AbortSignal) {
  return (
    await http.get<ApiResponse<AuditPage>>('/admin/audit-logs', {
      params: { ...filters, page, size },
      signal,
    })
  ).data.data
}

/** 详情不向浏览器返回原始业务对象。 */
export async function loadAuditDetail(id: string, signal: AbortSignal) {
  return (await http.get<ApiResponse<AuditDetail>>('/admin/audit-logs/' + encodeURIComponent(id), { signal })).data.data
}

/** 下载后端生成的 UTF-8 CSV；错误响应由页面统一处理。 */
export async function exportAudit(filters: AuditFilters, signal: AbortSignal) {
  const response = await http.post<Blob>('/admin/audit-logs/export', filters, { responseType: 'blob', signal })
  const contentType = response.headers['content-type']
  if (typeof contentType !== 'string' || !/^text\/csv(?:;|$)/i.test(contentType)) {
    throw new Error('未收到审计文件，请重试')
  }
  return response.data
}

/** 只能通过完整的追踪编号或错误短码精确定位。 */
export async function lookupDiagnostic(query: { traceId: string } | { code: string }, signal: AbortSignal) {
  return (
    await http.get<ApiResponse<DiagnosticResult>>('/admin/diagnostics/lookup', {
      params: query,
      signal,
    })
  ).data.data
}

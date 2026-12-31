import http from '@/api/http'
import type { ApiResponse } from '@/types/auth'
import type { FaqDetail } from '@/api/knowledge'
import type { ReportSuggestion } from '@/api/knowledge'

export type AssistantStatus =
  'ASK_USER' | 'SELF_SERVICE' | 'NEEDS_DISPATCH' | 'EMERGENCY' | 'USER_REQUESTED_REPORT' | 'BUDGET_EXHAUSTED'
export type AssistantSource = 'AI' | 'FAQ' | 'OFFLINE'
export type AssistantDraft = Pick<ReportSuggestion, 'title' | 'description' | 'categoryId'> & {
  priority?: 'NORMAL' | 'HIGH'
}
export interface AssistantRequest {
  sessionId?: string
  description: string
  images: string[]
  categoryId?: string
  requestReport?: boolean
}
export interface AssistantResult {
  sessionId: string
  status: AssistantStatus
  question?: string
  causes: string[]
  steps: FaqDetail['steps']
  draft: AssistantDraft
  source: AssistantSource
  notice: string
  traceId: string
}

export const assistantApi = {
  async turn(request: AssistantRequest, signal?: AbortSignal) {
    const envelope = (await http.post<ApiResponse<AssistantResult>>('/assistant/turn', request, { signal })).data
    return { ...envelope.data, traceId: envelope.data.traceId || envelope.traceId || '' }
  },
  async cancel(sessionId: string) {
    await http.delete('/assistant/' + encodeURIComponent(sessionId), { timeout: 3500 })
  },
}

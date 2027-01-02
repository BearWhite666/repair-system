import http from '@/api/http'
import type { ApiResponse } from '@/types/auth'
import type { FaqDetail } from '@/api/knowledge'
import type { ReportSuggestion } from '@/api/knowledge'

export type AssistantStatus =
  | 'ASK_USER'
  | 'SELF_SERVICE'
  | 'FAQ_GUIDANCE'
  | 'NEEDS_DISPATCH'
  | 'EMERGENCY'
  | 'USER_REQUESTED_REPORT'
  | 'BUDGET_EXHAUSTED'
export type AssistantSource = 'RULE' | 'AI' | 'FAQ' | 'OFFLINE' | 'SAFETY'
export type AssistantDraft = Pick<
  ReportSuggestion,
  'title' | 'description' | 'categoryId' | 'buildingCode' | 'room'
> & {
  priority?: 'NORMAL' | 'HIGH'
  createdByAgent?: boolean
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
  reply?: string
  followupCount?: number
  canAsk?: boolean
  causes: string[]
  steps: FaqDetail['steps']
  faqGuidance?: { faqId: string; version: number; question: string; answer: string } | null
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

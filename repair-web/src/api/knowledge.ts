import http from '@/api/http'
import type { ApiResponse } from '@/types/auth'

export type KnowledgeKind = 'faqs' | 'actions'
export type KnowledgeStatus = 'DRAFT' | 'PUBLISHED' | 'DISABLED'
export type FeedbackEvent = 'VIEW' | 'UNRESOLVED' | 'MISS'
export const actionTemplates = {
  OBSERVE_LOCATION: '确认发生位置',
  OBSERVE_VISIBLE_STATUS: '观察外部可见状态',
  READ_VISIBLE_LABEL: '记录可见标识',
} as const
export type ActionTemplate = keyof typeof actionTemplates
export type ActionRisk = 'LOW' | 'PROFESSIONAL'

export interface Page<T> {
  items: T[]
  page: number
  size: number
  total: number
}
export interface FaqItem {
  id: string
  version: number
  question: string
  categoryId: string
}
export interface FaqSearch extends Page<FaqItem> {
  matchSource: string
  degraded: boolean
  fallbackReason: string | null
  recommendations: FaqItem[]
  recommendationScope: string | null
  feedbackContext: string | null
}
export interface ReportSuggestion {
  categoryId?: string
  buildingCode?: string
  room?: string
  title?: string
  description?: string
}
export interface FaqDetail extends FaqItem {
  answer?: string | null
  source: string
  selfHelpAllowed: boolean
  steps: { actionId: string; version: number; title: string; instruction: string }[]
  notice: string | null
  reportSuggestion: ReportSuggestion
  feedbackContext: string
}
export function faqRiskNotice(notice?: string | null) {
  return notice === '暂无解决说明，可直接报修。' ? '' : (notice ?? '')
}
export interface SearchRequest {
  categoryId?: string
  q?: string
  page?: number
  size?: number
  contextKey: string
}

export const faqApi = {
  async search(request: SearchRequest, signal?: AbortSignal) {
    return (await http.post<ApiResponse<FaqSearch>>('/faqs/search', request, { signal })).data
  },
  async detail(id: string, contextKey: string, signal?: AbortSignal) {
    return (await http.get<ApiResponse<FaqDetail>>('/faqs/' + id, { params: { contextKey }, signal })).data.data
  },
  async feedback(eventType: FeedbackEvent, eventKey: string, feedbackContext: string) {
    await http.post<ApiResponse<{ recorded: boolean }>>(
      '/faqs/feedback',
      { eventType, eventKey, feedbackContext },
      { timeout: 3500 },
    )
  },
}

export interface ActionRef {
  actionId: string
  version: number
}
export type FaqStep = { kind: 'INLINE'; template: ActionTemplate } | ({ kind: 'LEGACY' } & ActionRef)

export interface DraftInput {
  answer?: string | null
  title: string
  primaryCategoryId: string
  categoryIds?: string[]
  sortOrder: number
  keywords: string[]
  actions?: ActionRef[]
  steps?: FaqStep[]
  sourceReference: string
  verificationNote: string
  actionTemplate?: ActionTemplate
  actionRisk?: ActionRisk
  tools?: string[]
  userDoable?: boolean
  approved: boolean
}
export interface KbItem {
  id: string
  kind: 'FAQ' | 'ACTION'
  status: KnowledgeStatus
  revision: number
  activeVersion: number | null
  draftVersion: number | null
  title: string
  primaryCategoryId: string
  sortOrder: number
  updatedAt: string
}
export interface KbVersion extends DraftInput {
  actions: ActionRef[]
  version: number
  createdAt: string
  publishedAt: string | null
}
export interface KbDetail {
  entry: KbItem
  published: KbVersion | null
  draft: KbVersion | null
}
export interface KbStats {
  from: string
  to: string
  groups: { eventType: FeedbackEvent; categoryId: string | null; topicCode: string | null; count: number }[]
}
export interface KbIndexItem {
  jobId: string
  entryId: string
  targetRevision: number
  operation: string
  status: string
  attempts: number
  errorCode: string | null
  updatedAt: string
}
export interface KbImportResult {
  total: number
  saved: number
  issues: { row: number; field: string; message: string }[]
}

const root = '/admin/kb/'
export const knowledgeApi = {
  async page(
    kind: KnowledgeKind,
    params: { page?: number; size?: number; status?: string; q?: string; categoryId?: string },
    signal?: AbortSignal,
  ) {
    return (await http.get<ApiResponse<Page<KbItem>>>(root + kind, { params, signal })).data.data
  },
  async detail(kind: KnowledgeKind, id: string, signal?: AbortSignal) {
    return (await http.get<ApiResponse<KbDetail>>(root + kind + '/' + id, { signal })).data.data
  },
  async save(kind: KnowledgeKind, input: DraftInput, entry?: KbItem) {
    return entry
      ? (
          await http.put<ApiResponse<KbDetail>>(root + kind + '/' + entry.id + '/draft', {
            ...input,
            expectedRevision: entry.revision,
          })
        ).data.data
      : (await http.post<ApiResponse<KbDetail>>(root + kind, input)).data.data
  },
  async move(kind: KnowledgeKind, entry: KbItem, operation: 'publish' | 'disable' | 'restore', sourceVersion?: number) {
    return (
      await http.post<ApiResponse<KbDetail>>(root + kind + '/' + entry.id + '/' + operation, {
        expectedRevision: entry.revision,
        ...(operation === 'restore' ? { sourceVersion } : {}),
      })
    ).data.data
  },
  async versions(kind: KnowledgeKind, id: string, signal?: AbortSignal) {
    return (await http.get<ApiResponse<KbVersion[]>>(root + kind + '/' + id + '/versions', { signal })).data.data
  },
  async remove(kind: KnowledgeKind, entry: KbItem) {
    await http.delete(root + kind + '/' + entry.id, { params: { version: entry.revision } })
  },
  async stats(params: { from?: string; to?: string }, signal?: AbortSignal) {
    return (await http.get<ApiResponse<KbStats>>(root + 'stats', { params, signal })).data.data
  },
  async index(page: number, size: number, signal?: AbortSignal) {
    return (await http.get<ApiResponse<Page<KbIndexItem>>>(root + 'index', { params: { page, size }, signal })).data
      .data
  },
  async rebuild(entryId: string) {
    return (await http.post<ApiResponse<KbIndexItem>>(root + 'index/rebuild', { entryId })).data.data
  },
  async importFile(kind: KnowledgeKind, file: File) {
    const data = new FormData()
    data.append('kind', kind)
    data.append('file', file)
    return (await http.post<ApiResponse<KbImportResult>>(root + 'imports', data)).data.data
  },
  async exportFile(kind: KnowledgeKind | 'stats', from?: string, to?: string) {
    return (await http.get<Blob>(root + 'exports', { params: { kind, from, to }, responseType: 'blob' })).data
  },
}

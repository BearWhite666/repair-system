import type { ReportSuggestion } from '@/api/knowledge'
import type { Fields, Options } from '@/api/report'
import type { AssistantDraft } from '@/api/assistant'

type Handoff = {
  userId: number
  expires: number
  suggestion: ReportSuggestion
  feedback?: Promise<boolean>
  session: string
  source?: 'assistant'
  priority?: 'HIGH' | 'NORMAL'
  conversation?: string
  descriptionTruncated?: boolean
  createdByAgent?: boolean
  photos?: File[]
}
type DraftFields = Pick<Fields, 'categoryId' | 'buildingCode' | 'room' | 'title' | 'description'>
type TextField = keyof DraftFields

let pending: (Handoff & { id: string }) | undefined
let expiry: ReturnType<typeof setTimeout> | undefined
const maxAgeMs = 5 * 60 * 1000
const reportDescriptionLimit = 1000
const fieldKeys: TextField[] = ['categoryId', 'buildingCode', 'room', 'title', 'description']
export const isKnowledgeId = (value: unknown): value is string =>
  typeof value === 'string' && /^[1-9][0-9]{0,18}$/.test(value)

export function revokeFaqReportDraft() {
  pending = undefined
  if (expiry !== undefined) clearTimeout(expiry)
  expiry = undefined
}

/** 仅在本页运行期间保存，路由不携带任何报修正文、身份或位置。 */
export function createFaqReportDraft(
  userId: number,
  session: string,
  suggestion: ReportSuggestion,
  feedback?: Promise<boolean>,
  now = Date.now(),
) {
  const id = crypto.randomUUID()
  revokeFaqReportDraft()
  const fields: ReportSuggestion = {}
  for (const key of fieldKeys) if (typeof suggestion[key] === 'string') fields[key] = suggestion[key]
  pending = { id, userId, session, expires: now + maxAgeMs, suggestion: fields, feedback }
  expiry = setTimeout(revokeFaqReportDraft, maxAgeMs)
  return id
}

/** 保留智能体实作草稿的正文；未生成时只将原话作为明确的备用内容。 */
export function prepareAssistantDescription(
  suggested: string | undefined,
  observations: string[],
  createdByAgent: boolean,
) {
  const text = createdByAgent ? (suggested ?? '') : observations.join('\n')
  const chars = Array.from(text)
  if (chars.length <= reportDescriptionLimit) return { description: text, truncated: false }

  // 智能体的正文和报修人原话不混写。超长备用原话优先保留最近消息。
  return {
    description: createdByAgent
      ? chars.slice(0, reportDescriptionLimit - 1).join('') + '…'
      : '…' + chars.slice(-(reportDescriptionLimit - 1)).join(''),
    truncated: true,
  }
}

/** 诊断结束后只交接浏览器内存里的可编辑草稿与原始照片，不上传。 */
export function createAssistantReportDraft(
  userId: number,
  session: string,
  suggestion: AssistantDraft,
  photos: File[],
  now = Date.now(),
  conversation?: string,
  descriptionTruncated = false,
) {
  const id = createFaqReportDraft(userId, session, suggestion, undefined, now)
  if (pending) {
    pending.conversation = conversation
    pending.descriptionTruncated = descriptionTruncated
    pending.createdByAgent = suggestion.createdByAgent === true
    pending.source = 'assistant'
    pending.priority =
      suggestion.priority === 'HIGH' || suggestion.priority === 'NORMAL' ? suggestion.priority : undefined
    pending.photos = photos.slice(0, 3)
  }
  return id
}

/** 账号和同一会话都要匹配；消费或失效后旧链接不会重复覆盖已填写内容。 */
export function consumeFaqReportDraft(id: string, userId: number, session: string, now = Date.now()) {
  const draft = pending
  if (draft && (draft.userId !== userId || draft.session !== session || draft.expires <= now)) revokeFaqReportDraft()
  if (!pending || pending.id !== id) return undefined
  const { suggestion, feedback, source, priority, photos, conversation, descriptionTruncated, createdByAgent } = pending
  revokeFaqReportDraft()
  return { suggestion, feedback, source, priority, photos, conversation, descriptionTruncated, createdByAgent }
}

/** 已有内容不会自动覆盖；仍有效的地点只在本次候选楼栋得到验证后才允许预填。 */
export function planFaqReportDraft(
  suggestion: ReportSuggestion,
  existing: DraftFields,
  options: Pick<Options, 'categories' | 'buildings'> | undefined,
) {
  const fields: Partial<DraftFields> = {}
  const conflicts: Partial<DraftFields> = {}
  const skipped: TextField[] = []
  const offeredBuilding = suggestion.buildingCode
  for (const key of fieldKeys) {
    const value = suggestion[key]?.trim()
    if (!value) continue
    if (
      (key === 'categoryId' && !options?.categories.some(({ id }) => id === value)) ||
      (key === 'buildingCode' && !options?.buildings.some(({ code }) => code === value)) ||
      (key === 'room' && (!offeredBuilding || !options?.buildings.some(({ code }) => code === offeredBuilding)))
    ) {
      skipped.push(key)
      continue
    }
    const bounded =
      key === 'title'
        ? Array.from(value).slice(0, 100).join('')
        : key === 'description'
          ? Array.from(value).slice(0, reportDescriptionLimit).join('')
          : value
    if (existing[key].trim() && existing[key] !== bounded) conflicts[key] = bounded
    else if (key === 'room' && existing.buildingCode.trim() && existing.buildingCode !== offeredBuilding)
      conflicts.room = bounded
    else if (!existing[key].trim()) fields[key] = bounded
  }
  if (fields.buildingCode && existing.room.trim() && existing.room !== suggestion.room?.trim()) {
    conflicts.buildingCode = fields.buildingCode
    delete fields.buildingCode
  }
  if (conflicts.buildingCode && existing.room.trim() && !suggestion.room?.trim()) {
    delete conflicts.buildingCode
    skipped.push('buildingCode')
  }
  return { fields, conflicts, skipped }
}

/** 点击采用后，仅替换仍未被使用者修改的快照字段。 */
export function acceptFaqReportConflicts(fields: DraftFields, snapshot: DraftFields, proposed: Partial<DraftFields>) {
  const result: Partial<DraftFields> = {}
  for (const key of fieldKeys) {
    const value = proposed[key]
    if (value && fields[key] === snapshot[key]) result[key] = value
  }
  if (result.room && proposed.buildingCode && !result.buildingCode && fields.buildingCode !== proposed.buildingCode)
    delete result.room
  if (result.buildingCode && fields.room !== snapshot.room) delete result.buildingCode
  if (result.buildingCode && proposed.room && !result.room) delete result.buildingCode
  return result
}

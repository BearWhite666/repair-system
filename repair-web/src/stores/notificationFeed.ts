import type { Notice } from '@/api/dispatch'
import type { FeedNotice, NoticeChange, NoticeTarget } from '@/api/notification'

/** 展示层统一模型；旧接口行没有服务端版本或显式目标。 */
export type NotificationRow = Omit<Notice, 'type'> & {
  type: string
  readAt?: string | null
  eventKey?: string
  createdSeq?: string
  title?: string | null
  decisionReason?: string
  targetKind?: NoticeTarget
}

interface Mark {
  revision: string
  at: string
}
export interface FeedOverlay {
  reads: Map<string, Mark>
  through: (Mark & { seq: string })[]
  hidden: Map<string, string>
}

/** 避免 BIGINT 转为 JS number 后丢失精度。 */
export function compareNoticeSequence(left = '0', right = '0') {
  const a = left.replace(/^0+(?=\d)/, '')
  const b = right.replace(/^0+(?=\d)/, '')
  return a.length - b.length || (a > b ? 1 : a < b ? -1 : 0)
}

export function newFeedOverlay(): FeedOverlay {
  return { reads: new Map(), through: [], hidden: new Map() }
}

export function displayNotice(row: FeedNotice): NotificationRow {
  return {
    ...row,
    ticketId: row.ticketId ?? '',
    ticketNo: row.ticketNo ?? '',
    caseId: row.caseId ?? undefined,
    read: row.readAt != null,
  }
}

/** 补读较老分页时，不能将后续已读恢复成未读，也不能覆盖更新后的补报。 */
export function mergeNoticePage(current: NotificationRow[], incoming: FeedNotice[], overlay: FeedOverlay) {
  const rows = new Map(current.map((row) => [row.id, row]))
  for (const row of incoming) {
    const hidden = overlay.hidden.get(row.id)
    if (hidden && compareNoticeSequence(row.createdSeq, hidden) <= 0) continue
    const known = rows.get(row.id)
    if (known && compareNoticeSequence(known.createdSeq, row.createdSeq) > 0) continue
    const read = overlay.reads.get(row.id)
    const through = overlay.through.find(
      (mark) =>
        compareNoticeSequence(row.createdSeq, mark.seq) <= 0 &&
        compareNoticeSequence(row.createdSeq, mark.revision) <= 0,
    )
    const readAt =
      row.readAt ??
      (read && compareNoticeSequence(row.createdSeq, read.revision) <= 0 ? read.at : null) ??
      through?.at ??
      (known?.createdSeq === row.createdSeq && known.read ? (known.readAt ?? '') : null)
    rows.set(row.id, displayNotice({ ...row, readAt }))
  }
  return [...rows.values()].sort((a, b) => compareNoticeSequence(b.createdSeq, a.createdSeq))
}

/** 按变化版本应用幂等增量；同一个险情通知可在正式补报时重新未读。 */
export function applyNoticeChange(current: NotificationRow[], change: NoticeChange, overlay: FeedOverlay) {
  const at = change.notice?.readAt ?? new Date().toISOString()
  if (change.kind === 'HIDDEN' && change.noticeId && change.hiddenCreatedSeq && /^\d+$/.test(change.hiddenCreatedSeq)) {
    const previous = overlay.hidden.get(change.noticeId)
    if (!previous || compareNoticeSequence(previous, change.hiddenCreatedSeq) < 0)
      overlay.hidden.set(change.noticeId, change.hiddenCreatedSeq)
    return current.filter(
      (row) => row.id !== change.noticeId || compareNoticeSequence(row.createdSeq, change.hiddenCreatedSeq!) > 0,
    )
  }
  if (change.kind === 'CREATED' && change.notice) return mergeNoticePage(current, [change.notice], overlay)
  if (change.kind === 'READ' && change.noticeId) {
    const prev = overlay.reads.get(change.noticeId)
    if (!prev || compareNoticeSequence(change.revision, prev.revision) > 0)
      overlay.reads.set(change.noticeId, { revision: change.revision, at })
    return current.map((row) =>
      row.id === change.noticeId && compareNoticeSequence(row.createdSeq, change.revision) <= 0
        ? { ...row, read: true, readAt: at }
        : row,
    )
  }
  if (change.kind === 'READ_THROUGH' && change.readThroughSeq != null) {
    const seq = change.readThroughSeq
    overlay.through = [
      ...overlay.through.filter((mark) => compareNoticeSequence(mark.seq, seq) > 0),
      { seq, revision: change.revision, at },
    ]
    return current.map((row) =>
      compareNoticeSequence(row.createdSeq, seq) <= 0 ? { ...row, read: true, readAt: row.readAt ?? at } : row,
    )
  }
  return current
}

export function mergeLegacyNotices(general: Notice[], hazards: Notice[]) {
  const rows = new Map<string, NotificationRow>()
  for (const row of [...general, ...hazards]) {
    const id = String(row.id)
    const known = rows.get(id)
    rows.set(id, {
      ...row,
      id,
      ticketId: row.ticketId == null ? '' : String(row.ticketId),
      caseId: row.caseId == null ? undefined : String(row.caseId),
      read: !!known?.read || row.read,
    })
  }
  return [...rows.values()].sort((a, b) => compareNoticeSequence(b.id, a.id))
}

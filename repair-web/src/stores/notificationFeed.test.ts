import { describe, expect, it } from 'vitest'
import type { FeedNotice } from '@/api/notification'
import { noticeDestination } from '@/components/notificationTargets'
import {
  applyNoticeChange,
  compareNoticeSequence,
  displayNotice,
  mergeLegacyNotices,
  mergeNoticePage,
  newFeedOverlay,
} from './notificationFeed'

const first: FeedNotice = {
  id: '9007199254740993',
  ticketId: '90',
  caseId: '91',
  eventKey: 'emergency:91:primary',
  type: 'EMERGENCY_PRIMARY',
  createdAt: '2026-12-27T09:00:00Z',
  readAt: null,
  targetKind: 'EMERGENCY_CASE',
  createdSeq: '2',
}

describe('通知增量与准确授权目标', () => {
  it('版本及通知 ID 不按 JS 浮点值比较', () => {
    expect(compareNoticeSequence('9007199254740993', '9007199254740992')).toBeGreaterThan(0)
    expect(compareNoticeSequence('11', '9')).toBeGreaterThan(0)
  })

  it('单条已读覆盖旧分页，但同一险情合法补报可重新未读且不重复', () => {
    const overlay = newFeedOverlay()
    const marked = applyNoticeChange(
      [displayNotice(first)],
      { revision: '3', kind: 'READ', noticeId: first.id, readThroughSeq: null, notice: null },
      overlay,
    )
    expect(mergeNoticePage(marked, [first], overlay)[0].read).toBe(true)
    const later = { ...first, createdSeq: '4', type: 'EMERGENCY_SUPPLEMENT' }
    const reopened = applyNoticeChange(
      marked,
      { revision: '4', kind: 'CREATED', noticeId: first.id, readThroughSeq: null, notice: later },
      overlay,
    )
    expect(mergeNoticePage(reopened, [first, later], overlay)).toMatchObject([{ read: false, createdSeq: '4' }])
  })

  it('按点击快照水位批量读，只影响较早通知并覆盖未加载的旧分页', () => {
    const overlay = newFeedOverlay()
    const later = { ...first, id: '9007199254740994', createdSeq: '5' }
    const rows = applyNoticeChange(
      [displayNotice(later)],
      { revision: '6', kind: 'READ_THROUGH', noticeId: null, readThroughSeq: '2', notice: null },
      overlay,
    )
    expect(mergeNoticePage(rows, [first], overlay).map((item) => item.read)).toEqual([false, true])
  })

  it('旧端通用与险情同 ID 只显示一条，已读不能被旧投影复活', () => {
    const legacy = {
      id: '71',
      ticketId: '90',
      ticketNo: 'RP-90',
      caseId: '91',
      type: 'EMERGENCY_PRIMARY' as const,
      read: false,
      createdAt: first.createdAt,
    }
    expect(mergeLegacyNotices([{ ...legacy, read: true }], [legacy])).toMatchObject([{ id: '71', read: true }])
  })

  it('真正按收件角色解析任务和险情，拒绝不支持类型或恶意 ID', () => {
    expect(noticeDestination(displayNotice(first), 'worker')?.to).toEqual({
      name: 'duty-emergencies',
      query: { event: '91' },
    })
    expect(noticeDestination(displayNotice(first), 'reporter')).toBeNull()
    expect(noticeDestination(displayNotice({ ...first, targetKind: 'WORKER_TASK' }), 'admin')).toBeNull()
    expect(
      noticeDestination(displayNotice({ ...first, ticketId: '../other', targetKind: 'USER_ORDER' }), 'reporter'),
    ).toBeNull()
    expect(
      noticeDestination(
        { ...displayNotice(first), caseId: undefined, targetKind: undefined, type: 'CHAT_MESSAGE' },
        'reporter',
      ),
    ).toBeNull()
  })
})

describe('已读通知隐藏的代次覆盖', () => {
  const hide = (revision: string, seq = first.createdSeq) => ({
    kind: 'HIDDEN' as const,
    revision,
    noticeId: first.id,
    hiddenCreatedSeq: seq,
    notice: null,
    readThroughSeq: null,
  })

  it('单条隐藏幂等并压住迟到分页，其他通知仍然可见', () => {
    const overlay = newFeedOverlay()
    const read = { ...first, readAt: first.createdAt }
    const other = { ...read, id: '9007199254740994', createdSeq: '3' }
    const rows = applyNoticeChange([displayNotice(read), displayNotice(other)], hide('4'), overlay)
    expect(applyNoticeChange(rows, hide('4'), overlay)).toMatchObject([{ id: other.id }])
    expect(mergeNoticePage(rows, [read, other], overlay)).toMatchObject([{ id: other.id }])
  })

  it('同一个通知合法补报以更大的代次复活，旧HIDDEN及旧分页不能再次删除', () => {
    const overlay = newFeedOverlay()
    const prior = { ...first, readAt: first.createdAt }
    const removed = applyNoticeChange([displayNotice(prior)], hide('5'), overlay)
    const supplement = { ...first, createdSeq: '6' }
    const alive = applyNoticeChange(
      removed,
      {
        kind: 'CREATED',
        revision: '6',
        noticeId: first.id,
        notice: supplement,
        readThroughSeq: null,
      },
      overlay,
    )
    const stale = applyNoticeChange(alive, hide('5'), overlay)
    expect(mergeNoticePage(stale, [prior, supplement], overlay)).toMatchObject([
      { id: first.id, read: false, createdSeq: '6' },
    ])
  })

  it('历史隐藏通知的空创建或已读投影不得复活已隐藏代次', () => {
    const overlay = newFeedOverlay()
    const hidden = applyNoticeChange([displayNotice(first)], hide('4'), overlay)
    const created = applyNoticeChange(
      hidden,
      {
        kind: 'CREATED',
        revision: '2',
        noticeId: first.id,
        notice: null,
        readThroughSeq: null,
      },
      overlay,
    )
    const read = applyNoticeChange(
      created,
      {
        kind: 'READ',
        revision: '3',
        noticeId: first.id,
        notice: null,
        readThroughSeq: null,
      },
      overlay,
    )
    expect(mergeNoticePage(read, [first], overlay)).toEqual([])
  })
})

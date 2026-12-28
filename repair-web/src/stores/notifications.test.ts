import { createPinia, disposePinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { notifications, readNotice } from '@/api/dispatch'
import { TOKEN_KEY } from '@/api/http'
import {
  fetchNoticeChanges,
  fetchNoticeFeed,
  readNoticeSnapshot,
  type FeedNotice,
  type NoticeFeed,
} from '@/api/notification'
import { useAuthStore } from './auth'
import { useNotificationStore } from './notifications'

vi.mock('@/api/dispatch', () => ({ notifications: vi.fn(), readNotice: vi.fn() }))
vi.mock('@/api/notification', () => ({
  clearReadNotices: vi.fn(),
  dismissNotice: vi.fn(),
  fetchNoticeChanges: vi.fn(),
  fetchNoticeFeed: vi.fn(),
  issueNoticeSocketTicket: vi.fn(),
  readNoticeSnapshot: vi.fn(),
}))
vi.mock('./chat', () => ({ useChatStore: () => ({ capability: vi.fn(), signal: vi.fn() }) }))

const item = (id: string, createdSeq = id): FeedNotice => ({
  id,
  createdSeq,
  type: 'DISPATCH_ASSIGNED',
  createdAt: '2026-12-28T00:00:00Z',
  eventKey: 'fixture-' + id,
  readAt: null,
  ticketId: '71',
  caseId: null,
  targetKind: 'WORKER_TASK',
})
const feed = (overrides: Partial<NoticeFeed> = {}): NoticeFeed => ({
  items: [item('4')],
  unread: 2,
  cursor: '4',
  snapshotToken: 'snapshot-4',
  nextPageToken: 'page-4',
  readGenerationEnabled: true,
  ...overrides,
})
let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  vi.resetAllMocks()
  vi.stubGlobal('WebSocket', undefined)
  pinia = createPinia()
  setActivePinia(pinia)
  vi.mocked(fetchNoticeFeed).mockResolvedValue(feed())
  vi.mocked(fetchNoticeChanges).mockImplementation(async (cursor) => ({
    items: [],
    unread: 1,
    nextCursor: cursor,
    hasMore: false,
    resetRequired: false,
  }))
})

afterEach(() => {
  disposePinia(pinia)
  vi.unstubAllGlobals()
  localStorage.clear()
})

function start() {
  const store = useNotificationStore()
  const auth = useAuthStore()
  auth.token = 'fixture'
  auth.user = {
    id: 1,
    username: 'fixture',
    displayName: '夹具用户',
    roles: ['WORKER'],
    permissions: [],
    mustChangePassword: false,
  }
  localStorage.setItem(TOKEN_KEY, auth.token)
  return store
}

describe('通知存储层浏览器断言下沉', () => {
  it('只在明确不支持时回落旧端，服务器故障可重试', async () => {
    vi.mocked(fetchNoticeFeed).mockRejectedValueOnce({ status: 500 }).mockRejectedValueOnce({ status: 404 })
    vi.mocked(notifications).mockResolvedValue({ items: [], unread: 1 })
    const store = start()
    await vi.waitFor(() => expect(store.error).toContain('请重试'))
    expect(store.mode).toBe('pending')
    expect(store.error).toContain('请重试')
    expect(notifications).not.toHaveBeenCalled()
    await store.refresh()
    expect(store.mode).toBe('legacy')
    expect(store.unread).toBe(1)
    expect(store.canMarkAll).toBe(false)
    expect(store.captureNoticeRead('4')).toBeUndefined()
  })

  it('跨标签切换立即清空本人状态并丢弃旧分页', async () => {
    const store = start()
    await store.refresh()
    let complete!: (result: NoticeFeed) => void
    vi.mocked(fetchNoticeFeed).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          complete = resolve
        }),
    )
    const pending = store.loadMore()
    await vi.waitFor(() => expect(fetchNoticeFeed).toHaveBeenCalledWith('page-4'))
    localStorage.setItem(TOKEN_KEY, 'other')
    window.dispatchEvent(new StorageEvent('storage', { key: TOKEN_KEY, newValue: 'other' }))
    expect(store.rows).toEqual([])
    expect(store.unread).toBe(0)
    expect(store.nextPage).toBeNull()
    complete(feed({ items: [item('2')] }))
    await pending
    expect(store.rows).toEqual([])
  })

  it('全部已读冻结点击快照，旧分页已读而随后到达的通知保留未读', async () => {
    const store = start()
    await store.refresh()
    vi.mocked(readNoticeSnapshot).mockResolvedValue({ affected: 2, unread: 1, cursor: '6' })
    vi.mocked(fetchNoticeChanges).mockResolvedValue({
      items: [{ kind: 'CREATED', revision: '6', noticeId: '6', readThroughSeq: null, notice: item('6') }],
      nextCursor: '6',
      unread: 1,
      hasMore: false,
      resetRequired: false,
      snapshotToken: 'snapshot-6',
    })
    vi.mocked(fetchNoticeFeed).mockResolvedValueOnce(feed({ items: [item('2')], nextPageToken: null }))
    expect(await store.markAll()).toBe(true)
    expect(readNoticeSnapshot).toHaveBeenCalledExactlyOnceWith('snapshot-4')
    await store.loadMore()
    expect(store.rows.map(({ id, read }) => [id, read])).toEqual([
      ['6', false],
      ['4', true],
      ['2', true],
    ])
    expect(store.unread).toBe(1)
  })

  it('只有当前精确目标读取成功才消费一次原代标读', async () => {
    const store = start()
    await store.refresh()
    vi.mocked(readNotice).mockResolvedValue(undefined)
    store.openedTarget('worker-tasks', '71', store.captureNoticeRead('4'))
    const stale = store.openNoticeTarget
    store.openedTarget('worker-tasks', '71', store.captureNoticeRead('4'))
    const current = store.openNoticeTarget
    await store.authorizedTargetRead(stale, '71')
    await store.authorizedTargetRead(current, '72')
    expect(readNotice).not.toHaveBeenCalled()
    await store.authorizedTargetRead(current, '71')
    await store.authorizedTargetRead(current, '71')
    expect(readNotice).toHaveBeenCalledExactlyOnceWith('4', '4')
    expect(store.rows[0]?.read).toBe(true)
  })

  it('代次冲突刷新当前代且不重发已读', async () => {
    const store = start()
    await store.refresh()
    vi.mocked(readNotice).mockRejectedValue({ status: 409 })
    vi.mocked(fetchNoticeChanges).mockResolvedValue({
      items: [{ kind: 'CREATED', revision: '6', noticeId: '4', readThroughSeq: null, notice: item('4', '6') }],
      nextCursor: '6',
      unread: 1,
      hasMore: false,
      resetRequired: false,
      snapshotToken: 'snapshot-6',
    })
    const old = store.captureNoticeRead('4')
    expect(await store.mark('4', old)).toBe(false)
    await vi.waitFor(() => expect(store.rows[0]?.createdSeq).toBe('6'))
    expect(await store.mark('4', old)).toBe(false)
    expect(readNotice).toHaveBeenCalledExactlyOnceWith('4', '4')
    expect(store.rows[0]?.read).toBe(false)
  })
})

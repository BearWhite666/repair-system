import { computed, onScopeDispose, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { defineStore } from 'pinia'
import { notifications, readNotice, type Notice } from '@/api/dispatch'
import { TOKEN_KEY, type ApiError } from '@/api/http'
import {
  clearReadNotices,
  dismissNotice,
  fetchNoticeChanges,
  fetchNoticeFeed,
  issueNoticeSocketTicket,
  readNoticeSnapshot,
  type NoticeFeed,
} from '@/api/notification'
import { emergencyNotifications } from '@/api/productionEmergencies'
import { useAuthStore } from '@/stores/auth'
import { useChatStore } from '@/stores/chat'
import {
  applyNoticeChange,
  compareNoticeSequence as compare,
  displayNotice,
  mergeLegacyNotices,
  mergeNoticePage,
  newFeedOverlay,
  type NotificationRow,
} from './notificationFeed'

type Mode = 'pending' | 'feed' | 'legacy'
/** 不跨账号传递批量确认范围，令牌不持久化。 */
export interface ReadClearScope {
  token: string
  epoch: number
  count: number
}
export type NoticeLocation =
  | 'user-orders'
  | 'user-history'
  | 'worker-tasks'
  | 'worker-history'
  | 'admin-dispatch'
  | 'admin-tickets'
  | 'admin-emergencies'
  | 'duty-emergencies'
/** 点击通知时冻结本人账号及代次，不以导航后更新的通知替代。 */
export interface NoticeReadCandidate {
  id: string
  createdSeq: string
  epoch: number
}
export interface NoticeOpenTarget {
  name: NoticeLocation
  id: string
  key: number
  read?: NoticeReadCandidate
  chat?: boolean
}

/** 每个登录会话仅拥有一份本人通知及一条实时连接。 */
export const useNotificationStore = defineStore('notifications', () => {
  const auth = useAuthStore()
  const chat = useChatStore()
  const rows = ref<NotificationRow[]>([])
  const unread = ref(0)
  const cursor = ref('')
  const nextPage = ref<string | null>(null)
  const snapshot = ref('')
  const mode = ref<Mode>('pending')
  const loading = ref(false)
  const paging = ref(false)
  const marking = ref('')
  const markingAll = ref(false)
  const dismissalEnabled = ref(false)
  const readGenerationEnabled = ref(false)
  const chatSupported = ref(false)
  const readCount = ref(0)
  const deleting = ref('')
  const clearing = ref(false)
  const error = ref('')
  const live = ref(false)
  const openNoticeTarget = ref<NoticeOpenTarget>()
  let targetKey = 0
  const assigned = computed(() =>
    rows.value.filter((row) => !row.read && row.type === 'DISPATCH_ASSIGNED').map((row) => row.ticketId),
  )
  let snapshotCursor = ''
  let epoch = 0
  let queue = Promise.resolve()
  let poll = 0
  let reconnect = 0
  let authDeadline = 0
  let socket: WebSocket | undefined
  let opening = false
  let retries = 0
  let refreshRun: Promise<void> | undefined
  let refreshAgain = false
  let pendingSnapshot = false
  let overlay = newFeedOverlay()
  let legacyHazards = false
  let legacyRows: Notice[] = []
  let hazardRows: Notice[] = []
  let horizon = '0'

  function ownsSession(run: number) {
    return (
      run === epoch &&
      !!auth.user &&
      !!auth.token &&
      !auth.mustChangePassword &&
      localStorage.getItem(TOKEN_KEY) === auth.token
    )
  }

  /** 读写请求串行应用；登出/切号后的异步结果全部作废。 */
  function serial(task: (run: number) => Promise<void>) {
    const run = epoch
    const result = queue.then(async () => {
      if (ownsSession(run)) await task(run)
    })
    queue = result.catch(() => undefined)
    return result
  }

  function stopSocket() {
    window.clearTimeout(reconnect)
    window.clearTimeout(authDeadline)
    reconnect = 0
    const previous = socket
    socket = undefined
    previous?.close()
    opening = false
    live.value = false
  }

  function clear() {
    ++epoch
    chat.capability(false)
    chatSupported.value = false
    window.clearInterval(poll)
    stopSocket()
    queue = Promise.resolve()
    refreshRun = undefined
    refreshAgain = false
    pendingSnapshot = false
    retries = 0
    mode.value = 'pending'
    rows.value = []
    unread.value = 0
    cursor.value = ''
    snapshot.value = ''
    snapshotCursor = ''
    openNoticeTarget.value = undefined
    nextPage.value = null
    error.value = ''
    loading.value = false
    paging.value = false
    marking.value = ''
    markingAll.value = false
    dismissalEnabled.value = false
    readGenerationEnabled.value = false
    readCount.value = 0
    deleting.value = ''
    clearing.value = false
    overlay = newFeedOverlay()
    legacyRows = []
    hazardRows = []
    horizon = '0'
  }

  function reconnectLater(run: number) {
    if (!ownsSession(run) || mode.value !== 'feed' || reconnect) return
    const delay = Math.min(30000, 500 * 2 ** Math.min(retries++, 6)) + Math.floor(Math.random() * 400)
    reconnect = window.setTimeout(() => {
      reconnect = 0
      void connect(run)
    }, delay)
  }

  async function connect(run: number) {
    if (
      !ownsSession(run) ||
      mode.value !== 'feed' ||
      socket ||
      opening ||
      reconnect ||
      typeof WebSocket === 'undefined'
    )
      return
    opening = true
    try {
      const { ticket } = await issueNoticeSocketTicket()
      if (!ownsSession(run) || mode.value !== 'feed') return
      const url = new URL('/ws', window.location.href)
      url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
      const ws = new WebSocket(url)
      socket = ws
      authDeadline = window.setTimeout(() => ws.close(), 7000)
      ws.addEventListener('open', () => {
        if (ownsSession(run) && socket === ws) ws.send(JSON.stringify({ type: 'auth', ticket }))
        else ws.close()
      })
      ws.addEventListener('message', ({ data }) => {
        if (!ownsSession(run) || socket !== ws || typeof data !== 'string') return
        try {
          const frame = JSON.parse(data) as { type?: string; revision?: string }
          if (frame.type === 'auth.ok') {
            window.clearTimeout(authDeadline)
            if (live.value) return
            live.value = true
            retries = 0
            // 握手期间有新通知也必须补齐。
            void refresh()
          } else if (live.value && frame.type === 'chat.changed') {
            chat.signal()
          } else if (live.value && frame.type === 'notification.changed' && typeof frame.revision === 'string') {
            if (/^\d+$/.test(frame.revision) && compare(frame.revision, horizon) > 0) {
              horizon = frame.revision
              if (!document.hidden) void refresh()
            }
          } else if (frame.type === 'error' && !live.value) ws.close()
        } catch {
          // 无效帧不能改变已读、游标或个人身份。
        }
      })
      ws.addEventListener('close', () => {
        if (socket !== ws) return
        window.clearTimeout(authDeadline)
        socket = undefined
        live.value = false
        reconnectLater(run)
        if (ownsSession(run) && !document.hidden) void refresh()
      })
      ws.addEventListener('error', () => ws.close())
    } catch {
      reconnectLater(run)
    } finally {
      if (ownsSession(run)) opening = false
    }
  }

  function unsupported(e: unknown) {
    const status = (e as ApiError).status
    return status === 404 || status === 405 || status === 501
  }

  function validSnapshot(feed: NoticeFeed) {
    if (!feed || !Array.isArray(feed.items) || !/^\d+$/.test(feed.cursor) || !feed.snapshotToken)
      throw new Error('通知快照格式不完整')
    return feed
  }

  function updateReadCount(value: number | undefined) {
    if (dismissalEnabled.value && typeof value === 'number' && Number.isSafeInteger(value) && value >= 0)
      readCount.value = value
    else {
      dismissalEnabled.value = false
      readCount.value = 0
    }
  }

  function installSnapshot(feed: NoticeFeed) {
    // V11及旧服务不返回明确能力位，永不展示或调用删除协议。
    dismissalEnabled.value = feed.dismissalEnabled === true
    readGenerationEnabled.value = feed.readGenerationEnabled === true
    chatSupported.value = feed.chatEnabled === true
    chat.capability(chatSupported.value)
    updateReadCount(feed.readCount)
    overlay = newFeedOverlay()
    rows.value = feed.items.map(displayNotice)
    unread.value = feed.unread
    cursor.value = feed.cursor
    snapshotCursor = feed.cursor
    snapshot.value = feed.snapshotToken
    nextPage.value = feed.nextPageToken
  }

  async function syncLegacy(run: number) {
    const includeHazards = legacyHazards && !!auth.user?.roles.includes('ADMIN')
    const [general, hazards] = await Promise.allSettled([
      notifications(),
      includeHazards ? emergencyNotifications() : Promise.resolve({ items: [], unread: 0 }),
    ])
    if (!ownsSession(run)) return
    if (general.status === 'fulfilled') {
      legacyRows = general.value.items
      // 通用接口总数已包含正式险情；导入记录不产生未读。
      unread.value = general.value.unread
    }
    if (hazards.status === 'fulfilled') hazardRows = hazards.value.items
    rows.value = mergeLegacyNotices(legacyRows, hazardRows)
    error.value = general.status === 'rejected' || hazards.status === 'rejected' ? '部分通知暂时无法读取，请重试' : ''
  }

  async function syncFeed(run: number) {
    let next = cursor.value
    while (ownsSession(run)) {
      const diff = await fetchNoticeChanges(next, dismissalEnabled.value)
      if (!ownsSession(run)) return
      if (diff.resetRequired) {
        const feed = validSnapshot(await fetchNoticeFeed())
        if (ownsSession(run)) installSnapshot(feed)
        return
      }
      if (!Array.isArray(diff.items) || !/^\d+$/.test(diff.nextCursor) || compare(diff.nextCursor, next) < 0)
        throw new Error('通知续传游标无效')
      if (diff.hasMore && compare(diff.nextCursor, next) <= 0) throw new Error('通知续传游标未前进')
      let applied = next
      for (const change of diff.items) {
        if (compare(change.revision, applied) <= 0) continue
        rows.value = applyNoticeChange(rows.value, change, overlay)
        applied = change.revision
      }
      if (compare(diff.nextCursor, applied) !== 0) throw new Error('通知续传缺少变化记录')
      next = diff.nextCursor
      cursor.value = next
      unread.value = diff.unread
      updateReadCount(diff.readCount)
      if (diff.snapshotToken) {
        snapshotCursor = next
        snapshot.value = diff.snapshotToken
      }
      if (!diff.hasMore) break
    }
    if (!ownsSession(run)) return
    if (compare(cursor.value, horizon) >= 0) horizon = '0'
    // 兼容未随补偿返回新令牌的服务；切换时不能把未展示内容提前标为已读。
    if (!snapshot.value || compare(snapshotCursor, cursor.value) < 0) {
      const latest = validSnapshot(await fetchNoticeFeed())
      if (!ownsSession(run)) return
      if (latest.cursor === cursor.value) {
        snapshotCursor = latest.cursor
        snapshot.value = latest.snapshotToken
        dismissalEnabled.value = latest.dismissalEnabled === true
        readGenerationEnabled.value = latest.readGenerationEnabled === true
        chatSupported.value = latest.chatEnabled === true
        chat.capability(chatSupported.value)
        updateReadCount(latest.readCount)
      } else {
        refreshAgain = true
      }
    }
  }

  function refresh(reproject = false) {
    if (reproject) pendingSnapshot = true
    if (refreshRun) {
      refreshAgain = true
      return refreshRun
    }
    const started = epoch
    const job = serial(async (run) => {
      const reproject = pendingSnapshot
      pendingSnapshot = false
      loading.value = !rows.value.length
      try {
        if (mode.value === 'pending') {
          try {
            const feed = validSnapshot(await fetchNoticeFeed())
            if (!ownsSession(run)) return
            installSnapshot(feed)
            mode.value = 'feed'
            error.value = ''
          } catch (e) {
            if (!ownsSession(run)) return
            // V10 没有 feed；只有明确不支持时才走旧协议，网络或权限失败不能冒充兼容。
            if (!unsupported(e)) throw e
            mode.value = 'legacy'
          }
        } else if (mode.value === 'feed') {
          if (reproject) {
            const feed = validSnapshot(await fetchNoticeFeed())
            if (ownsSession(run)) installSnapshot(feed)
          } else await syncFeed(run)
          if (ownsSession(run)) error.value = ''
        }
        if (ownsSession(run) && mode.value === 'legacy') await syncLegacy(run)
        if (ownsSession(run) && mode.value === 'feed') {
          void connect(run)
          chat.signal()
        }
      } catch {
        if (ownsSession(run)) error.value = '通知暂时无法读取，请重试'
      } finally {
        if (ownsSession(run)) loading.value = false
      }
    })
    refreshRun = job
    void job.finally(() => {
      if (refreshRun !== job || epoch !== started) return
      refreshRun = undefined
      if (refreshAgain) {
        refreshAgain = false
        void refresh()
      }
    })
    return job
  }

  async function loadMore() {
    if (paging.value || !nextPage.value || mode.value !== 'feed') return
    paging.value = true
    try {
      await serial(async (run) => {
        const token = nextPage.value
        if (!token) return
        try {
          const feed = validSnapshot(await fetchNoticeFeed(token))
          if (!ownsSession(run)) return
          rows.value = mergeNoticePage(rows.value, feed.items, overlay)
          nextPage.value = feed.nextPageToken
          error.value = ''
        } catch (e) {
          if (!ownsSession(run)) return
          const status = (e as ApiError).status
          if (status === 400 || status === 409 || status === 410) {
            try {
              const feed = validSnapshot(await fetchNoticeFeed())
              if (!ownsSession(run)) return
              installSnapshot(feed)
              error.value = '通知列表已更新，请重新加载更多'
            } catch {
              if (ownsSession(run)) error.value = '暂时无法加载更多通知，请重试'
            }
            return
          }
          error.value = '暂时无法加载更多通知，请重试'
        } finally {
          if (ownsSession(run)) paging.value = false
        }
      })
    } finally {
      if (!ownsSession(epoch)) paging.value = false
    }
  }

  const mutating = computed(() => !!marking.value || markingAll.value || !!deleting.value || clearing.value)
  const canClearRead = computed(
    () =>
      mode.value === 'feed' &&
      dismissalEnabled.value &&
      readCount.value > 0 &&
      !!snapshot.value &&
      snapshotCursor === cursor.value &&
      !mutating.value,
  )
  const canMarkAll = computed(
    () => mode.value === 'feed' && unread.value > 0 && !!snapshot.value && snapshotCursor === cursor.value,
  )

  async function mark(id: string, candidate?: NoticeReadCandidate) {
    const matching = (row: NotificationRow) =>
      row.id === id && !row.read && (!candidate || row.createdSeq === candidate.createdSeq)
    if (candidate && (!readGenerationEnabled.value || candidate.epoch !== epoch || candidate.id !== id)) return false
    if (mutating.value || !rows.value.some(matching)) return false
    marking.value = id
    let done = false
    await serial(async (run) => {
      try {
        if (candidate && (!readGenerationEnabled.value || candidate.epoch !== run)) return
        if (!rows.value.some(matching)) return
        await readNotice(id, candidate?.createdSeq)
        if (!ownsSession(run)) return
        const mark = <T extends Notice | NotificationRow>(entries: T[]) =>
          entries.map((entry) => (String(entry.id) === id ? { ...entry, read: true } : entry))
        rows.value = mark(rows.value)
        legacyRows = mark(legacyRows)
        hazardRows = mark(hazardRows)
        unread.value = Math.max(0, unread.value - 1)
        if (dismissalEnabled.value) snapshot.value = ''
        error.value = ''
        done = true
      } catch (e) {
        if (ownsSession(run)) {
          error.value = '未能标记已读，请重试'
          if (candidate && (e as ApiError).status === 409) void refresh()
        }
      } finally {
        if (ownsSession(run)) marking.value = ''
      }
    })
    if (done) void refresh()
    return done
  }

  async function markAll() {
    if (!canMarkAll.value || mutating.value) return false
    // 绑定按钮点击瞬间的令牌，而不是等待网络期间才获取的更新快照。
    const token = snapshot.value
    const through = snapshotCursor
    markingAll.value = true
    let done = false
    await serial(async (run) => {
      try {
        const result = await readNoticeSnapshot(token)
        if (!ownsSession(run)) return
        rows.value = applyNoticeChange(
          rows.value,
          { kind: 'READ_THROUGH', revision: result.cursor, noticeId: null, readThroughSeq: through, notice: null },
          overlay,
        )
        unread.value = result.unread
        if (dismissalEnabled.value) snapshot.value = ''
        error.value = ''
        done = true
      } catch {
        if (ownsSession(run)) {
          snapshot.value = ''
          error.value = '未能全部标记，请刷新通知后重试'
        }
      } finally {
        if (ownsSession(run)) markingAll.value = false
      }
    })
    if (done) void refresh()
    return done
  }

  /** 只允许隐藏此刻可见且已读的同一代通知，成功后用服务器增量补齐。 */
  async function dismiss(id: string) {
    const target = rows.value.find((row) => row.id === id && row.read && row.createdSeq)
    if (!dismissalEnabled.value || mode.value !== 'feed' || mutating.value || !target?.createdSeq) return false
    const seq = target.createdSeq
    deleting.value = id
    let done = false
    await serial(async (run) => {
      try {
        if (!dismissalEnabled.value || !rows.value.some((row) => row.id === id && row.read && row.createdSeq === seq))
          return
        const result = await dismissNotice(id, seq)
        if (!ownsSession(run)) return
        rows.value = applyNoticeChange(
          rows.value,
          {
            kind: 'HIDDEN',
            revision: result.cursor,
            noticeId: id,
            hiddenCreatedSeq: seq,
            readThroughSeq: null,
            notice: null,
          },
          overlay,
        )
        unread.value = result.unread
        updateReadCount(result.readCount)
        snapshot.value = ''
        error.value = ''
        done = true
      } catch {
        if (ownsSession(run)) error.value = '未能删除已读通知，请重试'
      } finally {
        if (ownsSession(run)) deleting.value = ''
      }
    })
    if (done) void refresh()
    return done
  }

  /** 打开确认时冻结令牌；之后的新通知、跨端新已读及切号均不会扩大删除范围。 */
  function captureReadClear(): ReadClearScope | undefined {
    if (!canClearRead.value) return
    return { token: snapshot.value, epoch, count: readCount.value }
  }

  async function clearRead(scope: ReadClearScope) {
    if (!dismissalEnabled.value || mode.value !== 'feed' || mutating.value || scope.epoch !== epoch || !scope.token)
      return false
    clearing.value = true
    let done = false
    await serial(async (run) => {
      try {
        if (!dismissalEnabled.value || scope.epoch !== run) return
        const result = await clearReadNotices(scope.token)
        if (!ownsSession(run)) return
        // 服务器范围含未加载分页，不能凭前端当前行或最新读态进行猜测删除。
        done = true
        try {
          await syncFeed(run)
          if (ownsSession(run)) error.value = ''
        } catch {
          if (ownsSession(run)) {
            unread.value = result.unread
            updateReadCount(result.readCount)
            snapshot.value = ''
            error.value = '已提交清除，通知列表暂未更新，请重试'
          }
        }
      } catch {
        if (ownsSession(run)) error.value = '未能清除已读通知，请重试'
      } finally {
        if (ownsSession(run)) clearing.value = false
      }
    })
    if (done) void refresh()
    return done
  }

  function setLegacyHazards(enabled: boolean) {
    if (legacyHazards === enabled) return
    legacyHazards = enabled
    if (mode.value === 'legacy') void refresh()
  }

  /** 只有服务端明确支持原子代次校验，点击查看才预约自动标读。 */
  function captureNoticeRead(id?: string): NoticeReadCandidate | undefined {
    if (!id || !readGenerationEnabled.value || mode.value !== 'feed' || !ownsSession(epoch)) return
    const notice = rows.value.find((row) => row.id === id && !row.read && /^\d+$/.test(row.createdSeq ?? ''))
    if (notice?.createdSeq) return { id, createdSeq: notice.createdSeq, epoch }
  }

  /** 路由相同时 Vue Router 不触发页面查询，通知导航仍要求立即重新授权读取。 */
  function openedTarget(name: NoticeLocation, id: string, read?: NoticeReadCandidate, chat = false) {
    openNoticeTarget.value = { name, id, key: ++targetKey, read, chat }
  }

  /** 只有对应页面取得真实、已授权的精确对象后，才消费一次导航标读意愿。 */
  async function authorizedTargetRead(target: NoticeOpenTarget | undefined, id: string) {
    if (!target?.read || target.id !== id || target.key !== openNoticeTarget.value?.key) return
    const candidate = target.read
    target.read = undefined
    if (!ownsSession(candidate.epoch) || !readGenerationEnabled.value) return
    // 等待已经开始的读/删操作；切换会话或代次以后不再标记。
    await queue
    if (!ownsSession(candidate.epoch) || target.key !== openNoticeTarget.value?.key) return
    const remains = () =>
      rows.value.some((row) => row.id === candidate.id && !row.read && row.createdSeq === candidate.createdSeq)
    if (!remains()) return
    if (!(await mark(candidate.id, candidate)) && ownsSession(candidate.epoch) && remains()) {
      ElMessage.warning('已打开关联内容，未能标记已读，请在通知中重试')
    }
  }

  function resume() {
    if (!document.hidden && ownsSession(epoch)) void refresh()
  }

  function storageChanged(event: StorageEvent) {
    if (event.key === TOKEN_KEY && event.newValue !== auth.token) clear()
  }

  watch(
    [() => auth.token, () => auth.user?.id, () => auth.mustChangePassword],
    () => {
      clear()
      const run = epoch
      // auth.setSession 在同一调用栈完成用户、凭据与本地存储切换。
      queueMicrotask(() => {
        if (!ownsSession(run)) return
        void refresh()
        poll = window.setInterval(resume, 10000)
      })
    },
    { immediate: true, flush: 'sync' },
  )
  document.addEventListener('visibilitychange', resume)
  window.addEventListener('storage', storageChanged)
  window.addEventListener('online', resume)
  onScopeDispose(() => {
    clear()
    document.removeEventListener('visibilitychange', resume)
    window.removeEventListener('storage', storageChanged)
    window.removeEventListener('online', resume)
  })
  return {
    rows,
    unread,
    assigned,
    mode,
    loading,
    paging,
    marking,
    markingAll,
    dismissalEnabled,
    chatSupported,
    readCount,
    deleting,
    clearing,
    mutating,
    error,
    live,
    nextPage,
    canMarkAll,
    canClearRead,
    refresh,
    loadMore,
    mark,
    markAll,
    dismiss,
    captureReadClear,
    clearRead,
    setLegacyHazards,
    openNoticeTarget,
    openedTarget,
    captureNoticeRead,
    authorizedTargetRead,
  }
})

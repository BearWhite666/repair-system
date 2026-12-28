import { expect, test, type Page, type WebSocketRoute } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import type { ChatMessage } from '../src/api/chat'
import type { FeedNotice, NoticeChange, NoticeTarget } from '../src/api/notification'

type Role = 'REPORTER' | 'WORKER' | 'ADMIN'
const routes = {
  REPORTER: '/user/orders',
  WORKER: '/worker/tasks',
  ADMIN: '/admin/dispatch',
}
const titles = {
  REPORTER: '宿舍水龙头漏水',
  WORKER: '教学楼走廊漏水',
  ADMIN: '实验楼照明闪烁',
}
const kinds: Record<Role, [string, NoticeTarget]> = {
  REPORTER: ['REPAIR_COMPLETED', 'USER_ORDER'],
  WORKER: ['DISPATCH_ASSIGNED', 'WORKER_TASK'],
  ADMIN: ['DISPATCH_PENDING', 'ADMIN_DISPATCH'],
}
const task = {
  id: '77',
  ticketNo: 'RP-NOTICE-77',
  title: '来自通知的第77号工单',
  building: '教学楼 A 栋',
  room: '301',
  categoryId: '11',
  categoryName: '水电',
  category: '水电',
  reason: 'WAITING',
  status: 'ASSIGNED',
  priority: 'NORMAL',
  version: 1,
  createdAt: '2026-12-27T09:20:00Z',
  description: '隔离浏览器入口测试，不访问真实工单',
}
const unrelated = { ...task, id: '19', title: '列表第一项不应被选中' }
const helpNotice = '一个无法打开的目标'
const fixtureCase = '123456789012345678901234567890'
const snapshotAt = '2026-12-27T09:30:00Z'

async function fakeNotificationService(
  page: Page,
  role: Role,
  theme = 'light',
  legacy = false,
  dismissal = false,
  generation = false,
) {
  let authRoles: Role[] = [role]
  let dutyAllowed = role === 'WORKER'
  let capabilityFailure = false
  let dutyOn = true
  let workerRows:
    (typeof task & { emergencyPhase?: string; emergencyCaseId?: string; emergencyCaseVersion?: number })[] | undefined
  let workerPageSize = 10
  let failWorkerList = false
  let exactStatus: string | undefined
  let failCompletion = false
  let formalIncident = false
  let evidenceOn = false,
    failUploadOnce = false,
    failInvalidPhoto = false
  const uploads: { id: string; version: string | null; fileId: string }[] = []
  const completionHistory: {
    action: string
    toStatus: string
    createdAt: string
    actorName: string
    remark: string
    repairEvidence?: { note: string | null; photographs: { id: string; name: string; mime: string }[] }
  }[] = []
  const completeRequests: { id: string; body: unknown }[] = []
  const dutyRequests: boolean[] = []
  const [type, targetKind] = kinds[role]
  const own = {
    id: '601',
    eventKey: 'fixture:1',
    type,
    targetKind,
    ticketId: '77',
    ticketNo: 'RP-NOTICE-77',
    caseId: null,
    title: titles[role],
    readAt: null,
    createdAt: snapshotAt,
    createdSeq: '2',
  } satisfies FeedNotice
  const longCase = {
    ...own,
    id: '602',
    eventKey: 'fixture:2',
    type: role === 'REPORTER' ? 'TICKET_AUTO_CONFIRMED' : 'EMERGENCY_SUPPLEMENT',
    targetKind: role === 'REPORTER' ? 'USER_ORDER' : 'EMERGENCY_CASE',
    caseId: role === 'REPORTER' ? null : fixtureCase,
    ticketId: '78',
    title: helpNotice,
    createdAt: '2026-12-27T09:20:00Z',
    createdSeq: '1',
  } satisfies FeedNotice
  let entries: FeedNotice[] = [own, longCase]
  let chatOn = false,
    chatDeny = false,
    chatFailSend = false,
    chatFailedRead = false
  let chatThrough = '0'
  let chatCalls = 0
  const chatReads: string[] = []
  const chatSends: { clientMessageId: string; text?: string; imageId?: string }[] = []
  const conversation: ChatMessage[] = []
  const chatImages = { id: '93', name: '现场图.png', mime: 'image/png' }
  const chatCount = () => conversation.filter((x) => x.senderId !== '80' && Number(x.id) > Number(chatThrough)).length
  const incoming = () => {
    conversation.push({
      id: String(100 + conversation.length),
      senderId: '81',
      senderName: '测试对方',
      senderRole: role === 'WORKER' ? 'REPORTER' : 'WORKER',
      text: '请查看实际报修现场情况 ' + conversation.length,
      image: chatImages,
      createdAt: snapshotAt,
    })
    socket?.send(JSON.stringify({ type: 'chat.changed' }))
  }
  const projectChatDetail = (row: typeof task) =>
    chatOn
      ? {
          ...row,
          reporterName: '测试报修人',
          assigneeName: '测试维修工',
          photographs: [chatImages],
          chatAvailable: row.id === '77',
          ...(evidenceOn ? { repairEvidenceEnabled: true } : {}),
        }
      : row

  let rev = 2
  let changes: NoticeChange[] = []
  let socket: WebSocketRoute | undefined
  let sockets = 0
  let importCalls = 0
  let allCalls = 0
  let markCalls = 0
  const markRequests: { id: string; createdSeq: string | null }[] = []
  let failRead = false
  let reopenDuringRead = false
  let heldTarget: Promise<void> | undefined
  let releaseTarget: (() => void) | undefined
  let direct: string[] = []
  let feedFails = false
  let firstIsTarget = false
  let finished = false
  let denyTarget = false
  let denyIncident = false
  let raceNew = false
  let recentSnapshot = ''
  let deletionCalls = 0
  let clearCalls = 0
  let failDismissal = false
  const snapshotReads = new Map<string, Set<string>>()
  const previousPages = new Map<string, FeedNotice[]>()
  const hidden = new Map<string, string>()
  const readCount = () => entries.filter((item) => item.readAt !== null).length
  const key = (item: FeedNotice) => item.id + ':' + item.createdSeq
  const hide = (item: FeedNotice) => {
    entries = entries.filter((row) => key(row) !== key(item))
    hidden.set(item.id, item.createdSeq)
    changes.push({
      kind: 'HIDDEN',
      revision: String(++rev),
      noticeId: item.id,
      hiddenCreatedSeq: item.createdSeq,
      readThroughSeq: null,
      notice: null,
    })
    socket?.send(JSON.stringify({ type: 'notification.changed', revision: String(rev) }))
  }
  const result = (affected: number) => ({ affected, unread: count(), readCount: readCount(), cursor: String(rev) })
  const count = () => entries.filter((item) => item.readAt === null).length
  const noticeDelta = (kind: NoticeChange['kind'], notice: FeedNotice | null, through: string | null = null) => {
    changes.push({ kind, notice, noticeId: notice?.id ?? null, revision: String(++rev), readThroughSeq: through })
    socket?.send(JSON.stringify({ type: 'notification.changed', revision: String(rev) }))
  }
  const addNotice = () => {
    const next = {
      ...own,
      id: '603',
      eventKey: 'fixture:new',
      title: '点击之后到达的通知',
      createdSeq: String(rev + 1),
      createdAt: '2026-12-27T09:50:00Z',
    }
    entries = [next, ...entries.filter((item) => item.id !== next.id)]
    noticeDelta('CREATED', next)
  }
  await page.addInitScript((colour) => {
    localStorage.setItem('bx_token', 'local-notice-browser-fixture')
    localStorage.setItem('bx_theme', colour)
  }, theme)
  await page.routeWebSocket(
    (url) => url.pathname === '/ws',
    (ws) => {
      sockets++
      socket = ws
      ws.onMessage((raw) => {
        expect(JSON.parse(String(raw))).toEqual({ type: 'auth', ticket: 'isolated-one-use-test-ticket' })
        ws.send(JSON.stringify({ type: 'auth.ok' }))
      })
    },
  )
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const request = route.request()
      const url = new URL(request.url())
      const path = url.pathname
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
      if (path === '/api/chat/unread') {
        chatCalls++
        expect(chatOn).toBe(true)
        return ok({ enabled: true, items: chatCount() ? [{ ticketId: '77', unread: chatCount() }] : [] })
      }
      if (path === '/api/tickets/77/chat/messages') {
        chatCalls++
        if (chatDeny) return route.fulfill({ status: 403, json: { code: 40301, message: '无权查看该会话' } })
        if (request.method() === 'POST') {
          const body = request.postDataJSON()
          chatSends.push(body)
          if (chatFailSend) {
            chatFailSend = false
            return route.fulfill({ status: 503, json: { code: 50301, message: '发送暂不可用' } })
          }
          const row: ChatMessage = {
            id: String(100 + conversation.length),
            senderId: '80',
            senderName: '测试本人',
            senderRole: role === 'WORKER' ? 'WORKER' : 'REPORTER',
            text: body.text ?? null,
            image: body.imageId ? chatImages : null,
            createdAt: snapshotAt,
          }
          conversation.push(row)
          socket?.send(JSON.stringify({ type: 'chat.changed' }))
          return ok(row)
        }
        const after = url.searchParams.get('after'),
          before = url.searchParams.get('before')
        const limit = Number(url.searchParams.get('limit') ?? 30)
        const eligible = conversation.filter(
          (x) => (!after || Number(x.id) > Number(after)) && (!before || Number(x.id) < Number(before)),
        )
        const initial = after === null && before === null
        const recent = (initial && chatCount() === 0) || before !== null
        const items = recent
          ? eligible.slice(-limit)
          : (initial ? eligible.filter((x) => Number(x.id) > Number(chatThrough)) : eligible).slice(0, limit)
        const first = items[0],
          last = items.at(-1)
        return ok({
          items,
          readThrough: chatThrough,
          latestId: conversation.at(-1)?.id ?? '0',
          unread: chatCount(),
          hasOlder: !!first && conversation.some((x) => Number(x.id) < Number(first.id)),
          hasNewer: !!last && conversation.some((x) => Number(x.id) > Number(last.id)),
          readToken: items.length ? 'signed-' + items.at(-1)!.id : undefined,
          canSend: true,
        })
      }
      if (path === '/api/tickets/77/chat/read') {
        const body = request.postDataJSON()
        chatReads.push(body.throughId)
        expect(body.readToken).toBe('signed-' + body.throughId)
        if (chatFailedRead) return route.fulfill({ status: 503, json: { code: 50301, message: '暂无法标读' } })
        chatThrough = String(Math.max(Number(chatThrough), Number(body.throughId)))
        socket?.send(JSON.stringify({ type: 'chat.changed' }))
        return ok({ readThrough: chatThrough, unread: chatCount() })
      }
      if (path === '/api/tickets/77/chat/uploads') return ok({ id: '93', url: '/api/files/93' })
      if (path === '/api/files/93' || /^\/api\/files\/20\d$/.test(path))
        return route.fulfill({
          contentType: 'image/png',
          body: Buffer.from(
            'iVBORw0KGgoAAAANSUhEUgAAAKAAAABkCAIAAACO1KzYAAAB7UlEQVR4nO3csU7CUBhAYTCMXbv2mVx0c9K7a2LiaBhJTHCvTm66+EBMDCwy+gAmTgzQFHpLb889Z4TSNvnytyWXMF1tthPjdjH0CVi/CQxPYHgCwxMYnsDwBIYnMDyB4QkMT2B4AsMTGJ7A8ASGN2uz0dvnd/9nYqd0d33ZvIETDE9geALDExiewPAEhicwPIHhCQxPYHgCwxMYnsDwBIYnMLxW68Htu7+5irvDPHv9+Iq1KycYnsDwBIYnMLzID1npF56e975eL+YTYhkBhwO0u+/ymLMADo20bGb+PTi01u3ykWSDA4dTqTDGZODQDYlhTAY2MnCU+QvjH2IscOI9vLyf50BZfE3KAfJQAhMUGxIYApkdcL2Yd39EKspqjKhZAKfT8vF2wKOTgetuQ1yU1VgUswDeey0tyur3Zx1RN1lIDvCxN8XieOOirEYHOT7giE83xf84tmEmLRQmAXyeZ9Tlzjj6iw4IZD4zOtZLdEOYG2TuwEISgFWEAAtJXg9Wd6hc8IcnMDyB4QkMT2B4AsMTGJ7A8ASGN0v2/38sSk4wPIHhCQxPYHgCwxMYnsDwBIYnMDyB4QkMT2B4AsObrjbboc/BeswJhicwPIHhCQxPYHgCwxMYnsDwBIYnMDyB4QkMT2B4Ak/Y/QGDklpl29ATqwAAAABJRU5ErkJggg==',
            'base64',
          ),
        })
      if (path === '/api/auth/me')
        return ok({
          id: 80,
          username: 'fixture',
          displayName: '测试本人',
          roles: authRoles,
          permissions: [],
          mustChangePassword: false,
        })
      if (path === '/api/notifications/feed') {
        if (legacy || feedFails)
          return route.fulfill({
            status: legacy ? 404 : 503,
            json: { code: legacy ? 40401 : 50301, message: '通知暂不可用' },
          })
        const pageToken = url.searchParams.get('pageToken')
        recentSnapshot = 'snap-' + rev
        snapshotReads.set(recentSnapshot, new Set(entries.filter((row) => row.readAt).map(key)))
        if (!pageToken && dismissal) previousPages.set('page-' + rev, entries.slice(1))
        const items = pageToken
          ? dismissal
            ? (previousPages.get(pageToken) ?? [])
            : entries.slice(1)
          : entries.slice(0, 1)
        return ok({
          items,
          unread: count(),
          cursor: String(rev),
          snapshotToken: recentSnapshot,
          nextPageToken: !pageToken && entries.length > 1 ? (dismissal ? 'page-' + rev : 'next-20') : null,
          ...(dismissal ? { dismissalEnabled: true, readCount: readCount() } : {}),
          ...(generation ? { readGenerationEnabled: true } : {}),
          ...(chatOn ? { chatEnabled: true } : {}),
        })
      }
      if (path === '/api/notifications/changes') {
        expect(url.searchParams.has('supportsHidden')).toEqual(dismissal)
        const previous = Number(url.searchParams.get('after'))
        return ok({
          items: changes.filter((change) => Number(change.revision) > previous),
          unread: count(),
          nextCursor: String(rev),
          hasMore: false,
          resetRequired: false,
          ...(dismissal ? { readCount: readCount() } : {}),
        })
      }
      if (/^\/api\/notifications\/\d+$/.test(path) && request.method() === 'DELETE') {
        deletionCalls++
        expect(dismissal).toEqual(true)
        const id = path.split('/')[3]
        const seq = url.searchParams.get('createdSeq')
        const target = entries.find((row) => row.id === id)
        if (failDismissal || (target && (!target.readAt || target.createdSeq !== seq)))
          return route.fulfill({ status: 409, json: { code: 40901, message: '该通知已经变化' } })
        if (!target && hidden.get(id) === seq) return ok(result(0))
        if (!target) return route.fulfill({ status: 404, json: { code: 40401, message: '通知不存在' } })
        hide(target)
        return ok(result(1))
      }
      if (path === '/api/notifications/clear-read') {
        clearCalls++
        expect(dismissal).toEqual(true)
        if (failDismissal) return route.fulfill({ status: 503, json: { code: 50301, message: '通知暂不可用' } })
        const token = request.postDataJSON().snapshotToken as string
        const scope = snapshotReads.get(token)
        expect(scope).toBeDefined()
        const removed = entries.filter((row) => row.readAt && scope!.has(key(row)))
        removed.forEach(hide)
        return ok(result(removed.length))
      }
      if (path === '/api/notifications/read-all') {
        allCalls++
        const token = request.postDataJSON().snapshotToken as string
        expect(token).toBe(recentSnapshot)
        const through = token.replace('snap-', '')
        if (raceNew) addNotice()
        const toRead = entries.filter((item) => !item.readAt && Number(item.createdSeq) <= Number(through))
        entries = entries.map((item) => (toRead.includes(item) ? { ...item, readAt: snapshotAt } : item))
        if (toRead.length) noticeDelta('READ_THROUGH', null, through)
        return ok({ affected: toRead.length, unread: count(), cursor: String(rev) })
      }
      if (path === '/api/notifications/ws-ticket') return ok({ ticket: 'isolated-one-use-test-ticket', expiresIn: 30 })
      if (path === '/api/notifications')
        return ok({ items: entries.map((item) => ({ ...item, read: !!item.readAt })), unread: count() })
      if (/^\/api\/notifications\/\d+\/read$/.test(path)) {
        markCalls++
        const id = path.split('/')[3]
        const seq = url.searchParams.get('createdSeq')
        markRequests.push({ id, createdSeq: seq })
        if (failRead) return route.fulfill({ status: 503, json: { code: 50301, message: '通知暂不可读' } })
        if (reopenDuringRead) {
          reopenDuringRead = false
          const item = entries.find((row) => row.id === id)!
          const next = { ...item, title: '补报在标读事务前到达', createdSeq: String(rev + 1), readAt: null }
          entries = entries.map((row) => (row.id === id ? next : row))
          noticeDelta('CREATED', next)
        }
        const target = entries.find((row) => row.id === id)
        if (seq && target?.createdSeq !== seq)
          return route.fulfill({
            status: 409,
            json: { code: 40901, message: 'NOTICE_GENERATION_CHANGED: 通知代次变化' },
          })
        if (target?.readAt) return ok({ read: true })
        entries = entries.map((item) => (item.id === id ? { ...item, readAt: snapshotAt } : item))
        noticeDelta('READ', entries.find((item) => item.id === id) ?? null)
        return ok({ read: true })
      }
      if (path === '/api/admin/users/imports') {
        importCalls++
        expect(role).toBe('ADMIN')
        return ok({
          items: [{ id: 'import-90', status: 'COMPLETE', success: 2, failed: 0, createdAt: '2026-12-27T09:00:00Z' }],
        })
      }
      if (path === '/api/admin/dispatch/queue') return ok({ items: [unrelated], total: 1, size: 15, page: 1 })
      if (/^\/api\/worker\/tasks\/\d+\/repair\/uploads$/.test(path)) {
        expect(evidenceOn).toBe(true)
        const fileId = String(201 + uploads.length)
        uploads.push({ id: path.split('/')[4], version: url.searchParams.get('version'), fileId })
        if (failUploadOnce) {
          failUploadOnce = false
          return route.fulfill({ status: 503, json: { code: 50301, message: '照片暂时上传失败' } })
        }
        return ok({ id: fileId, url: '/api/files/' + fileId })
      }
      if (/^\/api\/worker\/tasks\/\d+\/complete$/.test(path)) {
        const id = path.split('/')[4]
        completeRequests.push({ id, body: request.postDataJSON() })
        if (failCompletion)
          return route.fulfill({ status: 409, json: { code: 40901, message: '版本冲突，请刷新后重试' } })
        if (failInvalidPhoto) {
          failInvalidPhoto = false
          return route.fulfill({ status: 400, json: { code: 40001, message: 'REPAIR_PHOTO_INVALID: 完工照片已失效' } })
        }
        if (evidenceOn) {
          const b = request.postDataJSON()
          completionHistory.push({
            action: 'REPAIR_COMPLETED',
            toStatus: 'PENDING_CONFIRM',
            createdAt: snapshotAt,
            actorName: '测试维修工',
            remark: '固定安全说明',
            ...(b.repairNote || b.photoIds?.length
              ? {
                  repairEvidence: {
                    note: b.repairNote || null,
                    photographs: (b.photoIds ?? []).map((id: string) => ({
                      id,
                      name: '完工图.png',
                      mime: 'image/png',
                    })),
                  },
                }
              : {}),
          })
        }
        workerRows = workerRows?.map((row) => (row.id === id ? { ...row, status: 'PENDING_CONFIRM' } : row))
        return ok({ status: 'PENDING_CONFIRM', version: 2 })
      }
      if (path === '/api/worker/tasks/19') {
        const row = workerRows?.find((item) => item.id === '19') ?? unrelated
        direct.push(path)
        return ok(projectChatDetail(row))
      }
      if (path === '/api/admin/dispatch/queue/77' || path === '/api/worker/tasks/77' || path === '/api/tickets/77') {
        direct.push(path)
        if (heldTarget) await heldTarget
        if (denyTarget)
          return route.fulfill({ status: 404, json: { code: 40401, message: 'TARGET_UNAVAILABLE: 当前不可查看' } })
        const row =
          path === '/api/worker/tasks/77' && workerRows?.find((item) => item.id === '77')
            ? workerRows.find((item) => item.id === '77')!
            : finished
              ? { ...task, status: 'PENDING_CONFIRM', canConfirm: true }
              : task
        return ok(
          projectChatDetail(path === '/api/worker/tasks/77' && exactStatus ? { ...row, status: exactStatus } : row),
        )
      }
      if (path === '/api/worker/tasks/78' || path === '/api/tickets/78')
        return route.fulfill({ status: 403, json: { code: 40301, message: 'TICKET_DENIED: 无权查看此工单' } })
      if (path.endsWith('/timeline'))
        return ok(
          chatOn
            ? [
                {
                  action: 'DISPATCH',
                  toStatus: 'ASSIGNED',
                  createdAt: snapshotAt,
                  actorName: '测试管理员',
                  remark: '测试派单记录',
                },
                ...completionHistory,
              ]
            : [],
        )
      if (path.endsWith('/dispatch-candidates')) return ok({ items: [], version: 1, reason: 'NO_CANDIDATE' })
      if (path === '/api/worker/tasks' && (workerRows || failWorkerList)) {
        if (failWorkerList) return route.fulfill({ status: 503, json: { code: 50301, message: '任务读取失败' } })
        const pageIndex = Number(url.searchParams.get('page') ?? '1')
        return ok({
          categories: [],
          result: {
            items: workerRows!.slice((pageIndex - 1) * workerPageSize, pageIndex * workerPageSize),
            total: workerRows!.length,
            page: pageIndex,
            size: workerPageSize,
          },
        })
      }
      if (path === '/api/tickets' || path === '/api/worker/tasks')
        return ok({
          categories: [],
          result: {
            items: [firstIsTarget ? (finished ? { ...task, status: 'PENDING_CONFIRM' } : task) : unrelated],
            total: 1,
            page: 1,
            size: 10,
          },
        })
      if (path === '/api/worker/me/duty') {
        if (request.method() === 'PUT') {
          dutyOn = request.postDataJSON().onDuty
          dutyRequests.push(dutyOn)
        }
        return ok({ onDuty: dutyOn, configured: true, version: 2, maxLoad: 5 })
      }
      if (path === '/api/emergencies/capability') {
        if (capabilityFailure)
          return route.fulfill({ status: 503, json: { code: 50301, message: '值班能力暂不可读取' } })
        return ok({
          mode: 'PRODUCTION',
          available: true,
          canManage: authRoles.includes('ADMIN'),
          canDuty: dutyAllowed,
          canReport: authRoles.includes('REPORTER'),
          manualReview: true,
        })
      }
      const incident = {
        id: fixtureCase,
        ticket: '77',
        phase: formalIncident ? 'ALERT' : 'REVIEW',
        confirmed: formalIncident,
        summary: '需核查',
        building: '教学楼 A 栋',
        room: '301',
        createdAt: snapshotAt,
        ticketStatus: 'ASSIGNED',
        dutyState: 'CLAIMED',
        primaryId: '80',
        backup: null,
        owner: '80',
        claimant: '80',
        level: 1,
        deadline: null,
        version: 1,
        notificationFailed: false,
        actions: [],
      }
      if (path === '/api/worker/me/emergencies' || path === '/api/admin/emergencies')
        return ok(formalIncident ? [incident] : [])

      if (path === '/api/admin/emergencies/' + fixtureCase) {
        direct.push(path)
        if (denyIncident)
          return route.fulfill({ status: 403, json: { code: 40301, message: 'CASE_DENIED: 险情不可查看' } })
        return ok({
          incident,
          descriptions: ['合成险情详情'],
          ticket: { ...task },
          history: [],
          receipts: [],
          serverTime: snapshotAt,
        })
      }
      if (path === '/api/admin/emergencies/notifications') return ok({ items: [], unread: 0 })
      if (path === '/api/admin/dispatch/workers') return ok({ items: [], categories: [], buildings: [], total: 0 })
      return route.fulfill({ status: 404, json: { code: 40401, message: '隔离夹具无此接口' } })
    },
  )
  return {
    enableEvidence: () => {
      evidenceOn = true
      chatOn = true
    },
    failUploadOnce: () => {
      failUploadOnce = true
    },
    repairUploads: () => uploads.slice(),
    failInvalidPhoto: () => {
      failInvalidPhoto = true
    },
    bumpVersion: (id: string) => {
      workerRows = workerRows?.map((row) => (row.id === id ? { ...row, version: row.version + 1 } : row))
    },
    seedRounds: () => {
      evidenceOn = true
      chatOn = true
      completionHistory.push(
        {
          action: 'REPAIR_COMPLETED',
          toStatus: 'PENDING_CONFIRM',
          createdAt: '2026-12-26T08:00:00Z',
          actorName: '旧轮维修工',
          remark: '原轮固定安全说明',
          repairEvidence: {
            note: '第一轮实际维修说明',
            photographs: [{ id: '201', name: '第一轮.png', mime: 'image/png' }],
          },
        },
        {
          action: 'REPAIR_COMPLETED',
          toStatus: 'PENDING_CONFIRM',
          createdAt: '2026-12-27T08:00:00Z',
          actorName: '本轮维修工',
          remark: '本轮固定安全说明',
          repairEvidence: {
            note: '第二轮实际维修说明',
            photographs: [{ id: '202', name: '第二轮.png', mime: 'image/png' }],
          },
        },
      )
    },
    enableChat: () => {
      chatOn = true
      incoming()
      entries = [
        { ...own, type: 'CHAT_MESSAGE', targetKind: role === 'WORKER' ? 'WORKER_CHAT' : 'USER_CHAT' },
        longCase,
      ]
    },
    chatCalls: () => chatCalls,
    chatReads: () => chatReads.slice(),
    chatSends: () => chatSends.slice(),
    denyChat: () => {
      chatDeny = true
      socket?.send(JSON.stringify({ type: 'chat.changed' }))
    },
    failChatSend: () => {
      chatFailSend = true
    },
    failChatRead: (value: boolean) => {
      chatFailedRead = value
    },
    incoming,
    socketCount: () => sockets,
    workerData: (pageSize = 10, emergency = true, primaryFirst = false) => {
      workerRows = [
        unrelated,
        {
          ...task,
          ...(emergency ? { emergencyPhase: 'ALERT', emergencyCaseId: fixtureCase, emergencyCaseVersion: 1 } : {}),
        },
      ]
      if (primaryFirst) workerRows.reverse()
      workerPageSize = pageSize
      formalIncident = emergency
    },
    groupedTasks: (includeHistory = false) => {
      workerRows = [
        { ...task, status: 'PENDING_CONFIRM', title: '插座冒烟' },
        { ...task, id: '26', title: '走廊灯闪烁', room: '206' },
        {
          ...unrelated,
          title: '天花板漏水',
          emergencyPhase: 'ALERT',
          emergencyCaseId: fixtureCase,
          emergencyCaseVersion: 1,
        },
        { ...task, id: '27', title: '管道渗水', room: '103', status: 'PROCESSING' },
      ]
      if (includeHistory) {
        workerRows.unshift(
          ...['COMPLETED', 'CANCELLED', 'REJECTED'].map((status, i) => ({ ...task, id: String(30 + i), status })),
        )
      }
      workerPageSize = 10
    },
    roles: (...roles: Role[]) => {
      authRoles = roles
    },
    dutyAllowed: (allowed: boolean) => {
      dutyAllowed = allowed
    },
    capabilityError: () => {
      capabilityFailure = true
    },
    emptyWorker: () => {
      workerRows = []
    },
    failWorker: () => {
      failWorkerList = true
    },
    exactStatus: (value: string) => {
      exactStatus = value
    },
    failComplete: (value: boolean) => {
      failCompletion = value
    },
    completions: () => completeRequests.slice(),
    dutyUpdates: () => dutyRequests.slice(),

    markRequests: () => markRequests.slice(),
    failRead: () => {
      failRead = true
    },
    raceRead: () => {
      reopenDuringRead = true
    },
    holdTarget: () => {
      heldTarget = new Promise<void>((done) => {
        releaseTarget = done
      })
    },
    releaseTarget: () => {
      releaseTarget?.()
      heldTarget = undefined
    },

    calls: () => ({ imports: importCalls, readAll: allCalls, marks: markCalls }),
    direct: () => direct,
    dismissCalls: () => ({ single: deletionCalls, batch: clearCalls }),
    seedRead: (...ids: string[]) => {
      entries = entries.map((row) => (ids.includes(row.id) ? { ...row, readAt: snapshotAt } : row))
    },
    disconnectOrHide: (id: string) => {
      const row = entries.find((item) => item.id === id)
      if (row) hide(row)
    },
    failDismissal: (fail: boolean) => {
      failDismissal = fail
    },
    readElsewhere: (id: string) => {
      entries = entries.map((row) => (row.id === id ? { ...row, readAt: snapshotAt } : row))
      const row = entries.find((item) => item.id === id)
      if (row) noticeDelta('READ', row)
    },
    reopen: (id: string) => {
      const updated = { ...own, id, readAt: null, createdSeq: String(rev + 1), title: '补报重新未读' }
      entries = [updated, ...entries.filter((item) => item.id !== id)]
      noticeDelta('CREATED', updated)
    },

    empty: () => {
      entries = []
    },
    fail: (fail: boolean) => {
      feedFails = fail
    },
    race: () => {
      raceNew = true
    },
    push: addNotice,
    deny: () => {
      denyTarget = true
    },
    denyCase: () => {
      denyIncident = true
    },
    retractProjection: () => {
      entries = entries.map((row) =>
        row.id === own.id
          ? { ...row, title: null, ticketNo: null, ticketId: '', caseId: null, targetKind: 'NONE' }
          : row,
      )
    },
    selectTarget: () => {
      firstIsTarget = true
    },
    completeTarget: () => {
      finished = true
    },
    disconnect: () => {
      const previous = socket
      socket = undefined
      previous?.close()
    },
  }
}

const bell = (page: Page) => page.getByRole('button', { name: /^通知(?:，.*条未读)?$/ })
const modal = (page: Page) => page.getByRole('dialog', { name: '通知' })
async function open(page: Page) {
  await expect(bell(page)).toHaveCount(1)
  await bell(page).click()
  await expect(modal(page)).toBeVisible()
}

async function shot(page: Page, name: string, width: number) {
  const target = process.env.NOTIFICATION_SHOTS
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  const rect = await modal(page).boundingBox()
  expect(rect && rect.x >= 0 && rect.x + rect.width <= width).toBeTruthy()
  const overflow = await modal(page)
    .locator('.notice-list')
    .evaluate((list) => list.scrollWidth - list.clientWidth)
  expect(overflow).toBeLessThanOrEqual(1)
  if (target) {
    await mkdir(target, { recursive: true })
    await page.screenshot({ path: resolve(target, name + '.png'), animations: 'disabled' })
  }
}

for (const role of ['REPORTER', 'WORKER', 'ADMIN'] as const) {
  for (const width of [1440, 768, 390, 320]) {
    for (const theme of ['light', 'dark']) {
      test(role + ' 统一通知 ' + width + ' ' + theme, async ({ page }) => {
        await page.setViewportSize({ width, height: width >= 768 ? 940 : 844 })
        const service = await fakeNotificationService(page, role, theme)
        await page.goto(routes[role])
        await expect(page.locator('html')).toHaveAttribute('data-theme', theme)
        await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
        await open(page)
        await expect(modal(page).getByText(titles[role], { exact: false })).toBeVisible()
        await expect(modal(page).getByRole('button', { name: '全部已读', exact: true })).toBeEnabled()
        await modal(page).getByRole('button', { name: '加载更多通知' }).click()
        await expect(modal(page).locator('[data-notice-id="602"]')).toBeVisible()
        if (role === 'ADMIN') await expect(modal(page).getByRole('link', { name: '查看导入记录' })).toBeVisible()
        else expect(service.calls().imports).toBe(0)
        await shot(page, role.toLowerCase() + '-' + theme + '-' + width, width)
        await page.keyboard.press('Escape')
        await expect(modal(page)).toBeHidden()
        await expect(bell(page)).toBeFocused()
        expect(service.calls().marks + service.calls().readAll).toBe(0)
      })
    }
  }
}

for (const role of ['REPORTER', 'WORKER', 'ADMIN'] as const) {
  test(role + ' 点击通知精确跳到非首页工单，查看成功标记指定代', async ({ page }) => {
    const service = await fakeNotificationService(page, role, 'light', false, false, true)
    await page.goto(routes[role])
    await open(page)
    const action = role === 'WORKER' ? '查看任务' : '查看工单'
    await modal(page).getByRole('link', { name: action, exact: true }).click()
    await expect(
      (role === 'WORKER' ? page.getByRole('region', { name: '工单详情' }) : page).getByText(task.title, {
        exact: true,
      }),
    ).toBeVisible()
    expect(service.direct()).toContain(
      role === 'ADMIN'
        ? '/api/admin/dispatch/queue/77'
        : role === 'WORKER'
          ? '/api/worker/tasks/77'
          : '/api/tickets/77',
    )
    await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
    expect(service.markRequests()).toEqual([{ id: '601', createdSeq: '2' }])
    expect(service.calls().readAll).toBe(0)
    await open(page)
    await expect(modal(page).locator('[data-notice-id="601"]').getByText('已读', { exact: true })).toBeVisible()
    await modal(page).locator('[data-notice-id="601"]').getByRole('link', { name: action, exact: true }).click()
    await expect(
      (role === 'WORKER' ? page.getByRole('region', { name: '工单详情' }) : page).getByText(task.title, {
        exact: true,
      }),
    ).toBeVisible()
    expect(service.markRequests()).toHaveLength(1)
  })
}

test('以点击快照全部已读，未加载旧通知一起读，点击之后到达的保持未读', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER')
  await page.goto('/user/home')
  await open(page)
  const mark = modal(page).getByRole('button', { name: '标记已读', exact: true })
  await mark.click()
  await expect(modal(page).getByText('1 条未读', { exact: true })).toBeVisible()
  service.race()
  await modal(page).getByRole('button', { name: '全部已读', exact: true }).click()
  await expect(modal(page).getByText('点击之后到达的通知', { exact: false })).toBeVisible()
  await expect(modal(page).getByText('1 条未读', { exact: true })).toBeVisible()
  expect(service.calls().marks).toBe(1)
  expect(service.calls().readAll).toBe(1)
})

test('一次连接留在同会话，断线 HTTP 补偿并恢复连接', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER')
  await page.goto('/user/home')
  await expect.poll(service.socketCount).toBe(1)
  await page.getByRole('link', { name: '我的工单', exact: true }).first().click()
  await expect(page).toHaveURL(/\/user\/orders/)
  expect(service.socketCount()).toBe(1)
  service.disconnect()
  service.push()
  await expect.poll(service.socketCount).toBeGreaterThanOrEqual(2)
  await expect(bell(page)).toHaveAccessibleName('通知，3 条未读')
  await open(page)
  await expect(modal(page).getByText('点击之后到达的通知', { exact: false })).toBeVisible()
})

test('报修人目标拒绝后留在准确 ID、不回退到其他工单、不自动标读', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, false, true)
  await page.goto('/user/orders')
  await open(page)
  await modal(page).getByRole('button', { name: '加载更多通知' }).click()
  await modal(page).locator('[data-notice-id="602"]').getByRole('link', { name: '查看工单' }).click()
  await expect(page).toHaveURL(/\/user\/orders\/78/)
  await expect(page.getByText('无权查看此工单', { exact: false })).toBeVisible()
  await expect(page.getByText(task.title, { exact: true })).toHaveCount(0)
  expect(service.markRequests()).toHaveLength(0)
  await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
})

test('旧 /user/messages 正常打开通知，V10 不发 WS 或全部已读', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', true)
  await page.goto('/user/messages')
  await expect(page).toHaveURL(/\/user\/home\?notifications=open/)
  await expect(modal(page)).toBeVisible()
  await expect(modal(page).getByText('2 条未读', { exact: true })).toBeVisible()
  await expect(modal(page).getByRole('button', { name: '全部已读', exact: true })).toHaveCount(0)
  await expect(page.getByText('此服务暂未开放。', { exact: true })).toHaveCount(0)
  expect(service.socketCount()).toBe(0)
  await page.keyboard.press('Escape')
  await expect(page).toHaveURL(/\/user\/home$/)
})

test('非 404 的获取失败不回落旧端，重试后正常', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER')
  service.fail(true)
  await page.goto('/user/home')
  await open(page)
  await expect(modal(page).getByText('通知暂时无法读取，请重试')).toBeVisible()
  await expect(modal(page).locator('[data-notice-id]')).toHaveCount(0)
  service.fail(false)
  await modal(page).getByRole('button', { name: '重试', exact: true }).click()
  await expect(modal(page).getByText('2 条未读', { exact: true })).toBeVisible()
})

for (const width of [1440, 768, 390, 320]) {
  for (const theme of ['light', 'dark']) {
    test('值班页只保留共享通知 ' + width + ' ' + theme, async ({ page }) => {
      await page.setViewportSize({ width, height: width >= 768 ? 940 : 844 })
      const service = await fakeNotificationService(page, 'WORKER', theme)
      await page.goto('/duty/emergencies')
      await expect(page.getByRole('heading', { name: '险情处理', exact: true })).toBeVisible()
      await open(page)
      await expect(modal(page).getByText(titles.WORKER, { exact: false })).toBeVisible()
      await modal(page).getByRole('button', { name: '加载更多通知' }).click()
      await expect(modal(page).locator('[data-notice-id="602"]')).toBeVisible()
      await shot(page, 'duty-' + theme + '-' + width, width)
      expect(service.calls().imports).toBe(0)
    })
  }
}

test('其他标签切换会话后立即清空旧通知并关闭其连接', async ({ page, context }) => {
  const service = await fakeNotificationService(page, 'REPORTER')
  await page.goto('/user/home')
  await open(page)
  await expect(modal(page).getByText(titles.REPORTER, { exact: false })).toBeVisible()
  const second = await context.newPage()
  await second.route('**/fixture-session-event', (route) =>
    route.fulfill({ body: '<title>隔离同源标签</title>', contentType: 'text/html' }),
  )
  await second.goto('/fixture-session-event')
  await second.evaluate(() => localStorage.setItem('bx_token', 'another-isolated-account'))
  await expect(modal(page).locator('[data-notice-id]')).toHaveCount(0)
  await expect(bell(page)).toHaveAccessibleName('通知')
  expect(service.socketCount()).toBe(1)
  await second.close()
})

test('真正无通知才展示共享空态', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER')
  service.empty()
  await page.goto('/user/home')
  await open(page)
  await expect(modal(page).getByText('暂无通知', { exact: true })).toBeVisible()
  await expect(modal(page).getByText('0 条未读', { exact: true })).toBeVisible()
  await expect(modal(page).getByRole('button', { name: '全部已读', exact: true })).toBeDisabled()
})

test('已在同一显式工单详情时点击通知，强制刷新真实状态后标读', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, false, true)
  service.selectTarget()
  await page.goto('/user/orders/77?categoryId=11&page=2')
  await expect(page.getByRole('list', { name: '维修阶段' }).locator('[aria-current="step"]')).toHaveText('已派单')
  service.completeTarget()
  await open(page)
  await modal(page).getByRole('link', { name: '查看工单' }).click()
  await expect(page).toHaveURL(/\/user\/orders\/77\?categoryId=11&page=2$/)
  await expect(page.getByRole('button', { name: '确认完成', exact: true })).toBeVisible()
  await expect(page.locator('a[href^="/user/orders/77"][aria-current="true"]')).toContainText('待确认')
  expect(service.direct().filter((path) => path === '/api/tickets/77').length).toBeGreaterThanOrEqual(2)
  await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
  expect(service.markRequests()).toEqual([{ id: '601', createdSeq: '2' }])
})

for (const role of ['ADMIN', 'WORKER'] as const) {
  test(role + ' 已在同一工单时通知导航立即重查，不保留失权旧详情、不标读', async ({ page }) => {
    const service = await fakeNotificationService(page, role, 'light', false, false, true)
    await page.goto(routes[role] + '?ticket=77')
    await expect(
      (role === 'WORKER' ? page.getByRole('region', { name: '工单详情' }) : page).getByText(task.title, {
        exact: true,
      }),
    ).toBeVisible()
    if (role === 'ADMIN') await page.getByRole('tab', { name: '派单记录' }).click()
    await open(page)
    service.deny()
    await modal(page)
      .getByRole('link', { name: role === 'ADMIN' ? '查看工单' : '查看任务', exact: true })
      .click()
    await expect(page).toHaveURL(/ticket=77$/)
    await expect(page.getByRole('alert').filter({ hasText: /不可查看|无权查看该工单/ })).toBeVisible()
    await expect(
      (role === 'WORKER' ? page.getByRole('region', { name: '工单详情' }) : page).getByText(task.title, {
        exact: true,
      }),
    ).toHaveCount(0)
    expect(service.direct().filter((path) => path.endsWith('/77')).length).toBeGreaterThanOrEqual(2)
    expect(service.markRequests()).toHaveLength(0)
  })
}

for (const role of ['ADMIN', 'WORKER'] as const) {
  test(role + ' 已在同一险情时通知导航立即重新校验资格，失权不标读', async ({ page }) => {
    const service = await fakeNotificationService(page, role, 'light', false, false, true)
    const path = role === 'ADMIN' ? '/admin/emergencies' : '/duty/emergencies'
    await page.goto(path + '?event=' + fixtureCase)
    await expect(
      page.getByRole('region', { name: '险情详情' }).getByText('合成险情详情', { exact: true }),
    ).toBeVisible()
    await open(page)
    await modal(page).getByRole('button', { name: '加载更多通知' }).click()
    service.denyCase()
    await modal(page).getByRole('link', { name: '查看险情', exact: true }).click()
    await expect(page.getByRole('region', { name: '险情详情' }).getByRole('alert')).toContainText('当前无权查看该事件')
    await expect(page.getByText('合成险情详情', { exact: true })).toHaveCount(0)
    expect(service.direct().filter((path) => path.endsWith('/' + fixtureCase)).length).toBeGreaterThanOrEqual(2)
    expect(service.markRequests()).toHaveLength(0)
  })
}

test('手机从过滤工单进入通知再返回保留原选择，丢弃其他页面标记', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await fakeNotificationService(page, 'REPORTER')
  const filters = 'status=PENDING_CONFIRM&categoryId=11&date=2026-12-27&page=2'
  await page.goto('/user/orders?' + filters + '&unrelated=remove')
  await open(page)
  await modal(page).getByRole('link', { name: '查看工单', exact: true }).click()
  await expect(page).toHaveURL(new RegExp('/user/orders/77\\?' + filters + '$'))
  await page.getByRole('link', { name: /返回.*工单/ }).click()
  await expect(page).toHaveURL(new RegExp('/user/orders\\?' + filters + '$'))
})

test('重新打开通知重查投影：失权时移除标题和链接，即使 feed 版本没变', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER')
  await page.goto('/user/home')
  await open(page)
  await expect(modal(page).getByRole('link', { name: '查看工单', exact: true })).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(modal(page)).toBeHidden()
  service.retractProjection()
  await open(page)
  await expect(modal(page).getByText('当前无法查看', { exact: true })).toBeVisible()
  await expect(modal(page).getByText(titles.REPORTER, { exact: false })).toHaveCount(0)
  await expect(modal(page).getByRole('link', { name: '查看工单', exact: true })).toHaveCount(0)
})

const confirmation = (page: Page) => page.getByRole('dialog', { name: '清除已读', exact: true })
const clearReadButton = (page: Page) => modal(page).getByRole('button', { name: '清除全部已读', exact: true })

for (const entry of [
  { role: 'REPORTER', route: routes.REPORTER, key: 'reporter' },
  { role: 'WORKER', route: routes.WORKER, key: 'worker' },
  { role: 'ADMIN', route: routes.ADMIN, key: 'admin' },
  { role: 'WORKER', route: '/duty/emergencies', key: 'duty' },
] as const) {
  for (const width of [1440, 768, 390, 320]) {
    for (const theme of ['light', 'dark']) {
      test('V12 删除入口与确认 ' + entry.key + ' ' + width + ' ' + theme, async ({ page }) => {
        await page.setViewportSize({ width, height: width >= 768 ? 940 : 844 })
        const service = await fakeNotificationService(page, entry.role, theme, false, true, true)
        service.seedRead('601')
        await page.goto(entry.route)
        await open(page)
        await expect(clearReadButton(page)).toBeEnabled()
        await expect(
          modal(page).locator('[data-notice-id="601"]').getByRole('button', { name: '删除已读通知' }),
        ).toBeVisible()
        await modal(page).getByRole('button', { name: '加载更多通知' }).click()
        await expect(
          modal(page).locator('[data-notice-id="602"]').getByRole('button', { name: '删除已读通知' }),
        ).toHaveCount(0)
        if (entry.role === 'ADMIN') {
          const imported = modal(page).locator('[data-import-id="import-90"]')
          await expect(imported).toBeVisible()
          await expect(imported.getByRole('button', { name: '删除已读通知' })).toHaveCount(0)
        }
        await shot(page, 'dismiss-' + entry.key + '-' + theme + '-' + width, width)
        await clearReadButton(page).click()
        await expect(confirmation(page)).toBeVisible()
        await expect(confirmation(page).getByText(/未读、确认期间新读/)).toBeVisible()
        expect(service.dismissCalls()).toEqual({ single: 0, batch: 0 })
        const rect = await confirmation(page).boundingBox()
        expect(rect && rect.x >= 0 && rect.x + rect.width <= width).toBeTruthy()
        expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
        if (process.env.NOTIFICATION_SHOTS)
          await page.screenshot({
            path: resolve(process.env.NOTIFICATION_SHOTS, 'confirm-' + entry.key + '-' + theme + '-' + width + '.png'),
            animations: 'disabled',
          })
        await confirmation(page).getByRole('button', { name: '取消', exact: true }).click()
        await expect(confirmation(page)).toBeHidden()
        expect(service.dismissCalls()).toEqual({ single: 0, batch: 0 })
        expect(service.markRequests()).toHaveLength(0)
      })
    }
  }
}

test('V12 兼容 V11：无明确能力不展示、不发删除协议', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER')
  service.seedRead('601')
  await page.goto(routes.REPORTER)
  await open(page)
  await expect(modal(page).locator('[data-notice-id="601"]').getByText('已读', { exact: true })).toBeVisible()
  await expect(clearReadButton(page)).toHaveCount(0)
  await expect(modal(page).getByRole('button', { name: '删除已读通知' })).toHaveCount(0)
  expect(service.dismissCalls()).toEqual({ single: 0, batch: 0 })
})

test('V12 单条删除失败保留原行，成功后未读不变，合法补报可复活', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, true)
  service.seedRead('601')
  await page.goto(routes.REPORTER)
  await open(page)
  const row = modal(page).locator('[data-notice-id="601"]')
  const del = row.getByRole('button', { name: '删除已读通知' })
  service.failDismissal(true)
  await del.click()
  await expect(modal(page).getByRole('alert')).toContainText('未能删除')
  await expect(row).toBeVisible()
  service.failDismissal(false)
  await del.click()
  await expect(row).toHaveCount(0)
  await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
  await expect(clearReadButton(page)).toBeDisabled()
  service.reopen('601')
  await expect(row).toContainText('补报重新未读')
  await expect(row.getByRole('button', { name: '删除已读通知' })).toHaveCount(0)
  await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
  expect(service.dismissCalls()).toEqual({ single: 2, batch: 0 })
})

test('V12 确认冻结服务端快照，隐藏全部页且保留确认期间新读与未读', async ({ page }) => {
  const service = await fakeNotificationService(page, 'ADMIN', 'dark', false, true)
  service.seedRead('601', '602')
  service.push()
  await page.goto(routes.ADMIN)
  await open(page)
  await expect(modal(page).locator('[data-notice-id="603"]')).toBeVisible()
  await expect(clearReadButton(page)).toBeEnabled()
  expect(await modal(page).getByRole('button', { name: '删除已读通知' }).count()).toBe(0)
  await clearReadButton(page).click()
  service.readElsewhere('603')
  service.reopen('604')
  await confirmation(page).getByRole('button', { name: '确认清除', exact: true }).click()
  await expect(confirmation(page)).toBeHidden()
  await expect(modal(page).locator('[data-notice-id="603"]')).toBeVisible()
  await expect(modal(page).locator('[data-notice-id="604"]')).toBeVisible()
  await expect(modal(page).locator('[data-notice-id="601"]')).toHaveCount(0)
  await expect(modal(page).locator('[data-notice-id="602"]')).toHaveCount(0)
  await expect(modal(page).locator('[data-import-id="import-90"]')).toBeVisible()
  await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
  if (await modal(page).getByRole('button', { name: '加载更多通知' }).count()) {
    await modal(page).getByRole('button', { name: '加载更多通知' }).click()
    await expect(modal(page).locator('[data-notice-id="601"]')).toHaveCount(0)
    await expect(modal(page).locator('[data-notice-id="602"]')).toHaveCount(0)
  }
  expect(service.dismissCalls()).toEqual({ single: 0, batch: 1 })
})

test('V12 跨端HIDDEN即使发生在断线期间，补偿后也阻止旧分页复活', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER', 'light', false, true)
  service.seedRead('602')
  await page.goto(routes.WORKER)
  await open(page)
  await expect(clearReadButton(page)).toBeEnabled()
  await expect(modal(page).locator('[data-notice-id="602"]')).toHaveCount(0)
  service.disconnect()
  service.disconnectOrHide('602')
  await expect(clearReadButton(page)).toBeDisabled()
  if (await modal(page).getByRole('button', { name: '加载更多通知' }).count()) {
    await modal(page).getByRole('button', { name: '加载更多通知' }).click()
    await expect(modal(page).locator('[data-notice-id="602"]')).toHaveCount(0)
  }
  await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
  expect(service.dismissCalls()).toEqual({ single: 0, batch: 0 })
})

test('V12 批量接口失败不假删除，当前已读通知仍可见重试', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, true)
  service.seedRead('601')
  await page.goto(routes.REPORTER)
  await open(page)
  await clearReadButton(page).click()
  service.failDismissal(true)
  await confirmation(page).getByRole('button', { name: '确认清除', exact: true }).click()
  await expect(confirmation(page)).toBeHidden()
  await expect(modal(page).getByRole('alert')).toContainText('未能清除')
  await expect(modal(page).locator('[data-notice-id="601"]')).toBeVisible()
  await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
})

test('V12 兼容V10：旧接口即使有已读通知也没有删除入口', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', true)
  service.seedRead('601')
  await page.goto('/user/messages')
  await expect(modal(page)).toBeVisible()
  await expect(modal(page).locator('[data-notice-id="601"]').getByText('已读', { exact: true })).toBeVisible()
  await expect(clearReadButton(page)).toHaveCount(0)
  await expect(modal(page).getByRole('button', { name: '删除已读通知' })).toHaveCount(0)
  expect(service.dismissCalls()).toEqual({ single: 0, batch: 0 })
})

test('V12 补充：清空全部后是真实空态，取消与确认焦点可达', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'dark', false, true)
  service.seedRead('601', '602')
  await page.goto(routes.REPORTER)
  await open(page)
  await clearReadButton(page).click()
  await confirmation(page).getByRole('button', { name: '取消', exact: true }).click()
  await expect(confirmation(page)).toBeHidden()
  await expect(clearReadButton(page)).toBeFocused()
  await clearReadButton(page).click()
  await confirmation(page).getByRole('button', { name: '确认清除', exact: true }).click()
  await expect(confirmation(page)).toBeHidden()
  await expect(modal(page).getByText('暂无通知', { exact: true })).toBeVisible()
  await expect(modal(page).getByRole('heading', { name: '全部通知' })).toBeFocused()
  await expect(clearReadButton(page)).toBeDisabled()
  await expect(bell(page)).toHaveAccessibleName('通知')
})

test('V12 补充：确认期间跨标签切换会话不得执行原本人删除', async ({ page, context }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, true)
  service.seedRead('601')
  await page.goto(routes.REPORTER)
  await open(page)
  await clearReadButton(page).click()
  await expect(confirmation(page)).toBeVisible()
  const second = await context.newPage()
  await second.route('**/*', (route) => route.fulfill({ body: 'isolated second tab' }))
  await second.goto(new URL('/isolated-tab', page.url()).href)
  await second.evaluate(() => localStorage.setItem('bx_token', 'switched-session'))
  await expect(confirmation(page)).toBeHidden()
  expect(service.dismissCalls()).toEqual({ single: 0, batch: 0 })
  await second.close()
})

for (const role of ['ADMIN', 'WORKER'] as const) {
  test(role + ' 自动标读：查看险情成功且只读相应代次', async ({ page }) => {
    const service = await fakeNotificationService(page, role, 'light', false, false, true)
    await page.goto(routes[role])
    await open(page)
    await modal(page).getByRole('button', { name: '加载更多通知' }).click()
    await modal(page).locator('[data-notice-id="602"]').getByRole('link', { name: '查看险情' }).click()
    await expect(page.getByRole('region', { name: '险情详情' })).toContainText('合成险情详情')
    await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
    expect(service.markRequests()).toEqual([{ id: '602', createdSeq: '1' }])
  })
}

test('自动标读：无服务器代次能力则保留旧导航和手动标读', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, true)
  await page.goto(routes.REPORTER)
  await open(page)
  await modal(page).getByRole('link', { name: '查看工单', exact: true }).click()
  await expect(page.getByText(task.title, { exact: true })).toBeVisible()
  await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
  expect(service.markRequests()).toHaveLength(0)
  await open(page)
  await modal(page).locator('[data-notice-id="601"]').getByRole('button', { name: '标记已读' }).click()
  await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
  expect(service.markRequests()).toEqual([{ id: '601', createdSeq: null }])
})

test('自动标读：导入记录点击仅导航、没有已读API', async ({ page }) => {
  const service = await fakeNotificationService(page, 'ADMIN', 'light', false, true, true)
  await page.goto(routes.ADMIN)
  await open(page)
  await modal(page).getByRole('link', { name: '查看导入记录' }).click()
  await expect(page).toHaveURL(/\/admin\/users\/import#import-history$/)
  expect(service.markRequests()).toHaveLength(0)
})

test('自动标读：接口失败仍保持未读并提示可重试', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, true, true)
  service.failRead()
  await page.goto(routes.REPORTER)
  await open(page)
  await modal(page).getByRole('link', { name: '查看工单' }).click()
  await expect(page.getByText(task.title, { exact: true })).toBeVisible()
  await expect(page.getByText('已打开关联内容，未能标记已读，请在通知中重试', { exact: true })).toBeVisible()
  await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
  expect(service.markRequests()).toEqual([{ id: '601', createdSeq: '2' }])
  await open(page)
  await expect(modal(page).locator('[data-notice-id="601"]').getByRole('button', { name: '标记已读' })).toBeVisible()
})

test('自动标读：代次冲突只刷新，新补报保持未读不重发', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, true, true)
  service.raceRead()
  await page.goto(routes.REPORTER)
  await open(page)
  await modal(page).getByRole('link', { name: '查看工单' }).click()
  await expect(page.getByText(task.title, { exact: true })).toBeVisible()
  await expect.poll(service.markRequests).toEqual([{ id: '601', createdSeq: '2' }])
  await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
  await open(page)
  await expect(modal(page).locator('[data-notice-id="601"]')).toContainText('补报在标读事务前到达')
  await expect(modal(page).locator('[data-notice-id="601"]').getByRole('button', { name: '标记已读' })).toBeVisible()
  expect(service.markRequests()).toHaveLength(1)
})

test('自动标读：取消未完成的精确目标读取，不发送已读', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, false, true)
  service.holdTarget()
  await page.goto('/user/home')
  await open(page)
  await modal(page).getByRole('link', { name: '查看工单' }).click()
  await expect.poll(() => service.direct().includes('/api/tickets/77')).toBe(true)
  await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
  await page.getByRole('link', { name: '首页', exact: true }).first().click()
  await expect(page).toHaveURL(/\/user\/home$/)
  service.releaseTarget()
  await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
  expect(service.markRequests()).toHaveLength(0)
})

const workerNav = (page: Page) => page.getByRole('navigation', { name: '维修导航' })
const workerDetail = (page: Page) => page.getByRole('region', { name: '工单详情', exact: true })
async function workspaceShot(page: Page, name: string, width: number) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  const target = process.env.NOTIFICATION_SHOTS
  if (target) {
    await mkdir(target, { recursive: true })
    await page.screenshot({ path: resolve(target, name + '.png'), animations: 'disabled' })
  }
}

for (const width of [1440, 768, 390, 320]) {
  for (const theme of ['light', 'dark']) {
    for (const entry of ['tasks', 'duty'] as const) {
      test('共享维修控制台 实拍 ' + entry + ' ' + width + ' ' + theme, async ({ page }) => {
        await page.setViewportSize({ width, height: width >= 768 ? 940 : 844 })
        const service = await fakeNotificationService(page, 'WORKER', theme, false, true, true)
        service.workerData(10, true, true)
        await page.goto(entry === 'tasks' ? '/worker/tasks' : '/duty/emergencies')
        await expect(page.locator('html')).toHaveAttribute('data-theme', theme)
        await expect(page.locator('.admin-scene')).toHaveCount(1)
        if (width < 768) {
          await page.getByRole('button', { name: '打开导航' }).click()
          const drawer = page.getByRole('navigation', { name: '移动端维修导航' })
          await expect(drawer.getByRole('link', { name: '我的任务' })).toBeVisible()
          await expect(drawer.getByRole('link', { name: '险情值班' })).toBeVisible()
          await expect(drawer.getByRole('link')).toHaveCount(2)
          await page.keyboard.press('Escape')
          await expect(drawer).toBeHidden()
        } else {
          await expect(workerNav(page).getByRole('link', { name: '我的任务' })).toBeVisible()
          await expect(workerNav(page).getByRole('link', { name: '险情值班' })).toBeVisible()
          await expect(workerNav(page).getByRole('link')).toHaveCount(2)
        }
        await expect(page.getByRole('button', { name: '帮助' })).toBeVisible()
        await expect(bell(page)).toHaveCount(1)
        const sidebar = await page.locator('#admin-sidebar').boundingBox()
        expect(sidebar?.width).toBe(width >= 1320 ? 236 : width >= 1024 ? 216 : width >= 768 ? 78 : 48)
        if (entry === 'tasks') {
          await expect(page.getByRole('heading', { name: '我的任务' })).toBeVisible()
          if (width >= 1024) {
            await expect(workerDetail(page)).toContainText(task.title)
            await expect(page.getByRole('region', { name: '分配给我的工单' })).toBeVisible()
            const left = await page.getByRole('region', { name: '分配给我的工单' }).boundingBox()
            const right = await workerDetail(page).boundingBox()
            expect(left && right && left.x < right.x && left.x + left.width < right.x + 1).toBeTruthy()
          } else {
            await expect(page.locator('[data-worker-ticket="77"]')).toBeVisible()
            await expect(workerDetail(page)).toBeHidden()
            await workspaceShot(page, 'worker-list-' + theme + '-' + width, width)
            await page.locator('[data-worker-ticket="77"]').click()
            await expect(workerDetail(page)).toContainText(task.title)
            await expect(page.getByRole('region', { name: '分配给我的工单' })).toBeHidden()
          }
          const titleBounds = await workerDetail(page)
            .getByRole('heading', { name: task.title, exact: true })
            .boundingBox()
          const headerBounds = await workerDetail(page).locator('header').boundingBox()
          expect(titleBounds && titleBounds.width >= 100 && titleBounds.height <= 80).toBeTruthy()
          expect(headerBounds && headerBounds.height <= 160).toBeTruthy()
          if (width >= 1024) {
            await expect(page.locator('[data-worker-ticket="77"]')).toContainText('险情仍未解除')
            await expect(workerDetail(page)).not.toContainText('险情仍未解除')
          } else await expect(workerDetail(page)).toContainText('险情仍未解除')
          await expect(workerDetail(page).getByRole('button', { name: '完成维修' })).toBeVisible()
        } else {
          await expect(page.getByRole('heading', { name: '险情处理' })).toBeVisible()
          await expect(page.getByRole('region', { name: '险情列表' })).toBeVisible()
        }
        await workspaceShot(page, 'worker-' + entry + '-' + theme + '-' + width, width)
        await open(page)
        await expect(modal(page).getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
        await workspaceShot(page, 'worker-notice-' + entry + '-' + theme + '-' + width, width)
        expect(service.calls().imports).toBe(0)
        expect(service.markRequests()).toHaveLength(0)
      })
    }
  }
}

test('共享维修控制台 角色与双上下文：管理员不冒充维修工，兼任按当前工作区过滤', async ({ page }) => {
  const service = await fakeNotificationService(page, 'ADMIN', 'light', false, true, true)
  service.dutyAllowed(false)
  await page.goto('/worker/tasks')
  await expect(page).toHaveURL(/\/admin\/categories/)
  await expect(page.getByRole('navigation', { name: '管理导航' }).getByRole('link', { name: '调度安排' })).toBeVisible()
  await expect(page.getByRole('link', { name: '我的任务' })).toHaveCount(0)
  service.roles('ADMIN', 'WORKER')
  await page.goto('/worker/tasks')
  await expect(workerNav(page).getByRole('link', { name: '我的任务' })).toBeVisible()
  await expect(workerNav(page).getByRole('link', { name: '调度安排' })).toHaveCount(0)
  await expect(workerNav(page).getByRole('link', { name: '险情值班' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '完成维修' })).toHaveCount(0)
  await open(page)
  expect(service.calls().imports).toBe(0)
  await expect(modal(page).getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
  await page.goto('/admin/dispatch')
  await open(page)
  await expect(modal(page).getByRole('link', { name: '查看导入记录' })).toBeVisible()
  expect(service.calls().imports).toBeGreaterThan(0)
})

for (const failed of [false, true]) {
  test('共享维修控制台 值班资格' + (failed ? '读取失败' : '拒绝') + '不伪造入口及深链', async ({ page }) => {
    const service = await fakeNotificationService(page, 'WORKER')
    service.dutyAllowed(false)
    if (failed) service.capabilityError()
    await page.goto('/duty/emergencies')
    await expect(page).toHaveURL(/\/worker\/tasks$/)
    await expect(workerNav(page).getByRole('link', { name: '险情值班' })).toHaveCount(0)
    await expect(page.getByRole('region', { name: '险情值班任务' })).toHaveCount(0)
    await page.goto('/admin/dispatch')
    await expect(page).toHaveURL(/\/worker\/tasks\?denied=admin/)
    await expect(page.getByRole('alert').filter({ hasText: '无权访问管理后台' })).toBeVisible()
  })
}

test('共享维修控制台 非首页精确通知、保留列表分页与在岗切换', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER', 'light', false, true, true)
  service.workerData(1)
  await page.goto('/worker/tasks')
  await expect(page.locator('[data-worker-ticket="19"]')).toBeVisible()
  await expect(page.locator('[data-worker-ticket="77"]')).toHaveCount(0)
  await open(page)
  await modal(page).getByRole('link', { name: '查看任务' }).click()
  await expect(page).toHaveURL(/ticket=77$/)
  await expect(workerDetail(page)).toContainText(task.title)
  await expect(page.locator('[data-worker-ticket="19"]')).toBeVisible()
  await expect(page.locator('[data-worker-ticket="77"]')).toHaveAttribute('aria-current', 'true')
  await expect(bell(page)).toHaveAccessibleName('通知，1 条未读')
  expect(service.markRequests()).toEqual([{ id: '601', createdSeq: '2' }])
  await expect(workerDetail(page).getByRole('button', { name: '返回任务列表' })).toHaveCount(0)
  await page.getByRole('button', { name: '下一页' }).click()
  await expect(page.locator('[data-worker-ticket="77"]')).toBeVisible()
  await expect(workerDetail(page)).toContainText(task.title)
  await expect(page.locator('[data-worker-ticket="19"]')).toHaveCount(0)
  await page.getByRole('button', { name: '设为离岗' }).click()
  await expect(page.getByText('不接收新派单，已有任务仍保留')).toBeVisible()
  expect(service.dutyUpdates()).toEqual([false])
  expect(service.markRequests()).toHaveLength(1)
})

test('共享维修控制台 空任务与任务读取失败明确区分', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER')
  service.emptyWorker()
  await page.goto('/worker/tasks')
  await expect(page.getByText('暂无分配给你的工单', { exact: true })).toBeVisible()
  await expect(workerDetail(page)).toContainText('暂无工单详情')
  service.failWorker()
  await page.reload()
  await expect(page.getByRole('alert').filter({ hasText: '任务读取失败' })).toBeVisible()
  await expect(page.getByText('暂无分配给你的工单', { exact: true })).toHaveCount(0)
})

test('共享维修控制台 普通及险情完成保持原接口语义、失败可重试', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER')
  service.workerData()
  await page.goto('/worker/tasks')
  await expect(workerDetail(page)).toContainText(task.title)
  await page.locator('[data-worker-ticket="19"]').click()
  await expect(workerDetail(page)).toContainText(unrelated.title)
  await workerDetail(page).getByRole('button', { name: '完成维修' }).click()
  let dialog = page.getByRole('dialog', { name: '完成维修' })
  await expect(dialog.getByText('现场危险是否已消除？')).toHaveCount(0)
  await dialog.getByRole('button', { name: '确认完成' }).click()
  await expect(dialog).toBeHidden()
  expect(service.completions()).toEqual([{ id: '19', body: { version: 1 } }])
  await page.locator('[data-worker-ticket="77"]').click()
  await expect(page.locator('[data-worker-ticket="77"]')).toContainText('险情仍未解除')
  await expect(workerDetail(page)).not.toContainText('险情仍未解除')
  await workerDetail(page).getByRole('button', { name: '完成维修' }).click()
  dialog = page.getByRole('dialog', { name: '完成维修' })
  await expect(dialog.getByRole('button', { name: '确认完成' })).toBeDisabled()
  await dialog.getByText('未消除', { exact: true }).click()
  await expect(dialog.getByRole('radio', { name: '未消除', exact: true })).toBeChecked()
  service.failComplete(true)
  await dialog.getByRole('button', { name: '确认完成' }).click()
  await expect(dialog.getByRole('alert')).toContainText('版本冲突')
  service.failComplete(false)
  await dialog.getByRole('button', { name: '确认完成' }).click()
  await expect(dialog).toBeHidden()
  await expect(workerDetail(page).getByRole('button', { name: '完成维修' })).toHaveCount(0)
  expect(service.completions().slice(1)).toEqual([
    { id: '77', body: { version: 1, dangerCleared: false, caseId: fixtureCase, caseVersion: 1 } },
    { id: '77', body: { version: 1, dangerCleared: false, caseId: fixtureCase, caseVersion: 1 } },
  ])
  expect(service.markRequests()).toHaveLength(0)
})

test('共享维修控制台 同页精确详情覆盖旧状态、失权清除过时行但不自动标读', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER', 'light', false, true, true)
  service.workerData()
  service.exactStatus('PROCESSING')
  await page.goto('/worker/tasks?ticket=77')
  await expect(workerDetail(page)).toContainText('维修中')
  await expect(page.locator('[data-worker-ticket="77"]')).toContainText('维修中')
  await expect(page.locator('[data-worker-ticket="19"]')).toBeVisible()
  expect(service.markRequests()).toHaveLength(0)
  await open(page)
  service.deny()
  await modal(page).getByRole('link', { name: '查看任务' }).click()
  await expect(workerDetail(page).getByRole('alert')).toContainText('当前无权查看')
  await expect(page.locator('[data-worker-ticket="77"]')).toHaveCount(0)
  await expect(page.locator('[data-worker-ticket="19"]')).toBeVisible()
  await expect(bell(page)).toHaveAccessibleName('通知，2 条未读')
  expect(service.markRequests()).toHaveLength(0)
})

for (const width of [390, 320]) {
  for (const theme of ['light', 'dark']) {
    test('共享维修控制台 值班窄屏详情 ' + width + ' ' + theme, async ({ page }) => {
      await page.setViewportSize({ width, height: 844 })
      const service = await fakeNotificationService(page, 'WORKER', theme, false, true, true)
      service.workerData()
      await page.goto('/duty/emergencies')
      const list = page.getByRole('region', { name: '险情列表' })
      await list.getByRole('button', { name: /教学楼 A 栋/ }).click()
      await expect(page).toHaveURL(new RegExp('event=' + fixtureCase + '$'))
      const detail = page.getByRole('region', { name: '险情详情' })
      await expect(detail).toBeVisible()
      await expect(list).toBeHidden()
      const title = detail.getByRole('heading', { name: /教学楼 A 栋/ })
      await expect(title).toBeVisible()
      const back = detail.getByRole('button', { name: '返回事件列表' })
      await expect(back).toBeVisible()
      const a = await title.boundingBox()
      const b = await back.boundingBox()
      expect(a && a.width >= 90 && a.height <= 110 && a.x + a.width <= width).toBeTruthy()
      expect(b && b.x + b.width <= width && b.width >= 70).toBeTruthy()
      expect(await back.evaluate((node) => node.scrollWidth <= node.clientWidth + 1)).toBe(true)
      await expect(bell(page)).toHaveCount(1)
      await workspaceShot(page, 'worker-duty-detail-' + theme + '-' + width, width)
      await back.click()
      await expect(list).toBeVisible()
      expect(service.markRequests()).toHaveLength(0)
      expect(service.calls().imports).toBe(0)
    })
  }
}

for (const width of [1440, 390]) {
  test('维修工详情标题程序聚焦无边框，交互控制仍有键盘焦点 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width >= 768 ? 940 : 844 })
    const service = await fakeNotificationService(page, 'WORKER', 'light', false, true, true)
    service.workerData()
    await page.goto('/worker/tasks')
    const row = page.locator('[data-worker-ticket="77"]')
    await expect(row).toBeVisible()
    await row.click()
    const title = workerDetail(page).getByRole('heading', { name: task.title, exact: true })
    await expect(title).toBeFocused()
    await expect(title).toHaveCSS('outline-style', 'none')
    await workspaceShot(page, 'task-heading-no-outline-' + width, width)
    await page.keyboard.press('Tab')
    const back = workerDetail(page).getByRole('button', { name: width >= 1024 ? '完成维修' : '返回任务列表' })
    await expect(back).toBeFocused()
    await expect(back).toHaveCSS('outline-style', 'solid')
    await expect(back).toHaveCSS('outline-width', '2px')
    await workspaceShot(page, 'task-button-keyboard-focus-' + width, width)
    expect(service.markRequests()).toHaveLength(0)
  })
}

for (const width of [1440, 390]) {
  test('我的任务移除值班横幅但保留值班和关联险情 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width >= 768 ? 940 : 844 })
    const service = await fakeNotificationService(page, 'WORKER', 'light', false, true, true)
    service.workerData()
    const incidentRequests: string[] = []
    page.on('request', (request) => {
      if (new URL(request.url()).pathname === '/api/worker/me/emergencies') incidentRequests.push(request.url())
    })
    await page.goto('/worker/tasks')
    await expect(page.getByRole('heading', { name: '我的任务' })).toBeVisible()
    await expect(page.locator('[data-worker-ticket="77"]')).toBeVisible()
    await expect(page.getByRole('region', { name: '险情值班任务' })).toHaveCount(0)
    await workspaceShot(page, 'worker-task-without-duty-banner-' + width, width)
    await page.locator('[data-worker-ticket="77"]').click()
    if (width >= 1024) {
      await expect(page.locator('[data-worker-ticket="77"]')).toContainText('险情仍未解除')
      await expect(workerDetail(page)).not.toContainText('险情仍未解除')
    } else await expect(workerDetail(page)).toContainText('险情仍未解除')
    await expect(workerDetail(page).getByRole('button', { name: '完成维修' })).toBeVisible()
    expect(incidentRequests).toHaveLength(0)
    await workspaceShot(page, 'worker-task-linked-emergency-' + width, width)
    if (width < 768) await page.getByRole('button', { name: '打开导航' }).click()
    const nav = width < 768 ? page.getByRole('navigation', { name: '移动端维修导航' }) : workerNav(page)
    await nav.getByRole('link', { name: '险情值班' }).click()
    await expect(page).toHaveURL(/\/duty\/emergencies$/)
    await expect(page.getByRole('heading', { name: '险情处理' })).toBeVisible()
    await expect(page.getByRole('region', { name: '险情列表' })).toContainText('已确认险情 · 已派单')
    expect(incidentRequests.length).toBeGreaterThan(0)
    await workspaceShot(page, 'worker-duty-unchanged-' + width, width)
    expect(service.markRequests()).toHaveLength(0)
  })
}

for (const role of ['REPORTER', 'WORKER'] as const) {
  for (const width of [1440, 768, 390, 320])
    for (const theme of ['light', 'dark']) {
      test('P2 真实组件合成合同 详情与聊天 ' + role + ' ' + width + ' ' + theme, async ({ page }) => {
        await page.setViewportSize({ width, height: width >= 768 ? 940 : 844 })
        const service = await fakeNotificationService(page, role, theme, false, true, true)
        service.workerData()
        service.enableChat()
        await page.goto(role === 'WORKER' ? '/worker/tasks?ticket=77' : '/user/orders/77')
        const panel = page.getByRole('region', { name: '工单详情' })
        await expect(panel.getByText('隔离浏览器入口测试，不访问真实工单')).toBeVisible()
        await expect(panel.getByText('测试派单记录', { exact: false })).toBeVisible()
        await expect(panel.getByRole('button', { name: '预览图片 现场图.png' })).toBeVisible()
        const entry = panel.getByRole('button', { name: new RegExp(role === 'WORKER' ? '联系报修人' : '联系维修工') })
        await expect(entry.getByLabel('1条未读消息')).toBeVisible()
        expect(service.chatReads()).toHaveLength(0)
        await workspaceShot(page, 'p2-detail-' + role + '-' + theme + '-' + width, width)
        await entry.click()
        const conversation = page.getByRole('region', { name: '工单会话' })
        await expect(conversation.getByText('请查看实际报修现场情况 0')).toBeVisible()
        if (width <= 390) {
          await expect.poll(() => page.evaluate(() => window.scrollY)).toBe(0)
          for (const control of [
            conversation.getByRole('textbox', { name: '输入消息' }),
            conversation.getByRole('button', { name: '添加图片' }),
            conversation.getByRole('button', { name: '发送' }),
          ]) {
            const box = await control.boundingBox()
            expect(box && box.y >= 0 && box.y + box.height <= 844).toBeTruthy()
          }
          if (role === 'WORKER')
            await expect(page.getByRole('heading', { name: '我的任务', exact: true })).toHaveCount(0)
        }
        await expect.poll(() => service.chatReads()).toEqual(['100'])
        expect(service.markRequests()).toHaveLength(0)
        await workspaceShot(page, 'p2-chat-' + role + '-' + theme + '-' + width, width)
        await conversation.getByRole('button', { name: '返回工单详情' }).click()
        await expect(entry).toBeVisible()
        await expect(entry.getByLabel('1条未读消息')).toHaveCount(0)
        await open(page)
        await modal(page).getByRole('link', { name: '查看消息' }).click()
        await expect(conversation.getByText('请查看实际报修现场情况 0')).toBeVisible()
        await expect.poll(() => service.markRequests()).toEqual([{ id: '601', createdSeq: '2' }])
        expect(service.socketCount()).toBe(1)
      })
    }
}

test('P2 发送失败保留原幂等键和草稿，实时补偿且撤权清消息', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER', 'light', false, true, true)
  service.workerData()
  service.enableChat()
  await page.goto('/worker/tasks?ticket=77&chat=1')
  const panel = page.getByRole('region', { name: '工单会话' })
  const input = panel.getByRole('textbox', { name: '输入消息' })
  await expect(input).toBeVisible()
  await input.fill('真实合同文字')
  service.failChatSend()
  await panel.getByRole('button', { name: '发送' }).click()
  await expect(panel.getByRole('alert')).toContainText('发送暂不可用')
  await expect(input).toHaveValue('真实合同文字')
  await panel.getByRole('button', { name: '发送' }).click()
  await expect(panel.getByText('真实合同文字')).toBeVisible()
  expect(service.chatSends()[0].clientMessageId).toEqual(service.chatSends()[1].clientMessageId)
  service.incoming()
  await expect(panel.getByText('请查看实际报修现场情况 2')).toBeVisible()
  await panel.locator('input[type=file]').setInputFiles({
    name: '图.png',
    mimeType: 'image/png',
    buffer: Buffer.from(
      'iVBORw0KGgoAAAANSUhEUgAAAKAAAABkCAIAAACO1KzYAAAB7UlEQVR4nO3csU7CUBhAYTCMXbv2mVx0c9K7a2LiaBhJTHCvTm66+EBMDCwy+gAmTgzQFHpLb889Z4TSNvnytyWXMF1tthPjdjH0CVi/CQxPYHgCwxMYnsDwBIYnMDyB4QkMT2B4AsMTGJ7A8ASGN2uz0dvnd/9nYqd0d33ZvIETDE9geALDExiewPAEhicwPIHhCQxPYHgCwxMYnsDwBIYnMLxW68Htu7+5irvDPHv9+Iq1KycYnsDwBIYnMLzID1npF56e975eL+YTYhkBhwO0u+/ymLMADo20bGb+PTi01u3ykWSDA4dTqTDGZODQDYlhTAY2MnCU+QvjH2IscOI9vLyf50BZfE3KAfJQAhMUGxIYApkdcL2Yd39EKspqjKhZAKfT8vF2wKOTgetuQ1yU1VgUswDeey0tyur3Zx1RN1lIDvCxN8XieOOirEYHOT7giE83xf84tmEmLRQmAXyeZ9Tlzjj6iw4IZD4zOtZLdEOYG2TuwEISgFWEAAtJXg9Wd6hc8IcnMDyB4QkMT2B4AsMTGJ7A8ASGN0v2/38sSk4wPIHhCQxPYHgCwxMYnsDwBIYnMDyB4QkMT2B4AsObrjbboc/BeswJhicwPIHhCQxPYHgCwxMYnsDwBIYnMDyB4QkMT2B4Ak/Y/QGDklpl29ATqwAAAABJRU5ErkJggg==',
      'base64',
    ),
  })
  await expect(panel.getByAltText('待发送图片')).toBeVisible()
  await panel.getByRole('button', { name: '发送' }).click()
  await expect.poll(() => service.chatSends().at(-1)?.imageId).toBe('93')
  service.denyChat()
  await expect(panel.getByRole('alert')).toContainText('当前无权查看')
  await expect(panel.getByText('真实合同文字')).toHaveCount(0)
  await expect(input).toHaveCount(0)
})

test('P2 旧V12能力缺失不发聊天请求不造入口', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER', 'light', false, true, true)
  service.workerData()
  await page.goto('/worker/tasks?ticket=77&chat=1')
  await expect(page.getByRole('region', { name: '工单详情' }).getByText(task.title)).toBeVisible()
  await expect(page.getByRole('region', { name: '工单会话' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '联系报修人' })).toHaveCount(0)
  expect(service.chatCalls()).toBe(0)
})

test('P2 聊天读取失败或失权不自动标已读通知', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, true, true)
  service.enableChat()
  service.denyChat()
  await page.goto('/user/orders/77')
  await open(page)
  await modal(page).getByRole('link', { name: '查看消息' }).click()
  await expect(page.getByRole('region', { name: '工单会话' }).getByRole('alert')).toContainText('当前无权查看')
  expect(service.markRequests()).toHaveLength(0)
  expect(service.chatReads()).toHaveLength(0)
})

test('P2 读取失败保留红标，明确重试后才消除；普通铃铛全部已读不清聊天', async ({ page }) => {
  const service = await fakeNotificationService(page, 'REPORTER', 'light', false, true, true)
  service.enableChat()
  service.failChatRead(true)
  await page.goto('/user/orders/77')
  const entry = page.getByRole('button', { name: /联系维修工/ })
  await expect(entry.getByLabel('1条未读消息')).toBeVisible()
  await open(page)
  await modal(page).getByRole('button', { name: '全部已读', exact: true }).click()
  await page.keyboard.press('Escape')
  await expect(entry.getByLabel('1条未读消息')).toBeVisible()
  await entry.click()
  const panel = page.getByRole('region', { name: '工单会话' })
  await expect(panel.getByRole('alert')).toContainText('未能同步会话已读')
  service.failChatRead(false)
  await panel.getByRole('button', { name: '重试' }).click()
  await expect(panel.getByRole('alert')).toHaveCount(0)
  await panel.getByRole('button', { name: '返回工单详情' }).click()
  await expect(entry.getByLabel('1条未读消息')).toHaveCount(0)
})

test('P2 工单多页消息的首未读与真实签名水位', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const service = await fakeNotificationService(page, 'WORKER', 'light', false, true, true)
  service.workerData()
  service.enableChat()
  for (let n = 0; n < 34; n++) service.incoming()
  await page.goto('/worker/tasks?ticket=77&chat=1')
  const panel = page.getByRole('region', { name: '工单会话' }),
    history = panel.getByLabel('聊天记录')
  await expect(panel.getByText('以下为未读消息')).toBeVisible()
  expect(service.chatReads()).toHaveLength(0)
  // 滚动到首批最后一条，不能直接读尚未呈现的未来消息。
  await history.locator('[data-message-id="129"]').scrollIntoViewIfNeeded()
  await expect.poll(() => service.chatReads()).toContain('129')
  const next = panel.getByRole('button', { name: '查看后续消息' })
  if (await next.isVisible()) await next.click()
  await expect(history.locator('[data-message-id="134"]')).toBeVisible()
  await history.locator('[data-message-id="134"]').scrollIntoViewIfNeeded()
  await expect.poll(() => service.chatReads()).toContain('134')
})

const repairPng = {
  name: '完工图.png',
  mimeType: 'image/png',
  buffer: Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRr0AAAAASUVORK5CYII=',
    'base64',
  ),
}
for (const width of [1440, 768, 390, 320])
  for (const theme of ['light', 'dark']) {
    test('V14 维修完成可选资料布局 ' + width + ' ' + theme, async ({ page }) => {
      await page.setViewportSize({ width, height: width >= 768 ? 940 : 844 })
      const service = await fakeNotificationService(page, 'WORKER', theme, false, true, true)
      service.workerData()
      service.enableEvidence()
      await page.goto('/worker/tasks')
      const hazard = page.locator('[data-worker-ticket="77"]')
      await expect(hazard.getByText('险情仍未解除')).toBeVisible()
      await expect(page.locator('[data-worker-ticket="19"]').getByText('险情仍未解除')).toHaveCount(0)
      await workspaceShot(page, 'v14-hazard-list-' + theme + '-' + width, width)
      await hazard.click()
      const panel = workerDetail(page)
      await expect(panel.getByRole('heading', { name: task.title })).toBeVisible()
      if (width >= 1024) {
        await expect(panel.getByText('险情仍未解除')).toHaveCount(0)
        await expect(panel.getByRole('button', { name: '返回任务列表' })).toHaveCount(0)
      } else {
        await expect(panel.getByText('险情仍未解除')).toBeVisible()
        await expect(panel.getByRole('button', { name: '返回任务列表' })).toBeVisible()
      }
      await panel.getByRole('button', { name: '完成维修' }).click()
      const dialog = page.getByRole('dialog', { name: '完成维修' })
      await expect(dialog).not.toContainText('完成维修后，工单进入')
      await expect(dialog).not.toContainText('只有确认已消除')
      await expect(dialog.getByRole('textbox', { name: /维修说明/ })).toBeVisible()
      await expect(dialog.getByRole('button', { name: '添加照片' })).toBeVisible()
      await expect(dialog.getByRole('button', { name: '确认完成' })).toBeDisabled()
      await dialog.getByRole('textbox', { name: /维修说明/ }).fill('更换接头，试水无漏。')
      await dialog.locator('input[type=file]').setInputFiles(repairPng)
      await expect(dialog.getByText('已上传', { exact: true })).toBeVisible()
      await dialog.getByText('未消除', { exact: true }).click()
      await expect(dialog.getByRole('radio', { name: '未消除', exact: true })).toBeChecked()
      await expect(dialog.getByRole('button', { name: '确认完成' })).toBeEnabled()
      const footer = await dialog.getByRole('button', { name: '确认完成' }).boundingBox()
      expect(footer && footer.y >= 0 && footer.y + footer.height <= (width >= 768 ? 940 : 844)).toBeTruthy()
      await workspaceShot(page, 'v14-completion-' + theme + '-' + width, width)
      await dialog.getByRole('button', { name: '确认完成' }).click()
      await expect(dialog).toBeHidden()
      expect(service.completions()).toEqual([
        {
          id: '77',
          body: {
            version: 1,
            dangerCleared: false,
            caseId: fixtureCase,
            caseVersion: 1,
            repairNote: '更换接头，试水无漏。',
            photoIds: ['201'],
          },
        },
      ])
      await expect(panel.getByText('更换接头，试水无漏。', { exact: false })).toBeVisible()
    })
  }

test('V14 普通无资料直接完成及旧V13无假入口', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER')
  service.workerData()
  await page.goto('/worker/tasks?ticket=19')
  let dialog = page.getByRole('dialog', { name: '完成维修' })
  await workerDetail(page).getByRole('button', { name: '完成维修' }).click()
  await expect(dialog.getByRole('textbox', { name: /维修说明/ })).toHaveCount(0)
  await expect(dialog.getByRole('button', { name: '添加照片' })).toHaveCount(0)
  await dialog.getByRole('button', { name: '取消' }).click()
  service.enableEvidence()
  await page.reload()
  await workerDetail(page).getByRole('button', { name: '完成维修' }).click()
  await expect(dialog.getByRole('textbox', { name: /维修说明/ })).toBeVisible()
  await dialog.getByRole('button', { name: '确认完成' }).click()
  await expect(dialog).toBeHidden()
  expect(service.completions()).toEqual([{ id: '19', body: { version: 1, repairNote: '', photoIds: [] } }])
  expect(service.repairUploads()).toHaveLength(0)
})

test('V14 上传失败草稿保留、重试及版本冲突必须重传本轮', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER')
  service.workerData()
  service.enableEvidence()
  service.failUploadOnce()
  await page.goto('/worker/tasks?ticket=77')
  await workerDetail(page).getByRole('button', { name: '完成维修' }).click()
  const dialog = page.getByRole('dialog', { name: '完成维修' }),
    note = dialog.getByRole('textbox', { name: /维修说明/ })
  await note.fill('第一次处理说明')
  await dialog.locator('input[type=file]').setInputFiles(repairPng)
  await expect(dialog.getByText('照片暂时上传失败')).toBeVisible()
  await expect(note).toHaveValue('第一次处理说明')
  await expect(dialog.getByRole('button', { name: '确认完成' })).toBeDisabled()
  await dialog.getByRole('button', { name: '重试上传' }).click()
  await expect(dialog.getByText('已上传', { exact: true })).toBeVisible()
  await dialog.getByText('已消除', { exact: true }).click()
  await expect(dialog.getByRole('radio', { name: '已消除', exact: true })).toBeChecked()
  service.failComplete(true)
  await dialog.getByRole('button', { name: '确认完成' }).click()
  await expect(dialog.getByText('版本冲突，请刷新后重试')).toBeVisible()
  await expect(dialog.getByRole('button', { name: '确认完成' })).toBeDisabled()
  service.bumpVersion('77')
  service.failComplete(false)
  await dialog.getByRole('button', { name: '重新加载工单' }).click()
  await expect(dialog.getByText('工单版本已变化，请重新上传。')).toBeVisible()
  await expect(note).toHaveValue('第一次处理说明')
  await expect(dialog.getByRole('radio', { name: '已消除', exact: true })).not.toBeChecked()
  await dialog.getByRole('button', { name: '重试上传' }).click()
  await expect(dialog.getByText('已上传', { exact: true })).toBeVisible()
  await dialog.getByText('未消除', { exact: true }).click()
  await expect(dialog.getByRole('radio', { name: '未消除', exact: true })).toBeChecked()
  await dialog.getByRole('button', { name: '确认完成' }).click()
  await expect(dialog).toBeHidden()
  expect(service.repairUploads().map((x) => x.version)).toEqual(['1', '1', '2'])
  expect(service.completions().at(-1)).toEqual({
    id: '77',
    body: {
      version: 2,
      dangerCleared: false,
      caseId: fixtureCase,
      caseVersion: 1,
      repairNote: '第一次处理说明',
      photoIds: ['203'],
    },
  })
})

for (const role of ['REPORTER', 'WORKER'] as const)
  test('V14 双端同工单两轮完工资料各自时间轴 ' + role, async ({ page }) => {
    const service = await fakeNotificationService(page, role)
    service.workerData()
    service.seedRounds()
    await page.goto(role === 'WORKER' ? '/worker/tasks?ticket=77' : '/user/orders/77')
    const panel = page.getByRole('region', { name: '工单详情' })
    await expect(panel.getByText('第一轮实际维修说明', { exact: false })).toBeVisible()
    await expect(panel.getByText('第二轮实际维修说明', { exact: false })).toBeVisible()
    await expect(panel.getByText('原轮固定安全说明', { exact: false })).toBeVisible()
    await expect(panel.getByText('本轮固定安全说明', { exact: false })).toBeVisible()
    await panel.getByText('第一轮实际维修说明', { exact: false }).scrollIntoViewIfNeeded()
    await expect(panel.getByRole('button', { name: '预览图片 第一轮.png' })).toBeVisible()
    await panel.getByText('第二轮实际维修说明', { exact: false }).scrollIntoViewIfNeeded()
    await expect(panel.getByRole('button', { name: '预览图片 第二轮.png' })).toBeVisible()
    await workspaceShot(page, 'v14-two-round-' + role, 1280)
  })

test('V14 完工照片已失效保留本地原图和说明并明确重传', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER')
  service.workerData()
  service.enableEvidence()
  await page.goto('/worker/tasks?ticket=19')
  await workerDetail(page).getByRole('button', { name: '完成维修' }).click()
  const dialog = page.getByRole('dialog', { name: '完成维修' })
  const note = dialog.getByRole('textbox', { name: /维修说明/ })
  await note.fill('保留的说明')
  await dialog.locator('input[type=file]').setInputFiles(repairPng)
  await expect(dialog.getByText('已上传', { exact: true })).toBeVisible()
  service.failInvalidPhoto()
  await dialog.getByRole('button', { name: '确认完成' }).click()
  await expect(dialog.getByText('照片已失效，请重新上传。')).toBeVisible()
  await expect(note).toHaveValue('保留的说明')
  await expect(dialog.getByAltText('完工图.png预览')).toBeVisible()
  expect(service.repairUploads()).toHaveLength(1)
  await expect(dialog.getByRole('button', { name: '确认完成' })).toBeDisabled()
  await dialog.getByRole('button', { name: '重试上传' }).click()
  await expect(dialog.getByText('已上传', { exact: true })).toBeVisible()
  await dialog.getByRole('button', { name: '确认完成' }).click()
  await expect(dialog).toBeHidden()
  expect(service.completions().at(-1)).toEqual({
    id: '19',
    body: { version: 1, repairNote: '保留的说明', photoIds: ['202'] },
  })
})

for (const width of [1440, 768, 390, 320]) {
  for (const theme of ['light', 'dark']) {
    for (const role of ['WORKER', 'REPORTER'] as const) {
      test('任务分组与双端进度 ' + role + ' ' + width + ' ' + theme, async ({ page }) => {
        await page.setViewportSize({ width, height: width >= 768 ? 960 : 844 })
        const service = await fakeNotificationService(page, role, theme, false, true, true)
        service.enableEvidence()
        const suffix = '-' + theme + '-' + width
        const progress = page.getByRole('region', { name: '维修进度' })
        if (role === 'WORKER') {
          service.groupedTasks()
          await page.goto('/worker/tasks')
          const rows = page.locator('[data-worker-ticket]')
          await expect(rows).toHaveCount(4)
          for (const [name, count] of [
            ['险情工单', 1],
            ['我要处理', 2],
            ['待报修人确认', 1],
          ] as const) {
            const group = page.getByRole('region', { name, exact: true })
            await expect(group.locator('[data-worker-ticket]')).toHaveCount(count)
            await expect(group.getByLabel('当前列表 ' + count + ' 单')).toBeVisible()
          }
          expect(
            await rows.evaluateAll((items) => items.map((item) => item.getAttribute('data-worker-ticket'))),
          ).toEqual(['19', '26', '27', '77'])
          if (width >= 1024) await expect(workerDetail(page).getByRole('heading', { name: '天花板漏水' })).toBeVisible()
          await workspaceShot(page, 'groups' + suffix, width)
          await rows.last().click()
          await expect(workerDetail(page).getByRole('heading', { name: '插座冒烟' })).toBeVisible()
          await expect(workerDetail(page).getByRole('button', { name: '完成维修' })).toHaveCount(0)
        } else {
          service.selectTarget()
          service.completeTarget()
          await page.goto('/user/orders/77')
          await expect(progress).toContainText('测试维修工')
        }
        const current = progress.locator('[aria-current="step"]')
        const stages = progress.getByRole('list', { name: '维修阶段' })
        await expect(stages.getByRole('listitem')).toHaveCount(4)
        await expect(stages.locator('.repair-step-done')).toHaveCount(2)
        await expect(stages.locator('svg')).toHaveCount(2)
        expect(
          await stages.evaluate((list) => {
            const line = (i: number) => getComputedStyle(list.children[i], '::after').borderTopColor
            return line(0) === line(1) && line(1) !== line(2)
          }),
        ).toBe(true)
        await expect(current).toBeVisible()
        await expect(current).toContainText('确认')
        await progress.scrollIntoViewIfNeeded()
        await expect(progress).toBeInViewport()
        expect(await progress.evaluate((el) => el.scrollWidth <= el.clientWidth)).toBe(true)
        await workspaceShot(page, role + suffix, width)
      })
    }
  }
}

test('任务分组与双端进度 历史记录不计入待办', async ({ page }) => {
  const service = await fakeNotificationService(page, 'WORKER', 'light', false, true, true)
  service.enableEvidence()
  service.groupedTasks(true)
  await page.goto('/worker/tasks')
  await expect(page.getByRole('region', { name: '历史工单' }).locator('[data-worker-ticket]')).toHaveCount(3)
  await expect(page.getByRole('region', { name: '我要处理' }).locator('[data-worker-ticket]')).toHaveCount(2)
  await expect(page.locator('[data-worker-ticket]').last()).toHaveAttribute('data-worker-ticket', '77')
  await expect(workerDetail(page).getByRole('heading', { name: '天花板漏水' })).toBeVisible()
})

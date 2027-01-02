import { expect, test, type Page } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'

const createdAt = '2026-12-28T01:00:00Z'
const photo = { id: '900', url: '/api/files/900', name: '合成现场照片.png' }
const png = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+iR4QAAAAASUVORK5CYII=',
  'base64',
)
const base = {
  building: '教学楼 A 栋',
  room: '301',
  categoryId: '10',
  categoryName: '照明',
  priority: 'NORMAL',
  createdAt,
  rework: false,
  overdue: false,
  assigneeName: '合成维修甲',
  version: 1,
}
const tickets = [
  { ...base, id: '11', ticketNo: 'SYN-011', title: '合成走廊灯故障', status: 'PENDING', assigneeName: '' },
  { ...base, id: '12', ticketNo: 'SYN-012', title: '合成教室灯故障', status: 'ASSIGNED' },
  { ...base, id: '13', ticketNo: 'SYN-013', title: '合成历史返工', status: 'COMPLETED', rework: true },
  { ...base, id: '14', ticketNo: 'SYN-014', title: '合成维修超时', status: 'PROCESSING', overdue: true },
]
const candidates = [
  { id: '202', name: '合成维修乙', load: 1, maxLoad: 5, canTransfer: true, canCollaborate: true },
  { id: '203', name: '合成维修丙', load: 2, maxLoad: 5, canTransfer: true, canCollaborate: false },
]
const request = {
  id: '51',
  ticketId: '12',
  ticketNo: 'SYN-012',
  title: tickets[1].title,
  requesterId: '201',
  requesterName: '合成维修甲',
  targetId: '202',
  targetName: '合成维修乙',
  ticketVersion: 1,
  type: 'COLLABORATE',
  status: 'PENDING_APPROVAL',
  reason: '需要另一位维修工协助核查现场',
  createdAt,
}
const dispatchTicket = (id: string) => {
  const row = tickets.find((item) => item.id === id)!
  return { ...row, workerId: '201', workerName: row.assigneeName }
}
const details = (id: string, collaborator = false) => {
  const row = tickets.find((item) => item.id === id)!
  return {
    ...row,
    description: '合成报修描述：照明出现异常，请检查现场。',
    reporterName: '合成报修人',
    photographs: [photo],
    chatAvailable: false,
    repairEvidenceEnabled: true,
    slaDeadline: '2026-12-28T03:00:00Z',
    collaborator,
    confirmedAt: row.status === 'COMPLETED' ? createdAt : null,
    confirmationMethod: row.status === 'COMPLETED' ? 'MANUAL' : null,
  }
}
const timeline = [
  { action: 'CREATE', toStatus: 'PENDING', createdAt, actorName: '合成报修人', remark: '提交工单' },
  { action: 'DISPATCH', toStatus: 'ASSIGNED', createdAt, actorName: '合成管理员', remark: '已派单' },
]
const person = (name: string) => ({ name, onDuty: true, skillMatch: true, load: 1, maxLoad: 5 })
const assignment = (id: string, openRequest: boolean) => ({
  ticket: dispatchTicket(id),
  request: id === '12' && openRequest ? request : null,
  candidates,
  currentWorker: person('合成维修甲'),
  requestedWorker: person('合成维修乙'),
})
const pageRows = <T>(items: T[]) => ({ items, total: items.length, page: 1, size: 20 })

async function fixture(page: Page, theme: 'light' | 'dark', full = false) {
  const load = { load: 3, maxLoad: 3 }
  const fullCandidates = candidates.map((c) => ({ ...c, ...load }))
  let role: 'ADMIN' | 'WORKER' = 'ADMIN'
  let openRequest = true
  let collaborator = false
  let directoryError = false
  let versionConflict = false
  let enabled = true
  let targetAvailable = true
  let queueAvailable = true
  let queueList = false
  let extendedDirectory = false
  let returned = false
  let secondRequest = false
  let delayedRead = false
  let delayedReadDone = false
  let noticeEnabled = false
  let noticeRead = false
  const writes: { path: string; payload: unknown }[] = []
  const unexpected: string[] = []
  await page.addInitScript((colour) => {
    localStorage.setItem('bx_token', 'task-management-synthetic')
    localStorage.setItem('bx_theme', colour)
  }, theme)
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const url = new URL(route.request().url())
      const path = url.pathname
      const method = route.request().method()
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, message: 'ok', data } })
      const fail = (status: number, code: number, message: string) => route.fulfill({ status, json: { code, message } })
      if (path === '/api/auth/me')
        return ok({
          id: role === 'ADMIN' ? '101' : '201',
          roles: [role],
          permissions: [],
          displayName: '合成用户',
          mustChangePassword: false,
        })
      if (path === '/api/notifications/feed') {
        if (!noticeEnabled) return fail(404, 40401, '合成旧版通知')
        return ok({
          items: [
            {
              id: '601',
              eventKey: 'task-request:51:created',
              type: 'TASK_REQUEST_CREATED',
              targetKind: 'ADMIN_DISPATCH',
              ticketId: '12',
              ticketNo: 'SYN-012',
              caseId: null,
              title: '合成教室灯故障',
              readAt: noticeRead ? createdAt : null,
              createdAt,
              createdSeq: '1',
            },
          ],
          unread: noticeRead ? 0 : 1,
          cursor: noticeRead ? '2' : '1',
          snapshotToken: 'synthetic-task-snapshot',
          nextPageToken: null,
          readGenerationEnabled: true,
        })
      }
      if (path === '/api/notifications/ws-ticket') return ok({ ticket: 'synthetic-task-ticket', expiresIn: 30 })
      if (path === '/api/notifications/changes')
        return ok({
          items:
            noticeRead && url.searchParams.get('after') === '1'
              ? [{ revision: '2', kind: 'READ', noticeId: '601' }]
              : [],
          unread: noticeRead ? 0 : 1,
          nextCursor: noticeRead ? '2' : '1',
          hasMore: false,
          resetRequired: false,
        })
      if (path === '/api/notifications/601/read' && method === 'PUT') {
        writes.push({ path, payload: url.searchParams.get('createdSeq') })
        noticeRead = true
        return ok(null)
      }
      if (path === '/api/notifications' || path === '/api/admin/emergencies/notifications')
        return ok({ items: [], unread: 0 })
      if (path === '/api/admin/users/imports') return ok({ items: [], total: 0 })
      if (path === '/api/profile/me')
        return ok({ displayName: '合成用户', roles: [role], employeeNo: 'SYNTHETIC', hasAvatar: false })
      if (path === '/api/chat/unread') return ok({ enabled: false, items: [] })
      if (path === '/api/emergencies/capability')
        return ok({
          mode: 'PRODUCTION',
          available: true,
          canManage: role === 'ADMIN',
          canDuty: role === 'WORKER',
          canReport: false,
          manualReview: true,
        })
      if (
        path === '/api/tickets/management/capability' ||
        path === '/api/admin/task-requests/capability' ||
        path === '/api/worker/tasks/assignment/capability'
      )
        return ok({ enabled })
      if (path === '/api/tickets/management') {
        if (directoryError) return fail(500, 50001, '合成读取失败')
        const keyword = url.searchParams.get('keyword') ?? ''
        const bucket = url.searchParams.get('bucket')
        const exception = url.searchParams.get('exception')
        const source = extendedDirectory
          ? [
              ...Array.from({ length: 10 }, (_, index) => ({
                ...tickets[1],
                id: String(100 + index),
                ticketNo: `SYN-FILL-${index}`,
                title: `合成追加工单${index}`,
              })),
              ...tickets,
            ]
          : tickets
        const items = source.filter((row) => {
          if (bucket === 'history' && row.status !== 'COMPLETED') return false
          if (bucket === 'active' && row.status === 'COMPLETED') return false
          if (exception && (row.status === 'COMPLETED' || !(row.rework || row.overdue))) return false
          return [row.ticketNo, row.title, row.building, row.assigneeName].some((s) => s.includes(keyword))
        })
        const pageNo = Number(url.searchParams.get('page') ?? 1),
          size = Number(url.searchParams.get('size') ?? 10)
        return ok({
          result: { items: items.slice((pageNo - 1) * size, pageNo * size), total: items.length, page: pageNo, size },
          categories: [{ id: '10', name: '照明' }],
        })
      }
      if (/^\/api\/tickets\/management\/\d+$/.test(path)) {
        const id = path.split('/').at(-1)!
        if (!tickets.some((row) => row.id === id)) return fail(404, 40401, '找不到工单')
        const row = tickets.find((item) => item.id === id)!
        return ok({
          ticket: details(id),
          timeline,
          rework: row.rework,
          overdue: row.overdue,
          dispatchable: id === '11',
          reassignable: id === '12' || id === '14',
        })
      }
      if (path === '/api/files/900') return route.fulfill({ body: png, contentType: 'image/png' })
      if (path === '/api/admin/dispatch/queue')
        return ok({
          items: queueList ? [{ ...tickets[0], category: '照明', reason: 'NO_CANDIDATE' }] : [],
          total: queueList ? 1 : 0,
          size: 15,
        })
      if (path === '/api/admin/dispatch/queue/11')
        return queueAvailable
          ? ok({ ...tickets[0], category: '照明', reason: 'NO_CANDIDATE' })
          : fail(404, 40401, '该工单已不在待派队列')
      if (path === '/api/admin/tickets/11/dispatch-candidates')
        return ok({
          items: [
            {
              workerId: '201',
              name: '合成退回维修工',
              score: 90,
              load: 1,
              maxLoad: 5,
              buildingMatch: true,
              historicalRating: '',
              capacityPoints: 16,
              ratingPoints: 9,
              manualOnly: true,
              ...(full ? { ...load, returned: false } : { returned: true }),
            },
          ],
          reason: 'NO_CANDIDATE',
          version: 1,
        })
      if (path === '/api/admin/tickets/11/dispatch' && method === 'POST') {
        const payload = route.request().postDataJSON()
        writes.push({ path, payload })
        if (payload.workerId) {
          queueAvailable = false
          return ok({ status: 'ASSIGNED', reason: 'MANUAL', workerName: '合成退回维修工' })
        }
        return ok({ status: 'PENDING', reason: 'NO_CANDIDATE' })
      }
      if (path === '/api/admin/dispatch/history') return ok([])
      if (path === '/api/admin/dispatch/workers') return ok({ ...pageRows([]), categories: [], buildings: [] })
      if (path === '/api/admin/task-requests')
        return ok(
          pageRows([
            ...(openRequest ? [request] : []),
            ...(secondRequest
              ? [
                  {
                    ...request,
                    id: '52',
                    ticketId: '14',
                    ticketNo: 'SYN-014',
                    title: '合成维修超时',
                    targetId: '203',
                    targetName: '合成维修丙',
                    type: 'TRANSFER',
                  },
                ]
              : []),
          ]),
        )
      if (path === '/api/admin/task-requests/52')
        return ok({
          ...assignment('14', false),
          request: {
            ...request,
            id: '52',
            ticketId: '14',
            ticketNo: 'SYN-014',
            title: '合成维修超时',
            targetId: '203',
            targetName: '合成维修丙',
            type: 'TRANSFER',
          },
        })
      if (path === '/api/admin/task-requests/51') {
        if (delayedRead) {
          await new Promise((resolve) => setTimeout(resolve, 500))
          delayedReadDone = true
        }
        return ok({
          ...assignment('12', openRequest),
          candidates: targetAvailable ? candidates : candidates.filter((c) => c.id !== '202'),
          ...(full
            ? {
                candidates: fullCandidates,
                request: { ...request, type: 'TRANSFER' },
                requestedWorker: { ...person('合成维修乙'), ...load },
              }
            : {}),
        }).catch(() => undefined)
      }
      if (path === '/api/admin/task-requests/51/decision' && method === 'POST') {
        writes.push({ path, payload: route.request().postDataJSON() })
        if (versionConflict) {
          versionConflict = false
          return fail(409, 40901, '事件版本已变化')
        }
        openRequest = false
        return ok({ status: 'REJECTED', version: 1 })
      }
      if (path === '/api/admin/task-reassignments') return ok(pageRows([dispatchTicket('12'), dispatchTicket('14')]))
      if (path === '/api/admin/task-reassignments/12' || path === '/api/admin/task-reassignments/14') {
        const id = path.split('/').at(-1)!
        if (method === 'POST') {
          writes.push({ path, payload: route.request().postDataJSON() })
          return ok({ status: 'ASSIGNED', version: 2 })
        }
        return ok({ ...assignment(id, openRequest), ...(full ? { candidates: fullCandidates } : {}) })
      }
      if (path === '/api/worker/me/duty') return ok({ onDuty: true, configured: true, version: 1, maxLoad: 5 })
      if (path === '/api/worker/me/emergencies') return ok([])
      if (path === '/api/worker/tasks')
        return ok({
          result: pageRows(
            returned && !collaborator
              ? []
              : [
                  collaborator
                    ? { ...tickets[1], id: '15', ticketNo: 'SYN-015', title: '合成新协办工单', collaborator: true }
                    : { ...tickets[1], collaborator: false },
                ],
          ),
        })
      if (path === '/api/worker/tasks/12') return returned ? fail(404, 40401, '已退回任务') : ok(details('12', false))
      if (path === '/api/worker/tasks/15')
        return ok({ ...details('12', true), id: '15', ticketNo: 'SYN-015', title: '合成新协办工单' })
      if (path === '/api/worker/tasks/12/timeline' || path === '/api/worker/tasks/15/timeline') return ok(timeline)
      if (path === '/api/worker/tasks/12/assignment') return ok(assignment('12', openRequest))
      if (path === '/api/worker/tasks/12/requests' && method === 'POST') {
        writes.push({ path, payload: route.request().postDataJSON() })
        openRequest = true
        return ok(request)
      }
      if (path === '/api/worker/tasks/12/return' && method === 'POST') {
        writes.push({ path, payload: route.request().postDataJSON() })
        openRequest = false
        returned = true
        return ok({ status: 'PENDING', version: 2 })
      }
      if (path === '/api/worker/tasks/15/collaboration/uploads' && method === 'POST') {
        writes.push({ path, payload: url.searchParams.get('version') })
        return ok({ id: '901' })
      }
      if (path === '/api/worker/tasks/15/collaboration/evidence' && method === 'POST') {
        writes.push({ path, payload: route.request().postDataJSON() })
        return ok({ status: 'ASSIGNED', version: 1 })
      }
      // Every unexpected call fails closed; never forward to the real service.
      unexpected.push(method + ' ' + path)
      return route.abort()
    },
  )
  return {
    writes,
    unexpected,
    enableQueueList: () => {
      queueList = true
    },
    setRole: (r: typeof role) => {
      role = r
    },
    setCollaborator: () => {
      collaborator = true
    },
    setError: (e: boolean) => {
      directoryError = e
    },
    setConflict: () => {
      versionConflict = true
    },
    setEnabled: (value: boolean) => {
      enabled = value
    },
    setTargetAvailable: (value: boolean) => {
      targetAvailable = value
    },
    setOpenRequest: (value: boolean) => {
      openRequest = value
    },
    setExtendedDirectory: () => {
      extendedDirectory = true
    },
    enableSecondRequest: () => {
      secondRequest = true
      delayedRead = true
    },
    delayedReadFinished: () => delayedReadDone,
    enableNotice: () => {
      noticeEnabled = true
    },
  }
}
async function shot(page: Page, label: string, theme: string, width: number) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  await expect(page.locator('html')).toHaveAttribute('data-theme', theme)
  await page.waitForFunction(() =>
    Array.from(document.querySelectorAll<HTMLDivElement>('.el-tag')).every((tag) => {
      const style = window.getComputedStyle(tag)
      return style.display === 'none' || Number(style.opacity) >= 0.99
    }),
  )
  const directory = process.env.TASK_SHOTS
  if (!directory) return
  await mkdir(directory, { recursive: true })
  await page.screenshot({
    path: resolve(directory, `${label}-${theme}-${width}.png`),
    fullPage: true,
    animations: 'disabled',
  })
}

for (const width of [1440, 768, 390, 320]) {
  for (const theme of ['light', 'dark'] as const) {
    test(`管理目录、异常及精确调度 ${theme} ${width}`, async ({ page }) => {
      await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
      const f = await fixture(page, theme)
      await page.goto('/admin/tickets')
      const table = page.getByRole('table', { name: '管理员工单列表' })
      await expect(table.getByText('合成教室灯故障')).toBeVisible()
      await expect(table.getByText('已派单', { exact: true })).toBeVisible()
      await expect(table.getByText('已完成', { exact: true })).toBeVisible()
      await expect(table.getByText('已超时', { exact: true })).toBeVisible()
      await expect(table.getByText('曾返工', { exact: true })).toBeVisible()
      await shot(page, 'task-directory-list', theme, width)
      await table
        .getByRole('row')
        .filter({ hasText: '合成教室灯故障' })
        .getByRole('button', { name: '查看详情' })
        .click()
      const detail = page.getByRole('dialog', { name: '工单详情' })
      await expect(detail.getByText('暂无评价')).toBeVisible()
      await expect(detail.getByRole('link', { name: '前往调度' })).toBeVisible()
      await shot(page, 'task-directory-detail', theme, width)
      await detail.getByRole('link', { name: '前往调度' }).click()
      await expect(page.getByText('申请类型：协办')).toBeVisible()
      await shot(page, 'task-approval-detail', theme, width)
      await page.getByRole('button', { name: '驳回' }).click()
      const dialog = page.getByRole('dialog', { name: '驳回调度申请' })
      await expect(dialog.getByRole('button', { name: '确认' })).toBeDisabled()
      await shot(page, 'task-approval-reject-empty', theme, width)
      await dialog.getByRole('textbox', { name: '办理原因' }).fill('合成驳回理由')
      await shot(page, 'task-approval-reject-filled', theme, width)
      f.setConflict()
      await dialog.getByRole('button', { name: '确认' }).click()
      await expect(page.getByText('事件版本已变化')).toBeVisible()
      expect(f.writes).toContainEqual({
        path: '/api/admin/task-requests/51/decision',
        payload: { version: 1, approved: false, reason: '合成驳回理由' },
      })
      await expect(page.getByRole('link', { name: '返回原工单' })).toBeVisible()
      await page.getByRole('link', { name: '返回原工单' }).click()
      await expect(page.getByRole('dialog', { name: '工单详情' }).getByText('合成教室灯故障')).toBeVisible()
      await page.keyboard.press('Escape')
      await expect(page.getByRole('dialog', { name: '工单详情' })).toBeHidden()
      await page.getByRole('button', { name: '异常跟踪' }).click()
      await expect(table.getByText('合成维修超时')).toBeVisible()
      await expect(table.getByText('合成历史返工')).toHaveCount(0)
      await shot(page, 'task-directory-exception', theme, width)
      await page.getByRole('textbox', { name: '搜索工单号、标题、地点或负责人' }).fill('不存在')
      await page.getByRole('button', { name: '搜索', exact: true }).click()
      await expect(page.getByText('没有符合条件的工单')).toBeVisible()
      await shot(page, 'task-directory-empty', theme, width)
      f.setError(true)
      await page.reload()
      await expect(page.getByText('合成读取失败')).toBeVisible()
      await shot(page, 'task-directory-error', theme, width)
      expect(f.unexpected).toEqual([])
    })
  }
  test(`精确调度改派、审批资格及旧版入口 ${width}`, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
    const theme = width === 1440 || width === 390 ? 'dark' : 'light'
    const f = await fixture(page, theme)
    f.enableQueueList()
    await page.goto('/admin/dispatch')
    const tabs = page.getByRole('tablist', { name: '调度视图' })
    await expect(tabs.getByRole('tab')).toHaveCount(4)
    await expect(page.getByText(tickets[0].title, { exact: true }).first()).toBeVisible()
    await shot(page, 'task-dispatch-default', theme, width)
    await tabs.getByRole('tab', { name: '工单改派' }).click()
    await page.getByRole('button', { name: /合成维修超时/ }).click()
    await page.getByRole('button', { name: /选择新负责人/ }).click()
    await page.getByRole('option', { name: /合成维修乙/ }).click()
    await page.getByRole('button', { name: '确认改派' }).click()
    const modal = page.getByRole('dialog', { name: '确认改派工单' })
    await expect(modal.getByRole('button', { name: '确认' })).toBeDisabled()
    await modal.getByRole('textbox', { name: '办理原因' }).fill('合成改派依据')
    await shot(page, 'task-reassign-confirm', theme, width)
    await modal.getByRole('button', { name: '确认' }).click()
    await expect.poll(() => f.writes.some((w) => w.path === '/api/admin/task-reassignments/14')).toBe(true)
    expect(f.writes).toContainEqual({
      path: '/api/admin/task-reassignments/14',
      payload: { version: 1, targetId: '202', reason: '合成改派依据' },
    })
    f.setTargetAvailable(false)
    await page.goto('/admin/dispatch?view=approval&request=51&ticket=12')
    await expect(page.getByText('目标维修工已不满足当前办理条件，不能通过。')).toBeVisible()
    await expect(page.getByRole('button', { name: '通过', exact: true })).toBeDisabled()
    await shot(page, 'task-approval-target-unavailable', theme, width)
    f.setTargetAvailable(true)
    await page.reload()
    await page.getByRole('button', { name: '通过', exact: true }).click()
    const approve = page.getByRole('dialog', { name: '通过调度申请' })
    await expect(approve.getByText('通过后加入协办，当前负责人不变。')).toBeVisible()
    await shot(page, 'task-approval-approve', theme, width)
    await approve.getByRole('button', { name: '确认' }).click()
    await expect.poll(() => f.writes.some((w) => w.path === '/api/admin/task-requests/51/decision')).toBe(true)
    expect(f.writes).toContainEqual({
      path: '/api/admin/task-requests/51/decision',
      payload: { version: 1, approved: true },
    })
    f.setEnabled(false)
    await page.goto('/admin/dispatch')
    await expect(tabs.getByRole('tab')).toHaveCount(2)
    await expect(tabs.getByRole('tab', { name: '工单改派' })).toHaveCount(0)
  })
  test(`维修工发起转派与协办候选边界 ${width}`, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
    const theme = width === 1440 || width === 390 ? 'dark' : 'light'
    const f = await fixture(page, theme)
    f.setRole('WORKER')
    f.setOpenRequest(false)
    await page.goto('/worker/tasks')
    await expect(page.getByText(tickets[1].title, { exact: true }).first()).toBeVisible()
    await shot(page, 'task-worker-default', theme, width)
    await page.goto('/worker/tasks?ticket=12')
    await page.getByRole('button', { name: '调整任务' }).click()
    const modal = page.getByRole('dialog', { name: '调整维修任务' })
    await modal.getByRole('button', { name: /操作：/ }).click()
    await page.getByRole('option', { name: '申请协办' }).click()
    await modal.getByRole('button', { name: /选择目标维修工/ }).click()
    await expect(page.getByRole('option', { name: /合成维修丙/ })).toHaveCount(0)
    await page.getByRole('option', { name: /合成维修乙/ }).click()
    await modal.getByRole('button', { name: /操作：/ }).click()
    await page.getByRole('option', { name: '申请转派' }).click()
    await modal.getByRole('button', { name: /选择目标维修工/ }).click()
    await page.getByRole('option', { name: /合成维修丙/ }).click()
    await expect(modal.getByRole('button', { name: '提交申请' })).toBeDisabled()
    await modal.getByRole('textbox', { name: '调整原因' }).fill('合成申请依据')
    await shot(page, 'task-worker-transfer-request', theme, width)
    await modal.getByRole('button', { name: '提交申请' }).click()
    await expect.poll(() => f.writes.some((w) => w.path === '/api/worker/tasks/12/requests')).toBe(true)
    expect(f.writes).toContainEqual({
      path: '/api/worker/tasks/12/requests',
      payload: { version: 1, type: 'TRANSFER', targetId: '203', reason: '合成申请依据' },
    })
  })
  test(`维修工在办及独立协办材料 ${width}`, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
    const theme = width === 1440 || width === 390 ? 'dark' : 'light'
    const f = await fixture(page, theme)
    f.setRole('WORKER')
    await page.goto('/worker/tasks?ticket=12')
    await expect(page.getByRole('button', { name: '调整任务' })).toBeVisible()
    await page.getByRole('button', { name: '调整任务' }).click()
    const adjust = page.getByRole('dialog', { name: '调整维修任务' })
    await expect(adjust.getByText(/已有申请在审批中/)).toBeVisible()
    await shot(page, 'task-worker-pending', theme, width)
    await adjust.getByRole('button', { name: /操作：/ }).click()
    await page.getByRole('option', { name: '退回待派单' }).click()
    await adjust.getByRole('textbox', { name: '调整原因' }).fill('合成退回理由')
    await expect(adjust.getByRole('button', { name: '确认退回' })).toBeEnabled()
    await adjust.getByRole('button', { name: '确认退回' }).click()
    await expect.poll(() => f.writes.some((write) => write.path === '/api/worker/tasks/12/return')).toBe(true)
    expect(f.writes).toContainEqual({
      path: '/api/worker/tasks/12/return',
      payload: { version: 1, reason: '合成退回理由' },
    })
    await expect(page.getByRole('button', { name: '调整任务' })).toHaveCount(0)
    f.setCollaborator()
    await page.goto('/worker/tasks?ticket=15')
    await expect(page.getByRole('button', { name: '上传协办照片' })).toBeVisible()
    await expect(page.getByRole('button', { name: '调整任务' })).toHaveCount(0)
    await expect(page.getByRole('button', { name: '完成维修' })).toHaveCount(0)
    await page.getByRole('button', { name: '上传协办照片' }).click()
    const collab = page.getByRole('dialog', { name: '上传协办现场照片' })
    await collab.locator('input[type=file]').setInputFiles({ name: '合成照片.png', mimeType: 'image/png', buffer: png })
    await expect(collab.getByRole('button', { name: '提交资料' })).toBeEnabled()
    await shot(page, 'task-worker-collaboration', theme, width)
    await collab.getByRole('button', { name: '提交资料' }).click()
    await expect
      .poll(() => f.writes.some((write) => write.path === '/api/worker/tasks/15/collaboration/evidence'))
      .toBe(true)
    expect(f.writes).toContainEqual({ path: '/api/worker/tasks/15/collaboration/uploads', payload: '1' })
    expect(f.writes).toContainEqual({
      path: '/api/worker/tasks/15/collaboration/evidence',
      payload: { version: 1, photoIds: ['901'] },
    })
  })
}

test('满载时点名派单、审批转派和改派均需确认实际负载', async ({ page }) => {
  const f = await fixture(page, 'light', true)
  f.enableQueueList()
  const confirmedLoad = { load: 3, maxLoad: 3 }
  await page.goto('/admin/dispatch?view=approval&request=51&ticket=12')
  await expect(page.getByRole('button', { name: '通过', exact: true })).toBeEnabled()
  await expect(page.getByText(/超出自动派单上限/)).toHaveCount(0)
  await page.getByRole('button', { name: '通过', exact: true }).click()
  const approve = page.getByRole('dialog', { name: '通过调度申请' })
  await expect(approve.getByText(/超出自动派单上限 1 单/)).toBeVisible()
  await approve.getByRole('button', { name: '确认' }).click()
  await expect
    .poll(() => f.writes[0])
    .toEqual({ path: '/api/admin/task-requests/51/decision', payload: { version: 1, approved: true, confirmedLoad } })
  await page.goto('/admin/dispatch')
  await page.getByRole('tab', { name: '工单改派' }).click()
  await page.getByRole('button', { name: /合成维修超时/ }).click()
  await page.getByRole('button', { name: /选择新负责人/ }).click()
  await page.getByRole('option', { name: /合成维修乙.*已满载/ }).click()
  await page.getByRole('button', { name: '确认改派' }).click()
  const modal = page.getByRole('dialog', { name: '确认改派工单' })
  await expect(modal.getByText(/超出自动派单上限 1 单/)).toBeVisible()
  await modal.getByRole('textbox', { name: '办理原因' }).fill('同楼支援')
  await modal.getByRole('button', { name: '确认' }).click()
  await expect
    .poll(() => f.writes[1])
    .toEqual({
      path: '/api/admin/task-reassignments/14',
      payload: { version: 1, targetId: '202', reason: '同楼支援', confirmedLoad },
    })
  await page.goto('/admin/dispatch?ticket=11')
  const radio = page.getByRole('radio', { name: /已满载/ })
  await expect(radio).not.toBeChecked()
  await radio.check()
  const assign = page.getByRole('button', { name: '派给合成退回维修工' })
  await assign.click()
  const box = page.getByRole('dialog', { name: '确认超限派单' })
  await expect(box.getByText(/超出自动派单上限 1 单/)).toBeVisible()
  await box.getByRole('button', { name: '取消' }).click()
  await expect(box).toBeHidden()
  expect(f.writes).toHaveLength(2)
  await assign.click()
  await box.getByRole('button', { name: '确认派单' }).click()
  await expect
    .poll(() => f.writes[2])
    .toEqual({ path: '/api/admin/tickets/11/dispatch', payload: { version: 1, workerId: '201', confirmedLoad } })
})

test('精确待派深链、本轮已退回人员不可自动推荐', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 940 })
  const f = await fixture(page, 'light')
  await page.goto('/admin/tickets/11')
  await page.getByRole('dialog', { name: '工单详情' }).getByRole('link', { name: '前往调度' }).click()
  await expect(page.getByText('本轮已退回，仅可手动指定')).toBeVisible()
  await expect(page.getByText(/暂无自动推荐人选/)).toHaveCount(0)
  await expect(page.getByRole('radio', { name: /合成退回维修工/ })).not.toBeChecked()
  await shot(page, 'task-queue-manual-only', 'light', 1440)
  await page.getByRole('button', { name: '重试自动派单' }).click()
  await expect.poll(() => f.writes.length).toBe(1)
  expect(f.writes[0]).toEqual({ path: '/api/admin/tickets/11/dispatch', payload: { version: 1 } })
  await page.getByRole('radio', { name: /合成退回维修工/ }).check()
  await page.getByRole('button', { name: '派给合成退回维修工' }).click()
  await expect.poll(() => f.writes.length).toBe(2)
  expect(f.writes[1]).toEqual({ path: '/api/admin/tickets/11/dispatch', payload: { version: 1, workerId: '201' } })
  await expect(page.getByText('该工单已不可查看或不在待派队列。')).toBeVisible()
})

test('目录第二页筛选、精确无待审改派并返回原焦点', async ({ page }) => {
  const f = await fixture(page, 'light')
  f.setExtendedDirectory()
  await page.setViewportSize({ width: 1440, height: 940 })
  await page.goto('/admin/tickets?bucket=active&keyword=合成&page=2&size=10')
  const table = page.getByRole('table', { name: '管理员工单列表' })
  await expect(table.getByText('合成维修超时')).toBeVisible()
  await expect(table.getByText('合成追加工单0')).toHaveCount(0)
  await table.getByRole('row').filter({ hasText: '合成维修超时' }).getByRole('button', { name: '查看详情' }).click()
  await page.getByRole('dialog', { name: '工单详情' }).getByRole('link', { name: '前往调度' }).click()
  await expect(page.getByRole('button', { name: '确认改派' })).toBeVisible()
  await page.getByRole('link', { name: '返回原工单' }).click()
  await expect(page.getByRole('dialog', { name: '工单详情' }).getByText('合成维修超时')).toBeVisible()
  expect(new URL(page.url()).searchParams.get('page')).toBe('2')
  expect(new URL(page.url()).searchParams.get('bucket')).toBe('active')
  expect(new URL(page.url()).searchParams.get('keyword')).toBe('合成')
  await expect(page.getByRole('dialog', { name: '工单详情' }).getByRole('link', { name: '前往调度' })).toBeFocused()
})

test('两申请并发读取和旧确认不会作用到新目标', async ({ page }) => {
  const f = await fixture(page, 'light')
  f.enableSecondRequest()
  await page.goto('/admin/dispatch')
  await page.getByRole('tab', { name: /调度审批/ }).click()
  await page.getByRole('button', { name: /合成教室灯故障/ }).click()
  await page.getByRole('button', { name: /合成维修超时/ }).click()
  await expect(page.getByText('申请类型：转派')).toBeVisible()
  await expect.poll(() => f.delayedReadFinished()).toBe(true)
  await expect(page.getByText('申请类型：转派')).toBeVisible()
  await page.getByRole('button', { name: '驳回' }).click()
  await expect(page.getByRole('dialog', { name: '驳回调度申请' })).toBeVisible()
  await page.goto('/admin/dispatch?view=approval&request=51&ticket=12')
  await expect(page.getByRole('dialog', { name: '驳回调度申请' })).toHaveCount(0)
  await expect(page.getByText('申请类型：协办')).toBeVisible()
  expect(f.writes).toEqual([])
})
test('任务申请通知精确打开申请并在成功读取后标记代际已读', async ({ page }) => {
  const f = await fixture(page, 'light')
  f.enableNotice()
  await page.goto('/admin/tickets')
  await page.getByRole('button', { name: /通知，1 条未读/ }).click()
  await expect(page.getByRole('link', { name: '查看调度审批' })).toBeVisible()
  expect(f.writes).toEqual([])
  await page.getByRole('link', { name: '查看调度审批' }).click()
  await expect(page).toHaveURL(/view=approval/)
  await expect(page.getByText('申请类型：协办')).toBeVisible()
  expect(new URL(page.url()).searchParams.get('request')).toBe('51')
  await expect.poll(() => f.writes.some((w) => w.path === '/api/notifications/601/read')).toBe(true)
  expect(f.writes).toContainEqual({ path: '/api/notifications/601/read', payload: '1' })
})

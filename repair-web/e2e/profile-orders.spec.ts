import { test, expect, type Page } from '@playwright/test'

const completed = new Set(['COMPLETED', 'CANCELLED', 'REJECTED'])
const sample = Array.from({ length: 26 }, (_, i) => ({
  id: String(i + 1),
  title: '合成工单 ' + (i + 1),
  categoryId: '1',
  categoryName: '宿舍设施',
  ticketNo: 'FIXTURE-' + (i + 1),
  building: '测试校区',
  room: '测试室',
  priority: 'NORMAL',
  description: '合成测试数据，不写正式库。',
  createdAt: '2026-12-27T09:00:00Z',
  photographs: [],
  status: i % 2 ? 'PROCESSING' : ['COMPLETED', 'CANCELLED', 'REJECTED'][i % 3],
}))

async function fixture(
  page: Page,
  baseURL: string,
  role: 'WORKER' | 'REPORTER',
  enabled: boolean,
  profileFails = false,
) {
  const calls: { bucket: string | null; page: number; total: number }[] = []
  let profileRequests = 0
  const origin = new URL(baseURL).origin
  await page.addInitScript(() => localStorage.setItem('bx_token', 'profile-fixture'))
  await page.routeWebSocket('**/*', (socket) => socket.close())
  await page.route('**/*', (route) => {
    const url = new URL(route.request().url())
    if (url.origin !== origin) return route.abort()
    const { pathname, searchParams } = url
    if (!pathname.startsWith('/api/')) return route.continue()
    const ok = (data: unknown) => route.fulfill({ json: { code: 0, data, message: 'ok' } })
    const fail = (status: number, message: string) =>
      route.fulfill({ status, json: { code: status * 100 + 1, message } })
    if (route.request().method() !== 'GET') return fail(405, '合成读取专用')
    if (pathname === '/api/auth/me')
      return ok({
        id: 901,
        displayName: '测试人员',
        roles: [role],
        permissions: [],
        mustChangePassword: false,
        ...(enabled ? { profileEnabled: true } : {}),
      })
    if (pathname === '/api/profile/me') {
      profileRequests++
      if (profileFails) return fail(503, '资料暂时不可读')
      return ok({
        displayName: '测试人员',
        roles: [role],
        employeeNo: 'S900',
        personType: 'STUDENT',
        department: '测试学院',
        hasAvatar: false,
      })
    }
    if (pathname === '/api/notifications') return ok({ items: [], unread: 0 })
    if (pathname === '/api/notifications/feed') return fail(404, '旧通知夹具')
    if (pathname === '/api/emergencies/capability') return ok(null)
    if (pathname === '/api/worker/me/duty') return ok({ onDuty: true, configured: true, version: 0, maxLoad: 4 })
    if (pathname === '/api/tickets' || pathname === '/api/worker/tasks') {
      if (role === 'REPORTER') expect(searchParams.get('scope')).toBe('mine')
      const current = Number(searchParams.get('page') || '1')
      const size = Number(searchParams.get('size') || '10')
      const bucket = searchParams.get('bucket')
      const status = searchParams.get('status')
      const rows = sample.filter(
        (row) =>
          (!bucket || (bucket === 'history') === completed.has(row.status)) && (!status || row.status === status),
      )
      calls.push({ bucket, page: current, total: rows.length })
      return ok({
        result: { items: rows.slice((current - 1) * size, current * size), total: rows.length, page: current, size },
        categories: [{ id: '1', name: '宿舍设施' }],
      })
    }
    const detail = pathname.match(/^\/api\/(?:tickets|worker\/tasks)\/(\d+)(\/timeline)?$/)
    if (detail) {
      const row = sample.find((candidate) => candidate.id === detail[1])
      if (!row) return fail(404, '工单不存在')
      return ok(detail[2] ? [] : row)
    }
    return fail(404, '未配置的夹具接口')
  })
  return { calls, profileRequests: () => profileRequests }
}

for (const role of ['REPORTER', 'WORKER'] as const) {
  test('V15 ' + role + ' 在资料暂时不可用时保持历史分桶与跨页', async ({ page, baseURL }) => {
    const records = await fixture(page, baseURL!, role, true, true)
    const active = role === 'WORKER' ? '/worker/tasks' : '/user/orders'
    const history = role === 'WORKER' ? '/worker/me/history' : '/user/me/history'
    await page.goto(active)
    await expect(page.getByText('合成工单 2', { exact: true }).first()).toBeVisible()
    await expect(page.getByText('合成工单 1', { exact: true })).toHaveCount(0)
    expect(records.calls.filter((call) => call.bucket !== 'active')).toEqual([])
    await page.goto(history)
    await expect(page.getByRole('heading', { name: '历史工单', exact: true }).first()).toBeVisible()
    await expect(page.getByText('合成工单 1', { exact: true }).first()).toBeVisible()
    await expect(page.getByText('合成工单 2', { exact: true })).toHaveCount(0)
    await page.getByRole('button', { name: '下一页' }).click()
    await expect(page.getByText('合成工单 23', { exact: true }).first()).toBeVisible()
    await expect(page.getByText('合成工单 1', { exact: true })).toHaveCount(0)
    expect(records.calls).toContainEqual({ bucket: 'history', page: 2, total: 13 })
    await page.goto(role === 'WORKER' ? '/worker/tasks?ticket=1' : '/user/orders/1')
    await expect(page).toHaveURL(/\/me\/history/)
    await expect(page.getByRole('region', { name: '工单详情' }).getByText('合成工单 1', { exact: true })).toBeVisible()
  })
}

test('V14 无 capability 不请求新接口且原列表不藏数据', async ({ page, baseURL }) => {
  const records = await fixture(page, baseURL!, 'REPORTER', false)
  await page.goto('/user/orders')
  await expect(page.getByText('合成工单 1', { exact: true }).first()).toBeVisible()
  expect(records.profileRequests()).toBe(0)
  expect(records.calls).toContainEqual({ bucket: null, page: 1, total: 26 })
  await page.goto('/user/me/history')
  await expect(page.getByText('当前版本暂未开放历史工单。')).toBeVisible()
  expect(records.calls.some((call) => call.bucket === 'history')).toBe(false)
})

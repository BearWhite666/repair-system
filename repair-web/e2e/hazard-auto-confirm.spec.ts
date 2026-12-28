import { expect, test, type Page } from '@playwright/test'

const now = new Date('2026-12-28T04:30:00Z')
const hour = 3_600_000
const completion = new Date(now.getTime() - 24 * hour).toISOString()
const deadline = new Date(now.getTime() + 336 * hour).toISOString()

async function fixture(
  page: Page,
  baseURL: string,
  options: { phase?: 'ROUTING' | 'REVIEW' | 'ALERT'; legacy?: boolean; complete?: boolean } = {},
) {
  const row = {
    id: '9',
    title: '教学楼设备异常',
    ticketNo: 'FIXTURE-9',
    building: '教学楼',
    room: '201',
    categoryId: '1',
    categoryName: '电气设备',
    priority: 'NORMAL',
    status: options.complete ? 'COMPLETED' : 'PENDING_CONFIRM',
    description: '合成测试，仅用于验证自动确认与险情跟踪互不影响。',
    createdAt: new Date(now.getTime() - 48 * hour).toISOString(),
    assigneeName: '测试维修工',
    photographs: [],
    version: 5,
    repairCompletedAt: completion,
    confirmationDueAt: options.legacy ? null : deadline,
    confirmationPaused: options.legacy === true,
    canConfirm: !options.complete,
    ...(options.phase ? { emergencyPhase: options.phase, emergencyCaseId: '96' } : {}),
    ...(options.complete ? { confirmationMethod: 'AUTO', confirmedAt: now.toISOString() } : {}),
  }
  const listBuckets: (string | null)[] = []
  const origin = new URL(baseURL).origin
  await page.clock.setFixedTime(now)
  await page.addInitScript(() => localStorage.setItem('bx_token', 'hazard-auto-confirm-fixture'))
  await page.routeWebSocket('**/*', (socket) => socket.close())
  await page.route('**/*', (route) => {
    const request = route.request()
    const url = new URL(request.url())
    if (url.origin !== origin) return route.abort()
    if (!url.pathname.startsWith('/api/')) return route.continue()
    const ok = (data: unknown) => route.fulfill({ json: { code: 0, data, message: 'ok' } })
    const missing = () => route.fulfill({ status: 404, json: { code: 40401, message: '未配置的合成接口' } })
    if (request.method() !== 'GET') return missing()
    if (url.pathname === '/api/auth/me')
      return ok({
        id: 921,
        displayName: '合成报修人',
        roles: ['REPORTER'],
        permissions: [],
        mustChangePassword: false,
        profileEnabled: true,
      })
    if (url.pathname === '/api/profile/me')
      return ok({ displayName: '合成报修人', roles: ['REPORTER'], personType: 'STUDENT', hasAvatar: false })
    if (url.pathname === '/api/notifications') return ok({ items: [], unread: 0 })
    if (url.pathname === '/api/emergencies/capability')
      return ok({ mode: 'PRODUCTION', available: true, canReport: true, canAttachPhotos: true })
    if (url.pathname === '/api/tickets') {
      const bucket = url.searchParams.get('bucket')
      listBuckets.push(bucket)
      const items = bucket === (options.complete ? 'history' : 'active') ? [row] : []
      return ok({ result: { items, total: items.length, page: 1, size: 10 }, categories: [] })
    }
    if (url.pathname === '/api/tickets/9') return ok(row)
    if (url.pathname === '/api/tickets/9/timeline')
      return ok(
        options.complete
          ? [{ action: 'TICKET_AUTO_CONFIRMED', toStatus: 'COMPLETED', createdAt: now.toISOString() }]
          : [],
      )
    return missing()
  })
  await page.goto('/user/orders/9')
  return { detail: page.getByRole('region', { name: '工单详情' }), listBuckets }
}

test.describe('自动确认与险情独立跟踪（静态夹具）', () => {
  test.beforeEach(({ baseURL }) => {
    const origin = baseURL && new URL(baseURL)
    if (!origin || origin.hostname !== '127.0.0.1' || !origin.port || origin.port === '12636')
      test.skip(true, '仅可使用本机独立静态测试端口')
  })

  for (const phase of ['ROUTING', 'REVIEW', 'ALERT', undefined] as const) {
    test(`待确认 ${phase ?? '普通'} 同一 360 小时截止`, async ({ page, baseURL }, testInfo) => {
      const width = phase === 'ALERT' ? 390 : 1440
      await page.setViewportSize({ width, height: 900 })
      const { detail } = await fixture(page, baseURL!, { phase })
      await expect(detail.getByText('维修完成时间')).toBeVisible()
      await expect(detail.getByText('自动确认时间')).toBeVisible()
      await expect(detail.locator(`time[datetime="${deadline}"]`)).toBeVisible()
      await expect(detail.getByText('剩余 14 天', { exact: true })).toBeVisible()
      await expect(detail.getByText(/自动确认已暂停/)).toHaveCount(0)
      if (phase) {
        await expect(detail.getByRole('status')).toContainText(phase === 'ALERT' ? '险情仍未解除' : '紧急情况仍待核查')
        await expect(detail.getByRole('button', { name: '补充现场情况' })).toBeVisible()
      } else {
        await expect(detail.getByText(/险情仍未解除|紧急情况仍待核查/)).toHaveCount(0)
      }
      await expect(detail.getByRole('button', { name: '维修未解决' })).toBeVisible()
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
      await page.screenshot({ animations: 'disabled', fullPage: true, path: testInfo.outputPath('待确认.png') })
    })
  }

  test('V16 原服务器仍标暂停时不假显示倒计时', async ({ page, baseURL }, testInfo) => {
    const { detail } = await fixture(page, baseURL!, { phase: 'ALERT', legacy: true })
    await expect(detail.getByText('险情尚未解除，自动确认已暂停')).toBeVisible()
    await expect(detail.getByText('自动确认时间')).toHaveCount(0)
    await expect(detail.getByText(/^剩余 /)).toHaveCount(0)
    await page.screenshot({ animations: 'disabled', path: testInfo.outputPath('原版本暂停.png') })
  })

  test('超时完成进入历史仍显示险情并可打开现场补充', async ({ page, baseURL }, testInfo) => {
    await page.setViewportSize({ width: 320, height: 900 })
    const { detail, listBuckets } = await fixture(page, baseURL!, { phase: 'ALERT', complete: true })
    await expect(page).toHaveURL(/\/user\/me\/history/)
    expect(listBuckets).toContain('history')
    await expect(detail.getByText('系统自动确认', { exact: true }).first()).toBeVisible()
    await expect(detail.getByRole('status')).toContainText('险情仍未解除')
    await expect(detail.getByText('自动确认时间')).toHaveCount(0)
    await expect(detail.getByRole('button', { name: '维修未解决' })).toHaveCount(0)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320)
    await page.screenshot({ animations: 'disabled', fullPage: true, path: testInfo.outputPath('历史仍跟踪.png') })
    await detail.getByRole('button', { name: '补充现场情况' }).click()
    await expect(page.getByRole('dialog', { name: '报告紧急情况' })).toBeVisible()
  })
})

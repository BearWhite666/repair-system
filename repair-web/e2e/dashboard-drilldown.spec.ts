import { expect, test, type Page } from '@playwright/test'

const categories = [
  { value: '10', label: '照明' },
  { value: '20', label: '水电' },
]
const title = '工作台聚焦动效与工单真实筛选跳转'

test(title, async ({ page }) => {
  let request = new URLSearchParams()
  await page.addInitScript(() => localStorage.setItem('bx_token', 'dashboard-synthetic'))
  await page.route('**/*', async (route) => {
    const url = new URL(route.request().url())
    if (url.hostname !== '127.0.0.1') return route.abort()
    if (!url.pathname.startsWith('/api/')) return route.continue()
    let data: unknown = []
    switch (url.pathname) {
      case '/api/auth/me':
        data = { id: '1', roles: ['ADMIN'], permissions: ['DASHBOARD_VIEW'], displayName: '合成管理员' }
        break
      case '/api/admin/dashboard/options':
        data = { categories, buildings: [], workers: [] }
        break
      case '/api/admin/dashboard':
        data = {
          total: 3,
          pending: 1,
          processing: 1,
          confirming: 1,
          overdue: 1,
          completedToday: 0,
          avgProcessingHours: 1.5,
          satisfaction: null,
          ratings: [],
          categories: [
            { label: '照明', count: 2 },
            { label: '水电', count: 1 },
          ],
          trend: [
            { label: '2027-01-01', count: 2 },
            { label: '2027-01-02', count: 1 },
          ],
        }
        break
      case '/api/tickets/management/capability':
        data = { enabled: true }
        break
      case '/api/tickets/management':
        request = url.searchParams
        data = {
          result: { total: 0, items: [], page: 1, size: 10 },
          categories: categories.map(({ value, label }) => ({ id: value, name: label })),
        }
        break
    }
    return route.fulfill({ json: { code: 0, data, message: 'ok' } })
  })
  const verifyLanding = async (filters: Record<string, string>, control?: string, tab?: string) => {
    await expect(page).toHaveURL(/\/admin\/tickets\?/)
    await expect.poll(() => Object.fromEntries(request)).toMatchObject(filters)
    if (control) await expect(page.getByRole('button', { name: control, exact: true })).toBeVisible()
    if (tab) await expect(page.getByRole('button', { name: tab, exact: true })).toHaveAttribute('aria-pressed', 'true')
    await expect(page.getByText(/^工作台 ·/)).toHaveCount(0)
  }
  const back = async (p: Page) => {
    await p.goBack()
    await expect(p.locator('.dashboard-card').first()).toBeVisible()
  }
  await page.setViewportSize({ width: 1440, height: 940 })
  await page.goto('/admin/dashboard')
  const card = page.locator('.dashboard-card').nth(1)
  await card.hover()
  await expect
    .poll(() => card.evaluate((element) => new DOMMatrix(getComputedStyle(element).transform).m42))
    .toBeLessThan(-2.7)
  await card.click()
  await verifyLanding({ bucket: 'active', status: 'NEEDS_DISPATCH' }, '工单状态：待派单', '进行中')
  await back(page)
  await page.locator('.dashboard-card').nth(2).click()
  await verifyLanding({ bucket: 'active', status: 'PROCESSING' }, '工单状态：维修中', '进行中')
  await back(page)
  await page.locator('.dashboard-card').nth(3).click()
  await verifyLanding({ bucket: 'active', status: 'PENDING_CONFIRM' }, '工单状态：待确认', '进行中')
  await back(page)
  await page.getByRole('button', { name: /超时工单/ }).click()
  await verifyLanding({ exception: 'overdue_all' }, '异常类型：全部超时（含历史）', '异常跟踪')
  await back(page)
  const legend = page.getByRole('button', { name: '照明 2', exact: true })
  await legend.hover()
  await expect(page.locator('.dashboard-ring-active')).toHaveCount(1)
  await legend.click()
  await verifyLanding({ categoryId: '10' }, '故障分类：照明')
  await back(page)
  const chart = page.getByRole('slider', { name: '每日新增工单' })
  await chart.focus()
  await chart.press('Home')
  await chart.press('Enter')
  await verifyLanding({ from: '2027-01-01', to: '2027-01-01' })
  await back(page)
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await card.hover()
  await expect.poll(() => card.evaluate((element) => getComputedStyle(element).transform)).toBe('none')
})

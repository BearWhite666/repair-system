import { expect, test, type Page } from '@playwright/test'
import { mkdir, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import type { ProductionIncident } from '../src/api/productionEmergencies'

const capability = {
  mode: 'PRODUCTION',
  available: true,
  canManage: true,
  canDuty: false,
  canReport: false,
  manualReview: true,
}
const directory = [
  { id: '201', name: '测试主岗' },
  { id: '202', name: '测试备岗' },
  { id: '203', name: '候选维修工' },
]
const shift = {
  id: '1',
  days: [7],
  start: '23:00',
  end: '02:00',
  primaryId: '201',
  primaryName: '测试主岗',
  primaryEligible: true,
  backupId: '202',
  backupName: '测试备岗',
  backupEligible: true,
  enabled: true,
  version: 1,
}
const notice = {
  id: '501',
  caseId: '99',
  ticketId: '40',
  ticketNo: 'RP-TEST',
  type: 'EMERGENCY_UNCLAIMED',
  read: false,
  createdAt: '2026-12-26T10:00:00Z',
}
const event = {
  id: '99',
  ticket: '40',
  phase: 'REVIEW',
  summary: '无法判断，待核查',
  dutyState: 'UNCLAIMED',
  primaryId: null,
  backup: null,
  owner: null,
  claimant: null,
  level: 2,
  deadline: null,
  version: 1,
  notificationFailed: false,
  claimableCount: 0,
  actions: ['review', 'handover'],
}
function review(incident: object) {
  return {
    incident,
    descriptions: ['测试现场原文'],
    ticket: {
      ticketNo: 'RP-TEST',
      building: '图书馆',
      room: '201',
      category: '照明',
      status: 'PENDING',
      jobState: 'HOLD',
      priority: 0,
      createdAt: '2026-12-26T10:00:00Z',
    },
    history: [],
    receipts: [],
    serverTime: new Date().toISOString(),
  }
}
async function authenticate(page: Page, role: 'ADMIN' | 'WORKER' | 'REPORTER') {
  await page.addInitScript(() => localStorage.setItem('bx_token', 'formal-emergency-fixture'))
  const me = {
    id: role === 'ADMIN' ? '101' : role === 'WORKER' ? '201' : '301',
    roles: [role],
    permissions: [],
    displayName: '隔离测试用户',
    mustChangePassword: false,
  }
  return me
}
async function shot(
  page: Page,
  label: string,
  width: number,
  directory = process.env.EMERGENCY_SHOTS,
  fullPage = width >= 768,
) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  if (directory)
    await page.screenshot({
      path: resolve(directory, label + '-' + width + '.png'),
      fullPage,
      animations: 'disabled',
    })
}

// 仅在采集复验证据时切换视口，结束后恢复原场景尺寸。
async function captureReviewWidths(page: Page, label: string, anchor: ReturnType<Page['locator']>) {
  const target = process.env.EMERGENCY_MATRIX_SHOTS
  const original = page.viewportSize()
  if (!target || !original) return
  try {
    for (const width of [1440, 768, 390, 320]) {
      await page.setViewportSize({ width, height: width < 768 ? 844 : 930 })
      await page.evaluate(() => document.fonts.ready.then(() => undefined))
      await expect(anchor).toBeVisible()
      await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
      await shot(page, label, width, target, true)
    }
  } finally {
    await page.setViewportSize(original)
  }
}

async function checkAdminLayout(page: Page, width: number, content: string) {
  const main = page.locator('main:has(> header h1)')
  const padding = width < 768 ? '16px' : width > 1320 ? '46px' : '26px'
  for (const edge of ['top', 'left', 'right']) await expect(main).toHaveCSS('padding-' + edge, padding)
  const title = await main.locator('h1').boundingBox()
  const body = await main.locator(content).boundingBox()
  expect(body!.x).toBeCloseTo(title!.x, 0)
  if (width > 1320) {
    await expect(page.locator('#admin-sidebar')).toHaveAttribute('data-expanded', 'true')
    const actions = await main.locator('.page-actions').boundingBox()
    expect(actions!.y).toBeCloseTo(title!.y, 0)
    expect(actions!.x + actions!.width).toBeCloseTo(body!.x + body!.width, 0)
  }
}

for (const width of [1672, 390]) {
  test('险情核查工作台按进度分组并连续处理 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 941 })
    const me = { ...(await authenticate(page, 'ADMIN')), displayName: '系统管理员' }
    const photos = ['1', '2'].map((id) => ({ id, url: `/api/files/${id}`, name: `现场照片 ${id}` }))
    const cases = [
      {
        id: '99',
        building: '宿舍 B 栋',
        room: '102',
        category: '电气维修',
        ticketNo: 'RP20261226-102',
        createdAt: '2026-12-26T02:32:00Z',
        description:
          '刚才给电脑充电时，靠窗的插座突然冒烟了，还有一股烧焦的味道。现在已经拔掉插头，麻烦尽快过来看一下。',
        descriptionExcerpt: '插座冒烟，有焦糊味',
        aiSummary: '插座冒烟并伴有焦糊味，可能存在电气火灾风险。',
      },
      {
        id: '100',
        building: '教学楼 A 栋',
        room: '301',
        category: '水电维修',
        ticketNo: 'RP20261226-101',
        createdAt: '2026-12-26T02:18:00Z',
        description: '教室的天花板持续漏水，已经接了一盆水。',
        descriptionExcerpt: '天花板持续漏水',
        aiSummary: null,
      },
      {
        id: '102',
        building: '图书馆',
        room: '二楼',
        category: '水电维修',
        ticketNo: 'RP20261226-098',
        createdAt: '2026-12-26T01:46:00Z',
        description: '二楼阅览区天花板持续漏水，积水已经靠近地面插座。',
        descriptionExcerpt: '二楼阅览区天花板持续漏水，积水已靠近地面插座。',
        aiSummary: null,
      },
      ...(width < 768
        ? [
            {
              id: '101',
              building: '学生公寓',
              room: '103',
              category: '门窗维修',
              ticketNo: 'RP20261226-097',
              createdAt: '2026-12-26T01:30:00Z',
              description: '门口玻璃发现大面积裂纹。',
              descriptionExcerpt: '门口玻璃发现大面积裂纹。',
              aiSummary: null,
            },
          ]
        : []),
    ]
    const overview = cases.map((item, index): ProductionIncident & (typeof cases)[number] => ({
      ...event,
      ...item,
      ticket: String(40 + index),
      summary: item.descriptionExcerpt,
      phase: index < 2 ? 'REVIEW' : 'ALERT',
      confirmed: item.id === '102',
      dutyState: 'CLAIMED',
      owner: '201',
      ownerName: '测试主岗',
      ticketStatus: 'PENDING',
      jobState: item.id === '102' ? 'READY' : 'HOLD',
      assigneeName: null,
      assignedAt: null,
      actions: item.id === '102' ? ['correct', 'review', 'handover'] : item.id === '101' ? ['claim'] : ['review'],
    }))
    const submissions: unknown[] = []
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const path = new URL(route.request().url()).pathname
        const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
        if (path === '/api/auth/me') return ok(me)
        if (path === '/api/emergencies/capability') return ok(capability)
        if (path === '/api/admin/emergencies/notifications' || path === '/api/notifications')
          return ok({ items: [], unread: 0 })
        if (path === '/api/files/1' || path === '/api/files/2') {
          const fixtureDirectory = process.env.EMERGENCY_REVIEW_PHOTOS
          if (fixtureDirectory) {
            return route.fulfill({ contentType: 'image/png', path: resolve(fixtureDirectory, `${path.slice(-1)}.png`) })
          }
          return route.fulfill({
            contentType: 'image/webp',
            path: fileURLToPath(
              new URL(
                path.endsWith('/1') ? '../src/assets/campus-day.webp' : '../src/assets/campus-night.webp',
                import.meta.url,
              ),
            ),
          })
        }
        if (path === '/api/admin/emergencies') {
          const active = overview.filter((entry) => entry.phase !== 'NORMAL')
          return ok([
            ...active.filter((entry) => entry.phase === 'REVIEW'),
            ...active.filter((entry) => entry.phase === 'ALERT'),
          ])
        }
        const incident = overview.find(
          (entry) =>
            path === `/api/admin/emergencies/${entry.id}` || path === `/api/admin/emergencies/${entry.id}/review`,
        )
        if (!incident) return route.abort()
        const {
          building,
          room,
          category,
          ticketNo,
          createdAt,
          description,
          ticketStatus: status,
          jobState,
          assigneeName,
          assignedAt,
        } = incident
        if (route.request().method() === 'GET') {
          return ok({
            ...review(incident),
            descriptions: [description],
            ticket: {
              ...review(incident).ticket,
              ticketNo,
              building,
              room,
              category,
              createdAt,
              description,
              status,
              jobState,
              assigneeName,
              assignedAt,
            },
            history:
              incident.id === '102'
                ? [
                    { version: 3, action: 'CONFIRM', reason: '现场核查已完成', actor: 101, at: '2026-12-26T02:02:00Z' },
                    { version: 1, action: 'REGISTER', reason: '', actor: 301, at: createdAt },
                  ]
                : [],
            photos: incident.id === '99' ? photos : [],
          })
        }
        const { outcome, reason, version } = route.request().postDataJSON()
        submissions.push({ id: incident.id, outcome, reason, version })
        if (outcome === 'HAZARD') {
          Object.assign(incident, {
            phase: 'ALERT',
            confirmed: true,
            jobState: 'READY',
            actions: ['correct', 'review', 'handover'],
            version: 2,
          })
        } else {
          Object.assign(incident, { phase: 'NORMAL', dutyState: 'CLOSED', actions: [], version: 2 })
        }
        return ok(incident)
      },
    )

    async function workstationShot(label: string) {
      if (process.env.EMERGENCY_REVIEW_SHOTS) await page.evaluate(() => window.scrollTo(0, 0))
      await shot(page, label, width, process.env.EMERGENCY_REVIEW_SHOTS ?? '', false)
    }
    await page.goto('/admin/emergencies')
    const list = page.getByRole('region', { name: '险情列表' })
    const details = page.getByRole('region', { name: '险情详情' })
    const row = (building: string) => list.getByRole('button', { name: new RegExp(building) })
    await expect(list.getByRole('heading', { name: /待我核查/ })).toBeVisible()
    await checkAdminLayout(page, width, '.emergency-workspace')
    await expect(page.locator('h1 .directory-count')).toHaveText(String(overview.length))
    await expect(list.getByRole('heading', { name: /等待维修完成/ })).toBeVisible()
    const allRows = row('宿舍 B 栋').or(row('教学楼 A 栋')).or(row('图书馆')).or(row('学生公寓'))
    const other = width < 768 ? [/学生公寓/] : []
    if (width < 768) await expect(list.getByRole('heading', { name: /其他在办险情/ })).toBeVisible()
    await expect(allRows).toHaveText([/宿舍 B 栋/, /教学楼 A 栋/, ...other, /图书馆/])
    if (width < 768) await workstationShot('workbench-list')
    if (width === 1672) await captureReviewWidths(page, 'admin-default', list)
    await row('宿舍 B 栋').click()
    await expect(details.getByText('AI 概述', { exact: true })).toBeVisible()
    await expect(details.getByText(cases[0].aiSummary!)).toBeVisible()
    await expect(details.getByText(cases[0].description, { exact: true })).toBeVisible()
    await expect(details.getByRole('img', { name: /现场照片/ })).toHaveCount(2)
    await expect
      .poll(async () =>
        details
          .getByRole('img', { name: /现场照片/ })
          .evaluateAll((images) => images.every((img) => (img as HTMLImageElement).naturalWidth > 0)),
      )
      .toBe(true)
    const ai = await details.getByText('AI 概述', { exact: true }).boundingBox()
    const original = await details.getByText('报修原文', { exact: true }).boundingBox()
    expect(ai!.y).toBeLessThan(original!.y)
    await workstationShot('workbench-pending')
    const photo = details.getByRole('button', { name: '查看现场照片 1' })
    await photo.focus()
    await page.keyboard.press('Enter')
    const preview = page.locator('.el-image-viewer__wrapper')
    await expect(preview).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(preview).toBeHidden()
    await details.getByRole('button', { name: '排除险情', exact: true }).click()
    const exclude = page.getByRole('dialog', { name: '排除险情' })
    await expect(exclude.getByLabel('核查备注（选填）')).toHaveValue('')
    await expect(exclude.getByRole('button', { name: '确认排除', exact: true })).toBeInViewport()
    await workstationShot('workbench-exclude')
    await exclude.getByRole('button', { name: '取消', exact: true }).click()
    await details.getByRole('button', { name: '确认险情', exact: true }).click()
    const confirm = page.getByRole('dialog', { name: '确认险情' })
    await expect(confirm.getByLabel('核查备注（选填）')).toHaveValue('')
    await expect(confirm.getByRole('button', { name: '确认险情', exact: true })).toBeInViewport()
    await workstationShot('workbench-confirm')
    await confirm.getByRole('button', { name: '取消', exact: true }).click()

    Object.assign(
      overview.find((incident) => incident.id === '102')!,
      {
        ticketStatus: 'PROCESSING',
        jobState: 'ASSIGNED',
        assigneeName: '陈志远',
        assignedAt: '2026-12-26T02:08:00Z',
      },
    )
    if (width < 768) await page.getByRole('button', { name: '返回事件列表' }).click()
    await row('图书馆').click()
    await expect(details.getByText('等待维修完成')).toBeVisible()
    await expect(details.getByText(/陈志远/).first()).toBeVisible()
    await expect(details.locator('[aria-current="step"]')).toHaveText('维修中')
    await expect(details.getByRole('heading', { name: '处理记录' })).toBeVisible()
    await workstationShot('workbench-confirmed')
    await details.getByRole('button', { name: /核查下一条/ }).click()
    await expect(page).toHaveURL(/event=99/)
    await details.getByRole('button', { name: '确认险情', exact: true }).click()
    await expect(confirm.getByLabel('核查备注（选填）')).toHaveValue('')
    await confirm.getByRole('button', { name: '确认险情', exact: true }).click()
    await expect(confirm).toBeHidden()
    await expect(page).toHaveURL(/event=100/)
    const toast = page.locator('.el-message--success').filter({ hasText: '已确认险情' })
    await expect(toast).toBeVisible()
    await expect(toast).toHaveCSS('position', 'fixed')
    await expect(toast).toBeHidden({ timeout: 6000 })
    await expect(details.getByText(cases[1].description, { exact: true })).toBeVisible()
    await expect(details.getByText('暂无 AI 概述，请核对报修原文。')).toBeVisible()
    await details.getByRole('button', { name: '排除险情', exact: true }).click()
    await expect(exclude.getByLabel('核查备注（选填）')).toHaveValue('')
    await exclude.getByRole('button', { name: '确认排除', exact: true }).click()
    await expect(exclude).toBeHidden()
    await expect(page).toHaveURL(/\/admin\/emergencies$/)
    if (width < 768) await expect(list).toBeVisible()
    await expect(row('教学楼 A 栋')).toHaveCount(0)
    await expect(list.getByText('暂无待核查险情')).toBeVisible()
    await expect(page.locator('.el-message--success')).toHaveText('已排除险情')
    await workstationShot('empty-review')
    await expect(allRows).toHaveText([...other, /宿舍 B 栋/, /图书馆/])
    await row('宿舍 B 栋').click()
    await expect(details.getByText('等待维修完成')).toBeVisible()
    await expect(details.getByText('优先排队中', { exact: true })).toBeVisible()
    await expect(details.getByText(cases[0].description, { exact: true })).toHaveCount(0)
    await details.getByRole('button', { name: '查看报修原文' }).click()
    await expect(details.getByText(cases[0].description, { exact: true })).toBeVisible()
    expect(submissions).toEqual([
      { id: '99', outcome: 'HAZARD', reason: '', version: 1 },
      { id: '100', outcome: 'NORMAL', reason: '', version: 1 },
    ])
  })
}

for (const width of [1440, 768, 390, 320]) {
  test('正式值班表、跨午夜班次与可达编辑 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 960 })
    const me = await authenticate(page, 'ADMIN')
    let saves = 0
    let fullWeek = false
    let current = { ...shift }
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const url = new URL(route.request().url())
        const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
        if (url.pathname === '/api/auth/me') return ok(me)
        if (url.pathname === '/api/emergencies/capability') return ok(capability)
        if (url.pathname === '/api/admin/emergencies/notifications' || url.pathname === '/api/notifications')
          return ok({ items: [], unread: 0 })
        if (url.pathname === '/api/admin/dispatch/duty/workers') return ok(directory)
        if (url.pathname === '/api/admin/dispatch/duty' && route.request().method() === 'GET') {
          if (fullWeek) {
            const daily = { ...shift, days: [1, 2, 3, 4, 5, 6, 7], primaryName: '林知夏' }
            return ok({
              items: [
                { ...daily, start: '08:00', end: '20:00', backupName: '周文清' },
                { ...daily, id: '2', start: '20:00', end: '08:00', backupName: '何知夏' },
              ],
              total: 2,
              page: 1,
              size: 50,
              gaps: [],
              zone: 'Asia/Shanghai',
            })
          }
          const pageNo = Number(url.searchParams.get('page') || 1)
          return ok({
            items:
              pageNo === 1
                ? [current, ...Array.from({ length: 9 }, (_, i) => ({ ...shift, enabled: false, id: String(i + 2) }))]
                : [{ ...shift, days: [1, 2, 3, 4, 5, 6, 7], start: '08:00', end: '20:00', id: '11' }],
            total: 11,
            page: pageNo,
            size: 10,
            gaps: [{ day: 1, start: '02:00', end: '08:00' }],
            zone: 'Asia/Shanghai',
          })
        }
        if (url.pathname === '/api/admin/dispatch/duty/1' && route.request().method() === 'PUT') {
          saves++
          const input = route.request().postDataJSON()
          expect(input).toMatchObject({
            days: [7],
            start: '23:00',
            end: '02:00',
            primaryId: '203',
            backupId: '202',
            version: 1,
          })
          if (saves === 1)
            return route.fulfill({
              status: 409,
              json: { code: 40901, message: 'DUTY_OVERLAP: 该值班时段与现有班次重叠' },
            })
          current = { ...current, primaryId: '203', primaryName: '候选维修工', version: 2 }
          return ok(current)
        }
        return route.abort()
      },
    )
    await page.goto('/admin/dispatch/duty')
    await expect(page.getByRole('heading', { name: '值班安排' })).toBeVisible()
    await expect(page.getByRole('table', { name: '值班班次' })).toBeVisible()
    await expect(page.getByText(/存在 1 段双岗覆盖缺口/)).toBeVisible()
    const grid = page.getByRole('table', { name: '值班班次' })
    await expect(grid.getByRole('columnheader')).toHaveCount(8)
    await expect(grid.locator('.tick')).toHaveCount(13)
    await expect(grid.getByRole('button', { name: /次日02:00/ })).toHaveCount(2)
    await expect(grid.getByRole('button', { name: /08:00–20:00/ })).toHaveCount(7)
    await expect(grid.locator('tbody tr').first().locator('td').first()).toContainText('测试备岗')
    await expect(grid.locator('tbody tr').last().locator('td').last()).toContainText('测试主岗')
    await shot(page, 'duty-table', width)
    const button = page.getByRole('button', { name: /编辑 周日 班次/ }).first()
    if (width < 768) await expect(button).toBeInViewport()
    await button.scrollIntoViewIfNeeded()
    await expect(button).toBeInViewport()
    await button.click()
    const dialog = page.getByRole('dialog', { name: '编辑值班班次' })
    await expect(dialog).toBeVisible()
    await expect(dialog.getByRole('heading', { name: '编辑值班班次' })).toBeInViewport()
    await expect(dialog.locator('.el-dialog__headerbtn')).toBeInViewport()
    await expect(dialog.getByRole('button', { name: '保存', exact: true })).toBeInViewport()
    await expect(dialog.getByRole('checkbox', { name: '周日' })).toBeChecked()
    await expect(dialog.getByLabel('开始时间')).toHaveValue('23:00')
    await expect(dialog.getByLabel('结束时间')).toHaveValue('02:00')
    await dialog.getByRole('button', { name: /选择主岗/ }).click()
    const candidate = page.getByRole('option', { name: '候选维修工' })
    await expect(candidate).toBeVisible()
    const box = await candidate.boundingBox()
    expect(box).not.toBeNull()
    expect(box!.x).toBeGreaterThanOrEqual(0)
    expect(box!.x + box!.width).toBeLessThanOrEqual(width + 1)
    await candidate.click()
    await shot(page, 'duty-editor', width)
    await dialog.getByRole('button', { name: '保存', exact: true }).click()
    await expect(dialog.getByRole('alert')).toContainText('重叠')
    await expect(dialog.getByRole('button', { name: /候选维修工/ })).toBeVisible()
    await dialog.getByRole('button', { name: '保存', exact: true }).click()
    await expect(dialog).toBeHidden()
    await expect(page.locator('.el-message--success').filter({ hasText: '值班安排已保存' })).toBeVisible()
    expect(saves).toBe(2)
    await page.getByText(/已停用班次/).click()
    await expect(page.locator('details button')).toHaveCount(9)
    fullWeek = true
    await page.reload()
    await expect(grid.locator('.shift')).toHaveCount(21)
    await checkAdminLayout(page, width, '.week-scroll')
    const geometry = await grid.evaluate((table) => {
      const ticks = [...table.querySelectorAll('.tick')].map((el) => el.getBoundingClientRect())
      const heights = ticks.map((rect) => rect.height)
      const edges = [ticks[0].top, ...[4, 10].map((i) => ticks[i].top + ticks[i].height / 2), ticks[12].bottom]
      const errors = [...table.querySelectorAll('.shift')].map((el, i) => {
        const rect = el.getBoundingClientRect()
        const band = Math.floor(i / 7)
        return Math.max(Math.abs(rect.top - edges[band]), Math.abs(rect.bottom - edges[band + 1]))
      })
      return [Math.max(...heights) - Math.min(...heights), Math.max(...errors)]
    })
    expect(Math.max(...geometry)).toBeLessThanOrEqual(1)
    await expect(grid.locator('.shift').filter({ hasText: '周文清' })).toHaveCount(7)
    await shot(page, 'week', width)
    if (width === 1440) {
      const cards = grid.locator('.shift-card')
      const card = cards.nth(7)
      const top = await card.evaluate((el) => el.getBoundingClientRect().top)
      const previous = await cards.first().evaluate((el) => el.getBoundingClientRect().bottom)
      expect(top - previous).toBeCloseTo(8, 0)
      await card.hover()
      const offset = () => card.evaluate((el) => el.getBoundingClientRect().top)
      await expect.poll(offset).toBeCloseTo(top - 4, 0)
      await shot(page, 'week-hover', width)
      await page.mouse.move(0, 0)
      await expect.poll(offset).toBeCloseTo(top, 0)
      await grid.locator('.shift').nth(6).focus()
      await page.keyboard.press('Tab')
      await expect.poll(offset).toBeCloseTo(top - 4, 0)
    }
  })
}

test('跨页管理员通知按真实 caseId 打开险情且保留导入通知', async ({ page }) => {
  const me = await authenticate(page, 'ADMIN')
  const unselected = { ...event, id: '98', ticket: '41', building: '教学楼', room: '102' }
  let requested = ''
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const path = new URL(route.request().url()).pathname
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
      if (path === '/api/auth/me') return ok(me)
      if (path === '/api/emergencies/capability') return ok(capability)
      if (path === '/api/admin/categories') return ok({ items: [], total: 0, page: 1, size: 10 })
      if (path.includes('/admin/users/import')) return ok({ items: [], total: 0 })
      // 跨页险情通知沿用 V10 合成夹具，新 feed 404 后仍须精确读取旧通知合同。
      if (path === '/api/notifications/feed')
        return route.fulfill({ status: 404, json: { code: 40401, message: 'feed not installed' } })
      if (path === '/api/admin/emergencies/notifications')
        return ok({ items: [notice, { ...notice, id: '502', caseId: '88' }], unread: 2 })
      if (path === '/api/notifications')
        return ok({ items: [notice, { ...notice, id: '502', caseId: '88' }], unread: 2 })
      if (path === '/api/admin/emergencies') return ok([event, unselected])
      if (path === '/api/admin/emergencies/99') {
        requested = '99'
        return ok(review(event))
      }
      return route.abort()
    },
  )
  await page.goto('/admin/categories')
  await page.getByRole('button', { name: /通知，2 条未读/ }).click()
  await expect(page.getByRole('dialog', { name: '通知' }).locator('.el-dialog__footer')).toHaveCount(0)
  await expect(page.getByRole('dialog', { name: '通知' }).getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
  await shot(page, 'notifications', 1280)
  await page
    .getByRole('listitem')
    .filter({ hasText: '险情无人接管 · #99' })
    .getByRole('link', { name: '查看险情' })
    .click()
  await expect(page).toHaveURL(/event=99/)
  await expect(page.getByText('测试现场原文')).toBeVisible()
  // 全局红色条幅已删除，未选中的无人接管事件只保留紧凑行状态。
  await expect(page.getByText(/本页 .*起险情无人接管/)).toHaveCount(0)
  await expect(
    page
      .getByRole('region', { name: '险情列表' })
      .getByRole('button', { name: /事件 #98/ })
      .getByText('无人接管', { exact: true }),
  ).toBeVisible()
  await page.getByRole('region', { name: '险情详情' }).getByText('无人接管', { exact: true }).hover()
  await expect(page.getByText(/暂无可接管值班人员/)).toBeVisible()
  await page.mouse.move(1, 1)
  expect(requested).toBe('99')
  await expect(page.getByText('推进 90 秒')).toHaveCount(0)
  await expect(page.getByText('模拟释放容量')).toHaveCount(0)
  await expect(page.getByText('暂无等待维修完成的险情')).toBeVisible()
  await shot(page, 'unclaimed', 1280)
  await captureReviewWidths(page, 'unclaimed', page.getByText('测试现场原文'))
  const confirmed = {
    ...event,
    phase: 'ALERT',
    confirmed: true,
    summary: '人工核实为险情',
    dutyState: 'CLAIMED',
    owner: '201',
    ownerName: '林知夏',
    actions: ['correct'],
  }
  await page.route('**/api/admin/emergencies/99', (route) =>
    route.fulfill({
      json: {
        code: 0,
        data: {
          ...review(confirmed),
          ticket: { ...review(confirmed).ticket, jobState: 'READY', priority: 1 },
          history: ['CONFIRM', 'CLAIM', 'REGISTER', 'REMIND', 'REMIND', 'REMIND'].map((action, i) => ({
            action,
            version: 6 - i,
            reason: i ? '' : '现场核查发现漏水',
            actor: 201,
            at: notice.createdAt,
          })),
        },
      },
    }),
  )
  await page.route('**/api/admin/emergencies?*', (route) =>
    route.fulfill({ json: { code: 0, data: [confirmed, { ...event, id: '100' }] } }),
  )
  await page.getByRole('button', { name: '刷新', exact: true }).last().click()
  await expect(page.getByRole('region', { name: '险情列表' }).getByText('已确认险情', { exact: true })).toBeVisible()
  await expect(page.getByRole('region', { name: '险情详情' }).getByText('等待维修完成')).toBeVisible()
  await expect(page.getByRole('dialog', { name: '通知' })).toBeHidden()
  await expect(page.getByRole('region', { name: '险情列表' }).getByText('站内通知', { exact: true })).toHaveCount(0)
  await shot(page, 'confirmed', 1280)
  await page.getByRole('button', { name: /查看更早记录/ }).click()
  await expect(page.getByText('持续提醒（3次）', { exact: true })).toHaveCount(1)
  await expect(page.getByText('持续提醒', { exact: true })).toHaveCount(0)
})

test('移动端工作台本人接管及错误可见', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const me = await authenticate(page, 'WORKER')
  let claimed = false,
    fail = false,
    unclaimed = false
  const own = {
    ...event,
    primaryId: '201',
    backup: '202',
    owner: '202',
    ownerName: '测试备岗',
    dutyState: 'BACKUP',
    claimableCount: 2,
    actions: ['claim'],
    deadline: new Date(Date.now() + 120000).toISOString(),
  }
  const unclaimedOwn = { ...own, dutyState: 'UNCLAIMED', owner: null, ownerName: null, deadline: null, level: 2 }
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const path = new URL(route.request().url()).pathname
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
      if (path === '/api/auth/me') return ok(me)
      if (path === '/api/emergencies/capability') return ok({ ...capability, canManage: false, canDuty: true })
      if (path === '/api/worker/me/duty') return ok({ onDuty: false, configured: false, version: -1, maxLoad: 5 })
      if (path === '/api/worker/tasks') return ok({ result: { items: [], total: 0, size: 10, page: 1 } })
      if (path === '/api/notifications') return ok({ items: [], unread: 0 })
      if (path === '/api/worker/me/emergencies')
        return fail
          ? route.fulfill({ status: 500, json: { code: 50001, message: '读取失败' } })
          : ok([
              claimed
                ? {
                    ...own,
                    dutyState: 'CLAIMED',
                    owner: '201',
                    ownerName: '测试主岗',
                    claimant: '201',
                    deadline: null,
                    claimableCount: 0,
                    actions: ['review', 'handover'],
                  }
                : unclaimed
                  ? unclaimedOwn
                  : own,
            ])
      if (path === '/api/admin/emergencies/99')
        return ok(
          review(
            claimed
              ? {
                  ...own,
                  dutyState: 'CLAIMED',
                  owner: '201',
                  ownerName: '测试主岗',
                  claimant: '201',
                  deadline: null,
                  claimableCount: 0,
                  actions: ['review', 'handover'],
                }
              : unclaimed
                ? unclaimedOwn
                : own,
          ),
        )
      if (path === '/api/admin/emergencies/99/claim') {
        claimed = true
        expect(route.request().postDataJSON().version).toBe(1)
        return ok({ ...own, dutyState: 'CLAIMED', owner: '201', claimant: '201', claimableCount: 0 })
      }
      return route.abort()
    },
  )
  await page.goto('/duty/emergencies')
  await expect(page).toHaveURL(/\/duty\/emergencies$/)
  const list = page.getByRole('region', { name: '险情列表' })
  await expect(list.getByText('备岗待接管', { exact: true })).toBeVisible()
  await captureReviewWidths(page, 'duty-default', list)
  await page.goto('/worker/tasks')
  // 用户已确认移除重复的任务页值班横幅；保留实际菜单入口及原事件接管链路。
  await expect(page.getByRole('region', { name: '险情值班任务' })).toHaveCount(0)
  await page.getByRole('button', { name: '打开导航' }).click()
  await page.getByRole('navigation', { name: '移动端维修导航' }).getByRole('link', { name: '险情值班' }).click()
  await expect(page).toHaveURL(/\/duty\/emergencies$/)
  await expect(list.getByText('备岗待接管', { exact: true })).toBeVisible()
  await list.getByRole('button', { name: /事件 #99/ }).click()
  await expect(page).toHaveURL(/\/duty\/emergencies\?event=99/)
  await expect(page.getByText('当班主岗和备岗均可接管')).toHaveCount(0)
  const backupDetail = page.getByRole('region', { name: '险情详情' })
  const backupClaim = backupDetail
    .getByRole('heading', { level: 2 })
    .locator('..')
    .getByRole('button', { name: '接管事件' })
  await expect(backupClaim).toBeVisible()
  await expect(backupDetail.getByRole('button', { name: '接管事件' })).toHaveCount(1)
  await captureReviewWidths(page, 'duty-detail', backupClaim)
  unclaimed = true
  await page.getByRole('button', { name: '刷新', exact: true }).click()
  const detail = page.getByRole('region', { name: '险情详情' })
  const claimInHeading = detail
    .getByRole('heading', { level: 2 })
    .locator('..')
    .getByRole('button', { name: '接管事件' })
  await expect(claimInHeading).toBeVisible()
  await expect(detail.getByRole('button', { name: '接管事件' })).toHaveCount(1)
  await expect(detail.getByText(/当前提醒对象：/)).toHaveCount(0)
  await expect(detail.getByText(/持续提醒管理员/)).toHaveCount(0)
  await claimInHeading.click()
  await expect(page.getByText('已接管险情，此操作不代表维修接单。')).toBeVisible()
  await expect(page.getByRole('button', { name: '排除险情' })).toBeVisible()
  await shot(page, 'worker-claimed', 390)
  await captureReviewWidths(page, 'claimed', page.getByRole('button', { name: '排除险情' }))
  fail = true
  await page.goto('/duty/emergencies')
  await expect(page.getByRole('alert').filter({ hasText: '读取失败' })).toBeVisible()
})

test('管理员通知投递异常复用错误链路且不重复弹出', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 })
  const me = await authenticate(page, 'ADMIN')
  let notificationFailed = true
  const incident = () => ({ ...event, notificationFailed })
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const path = new URL(route.request().url()).pathname
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
      if (path === '/api/auth/me') return ok(me)
      if (path === '/api/emergencies/capability') return ok(capability)
      if (path === '/api/notifications' || path === '/api/admin/emergencies/notifications')
        return ok({ items: [], unread: 0 })
      if (path === '/api/admin/emergencies') return ok([incident()])
      if (path === '/api/admin/emergencies/99') return ok(review(incident()))
      return route.abort()
    },
  )
  await page.goto('/admin/emergencies?event=99')
  const notice = page.getByRole('complementary', { name: '错误处理' })
  const refresh = page.getByRole('button', { name: '刷新', exact: true })
  const detail = page.getByRole('region', { name: '险情详情' })
  await expect(notice.getByRole('alert')).toHaveText('通知投递异常')
  await expect(notice.getByText('险情 #99，请直接联系值班人员。')).toBeVisible()
  await expect(notice.getByRole('button', { name: '复制错误编号' })).toHaveCount(0)
  await expect(detail.getByText('通知投递异常，请直接联系值班人员。')).toHaveCount(0)
  await expect(page.locator('.el-message').filter({ hasText: '通知投递异常' })).toHaveCount(0)
  await refresh.click()
  await expect(notice).toHaveCount(1)
  await notice.getByRole('button', { name: '关闭' }).click()
  await refresh.click()
  await expect(notice).toHaveCount(0)
  notificationFailed = false
  const restored = page.waitForResponse((response) => new URL(response.url()).pathname === '/api/admin/emergencies/99')
  await refresh.click()
  await restored
  await expect(detail).toBeVisible()
  notificationFailed = true
  await refresh.click()
  await expect(notice.getByRole('alert')).toHaveText('通知投递异常')
  notificationFailed = false
  await refresh.click()
  await expect(notice).toHaveCount(0)
})

test('正式紧急登记限流、确认及未知结果原请求重试', async ({ page }) => {
  const me = await authenticate(page, 'REPORTER')
  const limitedMessage = '紧急报修次数已达上限，本次未提交。请联系校园安全值班渠道。'
  let limited = true
  let attempts = 0,
    key = ''
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const req = route.request(),
        path = new URL(req.url()).pathname
      const ok = (data: unknown, status = 200) => route.fulfill({ status, json: { code: 0, data } })
      if (path === '/api/auth/me') return ok(me)
      if (path === '/api/emergencies/capability') return ok({ ...capability, canManage: false, canReport: true })
      if (path === '/api/reports/form-options')
        return ok({
          categories: [{ id: '10', name: '照明' }],
          buildings: [{ code: 'A', campus: '主校区', name: '图书馆' }],
          priorities: { HIGH: 4, NORMAL: 24, LOW: 72 },
          maxFiles: 3,
          maxBytes: 5242880,
        })
      if (path === '/api/reports/prefill')
        return ok({
          source: 'RULE',
          degraded: true,
          categoryId: '10',
          building: '图书馆',
          room: '201',
          priority: 'HIGH',
          title: '险情',
        })
      if (path === '/api/emergencies') {
        const body = req.postDataJSON()
        expect(body).toMatchObject({ urgentConfirmed: true, form: { priority: 'HIGH' } })
        expect(body.newDanger).toBeUndefined()
        if (limited) {
          limited = false
          return route.fulfill({
            status: 429,
            json: { code: 42901, message: limitedMessage, data: { submitted: false } },
          })
        }
        attempts++
        if (attempts === 1) {
          key = req.headers()['idempotency-key']!
          return route.abort()
        }
        expect(req.headers()['idempotency-key']).toBe(key)
        return ok({ id: '99', ticketId: '40', submitted: true }, 202)
      }
      return route.abort()
    },
  )
  await page.goto('/user/report')
  await page.locator('textarea').fill('测试现场险情')
  await page.getByRole('button', { name: '智能预填' }).click()
  await page.getByText('采纳建议').click()
  await expect(page.getByRole('region', { name: '报修摘要' })).toContainText('普通')
  await page.getByText('紧急', { exact: true }).first().click()
  await captureReviewWidths(page, 'urgent', page.getByRole('button', { name: '提交紧急报修' }))
  await page.getByRole('button', { name: '提交紧急报修' }).click()
  await page.getByRole('button', { name: '确认登记' }).click()
  const limit = page.getByText(limitedMessage)
  await expect(limit).toBeVisible()
  await expect(page.getByRole('dialog', { name: '紧急情况已登记' })).toHaveCount(0)
  await expect(page.locator('textarea')).toHaveValue('测试现场险情')
  await captureReviewWidths(page, 'limit', limit)
  await page.getByRole('button', { name: '提交紧急报修' }).click()
  await page.getByRole('button', { name: '确认登记' }).click()
  await expect(page.getByText(/暂无法确认紧急登记结果/)).toBeVisible()
  await page.getByRole('button', { name: '提交紧急报修' }).click()
  await page.getByRole('button', { name: '确认登记' }).click()
  await expect(page.getByRole('dialog', { name: '紧急情况已登记' })).toContainText('尚未确认接管')
  expect(attempts).toBe(2)
})

for (const width of [1440, 320]) {
  test('完成维修：确认险情、待核查险情与普通任务 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 640 : 960 })
    const me = await authenticate(page, 'WORKER')
    const base = {
      ticketNo: 'RP-TEST',
      building: '图书馆',
      room: '201',
      categoryId: '10',
      categoryName: '照明',
      priority: 'NORMAL',
      status: 'ASSIGNED',
      createdAt: '2026-12-26T10:00:00Z',
      version: 1,
    }
    const rows = [
      {
        ...base,
        id: '40',
        title: '已确认险情任务',
        emergencyPhase: 'ALERT',
        emergencyCaseId: '99',
        emergencyCaseVersion: 3,
      },
      {
        ...base,
        id: '41',
        title: '待核查险情任务',
        emergencyPhase: 'REVIEW',
        emergencyCaseId: '100',
        emergencyCaseVersion: 4,
      },
      { ...base, id: '42', title: '普通维修任务' },
    ]
    const bodies: unknown[] = []
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const path = new URL(route.request().url()).pathname
        const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
        if (path === '/api/auth/me') return ok(me)
        if (path === '/api/emergencies/capability') return ok({ ...capability, canManage: false, canDuty: false })
        if (path === '/api/worker/me/duty') return ok({ onDuty: false, configured: true, version: 1, maxLoad: 3 })
        if (path === '/api/worker/tasks') return ok({ result: { items: rows, total: 3, size: 10, page: 1 } })
        if (/^\/api\/worker\/tasks\/\d+$/.test(path)) return ok(rows.find((row) => row.id === path.split('/').at(-1)))
        if (path === '/api/notifications') return ok({ items: [], unread: 0 })
        if (path.endsWith('/complete')) {
          const id = path.split('/')[4]
          const body = route.request().postDataJSON()
          bodies.push(body)
          const task = rows.find((row) => row.id === id)!
          task.status = 'PENDING_CONFIRM'
          task.version = 2
          delete task.emergencyPhase
          delete task.emergencyCaseId
          delete task.emergencyCaseVersion
          return ok({ status: task.status, version: task.version, emergencyPhase: task.emergencyPhase || 'NONE' })
        }
        return route.abort()
      },
    )
    await page.goto('/worker/tasks')
    const tasksRegion = page.getByRole('region', { name: '分配给我的工单' })
    const task = (name: string) => tasksRegion.getByRole('listitem').filter({ hasText: name })
    const detail = page.getByRole('region', { name: '工单详情' })
    const dialog = page.getByRole('dialog', { name: '完成维修' })
    async function chooseTask(name: string) {
      if (await detail.getByRole('button', { name: '返回任务列表' }).isVisible()) {
        await detail.getByRole('button', { name: '返回任务列表' }).click()
      }
      await task(name).getByRole('link').click()
      await expect(detail.getByRole('heading', { name, exact: true })).toBeVisible()
      await detail.getByRole('button', { name: '完成维修' }).click()
    }
    await chooseTask('已确认险情任务')
    await expect(dialog.getByText('现场危险是否已消除？')).toHaveCount(0)
    await expect(dialog.getByRole('button', { name: '确认完成' })).toBeEnabled()
    await shot(page, 'repair-complete-selection', width)
    await dialog.getByRole('button', { name: '确认完成' }).click()
    await expect(detail).toContainText('待确认')
    await expect(detail).not.toContainText('险情仍未解除')
    await chooseTask('待核查险情任务')
    await expect(dialog.getByText('现场危险是否已消除？')).toHaveCount(0)
    await expect(dialog.getByRole('button', { name: '确认完成' })).toBeEnabled()
    await dialog.getByRole('button', { name: '确认完成' }).click()
    await expect(detail).toContainText('待确认')
    await expect(detail).not.toContainText('紧急情况待核查')
    await shot(page, 'repair-complete-linked', width)
    await chooseTask('普通维修任务')
    await expect(dialog.getByText('现场危险是否已消除？')).toHaveCount(0)
    await expect(dialog.getByRole('button', { name: '确认完成' })).toBeEnabled()
    await dialog.getByRole('button', { name: '确认完成' }).click()
    await expect(detail).toContainText('待确认')
    if (width < 1024) await detail.getByRole('button', { name: '返回任务列表' }).click()
    else await expect(detail.getByRole('button', { name: '返回任务列表' })).toHaveCount(0)
    await expect(task('已确认险情任务')).not.toContainText('险情仍未解除')
    await expect(task('待核查险情任务')).not.toContainText('紧急情况待核查')
    for (const name of ['已确认险情任务', '待核查险情任务', '普通维修任务']) {
      await expect(task(name)).toContainText('待确认')
    }
    expect(bodies).toEqual([{ version: 1 }, { version: 1 }, { version: 1 }])
  })
}

test('报修人只可在处理中登记和补报险情，待确认禁止补报', async ({ page }) => {
  const me = await authenticate(page, 'REPORTER')
  const row = {
    id: '41',
    ticketNo: 'RP-TEST',
    title: '待核查险情任务',
    building: '图书馆',
    room: '201',
    categoryId: '10',
    categoryName: '照明',
    priority: 'HIGH',
    status: 'PENDING_CONFIRM',
    createdAt: '2026-12-26T10:00:00Z',
    slaDeadline: '2026-12-27T10:00:00Z',
    emergencyPhase: 'ALERT',
    description: '合成危险仍存在',
  }
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const path = new URL(route.request().url()).pathname
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
      if (path === '/api/auth/me') return ok(me)
      if (path === '/api/emergencies/capability') return ok({ ...capability, canManage: false, canReport: true })
      if (path === '/api/tickets') return ok({ result: { items: [row], total: 1, page: 1, size: 10 }, categories: [] })
      if (path === '/api/tickets/41') return ok(row)
      if (path === '/api/tickets/41/timeline') return ok([])
      return route.abort()
    },
  )
  row.status = 'ASSIGNED'
  row.emergencyPhase = ''
  row.ticketNo = 'RP20261227-ARBBRN'
  row.title = '教室照明故障'
  await page.goto('/user/orders/41')
  const report = page.getByRole('button', { name: '报告紧急情况' })
  await expect(report).toBeVisible()
  await expect(page.getByRole('region', { name: '工单详情' })).not.toContainText('离线送达')
  await captureReviewWidths(page, 'report-entry', report)
  await report.click()
  const prompt = page.getByRole('dialog', { name: '报告紧急情况' })
  await expect(prompt).toContainText('站内提醒不能保证离线送达')
  await prompt.getByRole('button', { name: '取消' }).click()
  Object.assign(row, {
    status: 'ASSIGNED',
    emergencyPhase: 'ALERT',
    ticketNo: 'RP-TEST',
    title: '待核查险情任务',
  })
  await page.reload()
  await expect(page.getByRole('region', { name: '工单详情' })).toContainText('险情仍未解除，继续关联本工单跟踪。')
  await page.getByRole('button', { name: '补充现场情况' }).click()
  const supplement = page.getByRole('dialog', { name: '报告紧急情况' })
  await expect(supplement).toContainText('原工单 RP-TEST')
  await expect(supplement.getByRole('button', { name: '确认紧急并登记' })).toBeDisabled()
  await supplement.getByRole('textbox', { name: '现场描述' }).fill('图书馆照明故障附近仍有积水。')
  const submit = supplement.getByRole('button', { name: '确认紧急并登记' })
  await expect(submit).toBeEnabled()
  await captureReviewWidths(page, 'supplement', submit)
  await supplement.getByRole('button', { name: '取消' }).click()
  await expect(supplement).toBeHidden()
  row.status = 'PENDING_CONFIRM'
  await page.reload()
  await expect(page.getByRole('region', { name: '工单详情' })).not.toContainText('险情仍未解除')
  await expect(page.getByRole('button', { name: '补充现场情况' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '报告紧急情况' })).toHaveCount(0)
})

test.describe('险情处理记录共同时间轴', () => {
  test.use({ timezoneId: 'Asia/Shanghai' })

  for (const width of [1672, 390, 320]) {
    test('跨天及跨年时间行对齐 ' + width, async ({ page }, testInfo) => {
      await page.setViewportSize({ width, height: width < 768 ? 844 : 941 })
      await page.clock.setFixedTime(new Date('2026-12-26T13:45:00Z'))
      const me = await authenticate(page, 'ADMIN')
      const incident = {
        ...event,
        phase: 'ALERT',
        confirmed: true,
        building: '宿舍 B 栋',
        room: '102',
        ticketNo: 'RP-TEST',
        ticketStatus: 'ASSIGNED',
        actions: ['review', 'handover'],
      }
      const history = [
        { version: 6, action: 'ESCALATE', reason: '跨天记录内容', actor: null, at: '2026-12-26T21:21:00Z' },
        { version: 5, action: 'UNDETERMINED', reason: '另一条跨天记录', actor: null, at: '2026-12-26T21:15:00Z' },
        { version: 4, action: 'CONFIRM', reason: '当天确认险情记录', actor: 101, at: '2026-12-26T13:31:00Z' },
        { version: 3, action: 'CLAIM', reason: '当天处理记录', actor: 201, at: '2026-12-26T13:30:00Z' },
        { version: 2, action: 'SHIFT_CHANGE', reason: '昨天换班记录', actor: null, at: '2026-12-25T13:29:00Z' },
        { version: 1, action: 'REGISTER', reason: '跨年时间也不可截断', actor: 301, at: '2025-12-31T15:59:00Z' },
      ]
      const detail = {
        ...review(incident),
        ticket: {
          ...review(incident).ticket,
          status: 'ASSIGNED',
          assignedAt: '2026-12-26T13:31:30Z',
          assigneeName: '测试维修工',
        },
        history,
        serverTime: '2026-12-26T13:45:00Z',
      }
      await page.route(
        (url) => url.pathname.startsWith('/api/'),
        async (route) => {
          const path = new URL(route.request().url()).pathname
          const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
          if (path === '/api/auth/me') return ok(me)
          if (path === '/api/emergencies/capability') return ok(capability)
          if (path === '/api/admin/emergencies/notifications' || path === '/api/notifications')
            return ok({ items: [], unread: 0 })
          if (path === '/api/admin/emergencies') return ok([incident])
          if (path === '/api/admin/emergencies/99') return ok(detail)
          return route.abort()
        },
      )
      await page.goto('/admin/emergencies')
      await page
        .getByRole('region', { name: '险情列表' })
        .getByRole('button', { name: /宿舍 B 栋/ })
        .click()
      const timeline = page.locator('.history-timeline')
      await expect(timeline.locator('.history-row')).toHaveCount(3)
      await expect(timeline).toContainText('12月27日 05:21')
      await expect(timeline).toContainText('12月27日 05:15')
      await expect(timeline.locator('time').last()).toHaveText('21:31')

      async function measure() {
        const m = await timeline.evaluate((ol) => {
          const r = (element: Element) => {
            const { x, width } = element.getBoundingClientRect()
            const dom = element as HTMLElement
            return { x, width, scrollWidth: dom.scrollWidth, clientWidth: dom.clientWidth }
          }
          return {
            viewport: document.documentElement.clientWidth,
            documentScroll: document.documentElement.scrollWidth,
            timeline: r(ol),
            grid: getComputedStyle(ol).gridTemplateColumns,
            rows: Array.from(ol.querySelectorAll('.history-row')).map((row) => {
              const dot = row.querySelector('.history-dot')!
              const time = row.querySelector('time')!
              return {
                text: time.textContent,
                time: r(time),
                dot: r(dot),
                title: r(row.querySelector('strong')!),
                content: r(row.querySelector('.history-content')!),
                remark: row.querySelector('p') ? r(row.querySelector('p')!) : null,
                line: getComputedStyle(dot, '::after').borderLeftWidth,
              }
            }),
          }
        })
        expect(m.documentScroll).toBeLessThanOrEqual(width + 1)
        expect(m.timeline.scrollWidth).toBeLessThanOrEqual(m.timeline.clientWidth + 1)
        for (const [i, row] of m.rows.entries()) {
          expect(Math.abs(row.time.x - m.rows[0].time.x)).toBeLessThanOrEqual(1)
          expect(Math.abs(row.dot.x - m.rows[0].dot.x)).toBeLessThanOrEqual(1)
          expect(Math.abs(row.title.x - m.rows[0].title.x)).toBeLessThanOrEqual(1)
          expect(Math.abs(row.content.x - m.rows[0].content.x)).toBeLessThanOrEqual(1)
          if (row.remark) expect(Math.abs(row.remark.x - row.title.x)).toBeLessThanOrEqual(1)
          expect(row.time.scrollWidth).toBeLessThanOrEqual(row.time.clientWidth + 1)
          expect(row.content.scrollWidth).toBeLessThanOrEqual(row.content.clientWidth + 1)
          expect(row.line).toBe(i === m.rows.length - 1 ? '0px' : '1px')
        }
        return m
      }

      const collapsed = await measure()
      await page.getByRole('button', { name: /查看更早记录/ }).click()
      await expect(timeline.locator('.history-row')).toHaveCount(7)
      await expect(timeline).toContainText('2025年12月31日 23:59')
      const expanded = await measure()
      expect(Math.abs(collapsed.rows[0].dot.x - expanded.rows[0].dot.x)).toBeLessThanOrEqual(1)
      expect(Math.abs(collapsed.rows[0].title.x - expanded.rows[0].title.x)).toBeLessThanOrEqual(1)
      const measurements = { width, collapsed, expanded }
      await testInfo.attach('timeline-measurements', {
        body: JSON.stringify(measurements, null, 2),
        contentType: 'application/json',
      })
      if (process.env.EMERGENCY_TIMELINE_SHOTS) {
        const directory = process.env.EMERGENCY_TIMELINE_SHOTS
        await mkdir(directory, { recursive: true })
        await timeline.screenshot({ path: resolve(directory, 'timeline-' + width + '.png'), animations: 'disabled' })
        await writeFile(resolve(directory, 'timeline-' + width + '.json'), JSON.stringify(measurements, null, 2))
      }
    })
  }
})

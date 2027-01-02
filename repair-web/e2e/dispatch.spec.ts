import { test, expect } from '@playwright/test'
import type { Page } from '@playwright/test'
import { writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'

const assignment = {
  id: '10',
  title: '教学楼走廊漏水',
  ticketNo: 'RP-001',
  category: '水电',
  building: '教学楼 A 栋',
  priority: 'HIGH',
  reason: 'WAITING',
  version: 0,
}
const otherTickets = [
  {
    ...assignment,
    id: '11',
    title: '图书馆照明闪烁',
    building: '图书馆三层',
    category: '照明',
    priority: 'NORMAL',
    reason: 'NO_CANDIDATE',
  },
  { ...assignment, id: '12', title: '宿舍门锁卡住', building: '松园 B 栋', category: '门窗', priority: 'NORMAL' },
  { ...assignment, id: '13', title: '洗手池下水慢', building: '实验楼', priority: 'NORMAL' },
]
const directory = [
  { id: '11', label: '水电' },
  { id: '12', label: '照明' },
  { id: '13', label: '网络' },
  { id: '14', label: '家具' },
  ...Array.from({ length: 40 }, (_, i) => ({ id: String(1000 + i), label: '其他技能 ' + (i + 1) })),
]
const buildings = [
  {
    id: 'A',
    label: '北校区 / 教学楼 A 栋',
    buildingCode: 'A',
    campusName: '北校区',
    zoneName: '',
    buildingName: '教学楼 A 栋',
  },
]
const worker = { id: '21', name: '周明远', active: true, onDuty: true, version: 0, maxLoad: 5 }
const roster = [
  worker,
  { ...worker, id: '22', name: '林知夏', onDuty: false, maxLoad: 3 },
  { ...worker, id: '23', name: '沈嘉宁', maxLoad: 4 },
  { ...worker, id: '24', name: '陈予安', onDuty: false, maxLoad: 4 },
  { ...worker, id: '25', name: '许文清', onDuty: false, version: -1 },
  { ...worker, id: '26', name: '江闻博', onDuty: false, maxLoad: 6 },
  { ...worker, id: '27', name: '李思齐', onDuty: false, maxLoad: 4 },
  { ...worker, id: '28', name: '宋雨桐', active: false, onDuty: false, version: -1 },
]
const ranked = [
  {
    workerId: '21',
    name: worker.name,
    score: 90,
    load: 1,
    maxLoad: 5,
    buildingMatch: true,
    historicalRating: '',
    capacityPoints: 16,
    ratingPoints: 9,
  },
  {
    workerId: '22',
    name: '林清禾',
    score: 69,
    load: 0,
    maxLoad: 5,
    buildingMatch: false,
    historicalRating: '',
    capacityPoints: 20,
    ratingPoints: 9,
  },
]

async function shot(page: Page, label: string, width: number) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  const target = process.env.DISPATCH_SHOTS
  if (target)
    await page.screenshot({
      path: resolve(target, label + '-' + width + '.png'),
      fullPage: true,
      animations: 'disabled',
    })
}

for (const width of [1440, 768, 390, 320]) {
  test('管理员调度队列与配置 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'dispatch-fixture'))
    let assigned = false
    let saved = false
    let verifyPaging = false
    let noCandidate = true
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const url = new URL(route.request().url())
        const ok = (data: unknown) => route.fulfill({ json: { data, code: 0 } })
        const path = url.pathname
        if (path === '/api/auth/me')
          return ok({
            id: '90',
            roles: ['ADMIN'],
            permissions: [],
            displayName: '调度管理员',
            mustChangePassword: false,
          })
        if (path === '/api/admin/users') return ok({ items: [], total: 0, page: 1, size: 15 })
        if (path === '/api/admin/users/numbering-options') return ok([])
        if (path === '/api/notifications') return ok({ items: [], unread: 0 })
        if (path === '/api/admin/users/imports') return ok({ items: [], total: 0 })
        if (path === '/api/admin/dispatch/history')
          return ok(
            assigned
              ? [
                  {
                    ticketId: '10',
                    ticketNo: 'RP-001',
                    title: assignment.title,
                    workerName: worker.name,
                    mode: 'MANUAL',
                    score: 90,
                    reason: '技能匹配',
                    createdAt: '2026-12-20T05:00:00Z',
                  },
                ]
              : [],
          )
        if (path === '/api/admin/dispatch/workers') {
          const all = verifyPaging
            ? [
                ...roster,
                ...Array.from({ length: 23 }, (_, i) => ({
                  ...worker,
                  id: String(100 + i),
                  name: '维修人员 ' + (i + 1),
                })),
              ]
            : roster
          const size = Number(url.searchParams.get('size') ?? 30)
          const page = Number(url.searchParams.get('page') ?? 1)
          return ok({
            items: all.slice((page - 1) * size, page * size),
            total: all.length,
            page,
            size,
            categories: directory,
            buildings,
          })
        }
        if (path === '/api/admin/dispatch/workers/21') {
          if (route.request().method() === 'PUT') {
            expect(route.request().postDataJSON()).toEqual({
              version: 0,
              maxLoad: 5,
              categoryIds: ['12', '13', '14', '11'],
              buildingCodes: ['A'],
            })
            saved = true
          }
          return ok({
            version: 0,
            maxLoad: 5,
            categoryIds: width === 1440 ? ['12', '13', '14', '999'] : ['12', '13', '14'],
            buildingCodes: ['A'],
          })
        }
        if (path === '/api/admin/dispatch/queue')
          return ok({
            items: assigned
              ? []
              : [{ ...assignment, reason: noCandidate ? 'NO_CANDIDATE' : 'WAITING' }, ...otherTickets],
            total: assigned ? 0 : 4,
            page: 1,
            size: 15,
          })
        if (path.endsWith('dispatch-candidates'))
          return ok({
            items: noCandidate ? [] : ranked,
            reason: noCandidate ? 'NO_CANDIDATE' : 'CANDIDATES_AVAILABLE',
            version: 0,
          })
        if (path.endsWith('/dispatch')) {
          if (!route.request().postDataJSON().workerId) {
            await ok({ status: 'PENDING', reason: 'NO_CANDIDATE' })
            noCandidate = false
            return
          }
          expect(route.request().postDataJSON()).toEqual({ workerId: '21', version: 0 })
          assigned = true
          return ok({ status: 'ASSIGNED', reason: '技能匹配', workerName: worker.name })
        }
        return route.fulfill({ status: 404, json: { code: 40401, message: '未配置测试响应' } })
      },
    )
    const style = (group: ReturnType<Page['getByRole']>, button: ReturnType<Page['getByRole']>) =>
      Promise.all([
        group.evaluate((el) => {
          const css = getComputedStyle(el)
          return [css.height, css.padding, css.borderRadius, css.backgroundColor]
        }),
        button.evaluate((el) => {
          const css = getComputedStyle(el)
          return [
            css.height,
            css.paddingInline,
            css.borderRadius,
            css.fontSize,
            css.fontWeight,
            css.color,
            css.backgroundColor,
            css.boxShadow,
          ]
        }),
      ])
    await page.goto('/admin/users')
    const usersTabs = page.getByRole('group', { name: '用户分类' })
    const usersSelected = usersTabs.getByRole('button', { name: '全部用户', exact: true })
    await expect(usersSelected).toHaveAttribute('aria-pressed', 'true')
    const reference = await style(usersTabs, usersSelected)
    await shot(page, 'users-segments', width)
    await page.goto('/admin/dispatch')
    await expect(page.locator('h1 .directory-count')).toHaveText('4')
    const view = page.getByRole('button', { name: /教学楼走廊漏水/ })
    await expect(view).toBeVisible()
    const notice = page.getByRole('button', { name: '通知', exact: true })
    const setupLink = page.getByRole('link', { name: '维修工配置', exact: true })
    await expect(notice).toHaveCount(1)
    await expect(page.getByRole('button', { name: '派单通知', exact: true })).toHaveCount(0)
    await expect(setupLink).toHaveClass(/el-button/)
    await expect(view.locator('.el-tag')).toHaveText('无人匹配')
    await shot(page, 'queue', width)
    const filter = page.getByRole('button', { name: /^故障分类/ })
    await filter.click()
    await expect(page.getByRole('option', { name: '水电', exact: true })).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(filter).toBeFocused()
    await notice.click()
    await expect(page.getByRole('dialog', { name: '通知' }).getByText('暂无通知')).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(notice).toBeFocused()
    await expect(view.locator('.el-tag')).toHaveText('无人匹配')
    const card = page.getByRole('region', { name: '待派单工单' })
    const before = await card.boundingBox()
    const toolbar = page.getByRole('tablist', { name: '调度视图' })
    const tabBefore = await toolbar.boundingBox()
    expect(await style(toolbar, toolbar.getByRole('tab', { name: /待派单/ }))).toEqual(reference)
    await view.click()
    const detail = page.getByRole('region', { name: '派单详情' })
    if (width < 1024) {
      await expect(page).toHaveURL(/ticket=10/)
      await expect(page.getByRole('heading', { name: '派单给维修工' })).toBeFocused()
      await expect(card).not.toBeVisible()
      await expect(page.locator('#admin-sidebar')).not.toBeVisible()
      await expect(page.getByRole('button', { name: '打开导航' })).toHaveCount(0)
      await page.getByRole('button', { name: '返回待派单' }).click()
      await expect(view).toBeFocused()
      await view.click()
      await expect(page).toHaveURL(/ticket=10/)
    } else {
      await expect(card).toBeVisible()
      await expect(page).not.toHaveURL(/ticket=10/)
    }
    await expect(detail.getByText('暂无合适维修工', { exact: true })).toBeVisible()
    await shot(page, 'no-candidate', width)
    await page.getByRole('button', { name: '重试自动派单' }).click()
    await expect(detail.getByRole('radio', { name: /周明远/ })).toBeChecked()
    await expect(detail.locator('.bx-avatar').first()).toHaveText('周')
    await expect(detail.getByText('周明远 · 90 分', { exact: true })).not.toBeVisible()
    await expect(detail.getByText('查看匹配依据', { exact: true })).toHaveCount(0)
    await expect(detail.getByText(/位符合派单条件/)).toHaveCount(0)
    await expect(detail.getByText('选中 周明远', { exact: true })).toHaveCount(0)
    await shot(page, 'candidates', width)
    if (width === 1440) {
      await page.getByRole('button', { name: '切换到暗色' }).click()
      await expect(page.getByRole('button', { name: '切换到亮色' })).toHaveAttribute('aria-disabled', 'false')
      await shot(page, 'candidates-dark', width)
      await page.getByRole('button', { name: '切换到亮色' }).click()
    }
    await detail.getByRole('button', { name: '派给周明远' }).click()
    await expect(page.getByText('已派给 周明远')).toBeVisible()
    await expect(page.getByText('暂无待派单工单')).toBeVisible()
    expect((await card.boundingBox())?.x).toBeCloseTo(before!.x, 0)
    expect((await card.boundingBox())?.width).toBeCloseTo(before!.width, 0)
    expect((await toolbar.boundingBox())?.width).toBeCloseTo(tabBefore!.width, 0)
    expect((await toolbar.boundingBox())?.y).toBeCloseTo(tabBefore!.y, 0)
    await page.getByRole('tab', { name: '待派单' }).focus()
    await page.keyboard.press('ArrowRight')
    await expect(page.getByRole('tab', { name: '派单记录' })).toBeFocused()
    const historyPanel = page.getByRole('tabpanel', { name: '派单记录' })
    await expect(historyPanel.getByText('技能匹配', { exact: true })).toHaveCount(0)
    await historyPanel.getByRole('button', { name: '查看详情：' + assignment.title }).click()
    await expect(historyPanel.getByText('技能匹配', { exact: true })).toBeVisible()
    await historyPanel.getByRole('button', { name: '收起详情：' + assignment.title }).click()
    await shot(page, 'history', width)
    await page.getByRole('link', { name: '维修工配置', exact: true }).click()
    await expect(page.getByRole('heading', { name: '维修工配置' })).toBeVisible()
    const directoryLayout = page.locator('main[data-admin-directory-layout]')
    await expect(directoryLayout.getByRole('heading', { name: '维修工配置' })).toBeVisible()
    await expect(directoryLayout.locator('h1 .directory-count')).toHaveText('8')
    const rosterTable = directoryLayout.getByRole('table', { name: '维修工名单' })
    await expect(directoryLayout.locator('.user-table-card').getByRole('table')).toBeVisible()
    await expect(directoryLayout.locator('footer.user-pagination')).toBeVisible()
    await expect(rosterTable).toBeVisible()
    await expect(rosterTable.locator('tbody tr')).toHaveCount(8)
    await expect(page.getByText('共 8 位维修工')).toBeVisible()
    const rosterTop = (await rosterTable.boundingBox())!.y
    const rosterTools = directoryLayout.locator('.directory-flow-toolbar')
    await expect(rosterTools.locator('.directory-default-toolbar')).toHaveCount(1)
    await expect(rosterTools.getByRole('button', { name: '批量编辑' })).toHaveCount(0)
    if (process.env.DISPATCH_SHOTS) await expect(page.locator('.el-message')).toHaveCount(0)
    await shot(page, 'worker-directory-unselected', width)
    const check = rosterTable.getByRole('checkbox', { name: '选择周明远' })
    await check.check()
    await expect(rosterTools.getByText('本页已选 1 人')).toBeVisible()
    await expect(rosterTools.locator('.directory-default-toolbar')).toBeHidden()
    const selectedTop = (await rosterTable.boundingBox())!.y
    expect(selectedTop).toBeGreaterThan(rosterTop)
    await expect(rosterTable.locator('thead .el-checkbox__input')).toHaveClass(/is-indeterminate/)
    await rosterTable.locator('thead .el-checkbox__inner').click()
    await expect(page.getByText('本页已选 8 人')).toBeVisible()
    expect((await rosterTable.boundingBox())!.y).toBeCloseTo(selectedTop, 1)
    await shot(page, 'worker-directory-shared-selected', width)
    await page.getByRole('button', { name: '取消选择' }).click()
    await expect(check).not.toBeChecked()
    await expect(directoryLayout.locator('.tools.bulk')).toBeHidden()
    await expect(rosterTools.locator('.directory-default-toolbar')).toHaveCount(1)
    await expect(rosterTable.getByRole('checkbox', { name: '全选本页' })).toBeFocused()
    expect((await rosterTable.boundingBox())!.y).toBeCloseTo(rosterTop, 1)
    await shot(page, 'worker-directory-shared', width)
    const edit = page.getByRole('button', { name: '编辑 周明远 的派单配置' })
    await expect(page.getByRole('button', { name: '编辑 宋雨桐 的派单配置' })).toBeDisabled()
    await expect(rosterTable.locator('.bx-avatar').first()).toHaveText('周')
    const pending = rosterTable.getByRole('row', { name: /许文清/ })
    await expect(pending.getByText('待配置', { exact: true }).filter({ visible: true })).toBeVisible()
    if (width >= 768) {
      await expect(rosterTable.getByRole('columnheader', { name: '自动派单上限' })).toBeVisible()
    } else {
      await expect(rosterTable.getByRole('columnheader', { name: '自动派单上限' })).toHaveCount(0)
      await expect(edit).toHaveCSS('min-height', '44px')
    }
    await shot(page, 'worker-directory', width)
    if (width === 390) await page.setViewportSize({ width, height: 560 })
    await edit.click()
    const dialog = page.getByRole('dialog', { name: '维修工派单配置' })
    const skill = dialog.getByRole('button', { name: /^维修技能：/ })
    const searchSkills = page.getByRole('searchbox', { name: '搜索维修技能' })
    await expect(skill).toBeVisible()
    await expect(dialog.getByRole('spinbutton', { name: '自动派单上限' })).toBeInViewport()
    const buildingRow = dialog.getByRole('list', { name: '已选楼栋' })
    await expect(buildingRow).toContainText('教学楼 A 栋')
    await buildingRow.getByRole('button', { name: /移除/ }).click()
    await expect(buildingRow).toHaveCount(0)
    await page.getByRole('button', { name: '取消', exact: true }).click()
    await expect(page.getByRole('dialog', { name: '维修工派单配置' })).not.toBeVisible()
    expect(saved).toBe(false)
    await edit.click()
    if (width === 1440) {
      await expect(dialog.getByRole('button', { name: '保存' })).toBeDisabled()
      await dialog.getByRole('button', { name: '移除停用技能' }).click()
    }
    await expect(buildingRow).toContainText('教学楼 A 栋')
    await expect(dialog.getByText('+1', { exact: true })).toBeVisible()
    const beforeSkillChange = await dialog.boundingBox()
    await expect(skill).toHaveAttribute('aria-expanded', 'false')
    await expect(searchSkills).toHaveCount(0)
    await skill.press('x')
    await expect(skill).toHaveAttribute('aria-expanded', 'false')
    await skill.press('Enter')
    const options = page.getByRole('group', { name: '维修技能选项' })
    await expect(searchSkills).toBeFocused()
    await expect(options.getByRole('checkbox')).toHaveCount(44)
    expect(await options.evaluate((el) => el.scrollHeight > el.clientHeight)).toBe(true)
    const popper = page.locator('.worker-skill-popper:visible')
    await expect(popper).toBeVisible()
    const frame = (await dialog.boundingBox())!
    const popup = (await popper.boundingBox())!
    expect(popup.x).toBeGreaterThanOrEqual(frame.x - 1)
    expect(popup.y).toBeGreaterThanOrEqual(Math.max(0, frame.y) - 1)
    expect(popup.x + popup.width).toBeLessThanOrEqual(frame.x + frame.width + 1)
    expect(popup.y + popup.height).toBeLessThanOrEqual(
      Math.min(page.viewportSize()!.height, frame.y + frame.height) + 1,
    )
    expect(await dialog.evaluate((el) => el.scrollHeight - el.clientHeight)).toBeLessThanOrEqual(1)
    expect((await dialog.boundingBox())?.width).toBeCloseTo(beforeSkillChange!.width, 0)
    await expect(dialog.getByRole('button', { name: '保存' })).toBeInViewport()
    await shot(page, 'worker-skills-open', width)
    await searchSkills.fill('水电')
    await expect(options.getByRole('checkbox')).toHaveCount(1)
    await searchSkills.press('ArrowDown')
    const water = options.getByRole('checkbox', { name: '水电' })
    await expect(water).toBeFocused()
    await water.press('Space')
    await expect(water).toBeChecked()
    await water.press('Escape')
    await expect(dialog).toBeVisible()
    await expect(skill).toBeFocused()
    await expect(skill).toHaveAttribute('aria-expanded', 'false')
    await expect(searchSkills).toHaveCount(0)
    await expect(dialog.getByText('+2', { exact: true })).toBeVisible()
    expect((await dialog.boundingBox())?.height).toBeCloseTo(beforeSkillChange!.height, 0)
    await shot(page, 'worker-setup', width)
    await page.getByRole('button', { name: '保存', exact: true }).click()
    await expect(page.getByText('周明远的派单配置已保存')).toBeVisible()
    expect(saved).toBe(true)
    if (width === 1440) {
      verifyPaging = true
      await page.reload()
      await expect(page.getByText('共 31 位维修工')).toBeVisible()
      await expect(rosterTable.locator('tbody tr')).toHaveCount(10)
      await page.locator('.el-pager li').filter({ hasText: /^2$/ }).click()
      await expect(rosterTable.getByText('维修人员 3', { exact: true })).toBeVisible()
      await page.getByRole('button', { name: /^每页条数/ }).click()
      await page.getByRole('option', { name: '20 条 / 页', exact: true }).click()
      await expect(rosterTable.locator('tbody tr')).toHaveCount(20)
      await expect(rosterTable.getByText(worker.name)).toBeVisible()
      await shot(page, 'worker-directory-pagination', width)
    }
  })

  test('维修工签到、本人任务及已读 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'worker-fixture'))
    let onDuty = false
    let read = false
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const path = new URL(route.request().url()).pathname
        const ok = (data: unknown) => route.fulfill({ json: { data, code: 0 } })
        if (path === '/api/auth/me')
          return ok({ id: '21', roles: ['WORKER'], permissions: [], displayName: '周明远', mustChangePassword: false })
        if (path === '/api/worker/me/duty') {
          if (route.request().method() === 'PUT') onDuty = route.request().postDataJSON().onDuty
          return ok({ onDuty, version: 0, configured: true, maxLoad: 5 })
        }
        if (path === '/api/worker/tasks')
          return ok({
            result: {
              items: [
                {
                  ...assignment,
                  status: 'ASSIGNED',
                  categoryName: '水电',
                  room: '走廊',
                  createdAt: '2026-12-20T05:00:00Z',
                },
              ],
              total: 1,
              size: 10,
              page: 1,
            },
          })
        if (path.endsWith('/read')) {
          read = true
          return ok({ read })
        }
        if (path === '/api/notifications')
          return ok({
            unread: read ? 0 : 1,
            items: [
              {
                id: '1',
                type: 'DISPATCH_ASSIGNED',
                ticketId: '10',
                ticketNo: 'RP-001',
                createdAt: '2026-12-20T05:00:00Z',
                read,
              },
            ],
          })
        return route.fulfill({ status: 404, json: { code: 40401 } })
      },
    )
    await page.goto('/admin/dispatch')
    await expect(page).toHaveURL(/worker\/tasks\?denied=admin/)
    await expect(page.getByRole('alert')).toContainText('无权访问管理后台')
    await shot(page, 'worker-tasks-forbidden', width)
    await page.goto('/worker/tasks')
    await expect(page.getByRole('heading', { name: '我的任务', exact: true })).toBeVisible()
    await expect(page.getByRole('region', { name: '分配给我的工单' }).getByText(assignment.title)).toBeVisible()
    await page.getByRole('button', { name: '签到上岗' }).click()
    await expect(page.getByRole('button', { name: '设为离岗' })).toBeVisible()
    await shot(page, 'worker-tasks', width)
    await page.getByRole('button', { name: /^通知，/ }).click()
    await expect(page.getByRole('list', { name: '通知列表' }).getByText('新任务', { exact: true })).toBeVisible()
    await shot(page, 'worker-notices', width)
    await page.getByRole('button', { name: '标记已读' }).click()
    await expect(page.getByText('已读', { exact: true })).toBeVisible()
    expect(read).toBe(true)
    await expect(page.getByRole('region', { name: '分配给我的工单' }).getByText('新任务', { exact: true })).toHaveCount(
      0,
    )
    await page.keyboard.press('Escape')
    await expect(page.getByRole('button', { name: '通知', exact: true })).toBeFocused()
  })
}

for (const width of [1440, 390]) {
  test('批量覆盖只写入已确认且未冲突的维修工 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: 844 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'dispatch-batch-fixture'))
    const writes: { id: string; body: unknown }[] = []
    const reads: string[] = []
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const request = route.request()
        const path = new URL(request.url()).pathname
        const ok = (data: unknown) => route.fulfill({ json: { code: 0, data } })
        if (path === '/api/auth/me')
          return ok({
            id: '90',
            roles: ['ADMIN'],
            permissions: [],
            displayName: '调度管理员',
            mustChangePassword: false,
          })
        if (path === '/api/admin/dispatch/workers')
          return ok({ items: roster, total: roster.length, size: 10, page: 1, categories: directory, buildings })
        const id = path.match(/^\/api\/admin\/dispatch\/workers\/(\d+)$/)?.[1]
        if (id) {
          if (request.method() === 'PUT') {
            writes.push({ id, body: request.postDataJSON() })
            expect(id).toBe('21')
            return ok({ version: 1, maxLoad: 4, categoryIds: [], buildingCodes: [] })
          }
          reads.push(id)
          if (id === '21') return ok({ version: 0, maxLoad: 5, categoryIds: ['11'], buildingCodes: ['A'] })
          if (id === '22') return ok({ version: 0, maxLoad: 4, categoryIds: [], buildingCodes: [] })
          if (id === '23') return ok({ version: 1, maxLoad: 3, categoryIds: ['11'], buildingCodes: ['A'] })
        }
        return route.fulfill({ status: 404, json: { code: 40401 } })
      },
    )
    await page.goto('/admin/dispatch/workers')
    for (const name of ['周明远', '林知夏', '沈嘉宁', '宋雨桐'])
      await page.getByRole('checkbox', { name: '选择' + name }).check()
    await expect(page.getByText('已停用账号不参与覆盖')).toBeVisible()
    await page.getByRole('button', { name: '批量编辑' }).click()
    const modal = page.getByRole('dialog', { name: '批量覆盖派单配置' })
    await expect(modal.getByText('本页 3 位维修工')).toBeVisible()
    const limit = modal.getByRole('spinbutton', { name: '自动派单上限' })
    await expect(limit).toHaveValue('')
    await modal.getByRole('button', { name: '核对覆盖内容' }).click()
    await expect(modal.getByRole('region', { name: '覆盖范围' })).toHaveCount(0)
    await limit.fill('4')
    await modal.getByRole('button', { name: '核对覆盖内容' }).click()
    await expect(modal.getByText('清空原有技能')).toBeVisible()
    await expect(modal.getByText('清空原有楼栋')).toBeVisible()
    await expect(modal.getByText('周明远、林知夏、沈嘉宁')).toBeVisible()
    expect(writes).toEqual([])
    await shot(page, 'worker-batch-review', width)
    await modal.getByRole('button', { name: '返回修改' }).click()
    await expect(limit).toHaveValue('4')
    expect(reads).toEqual([])
    await modal.getByRole('button', { name: '核对覆盖内容' }).click()
    await modal.getByRole('button', { name: '确认覆盖' }).click()
    await expect(modal.getByText('已覆盖 1 人 · 无变化 1 人 · 失败 1 人')).toBeVisible()
    await expect(modal.getByText('配置已变化，请重新核对后再编辑。')).toBeVisible()
    expect(writes).toEqual([{ id: '21', body: { version: 0, maxLoad: 4, categoryIds: [], buildingCodes: [] } }])
    expect(reads.sort()).toEqual(['21', '22', '23'])
    await shot(page, 'worker-batch-result', width)
    await modal.getByRole('button', { name: '完成' }).click()
    await expect(page.getByRole('checkbox', { name: '选择沈嘉宁' })).toBeChecked()
    await expect(page.getByRole('checkbox', { name: '选择周明远' })).not.toBeChecked()
  })
}

for (const width of [1440, 390, 320]) {
  test('调度双卡共享空状态 ' + width, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'dispatch-empty-fixture'))
    let failure = false
    let filtered = false
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const url = new URL(route.request().url())
        const path = url.pathname
        const ok = (data: unknown) => route.fulfill({ json: { data, code: 0 } })
        if (path === '/api/auth/me')
          return ok({
            id: '90',
            roles: ['ADMIN'],
            permissions: [],
            displayName: '系统管理员',
            mustChangePassword: false,
          })
        if (path === '/api/emergencies/capability')
          return ok({
            mode: 'PRODUCTION',
            available: true,
            canManage: true,
            canDuty: false,
            canReport: false,
            manualReview: true,
          })
        if (path === '/api/admin/emergencies/notifications' || path === '/api/notifications')
          return ok({ items: [], unread: 0 })
        if (path === '/api/admin/dispatch/workers')
          return ok({ items: [], total: 0, page: 1, size: 10, categories: directory, buildings })
        if (path === '/api/admin/dispatch/queue') {
          filtered = !!url.searchParams.get('categoryId')
          if (failure) return route.fulfill({ status: 500, json: { code: 50001, message: '读取失败' } })
          return ok({ items: [], total: 0, page: 1, size: 15 })
        }
        return route.abort()
      },
    )
    await page.goto('/admin/dispatch')
    const left = page.getByRole('region', { name: '待派单工单' })
    let headerGap: number | undefined
    if (width === 320) {
      const theme = page.getByRole('button', { name: /切换到[暗亮]色/ })
      const label = page.locator('header').filter({ has: theme }).getByText('系统管理', { exact: true })
      const icon = theme.locator('svg')
      await expect(label).toBeVisible()
      await expect(icon).toBeVisible()
      const labelBox = (await label.boundingBox())!
      const iconBox = (await icon.boundingBox())!
      headerGap = iconBox.x - (labelBox.x + labelBox.width)
      expect(headerGap).toBeGreaterThanOrEqual(8)
    }
    const right = page.getByRole('region', { name: '派单详情' })
    const leftStatus = left.getByRole('status').filter({ hasText: '暂无待派单工单' })
    await expect(left.getByRole('heading', { name: '待派单' })).toBeVisible()
    await expect(page.getByRole('link', { name: '值班安排' })).toBeVisible()
    await expect(leftStatus).toBeVisible()
    async function measure(card: ReturnType<Page['locator']>, title: string) {
      const text = card.getByRole('status').filter({ hasText: title })
      const content = text.locator('..')
      const circle = content.locator('span').first()
      await expect(text).toHaveText(title)
      await expect(circle.locator('svg')).toBeVisible()
      const cardBox = (await card.boundingBox())!
      const iconBox = (await circle.boundingBox())!
      const textBox = (await text.boundingBox())!
      expect(iconBox.width).toBeGreaterThanOrEqual(50)
      expect(Math.abs(iconBox.width - iconBox.height)).toBeLessThanOrEqual(1)
      expect(Math.abs(iconBox.x + iconBox.width / 2 - (cardBox.x + cardBox.width / 2))).toBeLessThanOrEqual(1)
      expect(Math.abs(textBox.x + textBox.width / 2 - (cardBox.x + cardBox.width / 2))).toBeLessThanOrEqual(1)
      expect(textBox.y).toBeGreaterThan(iconBox.y + iconBox.height)
      expect(await circle.evaluate((el) => getComputedStyle(el).borderRadius)).not.toBe('0px')
      return { card: cardBox, icon: iconBox, title: textBox, titleText: title }
    }

    const leftGeometry = await measure(left, '暂无待派单工单')
    let rightGeometry: Awaited<ReturnType<typeof measure>> | undefined
    if (width >= 1024) {
      rightGeometry = await measure(right, '请选择待派工单')
      expect(Math.abs(leftGeometry.card.height - rightGeometry.card.height)).toBeLessThanOrEqual(1)
    } else {
      await expect(right).toHaveCount(0)
    }
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    if (process.env.DISPATCH_EMPTY_SHOTS)
      await page.screenshot({
        path: resolve(process.env.DISPATCH_EMPTY_SHOTS, 'empty-dispatch-' + width + '.png'),
        fullPage: true,
        animations: 'disabled',
      })
    await testInfo.attach('empty-geometry', {
      body: JSON.stringify({ width, headerGap, left: leftGeometry, right: rightGeometry }, null, 2),
      contentType: 'application/json',
    })
    await page.getByRole('button', { name: /^故障分类/ }).click()
    await page.getByText('水电', { exact: true }).click()
    await expect(left.getByRole('status').filter({ hasText: '没有符合条件的工单' })).toBeVisible()
    expect(filtered).toBe(true)
    await left.getByRole('button', { name: '清空筛选' }).click()
    await expect(leftStatus).toBeVisible()
    expect(filtered).toBe(false)
    failure = true
    await page.getByRole('button', { name: '刷新工单' }).click()
    await expect(left.getByRole('alert')).toBeVisible()
    await expect(leftStatus).toHaveCount(0)
    if (width >= 1024) await expect(right.getByRole('status').filter({ hasText: '待派工单暂无法读取' })).toBeVisible()
    failure = false
    await left.getByRole('button', { name: '重试' }).click()
    await expect(leftStatus).toBeVisible()
    if (width < 1024) {
      await page.route('**/api/admin/dispatch/queue/999999', (route) =>
        route.fulfill({ status: 404, json: { code: 40401, message: 'QUEUE_MISSING: 工单不可查看' } }),
      )
      await page.goto('/admin/dispatch?ticket=999999')
      await expect(right.getByRole('heading', { name: '派单给维修工' })).toBeVisible()
      await expect(right.getByRole('alert')).toHaveText('该工单已不可查看或不在待派队列。')
      await expect(right.getByRole('button', { name: /派给|重试自动派单/ })).toHaveCount(0)
      await right.getByRole('button', { name: '返回待派单' }).click()
      await expect(leftStatus).toBeVisible()
    }
  })
}

for (const width of [1440, 1100, 390, 320]) {
  test('紧凑派单历史与单条展开 ' + width, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'dispatch-history-fixture'))
    const records = [
      {
        ...assignment,
        ticketId: '10',
        title: '教学楼走廊漏水',
        workerName: '周明远',
        mode: 'AUTO',
        score: 68.4,
        reason: '技能匹配；跨楼栋支援；负载 3/100；暂无评分',
        createdAt: '2026-12-26T13:31:00Z',
      },
      {
        ...assignment,
        ticketId: '11',
        title: '宿舍 A 栋照明故障',
        workerName: '林知夏',
        mode: 'MANUAL',
        score: 90,
        reason: '技能匹配；负责该楼栋；负载 1/3；历史评分 4.5',
        createdAt: '2026-12-26T13:24:00Z',
      },
      {
        ...assignment,
        ticketId: '12',
        title: '图书馆阅览区靠近走廊的灯具无法正常使用',
        workerName: '沈嘉宁',
        mode: 'AUTO',
        score: 76.2,
        reason: '技能匹配；跨楼栋支援；负载 2/5；暂无评分',
        createdAt: '2026-12-26T12:58:00Z',
      },
      {
        ...assignment,
        ticketId: '13',
        title: '宿舍门锁卡住',
        workerName: '陈予安',
        mode: 'MANUAL',
        score: 88,
        reason: '技能匹配；负责该楼栋；负载 1/4；暂无评分',
        createdAt: '2026-12-26T12:18:00Z',
      },
      {
        ...assignment,
        ticketId: '14',
        title: '洗手池下水慢',
        workerName: '许文清',
        mode: 'AUTO',
        score: 68.4,
        reason: '技能匹配；跨楼栋支援；负载 3/100；暂无评分',
        createdAt: '2026-12-25T09:47:00Z',
      },
    ]
    let historyReads = 0
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const path = new URL(route.request().url()).pathname
        const ok = (data: unknown) => route.fulfill({ json: { data, code: 0 } })
        if (path === '/api/auth/me')
          return ok({
            id: '90',
            roles: ['ADMIN'],
            permissions: [],
            displayName: '系统管理员',
            mustChangePassword: false,
          })
        if (path === '/api/emergencies/capability')
          return ok({
            mode: 'PRODUCTION',
            available: true,
            canManage: true,
            canDuty: false,
            canReport: false,
            manualReview: true,
          })
        if (path === '/api/admin/emergencies/notifications' || path === '/api/notifications')
          return ok({ items: [], unread: 0 })
        if (path === '/api/admin/dispatch/workers')
          return ok({ items: [], total: 0, page: 1, size: 10, categories: directory, buildings })
        if (path === '/api/admin/dispatch/queue') return ok({ items: [], total: 0, page: 1, size: 15 })
        if (path === '/api/admin/dispatch/history') {
          historyReads++
          return ok(records)
        }
        return route.abort()
      },
    )
    await page.goto('/admin/dispatch')
    await page.getByRole('tab', { name: '派单记录' }).click()
    const panel = page.getByRole('tabpanel', { name: '派单记录' })
    const table = panel.getByRole('table', { name: '最近派单记录' })
    await expect(table).toBeVisible()
    await expect(table.locator('.history-record')).toHaveCount(records.length)
    await expect(table.locator('.history-detail-row')).toHaveCount(0)
    await expect(table.getByText('技能匹配', { exact: true })).toHaveCount(0)
    await expect(table.getByText('68.4 分', { exact: true })).toHaveCount(0)
    await expect(table.getByText('自动派单', { exact: true })).toHaveCount(3)
    await expect(table.getByText('手动派单', { exact: true })).toHaveCount(2)
    if (width >= 1024)
      await expect(table.getByRole('columnheader')).toHaveText(['工单', '维修工', '派单方式', '派单时间', '操作'])
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    const geometry = await table.evaluate((t) => ({
      view: document.documentElement.clientWidth,
      scroll: document.documentElement.scrollWidth,
      table: t.getBoundingClientRect().width,
      rows: [...t.querySelectorAll('.history-record')].map((r) => ({
        height: r.getBoundingClientRect().height,
        width: r.getBoundingClientRect().width,
      })),
    }))
    if (process.env.DISPATCH_HISTORY_SHOTS)
      await page.screenshot({
        path: resolve(process.env.DISPATCH_HISTORY_SHOTS, 'history-collapsed-' + width + '.png'),
        fullPage: true,
        animations: 'disabled',
      })
    await testInfo.attach('history-geometry', {
      body: JSON.stringify(geometry, null, 2),
      contentType: 'application/json',
    })
    const first = records[0].title
    const second = records[1].title
    await table.getByRole('button', { name: '查看详情：' + first }).click()
    await expect(table.getByRole('button', { name: '收起详情：' + first })).toHaveAttribute('aria-expanded', 'true')
    await expect(table.locator('.history-detail-row')).toHaveCount(1)
    await expect(table.getByText('68.4 分', { exact: true })).toBeVisible()
    await expect(table.getByText('跨楼栋支援', { exact: true })).toBeVisible()
    await expect(table.getByText('负载 3/100', { exact: true })).toBeVisible()
    const detailGeometry = await table.evaluate((t) => {
      const row = t.querySelector('.history-detail-row')!
      const cell = row.querySelector('td')!
      const detail = row.querySelector('.history-detail')!
      const heading = row.querySelector('.history-score h3')!
      const score = row.querySelector('.history-score strong')!
      const title = t.querySelector('.history-ticket strong')!
      const rect = (e: Element) => {
        const b = e.getBoundingClientRect()
        return { x: b.x, y: b.y, width: b.width, height: b.height, right: b.right, bottom: b.bottom }
      }
      const style = (e: Element) => {
        const c = getComputedStyle(e)
        return {
          background: c.backgroundColor,
          radius: c.borderRadius,
          border: c.borderTopWidth,
          font: c.fontSize,
          color: c.color,
        }
      }
      return {
        width: document.documentElement.clientWidth,
        scrollWidth: document.documentElement.scrollWidth,
        row: rect(row),
        cell: { ...rect(cell), ...style(cell) },
        content: { ...rect(detail), ...style(detail) },
        heading: { ...rect(heading), ...style(heading) },
        score: { ...rect(score), ...style(score) },
        title: rect(title),
        tags: [...row.querySelectorAll('.history-reason')].map((tag) => ({
          ...rect(tag),
          ...style(tag),
          text: tag.textContent?.trim(),
          textRect: (() => {
            const range = document.createRange()
            range.selectNodeContents(tag)
            const text = range.getBoundingClientRect()
            return { x: text.x, width: text.width }
          })(),
          justifyContent: getComputedStyle(tag).justifyContent,
          interactive: tag.matches('button, a, [role="button"]'),
          scrollWidth: (tag as HTMLElement).scrollWidth,
          clientWidth: (tag as HTMLElement).clientWidth,
        })),
      }
    })
    expect(detailGeometry.tags).toHaveLength(4)
    expect(detailGeometry.cell.background).toBe('rgb(247, 249, 253)')
    expect(detailGeometry.content.background).toBe('rgba(0, 0, 0, 0)')
    expect(Math.abs(detailGeometry.row.x - detailGeometry.cell.x)).toBeLessThanOrEqual(1)
    expect(Math.abs(detailGeometry.row.width - detailGeometry.cell.width)).toBeLessThanOrEqual(1)
    expect(Math.abs(detailGeometry.title.x - detailGeometry.heading.x)).toBeLessThanOrEqual(1)
    expect(Math.abs(detailGeometry.heading.x - detailGeometry.score.x)).toBeLessThanOrEqual(1)
    expect(detailGeometry.score.y).toBeGreaterThanOrEqual(detailGeometry.heading.bottom)
    expect(detailGeometry.heading.font).toBe('13px')
    expect(detailGeometry.score.font).toBe('18px')
    for (const tag of detailGeometry.tags) {
      expect(tag.x).toBeGreaterThan(detailGeometry.score.x + detailGeometry.score.width)
      expect(tag.radius).toBe('8px')
      expect(tag.border).toBe('1px')
      expect(tag.background).toBe('rgb(255, 255, 255)')
      expect(tag.interactive).toBe(false)
      expect(tag.scrollWidth).toBeLessThanOrEqual(tag.clientWidth + 1)
      expect(tag.right).toBeLessThanOrEqual(detailGeometry.content.right + 1)
      if (width >= 1024) {
        expect(tag.width).toBeGreaterThanOrEqual(128)
        expect(tag.width).toBeLessThanOrEqual(132)
        expect(tag.height).toBeGreaterThanOrEqual(33)
        expect(tag.height).toBeLessThanOrEqual(35)
        expect(tag.justifyContent).toBe('center')
        expect(Math.abs(tag.textRect.x + tag.textRect.width / 2 - (tag.x + tag.width / 2))).toBeLessThanOrEqual(1)
      }
    }
    if (width === 1440) {
      expect(detailGeometry.row.height).toBeGreaterThanOrEqual(56)
      expect(detailGeometry.row.height).toBeLessThanOrEqual(80)
      for (const tag of detailGeometry.tags) {
        expect(
          Math.abs(tag.y + tag.height / 2 - (detailGeometry.content.y + detailGeometry.content.height / 2)),
        ).toBeLessThanOrEqual(1)
        expect(Math.abs(tag.y - detailGeometry.tags[0].y)).toBeLessThanOrEqual(1)
      }
      for (let index = 1; index < detailGeometry.tags.length; index++) {
        const gap = detailGeometry.tags[index].x - detailGeometry.tags[index - 1].right
        expect(gap).toBeGreaterThanOrEqual(24)
        expect(gap).toBeLessThanOrEqual(44)
      }
    }
    if (process.env.DISPATCH_HISTORY_SHOTS)
      await writeFile(
        resolve(process.env.DISPATCH_HISTORY_SHOTS, 'history-expanded-geometry-' + width + '.json'),
        JSON.stringify(detailGeometry, null, 2),
      )
    await testInfo.attach('expanded-prototype-geometry', {
      body: JSON.stringify(detailGeometry, null, 2),
      contentType: 'application/json',
    })
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    if (process.env.DISPATCH_HISTORY_SHOTS)
      await page.screenshot({
        path: resolve(process.env.DISPATCH_HISTORY_SHOTS, 'history-expanded-' + width + '.png'),
        fullPage: true,
        animations: 'disabled',
      })
    await table.getByRole('button', { name: '查看详情：' + second }).click()
    await expect(table.getByRole('button', { name: '查看详情：' + first })).toHaveAttribute('aria-expanded', 'false')
    await expect(table.getByText('68.4 分', { exact: true })).toHaveCount(0)
    await expect(table.getByText('90 分', { exact: true })).toBeVisible()
    await expect(table.getByText('历史评分 4.5', { exact: true })).toBeVisible()
    await expect(table.locator('.history-detail-row')).toHaveCount(1)
    await table.getByRole('button', { name: '收起详情：' + second }).click()
    await expect(table.locator('.history-detail-row')).toHaveCount(0)
    await table.getByRole('button', { name: '查看详情：' + first }).click()
    await page.getByRole('tab', { name: '待派单' }).click()
    await page.getByRole('tab', { name: '派单记录' }).click()
    await expect(table.locator('.history-record')).toHaveCount(records.length)
    await expect(table.locator('.history-detail-row')).toHaveCount(0)
    expect(historyReads).toBeGreaterThanOrEqual(2)
  })
}

for (const width of [1440, 390, 320]) {
  test('管理员统一通知模态框 ' + width, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 940 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'dispatch-notice-fixture'))
    const base = { ticketId: '10', ticketNo: 'RP-20261226-001', createdAt: '2026-12-26T13:21:00Z', read: false }
    let items = [
      { ...base, id: '1', type: 'EMERGENCY_UNCLAIMED', caseId: '87', createdAt: '2026-12-26T13:31:00Z' },
      { ...base, id: '2', type: 'EMERGENCY_BACKUP', caseId: '88', ticketNo: 'RP-20261226-002' },
      { ...base, id: '3', type: 'DISPATCH_PENDING', ticketNo: 'RP-20261226-003' },
      {
        ...base,
        id: '4',
        type: 'EMERGENCY_SUPPLEMENT',
        caseId: '123456789012345678901234567890',
        ticketNo: 'RP-20261226-' + '1234567890'.repeat(6),
        createdAt: '2025-11-30T23:24:00Z',
      },
      { ...base, id: '5', type: 'DISPATCH_ASSIGNED', read: false },
      { ...base, id: '6', type: 'EMERGENCY_PRIMARY', caseId: '91' },
      { ...base, id: '7', type: 'EMERGENCY_HANDOVER', caseId: '92' },
      { ...base, id: '8', type: 'REPAIR_COMPLETED' },
      { ...base, id: '9', type: 'EMERGENCY_BACKUP', caseId: '93' },
    ].map((item, index) => ({ ...item, id: String(9 - index) }))
    const job = {
      id: '9',
      status: 'COMPLETE',
      success: 17,
      failed: 2,
      total: 19,
      processed: 19,
      unprocessed: 0,
      traceId: 'import-trace',
      createdAt: '2026-12-26T13:28:00Z',
    }
    let jobs: Array<typeof job | Omit<typeof job, 'createdAt'>> = [
      job,
      {
        id: 'LEGACY',
        status: 'INTERRUPTED',
        success: 1,
        failed: 0,
        total: 2,
        processed: 1,
        unprocessed: 1,
        traceId: 'legacy',
      },
    ]
    let failMark = true
    const marked: string[] = []
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const path = new URL(route.request().url()).pathname
        const ok = (data: unknown) => route.fulfill({ json: { data, code: 0 } })
        if (path === '/api/auth/me')
          return ok({
            id: '90',
            roles: ['ADMIN'],
            permissions: [],
            displayName: '系统管理员',
            mustChangePassword: false,
          })
        if (path === '/api/emergencies/capability')
          return ok({
            mode: 'PRODUCTION',
            available: true,
            canManage: true,
            canDuty: false,
            canReport: false,
            manualReview: true,
          })
        if (path === '/api/admin/emergencies/notifications') {
          const hazards = items.filter((i) => i.caseId)
          return ok({ items: hazards, unread: hazards.filter((i) => !i.read).length })
        }
        if (path === '/api/notifications')
          return ok({ items: items.filter((i) => i.id !== '1'), unread: items.filter((i) => !i.read).length })
        if (path === '/api/admin/users/imports') return ok({ items: jobs, total: jobs.length })
        if (path === '/api/admin/categories') return ok({ items: [], total: 0, page: 1, size: 10 })
        if (/^\/api\/notifications\/.+\/read$/.test(path)) {
          const id = path.split('/')[3]
          marked.push(id)
          if (failMark) {
            failMark = false
            return route.fulfill({ status: 500, json: { code: 50001 } })
          }
          items = items.map((i) => (i.id === id ? { ...i, read: true } : i))
          return ok({ read: true })
        }
        if (path === '/api/admin/dispatch/workers')
          return ok({ items: [], total: 0, page: 1, size: 10, categories: directory, buildings })
        if (path === '/api/admin/dispatch/queue') return ok({ items: [], total: 0, page: 1, size: 15 })
        if (path === '/api/admin/dispatch/history' || path === '/api/admin/emergencies') return ok([])
        return route.fulfill({ status: 404, json: { code: 40401 } })
      },
    )
    await page.goto('/admin/dispatch')
    const trigger = page.getByRole('button', { name: /^通知，|^通知$/ })
    await expect(trigger).toHaveCount(1)
    await expect(page.getByRole('button', { name: /派单通知/ })).toHaveCount(0)
    await expect(trigger).toHaveAccessibleName('通知，9 条未读')
    await trigger.click()
    const panel = page.getByRole('dialog', { name: '通知' })
    const list = panel.getByRole('list', { name: '通知列表' })
    const allRows = list.getByRole('listitem')
    const rows = list.locator('[data-notice-id]')
    const importRow = list.locator('[data-import-id="9"]')
    if (width === 320) {
      const backupTitle = rows.locator('strong').filter({ hasText: '险情备岗待接管 · #88' })
      await expect(backupTitle).toBeVisible()
      expect(await backupTitle.evaluate((title) => title.scrollWidth <= title.clientWidth)).toBe(true)
    }
    await expect(allRows).toHaveCount(11)
    await expect(panel.locator('.el-dialog__footer')).toHaveCount(0)
    await expect(panel.getByRole('link', { name: '查看导入记录' })).toHaveCount(2)
    await expect(rows).toHaveCount(9)
    await expect(importRow.getByText('成功 17 人，失败 2 人', { exact: false })).toBeVisible()
    await expect(importRow.getByRole('link', { name: '查看导入记录' })).toHaveAttribute(
      'href',
      '/admin/users/import#import-history',
    )
    await expect(importRow.getByRole('button', { name: '标记已读' })).toHaveCount(0)
    await expect(importRow.locator('time')).toHaveAttribute('datetime', job.createdAt)
    await expect(list.locator('[data-import-id="LEGACY"]').getByText('时间未提供')).toBeVisible()
    await expect(panel.getByText('站内通知不能保证离线送达，已读不是接管。')).toHaveCount(0)
    await expect(panel.getByRole('heading', { name: '导入通知', exact: true })).toHaveCount(0)
    await expect(panel.getByText('暂无导入通知')).toHaveCount(0)
    expect(await allRows.evaluateAll((rs) => rs.map((r) => r.getAttribute('data-row-key')))).toEqual([
      'notice:9',
      'import:9',
      'notice:8',
      'notice:7',
      'notice:5',
      'notice:4',
      'notice:3',
      'notice:2',
      'notice:1',
      'notice:6',
      'import:LEGACY',
    ])
    await expect(panel.locator('.unified-notice-count')).toHaveText('9 条未读')
    await expect(rows.first().getByRole('link', { name: '查看险情' })).toHaveAttribute(
      'href',
      '/admin/emergencies?event=87',
    )
    await expect(rows.nth(2).getByRole('link', { name: '查看工单' })).toHaveAttribute(
      'href',
      '/admin/dispatch?ticket=10',
    )
    await expect(rows.getByText('新任务', { exact: true })).toBeVisible()
    await expect(rows.getByText('维修完成，待确认', { exact: true })).toBeVisible()
    const shell = page.locator('.el-dialog.unified-notice-dialog')
    await expect(shell).toBeVisible()
    await expect
      .poll(() =>
        shell.evaluate(
          (e) =>
            (e.closest('.el-overlay-dialog') ?? e)
              .getAnimations({ subtree: true })
              .filter((animation) => animation.playState === 'running').length,
        ),
      )
      .toBe(0)
    const measure = await shell.evaluate((p) => {
      const box = (e: Element) => {
        const r = e.getBoundingClientRect()
        return { x: r.x, y: r.y, width: r.width, height: r.height, right: r.right, bottom: r.bottom }
      }
      const css = (e: Element) => {
        const c = getComputedStyle(e)
        return { background: c.backgroundColor, radius: c.borderRadius, font: c.fontSize, color: c.color }
      }
      const list = p.querySelector('.notice-list')!
      return {
        viewport: {
          w: document.documentElement.clientWidth,
          h: document.documentElement.clientHeight,
          scroll: document.documentElement.scrollWidth,
          layoutWidth: Math.min(
            document.documentElement.clientWidth,
            document.documentElement.getBoundingClientRect().width,
            document.body.clientWidth,
          ),
        },
        panel: { ...box(p), ...css(p) },
        header: box(p.querySelector('.unified-notice-heading')!),
        importRows: p.querySelectorAll('[data-import-id]').length,
        list: {
          ...box(list),
          scrollHeight: list.scrollHeight,
          clientHeight: list.clientHeight,
          scrollWidth: list.scrollWidth,
          clientWidth: list.clientWidth,
          scrollbar: getComputedStyle(list).scrollbarWidth,
          scrollbarWidth: getComputedStyle(list, '::-webkit-scrollbar').width,
        },
        rows: [...list.querySelectorAll('.notice-item')].map((row) => {
          const el = (q: string) => row.querySelector(q)!
          const title = el('.notice-row-heading strong')
          const time = el('time, .notice-time-missing')
          const ticket = el('.notice-ticket')
          return {
            ...box(row),
            ...css(row),
            icon: { ...box(el('.notice-symbol')), ...css(el('.notice-symbol')) },
            title: { ...box(title), ...css(title), text: title.textContent },
            time: { ...box(time), ...css(time) },
            ticket: {
              ...box(ticket),
              ...css(ticket),
              scrollWidth: ticket.scrollWidth,
              clientWidth: ticket.clientWidth,
            },
            dot: box(el('.notice-indicator')),
            actions: box(el('.notice-actions')),
            source: row.getAttribute('data-row-key'),
            mark: row.querySelector('.notice-mark') ? box(el('.notice-mark')) : null,
            link: row.querySelector('.notice-link') ? box(el('.notice-link')) : null,
          }
        }),
      }
    })
    expect(measure.panel.x).toBeGreaterThanOrEqual(11)
    expect(measure.panel.right).toBeLessThanOrEqual(measure.viewport.layoutWidth - 11)
    expect(measure.panel.bottom).toBeLessThanOrEqual(measure.viewport.h)
    expect(measure.panel.width).toBeLessThanOrEqual(measure.viewport.layoutWidth - 22)
    expect(measure.importRows).toBe(2)
    expect(parseFloat(measure.panel.radius)).toBeGreaterThanOrEqual(16)
    expect(measure.list.scrollHeight).toBeGreaterThan(measure.list.clientHeight)
    expect(measure.list.scrollWidth).toBeLessThanOrEqual(measure.list.clientWidth + 1)
    expect(measure.list.scrollbarWidth).toBe('4px')
    expect(measure.list.width - measure.list.clientWidth).toBeLessThanOrEqual(4)
    for (const row of measure.rows) {
      expect(row.background).toBe('rgb(255, 255, 255)')
      expect(row.icon.width).toBeCloseTo(36, 2)
      expect(row.icon.height).toBeCloseTo(36, 2)
      expect(row.title.font).toBe('14px')
      expect(row.time.font).toBe('12px')
      expect(row.time.right).toBeLessThanOrEqual(row.right)
      expect(row.ticket.scrollWidth).toBeLessThanOrEqual(row.ticket.clientWidth + 1)
      if (row.mark) {
        expect(row.mark.height).toBeGreaterThanOrEqual(32)
        expect(row.mark.right).toBeLessThanOrEqual(row.right)
      } else expect(row.source).toMatch(/^import:/)
      expect(row.title.right <= row.time.x + 1 || row.title.bottom <= row.time.y + 1).toBe(true)
    }
    const first = measure.rows[0]
    expect(Math.abs(first.mark!.y - first.link!.y)).toBeLessThanOrEqual(1)
    if (width === 1440) {
      expect(measure.panel.height).toBeGreaterThanOrEqual(400)
      expect(measure.panel.height).toBeLessThanOrEqual(measure.viewport.h - 32)
      expect(measure.rows[0].height).toBeGreaterThanOrEqual(92)
      expect(measure.rows[0].height).toBeLessThanOrEqual(110)
    }
    const target = process.env.DISPATCH_NOTICE_SHOTS
    const capture = async (name: string) => {
      if (target)
        await page.screenshot({
          path: resolve(target, 'notice-' + name + '-' + width + '.png'),
          fullPage: true,
          animations: 'disabled',
        })
    }
    if (target) await writeFile(resolve(target, 'notice-geometry-' + width + '.json'), JSON.stringify(measure, null, 2))
    await testInfo.attach('notice-geometry', {
      body: JSON.stringify(measure, null, 2),
      contentType: 'application/json',
    })
    await capture('open')
    const verifyLongCaseNumber = async (theme: 'light' | 'dark') => {
      if (width !== 320) return
      const title = rows.locator('strong').filter({ hasText: /#123456789012345678901234567890$/ })
      await title.scrollIntoViewIfNeeded()
      await expect(title).toBeVisible()
      const geometry = await title.evaluate((element) => {
        const titleBox = element.getBoundingClientRect()
        const range = document.createRange()
        range.selectNodeContents(element)
        return {
          text: element.textContent,
          clientWidth: element.clientWidth,
          scrollWidth: element.scrollWidth,
          lines: Array.from(range.getClientRects()).map((line) => ({
            width: line.width,
            withinTitle: line.left >= titleBox.left - 1 && line.right <= titleBox.right + 1,
          })),
        }
      })
      expect(geometry.text).toContain('#123456789012345678901234567890')
      expect(geometry.scrollWidth).toBeLessThanOrEqual(geometry.clientWidth + 1)
      expect(geometry.lines.length).toBeGreaterThan(1)
      expect(geometry.lines.every((line) => line.withinTitle)).toBe(true)
      await capture('full-case-number-' + theme)
      await testInfo.attach('full-case-number-' + theme, {
        body: JSON.stringify(geometry, null, 2),
        contentType: 'application/json',
      })
      await list.evaluate((element) => (element.scrollTop = 0))
    }
    const verifyViewLinkStyles = async (theme: 'light' | 'dark') => {
      const viewLinks = [
        rows.first().getByRole('link', { name: '查看险情' }),
        rows.getByRole('link', { name: '查看工单' }),
        importRow.getByRole('link', { name: '查看导入记录' }),
      ]
      const background = theme === 'light' ? 'rgb(226, 239, 255)' : 'rgb(34, 60, 93)'
      for (const [index, link] of viewLinks.entries()) {
        await link.focus()
        await page.keyboard.press('Tab')
        await page.keyboard.press('Shift+Tab')
        await expect(link).toBeFocused()
        await expect(link).toHaveCSS('text-decoration-line', 'none')
        await expect(link).toHaveCSS('outline-style', 'solid')
        await expect(link).toHaveCSS('background-color', background)
        if (index === 0) await capture('view-focus-' + theme)
        await link.evaluate((element) => (element as HTMLElement).blur())
        await link.hover()
        await expect(link).not.toBeFocused()
        await expect(link).toHaveCSS('text-decoration-line', 'none')
        await expect(link).toHaveCSS('background-color', background)
        if (index === 0) await capture('view-hover-' + theme)
      }
    }
    await verifyLongCaseNumber('light')
    await verifyViewLinkStyles('light')
    await page.keyboard.press('Escape')
    await expect(panel).toBeHidden()
    await page.getByRole('button', { name: '切换到暗色' }).click()
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
    await trigger.click()
    await expect(panel).toBeVisible()
    await verifyLongCaseNumber('dark')
    await verifyViewLinkStyles('dark')
    await page.keyboard.press('Escape')
    await expect(panel).toBeHidden()
    await page.getByRole('button', { name: '切换到亮色' }).click()
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'light')
    await trigger.click()
    await expect(panel).toBeVisible()
    const markButton = rows.first().getByRole('button', { name: '标记已读' })
    await rows.first().getByRole('link', { name: '查看险情' }).focus()
    await page.keyboard.press('Tab')
    await expect(markButton).toBeFocused()
    await expect(markButton).toHaveCSS('text-decoration-line', 'none')
    await expect(markButton).toHaveCSS('outline-style', 'solid')
    await expect(markButton).toHaveCSS('background-color', 'rgb(226, 239, 255)')
    await capture('focus')
    await markButton.hover()
    await expect(markButton).toHaveCSS('text-decoration-line', 'none')
    await markButton.click()
    await expect(panel.getByRole('alert')).toContainText('未能标记已读，请重试')
    await expect(panel.locator('.unified-notice-count')).toHaveText('9 条未读')
    await rows.first().getByRole('button', { name: '标记已读' }).click()
    const readRow = rows.filter({ hasText: '险情无人接管 · #87' })
    await expect(readRow.getByText('已读', { exact: true })).toHaveCSS('color', 'rgb(21, 128, 61)')
    await expect(readRow.getByRole('button', { name: '标记已读' })).toHaveCount(0)
    await expect(readRow.getByText('已读', { exact: true })).toBeFocused()
    await expect(panel.locator('.unified-notice-count')).toHaveText('8 条未读')
    expect(marked).toEqual(['9', '9'])
    await expect(rows.first().getByRole('link', { name: '查看险情' })).toHaveAttribute(
      'href',
      '/admin/emergencies?event=87',
    )
    await capture('read')
    await list.evaluate((el) => {
      el.scrollTop = el.scrollHeight
    })
    await expect.poll(() => list.evaluate((el) => el.scrollTop)).toBeGreaterThan(0)
    await capture('scroll')
    await page.keyboard.press('Escape')
    await expect(panel).toBeHidden()
    await expect(trigger).toBeFocused()
    await trigger.click()
    await expect(panel).toBeVisible()
    await panel.getByRole('link', { name: '查看工单' }).click()
    await expect(panel).toBeHidden()
    await expect(page).toHaveURL(/admin\/dispatch\?ticket=10/)
    await page.goto('/admin/categories')
    await expect(trigger).toHaveAccessibleName('通知，8 条未读')
    await trigger.click()
    await expect(panel.locator('.unified-notice-count')).toHaveText('8 条未读')
    await expect(readRow.getByText('已读', { exact: true })).toBeVisible()
    await readRow.getByRole('link', { name: '查看险情' }).click()
    await expect(page).toHaveURL(/admin\/emergencies\?event=87/)
    await expect(panel).toBeHidden()
    expect(marked).toEqual(['9', '9'])
    // 普通通知仍存在但导入为空时，不渲染一个孤立导入空区。
    jobs = []
    await page.goto('/admin/dispatch')
    await trigger.click()
    await expect(rows).toHaveCount(9)
    await expect(list.locator('[data-import-id]')).toHaveCount(0)
    await expect(panel.getByText('暂无导入通知')).toHaveCount(0)
    await expect(panel.getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
    await expect(panel.locator('.el-dialog__footer')).toHaveCount(0)
    await capture('no-import')
    await page.keyboard.press('Escape')
    // 只有导入任务时未读仍为0，不能假标记已读。
    items = []
    jobs = [job]
    await page.goto('/admin/dispatch')
    await trigger.click()
    await expect(panel.locator('.unified-notice-count')).toHaveText('0 条未读')
    await expect(allRows).toHaveCount(1)
    await expect(importRow.getByRole('button', { name: '标记已读' })).toHaveCount(0)
    await capture('import-only')
    await importRow.getByRole('link', { name: '查看导入记录' }).click()
    await expect(page).toHaveURL(/admin\/users\/import#import-history/)
    await expect(panel).toBeHidden()
    jobs = []
    await page.goto('/admin/dispatch')
    await page.getByRole('button', { name: '通知', exact: true }).click()
    await expect(panel.getByText('暂无通知', { exact: true })).toHaveCount(1)
    await expect(panel.getByText('暂无导入通知')).toHaveCount(0)
    await expect(panel.getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
    await expect(panel.locator('.el-dialog__footer')).toHaveCount(0)
    await capture('empty')
  })
}

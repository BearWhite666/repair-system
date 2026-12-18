import { expect, test } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'

const actor = {
  id: '900',
  username: 'fixture-admin',
  displayName: '测试管理员',
  roles: ['ADMIN'],
  permissions: [],
  mustChangePassword: false,
}
const job = {
  id: 'a7c3e0b1-job',
  status: 'COMPLETE',
  total: 2,
  processed: 2,
  success: 1,
  failed: 1,
  unprocessed: 0,
  traceId: 'fixture-trace',
}
const user = {
  id: '12',
  employeeNo: 'S-2026-0317-00001',
  username: '测试用户',
  displayName: '测试用户',
  phone: null,
  department: '测试部门',
  building: null,
  status: 'ACTIVE',
  role: 'REPORTER',
  version: 0,
  mustChangePassword: true,
}
const envelope = (data: unknown) => ({ code: 0, message: 'ok', data, traceId: 'fixture-trace' })
const paged = (items: unknown[]) => ({ items, total: items.length, page: 1, size: 20 })

for (const width of [1920, 1440, 768, 390]) {
  test('user management and import layout at ' + width, async ({ page, baseURL }, testInfo) => {
    if (!baseURL) throw new Error('用户管理测试需要 Playwright baseURL')
    const apiOrigin = new URL(baseURL).origin
    const folder = testInfo.outputPath('ui-regression')
    await mkdir(folder, { recursive: true })
    await page.setViewportSize({ width, height: width === 390 ? 844 : 950 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-user-ui-token'))
    let created = false
    let submitted = false
    let listError = false
    let listSlow = false
    let withoutPermission = false
    let invalid = true
    let importStage = 0
    await page.route(
      (url) => url.origin === apiOrigin && url.pathname.startsWith('/api/'),
      async (route) => {
        const request = route.request()
        const path = new URL(request.url()).pathname
        if (path === '/api/auth/logout') return route.fulfill({ json: envelope(null) })
        if (path === '/api/auth/me') return route.fulfill({ json: envelope(actor) })
        if (path === '/api/admin/categories') return route.fulfill({ json: envelope(paged([])) })
        if (path === '/api/admin/users/numbering-options') {
          return route.fulfill({
            json: envelope([{ orgCode: '0317', collegeId: 'c1', collegeName: '测试学院', departmentName: '测试部门' }]),
          })
        }
        if (path === '/api/admin/users' && request.method() === 'POST') {
          const input = request.postDataJSON()
          expect(input.orgCode).toBe('0317')
          expect(input.employeeNo).toBeUndefined()
          if (invalid) return route.fulfill({ status: 400, json: { code: 40001, message: '四位组织代码无效或未启用' } })
          created = true
          return route.fulfill({ status: 201, json: envelope(user) })
        }
        if (path === '/api/admin/users/' + user.id && request.method() === 'GET')
          return route.fulfill({ json: envelope(user) })
        if (path === '/api/admin/users') {
          if (withoutPermission)
            return route.fulfill({ status: 403, json: { code: 40301, message: '没有权限查看用户列表' } })
          if (listSlow) await new Promise((resolve) => setTimeout(resolve, 1200))
          if (listError) return route.fulfill({ status: 503, json: { code: 50000, message: '暂时无法加载用户列表' } })
          return route.fulfill({ json: envelope(paged(created ? [user] : [])) })
        }
        if (path === '/api/admin/users/import' && request.method() === 'POST') {
          expect(request.headers()['idempotency-key']).toBeTruthy()
          submitted = true
          return route.fulfill({
            status: 202,
            json: envelope({ ...job, status: 'QUEUED', processed: 0, success: 0, failed: 0 }),
          })
        }
        if (path === '/api/admin/users/imports') return route.fulfill({ json: envelope(paged(submitted ? [job] : [])) })
        if (path === '/api/admin/users/imports/a7c3e0b1-job') {
          importStage++
          if (importStage === 1) await new Promise((resolve) => setTimeout(resolve, 900))
          return route.fulfill({
            json: envelope(importStage <= 2 ? { ...job, status: 'RUNNING', processed: 1, success: 1, failed: 0 } : job),
          })
        }
        if (/\/a7c3e0b1-job\/(rows|errors)$/.test(path)) {
          const bad = { line: 3, status: 'FAILED', code: 'INVALID_ORG_CODE', employeeNo: null }
          const good = { line: 2, status: 'SUCCESS', code: null, employeeNo: user.employeeNo }
          return route.fulfill({ json: envelope(paged(path.endsWith('/errors') ? [bad] : [good, bad])) })
        }
        return route.fulfill({ status: 404, json: { code: 40401 } })
      },
    )

    await page.goto('/admin/categories')
    await expect(page.getByRole('heading', { name: '故障分类' })).toBeVisible()
    const rail = page.locator('#admin-sidebar')
    const adminNav = rail.getByRole('navigation', { name: '管理导航' })
    await expect(rail).toBeVisible()
    const initialExpanded = width >= 1024
    await expect(rail).toHaveAttribute('data-expanded', String(initialExpanded))
    if (width < 768) {
      await page.getByRole('button', { name: '打开导航' }).click()
      await page.getByRole('navigation', { name: '移动端管理导航' }).getByRole('link', { name: '用户管理' }).click()
    } else {
      await page.getByRole('button', { name: initialExpanded ? '折叠侧栏' : '展开侧栏' }).click()
      await expect(rail).toHaveAttribute('data-expanded', String(!initialExpanded))
      await adminNav.getByRole('link', { name: '用户管理' }).click()
      await expect(page).toHaveURL(/\/admin\/users$/)
      await expect(rail).toHaveAttribute('data-expanded', String(!initialExpanded))
      await page.reload()
      await expect(rail).toHaveAttribute('data-expanded', String(!initialExpanded))
      await page.getByRole('button', { name: initialExpanded ? '展开侧栏' : '折叠侧栏' }).click()
    }
    await expect(page).toHaveURL(/\/admin\/users$/)
    await expect(rail).toBeVisible()
    await expect(adminNav.getByRole('link', { name: '用户管理' })).toHaveAttribute('aria-current', 'page')
    await expect(page.getByRole('heading', { name: '用户管理' })).toBeVisible()
    await expect(page.getByText('没有符合条件的用户')).toBeVisible()
    const shot = (state: string) =>
      page.screenshot({ animations: 'disabled', path: resolve(folder, 'users-' + state + '-' + width + '.png') })
    const workspace = page.getByRole('main')
    const checkWorkspace = async (cardSelector: string) => {
      const box = await workspace.boundingBox()
      const railBox = await rail.boundingBox()
      const card = await workspace.locator(cardSelector).boundingBox()
      const viewport = page.viewportSize()!
      const gutter = width >= 768 ? 24 : 16
      expect(box).not.toBeNull()
      expect(railBox).not.toBeNull()
      expect(card).not.toBeNull()
      expect(Math.abs(box!.x - railBox!.width)).toBeLessThanOrEqual(1)
      expect(Math.abs(box!.x + box!.width - viewport.width)).toBeLessThanOrEqual(1)
      expect(Math.abs(card!.x + card!.width - (viewport.width - gutter))).toBeLessThanOrEqual(1)
      expect(card!.y + card!.height).toBeLessThan(viewport.height - gutter - 1)
    }
    await checkWorkspace('.user-table-card')
    if (width === 1920) {
      await page.getByRole('button', { name: '折叠侧栏' }).click()
      await expect(rail).toHaveAttribute('data-expanded', 'false')
      await checkWorkspace('.user-table-card')
      await page.getByRole('button', { name: '展开侧栏' }).click()
      await expect(rail).toHaveAttribute('data-expanded', 'true')
      await checkWorkspace('.user-table-card')
    }
    await shot('list-empty')
    listError = true
    listSlow = true
    await page.getByRole('button', { name: '查询' }).click()
    await expect(page.getByRole('status')).toHaveText('正在加载用户列表…')
    await expect(page.getByText('没有符合条件的用户')).toHaveCount(0)
    await shot('list-loading')
    await expect(page.getByRole('alert')).toContainText('暂时无法加载用户列表')
    await expect(page.getByRole('status')).toHaveCount(0)
    await expect(page.getByText('没有符合条件的用户')).toHaveCount(0)
    await shot('list-error')
    listError = false
    listSlow = false
    await page.getByRole('button', { name: '重试' }).click()
    await expect(page.getByText('没有符合条件的用户')).toBeVisible()
    await expect(page.getByRole('status')).toHaveCount(0)
    withoutPermission = true
    await page.getByRole('button', { name: '查询' }).click()
    await expect(page.getByRole('alert')).toContainText('没有权限查看用户列表')
    await shot('list-forbidden')
    withoutPermission = false
    await page.getByRole('button', { name: '重试' }).click()
    await expect(page.getByRole('alert')).toHaveCount(0)
    await page.getByRole('button', { name: '新建用户' }).click()
    await page.getByLabel('用户名').fill('测试用户')
    await page.getByLabel('姓名').fill('测试用户')
    await page.getByLabel('所属组织').selectOption('0317')
    await page.getByLabel('楼栋').focus()
    await expect(page.getByLabel('楼栋')).toBeInViewport()
    await shot('create-bottom')
    await page.getByLabel('用户名').focus()
    await page.screenshot({ animations: 'disabled', path: resolve(folder, 'users-create-' + width + '.png') })
    await page.getByRole('button', { name: '保存' }).click()
    await expect(page.getByRole('dialog').getByRole('alert')).toContainText('四位组织代码无效或未启用')
    await shot('create-validation')
    invalid = false
    await page.getByRole('button', { name: '保存' }).click()
    await expect(page.getByText('已创建账号')).toBeVisible()
    await expect(page.getByText(user.employeeNo).first()).toBeVisible()
    await expect(page.getByRole('dialog')).toBeHidden()
    const accountRow = page.getByRole('row', { name: new RegExp(user.employeeNo) })
    await expect(accountRow.locator('strong')).toBeInViewport()
    await expect(accountRow.getByText('启用', { exact: true })).toBeInViewport()
    const rowBottom = await accountRow.evaluate((row) => row.getBoundingClientRect().bottom)
    const footerTop = await workspace
      .locator('.user-pagination')
      .evaluate((footer) => footer.getBoundingClientRect().top)
    expect(footerTop - rowBottom).toBeLessThan(32)
    const editAction = accountRow.getByRole('button', { name: '编辑', exact: true })
    const moreActions = accountRow.getByRole('button', { name: '更多操作' })
    await expect(editAction).toBeInViewport({ ratio: 1 })
    await expect(moreActions).toBeInViewport({ ratio: 1 })
    await editAction.click()
    await expect(page.getByRole('dialog', { name: '编辑用户' })).toBeVisible()
    await page.getByRole('button', { name: '取消' }).click()
    await expect(page.getByRole('dialog')).toBeHidden()
    await moreActions.click()
    await shot('row-menu')
    await page.getByText('重置密码', { exact: true }).click()
    await expect(page.locator('.el-message-box')).toContainText(user.employeeNo)
    await shot('reset-confirm')
    await page.getByRole('button', { name: '取消' }).click()
    await expect(page.locator('.el-message-box')).toBeHidden()
    await moreActions.click()
    await page.getByRole('menuitem', { name: '禁用', exact: true }).click()
    await expect(page.locator('.el-message-box')).toContainText(user.employeeNo)
    await shot('disable-confirm')
    await page.getByRole('button', { name: '取消' }).click()
    await expect(page.locator('.el-message-box')).toBeHidden()
    await expect(page.locator('.el-overlay').filter({ visible: true })).toHaveCount(0)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    await page.screenshot({ animations: 'disabled', path: resolve(folder, 'users-list-' + width + '.png') })

    await page.getByRole('link', { name: '批量导入' }).click()
    await expect(page.getByRole('heading', { name: '导入用户' })).toBeVisible()
    await checkWorkspace('.el-card:last-child')
    await expect(rail).toBeVisible()
    await expect(adminNav.getByRole('link', { name: '用户管理' })).toHaveAttribute('aria-current', 'location')
    await expect(page.getByRole('button', { name: '开始导入' })).toBeDisabled()
    await page
      .getByLabel('选择 CSV')
      .setInputFiles({ name: '错误格式.txt', mimeType: 'text/plain', buffer: Buffer.from('bad') })
    await expect(page.getByRole('alert')).toContainText('CSV')
    await shot('import-file-error')
    await page.getByLabel('选择 CSV').setInputFiles({
      name: 'fixture.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(
        'username,displayName,personType,startYear,orgCode,phone,building,role,sourcePersonKey\ntest,测试用户,STUDENT,2026,0317,,,REPORTER,one\n',
      ),
    })
    await page.getByRole('button', { name: '开始导入' }).click()
    await expect(page.getByRole('heading', { name: '导入结果' }).locator('..').getByRole('status')).toContainText(
      '排队中',
    )
    await shot('import-queued')
    await expect(page.getByRole('heading', { name: '导入结果' }).locator('..').getByRole('status')).toContainText(
      '导入中',
    )
    if (width === 390) {
      const history = page.getByRole('list', { name: '导入记录' })
      const historyButton = history.getByRole('button', { name: '查看结果' })
      await expect(historyButton).toBeVisible()
      expect(
        await historyButton.evaluate((button) => {
          const list = button.closest('ul')!
          const parent = list.getBoundingClientRect()
          const child = button.getBoundingClientRect()
          return child.left >= parent.left && child.right <= parent.right && child.height >= 44
        }),
      ).toBe(true)
    }
    await shot('import-running')
    await expect(page.getByRole('heading', { name: '导入结果' }).locator('..').getByRole('status')).toContainText(
      '成功 1 · 失败 1',
    )
    const failure = page.getByText('四位组织代码无效或未启用')
    await expect(failure).toBeInViewport()
    expect(await failure.evaluate((cell) => cell.scrollWidth <= cell.clientWidth)).toBeTruthy()
    await page.getByText('只看失败行', { exact: true }).click()
    await expect(page.getByRole('row', { name: /0317-00001/ })).toHaveCount(0)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    await page.screenshot({ animations: 'disabled', path: resolve(folder, 'users-import-' + width + '.png') })
    const resultButton = page.getByRole('button', { name: '查看结果' })
    if (width === 390) {
      await resultButton.scrollIntoViewIfNeeded()
      await expect(resultButton).toBeInViewport({ ratio: 1 })
      await shot('import-history')
    }
    const progress = page.waitForRequest((request) => request.url().endsWith('/imports/a7c3e0b1-job'))
    await resultButton.click()
    await progress
    await expect(failure).toBeVisible()

    await expect(page.getByRole('banner').getByText(actor.displayName, { exact: true })).toHaveCount(0)
    await expect(page.getByRole('banner').getByRole('button', { name: '退出登录' })).toHaveCount(0)
    const exit =
      width >= 1024
        ? rail.getByRole('button', { name: '退出登录' })
        : rail.getByRole('button', { name: '管理员账号菜单' })
    await expect(exit).toBeInViewport({ ratio: 1 })
    const bounds = await exit.boundingBox()
    expect(bounds!.height).toBeGreaterThanOrEqual(44)
    expect(page.viewportSize()!.height - bounds!.y - bounds!.height).toBeLessThan(30)
    if (width >= 1024) await expect(rail.getByText(actor.displayName, { exact: true })).toBeVisible()
    else {
      await exit.focus()
      await exit.press('Enter')
      await expect(page.getByRole('menuitem', { name: actor.displayName })).toBeVisible()
    }
    await shot('sidebar-account')
    const logoutRequest = page.waitForRequest(
      (request) => request.method() === 'POST' && request.url().endsWith('/api/auth/logout'),
    )
    await (width >= 1024 ? exit : page.getByRole('menuitem', { name: '退出登录' })).click()
    await logoutRequest
    await expect(page).toHaveURL(/\/login$/)
    expect(await page.evaluate(() => localStorage.getItem('bx_token'))).toBeNull()
  })
}

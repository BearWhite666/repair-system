import { chromium, expect, test } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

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
  employeeNo: '2026031700001',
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
        if (path === '/api/admin/users/building-options') return route.fulfill({ json: envelope([]) })
        if (path === '/api/admin/users/numbering-options') {
          return route.fulfill({
            json: envelope([
              {
                orgCode: '0317',
                collegeId: 'c1',
                collegeName: '测试学院',
                departmentName: '测试部门',
                personType: 'STUDENT',
              },
            ]),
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
          importStage = 0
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
    const pageGeometry = () =>
      page.locator('main > header').evaluate((heading) => {
        const title = heading.querySelector('h1')!.getBoundingClientRect()
        const action = heading.querySelector('.page-actions')!.getBoundingClientRect()
        return { x: title.x, y: title.y, right: action.right, height: action.height }
      })
    const categoryGeometry = await pageGeometry()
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
      await expect(rail).toHaveCSS(
        'width',
        width < 768
          ? '48px'
          : (await rail.getAttribute('data-expanded')) === 'true'
            ? width > 1320
              ? '236px'
              : '216px'
            : '78px',
      )
      await expect(workspace).toHaveCSS('padding-left', width > 1320 ? '46px' : width >= 768 ? '26px' : '16px')
      const box = await workspace.boundingBox()
      const railBox = await rail.boundingBox()
      const card = await workspace.locator(cardSelector).boundingBox()
      const viewport = await page.evaluate(() => ({
        width: document.body.clientWidth,
        height: window.innerHeight,
      }))
      const gutter = width > 1320 ? 46 : width >= 768 ? 26 : 16
      expect(box).not.toBeNull()
      expect(railBox).not.toBeNull()
      expect(card).not.toBeNull()
      expect(Math.abs(box!.x - railBox!.width)).toBeLessThanOrEqual(1)
      expect(Math.abs(box!.x + box!.width - viewport.width)).toBeLessThanOrEqual(1)
      expect(Math.abs(card!.x + card!.width - (viewport.width - gutter))).toBeLessThanOrEqual(1)
      expect(card!.y + card!.height).toBeLessThan(viewport.height - gutter - 1)
    }
    await checkWorkspace('.user-table-card')
    if (width >= 768) await expect.poll(pageGeometry).toEqual(categoryGeometry)
    if (width === 1440) {
      await page.emulateMedia({ colorScheme: 'light' })
      const theme = page.getByRole('button', { name: '切换到暗色' })
      await theme.click()
      await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
      await expect(page.locator('.user-table-card')).toHaveCSS('background-color', 'rgb(32, 37, 49)')
      await shot('dark')
      await page.getByRole('button', { name: '切换到亮色' }).click()
      await expect(page.locator('html')).toHaveAttribute('data-theme', 'light')
    }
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
    const editor = page.getByRole('dialog', { name: '新建用户' })
    await expect(editor.getByText('填写用户信息并分配角色')).toBeVisible()
    await expect(editor.getByTestId('account-identifier')).toHaveText('保存后自动生成')
    await expect(editor.getByRole('textbox', { name: '学号或工号' })).toHaveCount(0)
    const orgButton = editor.getByRole('button', { name: /^所属院系/ })
    await orgButton.click()
    const orgSearch = editor.getByRole('searchbox', { name: '搜索所属院系' })
    await expect(orgSearch).toBeFocused()
    await orgSearch.press('Escape')
    await expect(editor).toBeVisible()
    await expect(orgButton).toBeFocused()
    await orgButton.click()
    await editor.getByRole('option', { name: /0317/ }).click()
    await expect(orgButton).toHaveAccessibleName(/0317/)
    const fit = await orgButton.evaluate((button) => {
      const box = button.getBoundingClientRect()
      const arrow = button.querySelector('svg')!.getBoundingClientRect()
      const field = button.closest('.directory-select')!.parentElement!.getBoundingClientRect()
      return arrow.right <= box.right && arrow.width > 0 && box.right <= field.right + 1
    })
    expect(fit).toBe(true)
    await page.getByRole('button', { name: /^楼栋/ }).focus()
    await expect(page.getByRole('button', { name: /^楼栋/ })).toBeInViewport()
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
    await expect(accountRow.getByText('正常', { exact: true })).toBeInViewport()
    const rowBottom = await accountRow.evaluate((row) => row.getBoundingClientRect().bottom)
    const footerTop = await workspace
      .locator('.user-pagination')
      .evaluate((footer) => footer.getBoundingClientRect().top)
    expect(footerTop - rowBottom).toBeLessThan(32)
    const editAction = accountRow.getByRole('button', { name: '编辑', exact: true })
    const resetAction = accountRow.getByRole('button', { name: '重置密码' })
    const disableAction = accountRow.getByRole('button', { name: '禁用' })
    await expect(editAction).toBeInViewport({ ratio: 1 })
    await expect(resetAction).toBeInViewport({ ratio: 1 })
    await expect(disableAction).toBeInViewport({ ratio: 1 })
    await editAction.click()
    const editModal = page.getByRole('dialog', { name: '编辑用户' })
    await expect(editModal).toBeVisible()
    const editClose = editModal.locator('button.el-dialog__headerbtn')
    await expect(editClose).toBeVisible()
    const closeOffset = await editClose.evaluate((button) => {
      const buttonRect = button.getBoundingClientRect()
      const icon = button.querySelector('svg')
      if (!icon) throw new Error('Missing close icon')
      const iconRect = icon.getBoundingClientRect()
      return {
        x: iconRect.left + iconRect.width / 2 - (buttonRect.left + buttonRect.width / 2),
        y: iconRect.top + iconRect.height / 2 - (buttonRect.top + buttonRect.height / 2),
      }
    })
    expect(Math.abs(closeOffset.x)).toBeLessThan(0.5)
    expect(Math.abs(closeOffset.y)).toBeLessThan(0.5)
    await shot('edit-close')
    if (width === 1440) await editClose.click()
    else await editModal.getByRole('button', { name: '取消', exact: true }).click()
    await expect(page.getByRole('dialog')).toBeHidden()
    await resetAction.click()
    await expect(page.getByRole('dialog')).toContainText(user.employeeNo)
    await shot('reset-confirm')
    await page.getByRole('button', { name: '取消' }).click()
    await expect(page.getByRole('dialog')).toBeHidden()
    await disableAction.click()
    await expect(page.getByRole('dialog')).toContainText(user.employeeNo)
    await shot('disable-confirm')
    await page.getByRole('button', { name: '取消' }).click()
    await expect(page.getByRole('dialog')).toBeHidden()
    await expect(page.locator('.el-overlay').filter({ visible: true })).toHaveCount(0)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    await page.screenshot({ animations: 'disabled', path: resolve(folder, 'users-list-' + width + '.png') })

    await accountRow.getByRole('checkbox').check()
    await expect(page.getByRole('button', { name: /批量启用/ })).toBeDisabled()
    await page.getByRole('button', { name: /批量禁用/ }).click()
    await expect(page.getByRole('dialog')).toContainText(user.employeeNo)
    await page.getByRole('button', { name: '取消', exact: true }).click()
    await page.getByRole('button', { name: '取消选择' }).click()
    await page.getByRole('button', { name: '列设置' }).click()
    const columns = page.getByRole('dialog', { name: '\u5217\u8bbe\u7f6e' })
    await expect(
      columns.getByText('\u9009\u62e9\u8981\u5728\u7528\u6237\u5217\u8868\u4e2d\u663e\u793a\u7684\u5217'),
    ).toBeVisible()
    const layout = await columns.evaluate((dialog) => {
      const rect = (selector: string) => dialog.querySelector(selector)!.getBoundingClientRect()
      const rows = Array.from(dialog.querySelectorAll('.column-option')).map((row) => {
        const rowBox = row.getBoundingClientRect()
        const track = row.querySelector('.column-track')!
        const trackBox = track.getBoundingClientRect()
        return {
          height: rowBox.height,
          right: rowBox.right - trackBox.right,
          center: (rowBox.top + rowBox.bottom - trackBox.top - trackBox.bottom) / 2,
          width: trackBox.width,
          trackHeight: trackBox.height,
        }
      })
      return {
        rows,
        header: rect('.admin-dialog-heading').left,
        panel: rect('.columns-pane').left,
        footer: rect('.columns-actions').left,
        panelRight: rect('.columns-pane').right,
        footerRight: rect('.columns-actions').right,
      }
    })
    expect(layout.rows).toHaveLength(4)
    for (const row of layout.rows) {
      expect(Math.abs(row.height - 50)).toBeLessThan(0.5)
      expect(Math.abs(row.width - 36)).toBeLessThan(0.5)
      expect(Math.abs(row.trackHeight - 22)).toBeLessThan(0.5)
      expect(Math.abs(row.right)).toBeLessThanOrEqual(1)
      expect(Math.abs(row.center)).toBeLessThanOrEqual(1)
    }
    expect(Math.abs(layout.header - layout.panel)).toBeLessThanOrEqual(1)
    expect(Math.abs(layout.footer - layout.panel)).toBeLessThanOrEqual(1)
    expect(Math.abs(layout.footerRight - layout.panelRight)).toBeLessThanOrEqual(1)
    await shot('columns')
    await page.getByRole('dialog').getByText('最近登录', { exact: true }).click()
    await page.getByRole('button', { name: '应用' }).click()
    await expect(page.getByRole('columnheader', { name: '最近登录' })).toBeHidden()
    if (width === 1440) {
      await page.getByRole('button', { name: '列设置' }).click()
      await page.getByRole('button', { name: '全部显示' }).click()
      await expect(page.getByRole('dialog').getByRole('checkbox', { name: '最近登录' })).toBeChecked()
      await page.getByRole('dialog').getByRole('button', { name: '取消' }).click()
      await expect(page.getByRole('columnheader', { name: '最近登录' })).toBeHidden()
      await page.getByRole('button', { name: '列设置' }).click()
      await page.getByRole('button', { name: '全部显示' }).click()
      await page.getByRole('button', { name: '应用' }).click()
      await expect(page.getByRole('columnheader', { name: '最近登录' })).toBeVisible()
    }
    const toolbar = page.getByRole('group', { name: '用户管理操作' })
    const importHistoryLink = toolbar.getByRole('link', { name: '导入记录', exact: true })
    const openImport = toolbar.getByRole('button', { name: '批量导入' })
    await expect(importHistoryLink).toHaveAttribute('href', '/admin/users/import#import-history')
    await expect(importHistoryLink).toHaveCSS('border-top-style', 'solid')
    await expect(importHistoryLink).toHaveCSS('height', await openImport.evaluate((el) => getComputedStyle(el).height))
    await expect(importHistoryLink).toHaveCSS(
      'border-radius',
      await openImport.evaluate((el) => getComputedStyle(el).borderRadius),
    )
    const assertToolbarFits = async (viewport: number) => {
      for (const action of [importHistoryLink, openImport, toolbar.getByRole('button', { name: '新建用户' })]) {
        const position = await action.boundingBox()
        if (!position) throw new Error('Missing toolbar action')
        expect(position.x).toBeGreaterThanOrEqual(0)
        expect(position.x + position.width).toBeLessThanOrEqual(viewport + 0.5)
      }
    }
    await assertToolbarFits(width)
    if (width === 390) {
      await page.setViewportSize({ width: 320, height: 844 })
      await assertToolbarFits(320)
      await page.setViewportSize({ width, height: 844 })
    }
    await shot('import-toolbar')
    await openImport.click()
    const importModal = page.getByRole('dialog')
    await expect(importModal).toContainText('确认导入')
    await expect(importModal.getByRole('link', { name: /导入记录|全部记录/ })).toHaveCount(0)
    const cancelImport = importModal.getByRole('button', { name: '取消', exact: true })
    const confirmImport = importModal.getByRole('button', { name: '确认导入' })
    await expect(cancelImport).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)')
    await expect(cancelImport).toHaveCSS('border-top-style', 'solid')
    const confirmSize = await confirmImport.evaluate((button) => {
      const style = getComputedStyle(button)
      return { height: style.height, radius: style.borderRadius }
    })
    await expect(cancelImport).toHaveCSS('height', confirmSize.height)
    await expect(cancelImport).toHaveCSS('border-radius', confirmSize.radius)
    await shot('upload')
    if (width === 390) {
      await cancelImport.click()
      await expect(importModal).toBeHidden()
      await page.getByRole('button', { name: '批量导入' }).click()
      await expect(importModal).toBeVisible()
    }
    await page
      .getByLabel('选择 CSV')
      .setInputFiles({ name: 'bad.csv', mimeType: 'text/csv', buffer: Buffer.from('username\ntest') })
    await expect(page.getByRole('dialog').getByRole('alert')).toContainText('首行缺少 8 列')
    await expect(page.getByRole('button', { name: '确认导入' })).toBeDisabled()
    await shot('upload-validation')
    if (width === 1440) {
      await page.getByLabel('选择 CSV').setInputFiles({
        name: 'preview.csv',
        mimeType: 'text/csv',
        buffer: Buffer.from(
          'username,displayName,personType,startYear,orgCode,phone,building,role,sourcePersonKey\nfirst,测试一,STUDENT,2026,0317,,,REPORTER,one\nsecond,测试二,STUDENT,2026,0317,,"第一行\n第二行",REPORTER,two\n',
        ),
      })
      await expect(page.getByRole('dialog').getByRole('status')).toContainText('检测到 2 条记录')
      await expect(page.getByRole('button', { name: '导入 2 条' })).toBeEnabled()
      await shot('upload-ready')
    }
    if (width === 1440) {
      await importModal.getByRole('button', { name: '导入 2 条' }).click()
      const allRecords = importModal.getByRole('link', { name: '查看全部记录' })
      await expect(allRecords).toBeHidden()
      await expect(importModal.getByRole('status')).toContainText('处理完成')
      await expect(importModal.getByText('四位组织代码无效或未启用')).toBeVisible()
      await shot('import-result-link')
      await allRecords.click()
      await expect(page.getByRole('heading', { name: '我的导入记录' })).toBeFocused()
      await page.goBack()
      await expect(importHistoryLink).toBeVisible()
      await expect(importModal).toBeHidden()
    } else {
      await cancelImport.click()
      await expect(importModal).toBeHidden()
    }
    await importHistoryLink.focus()
    await importHistoryLink.press('Enter')
    await expect(page).toHaveURL(/\/admin\/users\/import#import-history$/)
    const historyHeading = page.getByRole('heading', { name: '我的导入记录' })
    await expect(historyHeading).toBeFocused()
    await expect(historyHeading).toBeInViewport()
    await expect(page.getByRole('heading', { name: '导入用户' })).toBeVisible()
    await checkWorkspace('.import-history')
    if (width >= 768) await expect.poll(async () => (await pageGeometry()).x).toBe(categoryGeometry.x)
    await expect(rail).toBeVisible()
    await expect(adminNav.getByRole('link', { name: '用户管理' })).toHaveAttribute('aria-current', 'location')
    await expect(page.getByLabel('选择 CSV')).toHaveCount(0)
    await page.getByRole('button', { name: '批量导入' }).click()
    const uploadDialog = page.getByRole('dialog', { name: '批量导入' })
    await expect(uploadDialog.getByRole('button', { name: '确认导入' })).toBeDisabled()
    await uploadDialog.getByLabel('选择 CSV').setInputFiles({
      name: '错误格式.txt',
      mimeType: 'text/plain',
      buffer: Buffer.from('bad'),
    })
    await expect(uploadDialog.getByRole('alert')).toContainText('CSV')
    await shot('import-file-error')
    await uploadDialog.getByLabel('选择 CSV').setInputFiles({
      name: 'fixture.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(
        'username,displayName,personType,startYear,orgCode,phone,building,role,sourcePersonKey\ntest,测试用户,STUDENT,2026,0317,,,REPORTER,one\n',
      ),
    })
    await uploadDialog.getByRole('button', { name: '导入 1 条' }).click()
    await expect(uploadDialog.getByRole('status')).toContainText('排队中')
    await expect(uploadDialog.getByText('检测到 1 条记录')).toHaveCount(0)
    await shot('import-queued')
    await expect(uploadDialog.getByRole('status')).toContainText('导入中')
    await shot('import-running')
    await expect(uploadDialog.getByRole('status')).toContainText('成功 1 · 失败 1')
    await expect(uploadDialog.getByText('四位组织代码无效或未启用')).toBeVisible()
    await page.keyboard.press('Escape')
    await expect(uploadDialog).toBeHidden()

    const resultButton = page.getByRole('button', { name: '查看结果' })
    if (width === 390) {
      const list = page.getByRole('list', { name: '导入记录' })
      await expect(list.getByRole('button', { name: '查看结果' })).toBeVisible()
      const position = await resultButton.boundingBox()
      expect(position!.height).toBeGreaterThanOrEqual(44)
      expect(position!.x + position!.width).toBeLessThanOrEqual(width)
    }
    await resultButton.scrollIntoViewIfNeeded()
    await shot('import-history')
    const progress = page.waitForRequest((request) => request.url().endsWith('/imports/a7c3e0b1-job'))
    const historyScroll = await page.evaluate(() => window.scrollY)
    await resultButton.focus()
    await resultButton.press('Enter')
    await progress
    const detail = page.getByRole('dialog', { name: '导入结果' })
    const failure = detail.getByText('四位组织代码无效或未启用')
    await expect(failure).toBeVisible()
    await detail.getByText('只看失败行', { exact: true }).click()
    await expect(detail.getByRole('row').filter({ hasText: user.employeeNo })).toHaveCount(0)
    await expect(failure).toBeVisible()
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    if (width === 390) {
      await page.setViewportSize({ width: 320, height: 844 })
      await expect
        .poll(async () =>
          detail.evaluate((el) => {
            const drawer = el.getBoundingClientRect()
            const overlay = el.parentElement!.getBoundingClientRect()
            return Math.abs(drawer.left - overlay.left) <= 1 && Math.abs(drawer.right - overlay.right) <= 1
          }),
        )
        .toBe(true)
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320)
      await page.setViewportSize({ width, height: 844 })
    }
    await page.screenshot({ animations: 'disabled', path: resolve(folder, 'users-import-' + width + '.png') })
    await page.keyboard.press('Escape')
    await expect(detail).toBeHidden()
    await expect(resultButton).toBeFocused()
    expect(await page.evaluate(() => window.scrollY)).toBe(historyScroll)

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
    async function openAccountMenu() {
      await exit.focus()
      await exit.press('Enter')
      await expect(page.getByRole('menuitem', { name: actor.displayName })).toBeVisible()
    }
    if (width < 1024) await openAccountMenu()
    await shot('sidebar-account')
    await (
      width >= 1024
        ? rail.getByRole('button', { name: '个人资料' })
        : page.getByRole('menuitem', { name: actor.displayName })
    ).click()
    const profile = page.getByRole('dialog', { name: '个人资料' })
    await expect(profile).toContainText(actor.displayName)
    await profile.getByRole('button', { name: '退出登录' }).click()
    const confirmation = page.getByRole('dialog', { name: '退出登录' })
    await expect(confirmation.getByRole('button', { name: '取消' })).toBeFocused()
    await confirmation.getByRole('button', { name: '取消' }).click()
    await expect(confirmation).toBeHidden()
    await expect(page).toHaveURL(/\/admin\/users\/import#import-history$/)
    expect(await page.evaluate(() => localStorage.getItem('bx_token'))).not.toBeNull()
    if (width < 1024) await openAccountMenu()
    const logoutRequest = page.waitForRequest(
      (request) => request.method() === 'POST' && request.url().endsWith('/api/auth/logout'),
    )
    await (width >= 1024 ? exit : page.getByRole('menuitem', { name: '退出登录' })).click()
    await confirmation.getByRole('button', { name: '确认退出' }).click()
    await logoutRequest
    await expect(page).toHaveURL(/\/login$/)
    expect(await page.evaluate(() => localStorage.getItem('bx_token'))).toBeNull()
  })
}

test('目录筛选、批量操作与部分失败反馈', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 1275, height: 900 })
  await page.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-user-ui-token'))
  const people = ['林清禾', '周明远', '许知夏', '陈予安', '沈嘉宁', '江文博', '苏雨桐'].map((name, i) => ({
    ...user,
    id: String(i + 1),
    displayName: name,
    employeeNo: [
      '2024031700001',
      '2021031700002',
      '2019031700003',
      '2018031700004',
      '2025031700005',
      '2022031700006',
      '2023031700007',
    ][i],
    department: ['计算机学院', '后勤保障处', '建筑学院', '信息中心', '外国语学院', '后勤保障处', '经济管理学院'][i],
    role: ['REPORTER', 'WORKER', 'REPORTER', 'ADMIN', 'REPORTER', 'WORKER', 'REPORTER'][i],
    personType: [0, 4, 6].includes(i) ? 'STUDENT' : 'STAFF',
    status: i === 5 ? 'DISABLED' : 'ACTIVE',
    lastLoginAt: new Date(Date.now() - (i + 1) * 3600000).toISOString(),
  }))
  const patched: string[] = []
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const url = new URL(route.request().url())
      const path = url.pathname
      const reply = (data: unknown) => route.fulfill({ json: envelope(data) })
      if (path === '/api/auth/me') return reply(actor)
      if (path === '/api/admin/users/imports') return reply(paged([]))
      if (path === '/api/tickets/management/capability')
        return route.fulfill({ status: 404, json: { code: 40401, message: 'task directory not installed' } })
      // V10 合成夹具明确模拟新 feed 尚不可用，旧通知合同仍返回真实空列表。
      if (path === '/api/notifications/feed')
        return route.fulfill({ status: 404, json: { code: 40401, message: 'feed not installed' } })
      if (path === '/api/admin/emergencies/notifications') return reply({ items: [], unread: 0 })
      if (path === '/api/notifications') return reply({ items: [], unread: 0 })
      if (path.endsWith('/building-options')) return reply([])
      if (path.endsWith('/numbering-options'))
        return reply(
          people.map((u, i) => ({
            orgCode: '010' + i,
            collegeName: u.department,
            departmentName: u.department,
            personType: u.personType,
          })),
        )
      if (path === '/api/admin/users') {
        const params = url.searchParams
        return reply(
          paged(
            people.filter(
              (u) =>
                ['role', 'status', 'personType', 'department'].every(
                  (k) => !params.get(k) || params.get(k) === u[k as keyof typeof u],
                ) && u.displayName.includes(params.get('q') || ''),
            ),
          ),
        )
      }
      if (path.endsWith('/status')) {
        const id = path.split('/').at(-2)!
        patched.push(id)
        expect(route.request().postDataJSON()).toEqual({ status: 'DISABLED', version: 0 })
        if (id === '2') return route.fulfill({ status: 409, json: { code: 40901, message: '资料已更新' } })
        people[Number(id) - 1].status = 'DISABLED'
        return reply(null)
      }
      return route.abort()
    },
  )
  await page.goto('/admin/users')
  const save = (name: string) =>
    page.screenshot({ path: testInfo.outputPath(name + '.png'), fullPage: true, animations: 'disabled' })
  async function verifyGradient(dark: boolean) {
    const reference = await page.context().newPage()
    try {
      await reference.setViewportSize(page.viewportSize()!)
      await reference.goto(pathToFileURL(resolve('../.BearWhite/sdlc-workflow/ui/baseline/account.html')).href)
      // 在历史基准上应用 §9.1 新增的统一间距与滚动条占位。
      await reference.addStyleTag({
        content: 'html { scrollbar-gutter: stable } article { margin-top: 26px !important }',
      })
      await reference.evaluate((on) => document.body.classList.toggle('night', on), dark)
      const probe = async (target: typeof page) => {
        const png = await target.screenshot({ animations: 'disabled' })
        return target.evaluate(async (base64) => {
          const image = new Image()
          image.src = 'data:image/png;base64,' + base64
          await image.decode()
          const canvas = document.createElement('canvas')
          canvas.width = image.width
          canvas.height = image.height
          const ctx = canvas.getContext('2d')!
          ctx.drawImage(image, 0, 0)
          return [90, 320, 570, 800].map((y) => Array.from(ctx.getImageData(7, y, 1, 1).data).slice(0, 3))
        }, png.toString('base64'))
      }
      const basis = await probe(reference)
      const actual = await probe(page)
      for (const [index, channels] of actual.entries()) {
        for (const [channel, color] of channels.entries()) {
          expect(
            Math.abs(color - basis[index][channel]),
            JSON.stringify({ dark, index, channel, basis, actual }),
          ).toBeLessThanOrEqual(6)
        }
      }
      if (!dark) {
        const comparisons = [
          ['aside', '#admin-sidebar', ['width']],
          ['article h1', '.directory h1', ['x', 'y']],
          ['.tabs', '.directory .segments', ['x', 'y', 'width', 'height']],
          ['.filters input', '.directory .tools .el-input', ['x', 'y', 'width', 'height']],
          ['#org', '.directory-select--organization button', ['x', 'y', 'width', 'height']],
          ['table', '.user-table-card', ['x', 'y', 'width']],
          ['article button.blue', '.page-actions .el-button--primary', ['y', 'height']],
        ] as const
        for (const [mock, app, dimensions] of comparisons) {
          const expected = await reference.locator(mock).first().boundingBox()
          const received = await page.locator(app).first().boundingBox()
          expect(expected, mock).not.toBeNull()
          expect(received, app).not.toBeNull()
          for (const axis of dimensions) {
            expect(
              Math.abs(expected![axis] - received![axis]),
              mock + ' ' + axis + ' reference=' + expected![axis] + ' actual=' + received![axis],
            ).toBeLessThanOrEqual(4)
          }
        }
      }
      const sidebar = page.locator('#admin-sidebar')
      await expect(sidebar).toHaveCSS('backdrop-filter', 'blur(40px)')
      await expect(sidebar).toHaveCSS(
        'background-color',
        dark ? 'rgba(255, 255, 255, 0.016)' : 'rgba(255, 255, 255, 0.42)',
      )
      await expect(page.locator('td .bx-avatar').first()).toHaveCSS(
        'text-shadow',
        'rgba(255, 255, 255, 0.52) 0px 1px 1px',
      )
    } finally {
      await reference.close()
    }
  }
  await expect(page.getByRole('row')).toHaveCount(8)
  // V17 工单管理已成为真实能力入口；旧后端必须完全隐藏，而不是复用废弃占位。
  await expect(page.getByRole('list', { name: '尚未开放的工作空间模块' })).toHaveText('工作台')
  await expect(page.getByRole('link', { name: '工单管理', exact: true })).toHaveCount(0)
  const managementNav = page.getByRole('navigation', { name: '管理导航' })
  await expect(managementNav.getByRole('link')).toHaveText(['调度安排', '用户管理', '故障分类'])
  await expect(managementNav.getByRole('button', { name: /组织管理|用户管理子菜单|系统管理/ })).toHaveCount(0)
  await verifyGradient(false)
  await save('directory')
  await page.getByRole('button', { name: '通知', exact: true }).click()
  const notices = page.getByRole('dialog', { name: '通知' })
  await expect(notices).toContainText('暂无通知')
  await expect(notices.getByRole('link', { name: '查看导入记录' })).toHaveCount(0)
  await expect(notices.locator('.el-dialog__footer')).toHaveCount(0)
  await page.keyboard.press('Escape')
  await expect(notices).toBeHidden()
  await page.getByRole('button', { name: '帮助', exact: true }).click()
  const help = page.getByRole('dialog', { name: '用户管理帮助' })
  await expect(help).toContainText('导入请使用 CSV 模板')
  await help.getByRole('button', { name: '关闭', exact: true }).click()
  await expect(help).toBeHidden()
  await page.getByRole('button', { name: '全部用户', exact: true }).press('ArrowRight')
  await expect(page.getByRole('button', { name: '学生', exact: true })).toBeFocused()
  await page.getByRole('button', { name: '学生', exact: true }).press('Home')
  await expect(page.getByRole('row')).toHaveCount(8)
  const organization = page.getByRole('button', { name: /^组织筛选/ })
  const searchInMenu = page.getByRole('searchbox', { name: '搜索组织' })
  const picker = page
    .locator('.bx-directory-select-popper')
    .filter({ has: page.getByRole('listbox', { name: '组织筛选' }) })
  await organization.click()
  await expect(searchInMenu).toBeFocused()
  await expect(picker).toHaveCSS('background-color', 'rgba(255, 255, 255, 0.98)')
  await expect(picker).toHaveCSS('width', '246px')
  await expect(picker).toHaveCSS('border-radius', '16px')
  await expect(organization).toHaveCSS('height', '37px')
  await expect(organization).toHaveCSS('box-shadow', 'rgb(35, 133, 245) 0px 0px 0px 2px')
  const selectedOrganization = picker.getByRole('option', { name: '全部组织' })
  await expect(selectedOrganization).toHaveAttribute('aria-selected', 'true')
  await expect(selectedOrganization).toHaveCSS('background-color', 'rgba(0, 122, 255, 0.09)')
  await expect(selectedOrganization).toHaveCSS('color', 'rgb(0, 101, 214)')
  await save('directory-picker-light')
  await searchInMenu.press('Escape')
  await expect(picker).toBeHidden()
  await expect(organization).toBeFocused()
  await page.getByRole('button', { name: '切换到暗色' }).click()
  await expect(page.getByRole('button', { name: '切换到亮色' })).toBeEnabled()
  await verifyGradient(true)
  await save('night')
  await organization.click()
  await expect(searchInMenu).toBeFocused()
  await expect(picker).toHaveCSS('background-color', 'rgba(40, 45, 57, 0.98)')
  await expect(selectedOrganization).toHaveCSS('color', 'rgb(180, 218, 255)')
  await expect(selectedOrganization).toHaveCSS('background-color', 'rgb(37, 69, 108)')
  await save('directory-picker-dark')
  await searchInMenu.press('Escape')
  await page.getByRole('button', { name: '切换到亮色' }).click()
  await expect(page.getByRole('button', { name: '切换到暗色' })).toBeEnabled()
  await page.getByRole('button', { name: '学生', exact: true }).click()
  await expect(page.getByRole('row')).toHaveCount(4)
  await organization.click()
  await searchInMenu.fill('计算')
  await expect(page.getByRole('option', { name: '经济管理学院' })).toBeHidden()
  await searchInMenu.press('ArrowDown')
  const computerCollege = page.getByRole('option', { name: '计算机学院' })
  await expect(computerCollege).toBeFocused()
  await computerCollege.press('Enter')
  await expect(organization).toBeFocused()
  await expect(page.getByRole('row')).toHaveCount(2)
  await page.getByRole('textbox', { name: '搜索用户' }).fill('无匹配')
  await page.getByRole('button', { name: '清空筛选' }).click()
  await expect(page.getByRole('row')).toHaveCount(8)
  await page.getByRole('main').getByText('10 条 / 页', { exact: true }).click()
  await page.getByRole('option', { name: '20 条 / 页' }).click()
  await expect(page.getByRole('main').getByText('20 条 / 页', { exact: true })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('main').getByText('20 条 / 页', { exact: true })).toBeVisible()
  const selectPage = page.getByRole('checkbox', { name: '全选本页' })
  const selectFirst = page.getByRole('checkbox', { name: '选择林清禾' })
  const selectBox = page.locator('thead .el-checkbox__inner')
  const markerOffset = (pseudo: string) =>
    selectBox.evaluate((box, marker) => {
      const { width, height } = box.getBoundingClientRect()
      const frame = getComputedStyle(box)
      const shape = getComputedStyle(box, marker)
      return {
        x: parseFloat(shape.left) + parseFloat(frame.borderLeftWidth) - width / 2,
        y: parseFloat(shape.top) + parseFloat(frame.borderTopWidth) - height / 2,
      }
    }, pseudo)
  await selectBox.click()
  await expect(selectPage).toBeChecked()
  expect(await markerOffset('::after')).toEqual({ x: 0, y: 0 })
  await selectBox.click()
  await selectFirst.check()
  await expect(page.locator('thead .el-checkbox__input')).toHaveClass(/is-indeterminate/)
  expect((await markerOffset('::before')).y).toBe(0)
  await selectFirst.uncheck()
  for (const name of ['林清禾', '周明远', '江文博']) await page.getByRole('checkbox', { name: '选择' + name }).check()
  await expect(page.getByRole('button', { name: /批量启用/ })).toContainText('1')
  await expect(page.getByRole('button', { name: /批量禁用/ })).toContainText('2')
  await save('batch')
  await page.getByRole('button', { name: '分配角色' }).click()
  await expect(page.getByRole('button', { name: '确认分配角色' })).toBeDisabled()
  await page.getByRole('button', { name: '取消', exact: true }).click()
  await expect(page.getByRole('dialog')).toBeHidden()
  await page.getByRole('button', { name: '调整组织' }).click()
  await expect(page.getByRole('button', { name: /^新组织/ })).toBeVisible()
  await expect(page.getByRole('button', { name: '确认调整组织' })).toBeDisabled()
  await page.getByRole('button', { name: '取消', exact: true }).click()
  await expect(page.getByRole('dialog')).toBeHidden()
  const file = page.waitForEvent('download')
  await page.getByRole('button', { name: '导出名单' }).click()
  expect((await file).suggestedFilename()).toBe('用户名单.csv')
  await page.getByRole('button', { name: /批量禁用/ }).click()
  await page.getByRole('button', { name: '确认禁用' }).click()
  await expect(page.getByRole('alert').filter({ hasText: '周明远' })).toBeVisible()
  expect(patched).toEqual(['1', '2'])
  await expect(page.getByRole('row', { name: /林清禾/ })).toContainText('已停用')

  const header = page.locator('header').filter({ hasText: '系统管理' })
  const original = await header.elementHandle()
  await page.route('**/api/admin/categories?*', (route) =>
    route.fulfill({ json: { code: 0, data: { items: [], total: 0 } } }),
  )
  await managementNav.getByRole('link', { name: '故障分类' }).click()
  await expect(header).toContainText('故障分类')
  await expect(header.getByRole('button', { name: '通知' })).toBeVisible()
  await header.getByRole('button', { name: '帮助' }).click()
  await expect(page.getByRole('dialog', { name: '故障分类帮助' })).toBeVisible()
  await page.keyboard.press('Escape')
  await managementNav.getByRole('link', { name: '用户管理' }).click()
  await expect(header).toContainText('用户管理')
  expect(await original.evaluate((element) => element.isConnected)).toBe(true)
})

test.describe('classic scrollbar', () => {
  // Playwright normally hides scrollbars; exercise the actual Element Plus width compensation.
  test('keeps the directory width when column settings opens and closes', async ({ baseURL }) => {
    const browser = await chromium.launch({
      channel: process.env.CI ? undefined : 'msedge',
      ignoreDefaultArgs: ['--hide-scrollbars'],
    })
    try {
      const page = await browser.newPage({ baseURL, viewport: { width: 1440, height: 900 } })
      await page.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-modal-width'))
      await page.route(
        (url) => url.pathname.startsWith('/api/'),
        (route) => {
          const path = new URL(route.request().url()).pathname
          if (path === '/api/auth/me') return route.fulfill({ json: envelope(actor) })
          if (path === '/api/admin/users') return route.fulfill({ json: envelope(paged([user])) })
          if (path === '/api/admin/users/numbering-options') return route.fulfill({ json: envelope([]) })
          return route.fulfill({ status: 404, json: { code: 40400, message: 'Unexpected fixture route' } })
        },
      )
      await page.goto('/admin/users')
      await expect(page.locator('.user-table-card')).toBeVisible()
      await expect(page.getByRole('alert')).toHaveCount(0)
      // Keep the fixture small while exercising a genuinely scrollable directory.
      await page.addStyleTag({ content: 'body { min-height: 200vh; }' })
      expect(await page.evaluate(() => innerWidth - document.documentElement.clientWidth)).toBeGreaterThan(0)
      const measure = () =>
        page.locator('.user-table-card').evaluate((card) => {
          const { width, right } = card.getBoundingClientRect()
          return { width, right }
        })
      const baseline = await measure()
      await page.getByRole('button', { name: '列设置', exact: true }).click()
      const dialog = page.getByRole('dialog', { name: '列设置' })
      await expect(dialog).toBeVisible()
      await expect(page.locator('body')).toHaveCSS('overflow-y', 'hidden')
      expect(await measure()).toEqual(baseline)
      await dialog.getByRole('button', { name: '取消', exact: true }).click()
      await expect(dialog).toBeHidden()
      await expect(page.locator('body')).not.toHaveClass(/el-popup-parent--hidden/)
      expect(await measure()).toEqual(baseline)
    } finally {
      await browser.close()
    }
  })
})

for (const [width, height] of [
  [1440, 900],
  [390, 720],
  [1024, 520],
]) {
  test('selects typed affiliations and a building leaf at ' + width, async ({ page }, info) => {
    await page.setViewportSize({ width, height })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-catalogs'))
    const accounts = [
      {
        ...user,
        id: '31',
        employeeNo: '2026010100001',
        displayName: '学生甲',
        personType: 'STUDENT',
        department: '旧院系',
        building: '旧楼栋',
      },
      {
        ...user,
        id: '32',
        employeeNo: '2026010200002',
        displayName: '教职工乙',
        personType: 'STAFF',
        department: '保卫处',
        building: null,
      },
    ]
    const organizations = [
      { orgCode: '0101', collegeId: 'c1', collegeName: '计算机学院', departmentName: '软件系', personType: 'STUDENT' },
      { orgCode: '0102', collegeId: 'c2', collegeName: '行政', departmentName: '保卫处', personType: 'STAFF' },
    ]
    const buildings = [
      { buildingCode: 'A1', campusName: '北校区', zoneName: '生活区', buildingName: '一号楼' },
      { buildingCode: 'B1', campusName: '南校区', zoneName: null, buildingName: '一号楼' },
      ...Array.from({ length: 14 }, (_, index) => ({
        buildingCode: 'north-' + index,
        campusName: '北校区',
        zoneName: '生活区',
        buildingName: '宿舍 ' + (index + 2) + ' 栋',
      })),
    ]
    const writes: Record<string, unknown>[] = []
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const path = new URL(route.request().url()).pathname
        const ok = (data: unknown) => route.fulfill({ json: envelope(data) })
        if (path === '/api/auth/me') return ok(actor)
        if (path.endsWith('/building-options')) return ok(buildings)
        if (path.endsWith('/numbering-options')) return ok(organizations)
        if (path === '/api/admin/users') return ok(paged(accounts))
        const account = accounts.find((entry) => path === '/api/admin/users/' + entry.id)
        if (account) {
          if (route.request().method() === 'PUT') writes.push(route.request().postDataJSON())
          return ok(account)
        }
        return route.fulfill({ status: 404, json: { code: 40400, message: 'Unexpected fixture route' } })
      },
    )
    await page.goto('/admin/users')
    await expect(page.getByText('学生甲')).toBeVisible()
    await page.getByRole('button', { name: '编辑', exact: true }).first().click()
    const dialog = page.getByRole('dialog', { name: '编辑用户' })
    const identity = dialog.getByTestId('account-identity')
    const permission = dialog.getByRole('button', { name: /^权限角色/ })
    await expect(identity).toHaveText('学生')
    const identifier = dialog.getByTestId('account-identifier')
    await expect(identifier).toHaveText(accounts[0].employeeNo)
    await expect(dialog.getByRole('textbox', { name: '学号或工号' })).toHaveCount(0)
    expect(
      await identifier.evaluate(
        (el) => el instanceof HTMLInputElement || (el instanceof HTMLElement && el.isContentEditable),
      ),
    ).toBe(false)
    await expect(permission).toHaveAccessibleName(/报修人/)
    await expect(dialog.getByRole('button', { name: /^人员身份/ })).toHaveCount(0)
    const affiliation = dialog.getByRole('button', { name: /^所属院系/ })
    await expect(affiliation).toHaveAccessibleName(/旧院系/)
    await affiliation.click()
    await expect(page.getByRole('option', { name: /软件系/ })).toBeVisible()
    await expect(page.getByRole('option', { name: /保卫处/ })).toHaveCount(0)
    await page.getByRole('option', { name: /软件系/ }).click()
    const building = dialog.getByRole('button', { name: /^楼栋/ })
    await expect(building).toHaveAccessibleName(/旧楼栋/)
    await building.click()
    const tree = dialog.getByRole('region', { name: '楼栋目录' })
    const search = tree.getByRole('searchbox', { name: '搜索楼栋' })
    await expect(search).toBeFocused()
    await tree.getByText('北校区', { exact: true }).click()
    await tree.getByText('生活区', { exact: true }).click()
    const insideDialog = async () => {
      const host = await dialog.boundingBox()
      const popup = await tree.boundingBox()
      return (
        !!host &&
        !!popup &&
        popup.y >= Math.max(0, host.y) - 1 &&
        popup.x >= Math.max(0, host.x) - 1 &&
        popup.y + popup.height <= Math.min(height, host.y + host.height) + 1 &&
        popup.x + popup.width <= Math.min(width, host.x + host.width) + 1
      )
    }
    await expect.poll(insideDialog, { message: 'expanded building popup stays within the visible dialog' }).toBe(true)
    await expect(search).toBeInViewport({ ratio: 1 })
    const scrollList = tree.getByTestId('building-tree-scroll')
    await expect.poll(() => scrollList.evaluate((el) => el.scrollHeight > el.clientHeight)).toBe(true)
    const searchBeforeScroll = await search.boundingBox()
    await scrollList.evaluate((el) => {
      el.scrollTop = el.scrollHeight
    })
    await expect(search).toBeInViewport({ ratio: 1 })
    expect(await search.boundingBox()).toEqual(searchBeforeScroll)
    await scrollList.evaluate((el) => {
      el.scrollTop = 0
    })
    await page.screenshot({ path: info.outputPath('building-tree-open.png'), animations: 'disabled' })

    await expect(tree.getByRole('button', { name: '一号楼', exact: true }).filter({ visible: true })).toHaveCount(1)
    await search.fill('南校区')
    await expect(tree.getByText('北校区', { exact: true })).toHaveCount(0)
    await tree.getByRole('button', { name: '一号楼', exact: true }).click()
    await expect(building).toHaveAccessibleName(/南校区 \/ 一号楼/)
    await page.screenshot({ path: info.outputPath('edited-catalogs.png'), animations: 'disabled' })
    await dialog.getByRole('button', { name: '保存', exact: true }).click()
    await expect(dialog).toBeHidden()
    expect(writes[0]).toMatchObject({ currentOrgCode: '0101', buildingCode: 'B1', role: 'REPORTER' })
    expect(writes[0]).not.toHaveProperty('orgCode')
    await page.getByRole('button', { name: '编辑', exact: true }).last().click()
    await expect(identity).toHaveText('教职工')
    await expect(permission).toHaveAccessibleName(/报修人/)
    await dialog.getByRole('button', { name: /^所属部门/ }).click()
    await expect(page.getByRole('option', { name: /保卫处/ })).toBeVisible()
    await expect(page.getByRole('option', { name: /软件系/ })).toHaveCount(0)
    await page.getByRole('searchbox', { name: '搜索所属部门' }).press('Escape')
    await expect(dialog).toBeVisible()
  })
}

test('standalone import retries history, preserves pagination, and stops closed task polling', async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-import-history-token'))
  let historyRequests = 0
  let progressRequests = 0
  let submits = 0
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const url = new URL(route.request().url())
      const success = (data: unknown) => route.fulfill({ json: envelope(data) })
      if (url.pathname === '/api/auth/me') return success(actor)
      if (url.pathname === '/api/admin/users/import') {
        submits++
        return route.fulfill({ status: 500, json: envelope(null) })
      }
      if (url.pathname === '/api/admin/users/imports') {
        if (++historyRequests === 1) return route.fulfill({ status: 503, json: { code: 50000, message: '稍后再试' } })
        const number = Number(url.searchParams.get('page') || 1)
        const data = number === 2 ? [{ ...job, id: 'running-job', status: 'RUNNING', processed: 1 }] : [job]
        return success({ ...paged(data), page: number, total: 21 })
      }
      if (url.pathname.endsWith('/running-job')) {
        progressRequests++
        return success({ ...job, id: 'running-job', status: 'RUNNING', processed: 1 })
      }
      return success(paged([]))
    },
  )
  await page.goto('/admin/users/import#import-history')
  await expect(page.getByRole('alert')).toContainText('导入记录加载失败')
  await expect(page.getByText('暂无导入记录')).toHaveCount(0)
  await page.getByRole('button', { name: '重试', exact: true }).click()
  await expect(page.getByRole('button', { name: '查看结果' })).toBeVisible()
  await page.locator('.el-pager li').filter({ hasText: /^2$/ }).click()
  const action = page.getByRole('button', { name: '查看进度' })
  await expect(action).toBeVisible()
  const response = page.waitForResponse((r) => r.url().endsWith('/running-job'))
  await action.click()
  await response
  await expect(page.getByRole('dialog', { name: '导入结果' }).getByRole('status')).toContainText('导入中')
  await page.keyboard.press('Escape')
  await expect(action).toBeFocused()
  await page.getByRole('button', { name: '刷新' }).click()
  await expect(action).toBeVisible()
  await expect(page.locator('.el-pager .is-active')).toHaveText('2')
  await page.waitForTimeout(1300)
  expect(progressRequests).toBe(1)
  expect(submits).toBe(0)
})

for (const [width, height, columns] of [
  [1440, 900, 3],
  [1366, 768, 3],
  [1024, 520, 3],
  [768, 844, 2],
  [390, 844, 1],
  [320, 640, 1],
]) {
  test('create user dialog shows ' + columns + ' columns at ' + width + 'x' + height, async ({ page }, info) => {
    await page.setViewportSize({ width, height })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-create-layout-token'))
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      (route) => {
        const url = new URL(route.request().url())
        const data =
          url.pathname === '/api/auth/me'
            ? actor
            : url.pathname.endsWith('/numbering-options')
              ? [
                  {
                    orgCode: '0317',
                    collegeId: 'c1',
                    collegeName: '信息学院',
                    departmentName: '软件工程系',
                    personType: 'STUDENT',
                  },
                ]
              : url.pathname.endsWith('/building-options')
                ? []
                : paged([])
        return route.fulfill({ json: envelope(data) })
      },
    )
    await page.goto('/admin/users')
    await page.getByRole('button', { name: '新建用户' }).click()
    const dialog = page.getByRole('dialog', { name: '新建用户' })
    const fields = dialog.locator('.user-fields')
    const role = dialog.getByRole('button', { name: /^权限角色/ })
    const save = dialog.getByRole('button', { name: '保存' })
    await expect(dialog).toBeVisible()
    await expect(dialog.getByRole('button', { name: /^所属院系/ })).toBeEnabled()
    await expect(save).toBeInViewport({ ratio: 1 })
    const measure = () =>
      fields.evaluate((el) => {
        const value = el.getBoundingClientRect()
        const dialog = el.closest<HTMLElement>('.el-dialog')!
        return {
          width: dialog.getBoundingClientRect().width,
          left: dialog.getBoundingClientRect().left,
          right: dialog.getBoundingClientRect().right,
          columns: getComputedStyle(el).gridTemplateColumns.trim().split(/\s+/).length,
          isScrollable: el.scrollHeight > value.height + 1,
          scrollTop: el.scrollTop,
          horizontalOverflow:
            el.scrollWidth > el.clientWidth + 1 || document.documentElement.scrollWidth > window.innerWidth,
        }
      })
    const first = await measure()
    expect(first.columns).toBe(columns)
    expect(first.left).toBeGreaterThanOrEqual(0)
    expect(first.right).toBeLessThanOrEqual(width)
    expect(first.horizontalOverflow).toBe(false)
    if (width >= 1024) expect(first.width).toBeCloseTo(640, 0)
    if (width === 768) expect(first.width).toBeCloseTo(600, 0)
    if (width >= 1300) {
      expect(first.isScrollable).toBe(false)
      expect(first.scrollTop).toBe(0)
      await expect(role).toBeInViewport({ ratio: 1 })
      const name = dialog.getByLabel('姓名', { exact: true })
      await name.focus()
      await name.press('Tab')
      await expect(dialog.getByLabel('用户名', { exact: true })).toBeFocused()
      await name.fill('张晨')
      await dialog.getByLabel('用户名', { exact: true }).fill('zhangchen')
      await expect(role).toBeInViewport({ ratio: 1 })
      expect((await measure()).isScrollable).toBe(false)
    } else if (height <= 640 || width <= 390) {
      expect(first.isScrollable).toBe(true)
      await role.scrollIntoViewIfNeeded()
      await expect(role).toBeInViewport({ ratio: 1 })
      await expect(save).toBeInViewport({ ratio: 1 })
      await fields.evaluate((el) => {
        el.scrollTop = 0
      })
    }
    const file = info.outputPath('create-' + width + '-' + height + '.png')
    await page.screenshot({ path: file, animations: 'disabled' })
    await info.attach('geometry', {
      body: JSON.stringify({ width, height, measured: first, screenshot: file }),
      contentType: 'application/json',
    })
  })
}

for (const width of [1440, 390, 320]) {
  test('用户目录与工单开发预览共用真实布局 ' + width, async ({ page }, info) => {
    await page.setViewportSize({ width, height: 900 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'directory-fixture'))
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const path = new URL(route.request().url()).pathname
        const data = path === '/api/auth/me' ? actor : path === '/api/admin/users' ? paged([user]) : []
        await route.fulfill({ json: envelope(data) })
      },
    )
    await page.goto('/admin/users')
    const layout = page.locator('[data-admin-directory-layout]')
    await expect(layout.getByRole('heading', { name: '用户管理' })).toBeVisible()
    await layout.locator('tbody input[type=checkbox]').first().check()
    await expect(layout.getByText('本页已选 1 人')).toBeVisible()
    const style = () =>
      layout.locator('.bulk').evaluate((bar) => {
        const css = getComputedStyle(bar)
        return [css.minHeight, css.gap, css.marginTop, css.marginBottom]
      })
    const users = await style()
    await page.goto('/admin/tickets/layout-preview')
    await expect(layout.getByRole('heading', { name: '工单管理' })).toBeVisible()
    await expect(layout.getByRole('button', { name: /^每页条数/ })).toBeVisible()
    await layout.getByRole('checkbox', { name: '选择教学楼走廊漏水' }).check()
    await expect(layout.getByText('本页已选 1 条')).toBeVisible()
    expect(await style()).toEqual(users)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
    if (process.env.DIRECTORY_PREVIEW_SHOTS && width === 1440)
      await page.screenshot({ path: process.env.DIRECTORY_PREVIEW_SHOTS + '/工单管理-共享布局实测.png' })
    await layout.getByRole('button', { name: '取消选择' }).click()
    await expect(layout.getByRole('textbox', { name: '搜索工单' })).toBeVisible()
  })
}

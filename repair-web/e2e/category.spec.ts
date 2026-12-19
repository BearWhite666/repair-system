import { expect, test, type Page } from '@playwright/test'
import fs from 'node:fs'
import path from 'node:path'

const evidence = process.env.CATEGORY_EVIDENCE_DIR ?? '../.BearWhite/sdlc-workflow/build/category/证据/视觉截图'

/** 用真实账号登录。 */
async function login(page: Page, user = 'admin1') {
  await page.goto('/login')
  await page.getByLabel('学号 / 工号').fill(
    (
      {
        reporter1: '2026031700001',
        worker1: '2026031700002',
        first1: '2026031700003',
        admin1: '2026031700004',
      } as Record<string, string>
    )[user],
  )
  await page.getByLabel('密码').fill('Init#12345')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page).toHaveURL(user === 'admin1' ? /\/admin\/categories$/ : /\/worker\/tasks$/)
}

/** 记录三档及关键状态证据。 */
async function shot(page: Page, name: string) {
  fs.mkdirSync(evidence, { recursive: true })
  await page.waitForTimeout(250)
  await page.screenshot({ animations: 'disabled', path: path.join(evidence, name + '.png'), fullPage: true })
}

test('TC-category-S-01 真实分类管理与三档布局', async ({ page }) => {
  test.setTimeout(90_000)
  await login(page)
  await expect(page).toHaveURL(/\/admin\/categories$/)
  await expect(page.getByRole('heading', { name: '故障分类', exact: true })).toBeVisible()
  await expect(page.locator('header').getByText('故障分类', { exact: true })).toBeVisible()
  await expect(page.getByText('照明', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '新增分类', exact: true })).toBeEnabled()
  for (const width of [1440, 768, 390]) {
    await page.setViewportSize({ width, height: 960 })
    await shot(page, `list-${width}`)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
    await page.getByRole('button', { name: '新增分类', exact: true }).click()
    await page.getByLabel('分类名称', { exact: true }).fill('门禁')
    await page.getByRole('button', { name: '选择分类图标' }).click()
    await shot(page, `create-${width}`)
    await page.getByRole('button', { name: '取消', exact: true }).click()
    await expect(page.getByRole('dialog')).not.toBeVisible()
    await page.getByRole('button', { name: '编辑照明', exact: true }).click()
    await shot(page, `edit-${width}`)
    await page.getByRole('button', { name: '取消', exact: true }).click()
    await expect(page.getByRole('dialog')).not.toBeVisible()
    await page.getByRole('button', { name: '停用照明', exact: true }).click()
    await shot(page, `disable-${width}`)
    await page.getByRole('button', { name: '取消', exact: true }).click()
    await expect(page.getByRole('dialog')).not.toBeVisible()
    await page.getByRole('button', { name: '删除照明', exact: true }).click()
    await shot(page, `delete-${width}`)
    await page.getByRole('button', { name: '取消', exact: true }).click()
    await expect(page.getByRole('dialog')).not.toBeVisible()
  }
  await page.setViewportSize({ width: 1440, height: 960 })
  const name = '门禁-' + Date.now()
  await page.getByRole('button', { name: '新增分类', exact: true }).click()
  await page.getByLabel('分类名称', { exact: true }).fill('水电')
  await page.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page.getByRole('alert').filter({ hasText: '分类名称已存在' }).first()).toBeVisible()
  await shot(page, 'error-duplicate-1440')
  await page.getByLabel('分类名称', { exact: true }).fill(name)
  await page.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page.getByRole('dialog')).not.toBeVisible()
  await expect(page.getByText(name, { exact: true })).toBeVisible()

  await page.getByRole('button', { name: '停用' + name, exact: true }).click()
  await page.getByRole('dialog').getByRole('button', { name: '停用', exact: true }).click()
  await expect(page.getByRole('button', { name: '启用' + name, exact: true })).toBeVisible()
  const token = await page.evaluate(() => localStorage.getItem('bx_token'))
  const options = await page.request.get('/api/categories', { headers: { Authorization: 'Bearer ' + token } })
  expect((await options.json()).data.some((row: { name: string }) => row.name === name)).toBe(false)

  await page.getByRole('button', { name: '编辑' + name, exact: true }).click()
  await page.getByRole('button', { name: '选择分类图标' }).click()
  await page.getByRole('button', { name: '门窗', exact: true }).click()
  await page.getByLabel('说明', { exact: true }).fill('门禁读卡器')
  await page.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page.getByRole('dialog')).not.toBeVisible()
  await page.getByRole('button', { name: '删除' + name, exact: true }).click()
  await page.getByRole('dialog').getByRole('button', { name: '删除', exact: true }).click()
  await expect(page.getByRole('dialog')).not.toBeVisible()
  await expect(page.getByText(name, { exact: true })).toHaveCount(0)
})

test('TC-category-I-08 非管理员不能直达管理页', async ({ page }) => {
  await login(page, 'worker1')
  await page.setViewportSize({ width: 1440, height: 960 })
  await page.goto('/admin/categories')
  await expect(page.getByRole('alert')).toContainText('无权访问管理后台')
  await expect(page.getByRole('heading', { name: '故障分类', exact: true })).toHaveCount(0)
  await shot(page, 'permission-return-1440')
  const token = await page.evaluate(() => localStorage.getItem('bx_token'))
  const response = await page.request.get('/api/admin/categories', { headers: { Authorization: 'Bearer ' + token } })
  expect(response.status()).toBe(403)
})

test('TC-category-S-02 失败恢复、空态及加载态', async ({ page }) => {
  await login(page)
  await page.setViewportSize({ width: 390, height: 960 })
  await page.route('**/api/admin/categories?*', async (route) => {
    await route.fulfill({
      status: 500,
      json: { code: 50001, message: 'INTERNAL_ERROR: 分类加载失败', traceId: 'test-fault-trace' },
    })
  })
  await page.goto('/admin/categories')
  await expect(page.getByRole('alert')).toContainText('test-fault-trace')
  await shot(page, 'error-390')
  await page.unroute('**/api/admin/categories?*')
  await page.getByRole('button', { name: '重试', exact: true }).click()
  await expect(page.getByText('照明', { exact: true })).toBeVisible()
  await page.route('**/api/admin/categories?*', async (route) => {
    await new Promise((resolve) => setTimeout(resolve, 1000))
    await route.fulfill({ json: { code: 0, data: { items: [], total: 0, page: 1, size: 20 } } })
  })
  await page.setViewportSize({ width: 1440, height: 960 })
  await page.reload()
  await expect(page.locator('.el-skeleton')).toBeVisible()
  await shot(page, 'loading-1440')
  await expect(page.getByText('暂无分类', { exact: true })).toBeVisible()
  await shot(page, 'empty-1440')
})

test('TC-category-S-02 并发冲突后明确放弃草稿再加载', async ({ page }) => {
  await login(page)
  const token = await page.evaluate(() => localStorage.getItem('bx_token'))
  const headers = { Authorization: 'Bearer ' + token }
  const name = '并发测试-' + Date.now()
  const created = await page.request.post('/api/admin/categories', { headers, data: { name } })
  const row = (await created.json()).data
  await page.goto('/admin/categories')
  await page.getByRole('button', { name: '编辑' + name, exact: true }).click()
  const changed = await page.request.patch('/api/admin/categories/' + row.id + '/status', {
    headers,
    data: { status: 'DISABLED', version: 0 },
  })
  expect(changed.status()).toBe(204)
  await page.getByLabel('说明', { exact: true }).fill('旧草稿')
  await page.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('记录已被修改')
  await expect(page.getByLabel('说明', { exact: true })).toHaveValue('旧草稿')
  await expect(page.getByLabel('说明', { exact: true })).toBeDisabled()
  await shot(page, 'conflict-1440')
  await page.getByRole('button', { name: '重新加载（放弃草稿）', exact: true }).click()
  await expect(page.getByLabel('说明', { exact: true })).toHaveValue('')
  await expect(page.getByLabel('说明', { exact: true })).toBeEnabled()
  await page.getByRole('button', { name: '取消', exact: true }).click()
  await page.request.delete('/api/admin/categories/' + row.id + '?version=1', { headers })
})

test('TC-category-S-02 删除被引用时重新确认停用，写入中禁用', async ({ page }) => {
  await login(page)
  await page.setViewportSize({ width: 390, height: 960 })
  await page.goto('/admin/categories')
  await page.getByRole('button', { name: '删除照明', exact: true }).click()
  await expect(page.getByRole('dialog').getByRole('button', { name: '取消', exact: true })).toBeFocused()
  await page.route('**/api/admin/categories/*?version=*', (route) =>
    route.fulfill({
      status: 400,
      json: {
        code: 40001,
        message: 'CATEGORY_REFERENCED: 该分类已被工单或 FAQ 引用，请改为停用',
        traceId: 'reference-fixture',
      },
    }),
  )
  await page.getByRole('dialog').getByRole('button', { name: '删除', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('改为停用')
  await shot(page, 'referenced-390')
  await page.getByRole('button', { name: '改为停用', exact: true }).click()
  await expect(page.getByRole('dialog')).toContainText('新报修将无法选择')
  await page.getByRole('button', { name: '取消', exact: true }).click()
  await page.getByRole('button', { name: '新增分类', exact: true }).click()
  await page.getByLabel('分类名称', { exact: true }).fill('保存中')
  await page.route('**/api/admin/categories', async (route) => {
    if (route.request().method() !== 'POST') return route.continue()
    await new Promise((resolve) => setTimeout(resolve, 1200))
    await route.abort('failed')
  })
  await page.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page.getByRole('button', { name: '取消', exact: true })).toBeDisabled()
  await shot(page, 'saving-disabled-390')
  await expect(page.getByRole('alert')).toContainText('结果待核实')
  await shot(page, 'network-390')
  await page.getByRole('button', { name: '重新加载（放弃草稿）', exact: true }).click()
  await expect(page.getByRole('dialog')).not.toBeVisible()
})

test('NFR-global-05 Edge 1366x768 兼容性', async ({ page }) => {
  await login(page)
  await page.setViewportSize({ width: 1366, height: 768 })
  await page.goto('/admin/categories')
  await expect(page.getByRole('button', { name: '新增分类', exact: true })).toBeEnabled()
  await expect(page.getByRole('button', { name: '编辑照明', exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  console.log('Edge runtime version', page.context().browser()?.version())
  await shot(page, 'list-1366')
})

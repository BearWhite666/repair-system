import { expect, test } from '@playwright/test'
import { resolve } from 'node:path'

for (const width of [1440, 768, 390, 320]) {
  test('报修预填、附件和回执 ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: width < 768 ? 844 : 960 })
    await page.addInitScript(() => localStorage.setItem('bx_token', 'report-test'))
    let submitted = 0
    await page.route(
      (url) => url.pathname.startsWith('/api/'),
      async (route) => {
        const req = route.request()
        const path = new URL(req.url()).pathname
        const ok = (data: unknown, status = 200) =>
          route.fulfill({ status, json: { code: 0, message: 'ok', data, traceId: 'report-demo' } })
        if (path === '/api/auth/me')
          return ok({
            id: 100,
            displayName: '陈同学',
            username: 'reporter',
            roles: ['REPORTER'],
            permissions: [],
            mustChangePassword: false,
          })
        if (path === '/api/tickets') return ok({ result: { items: [], total: 0 }, categories: [] })
        const faq = { id: '19', version: 1, question: '宿舍突然断电怎么办？', categoryId: '10' }
        if (path === '/api/faqs/search')
          return ok({
            items: [faq],
            total: 1,
            size: 10,
            page: 1,
            matchSource: 'KEYWORD',
            degraded: false,
            fallbackReason: null,
            recommendations: [],
            recommendationScope: null,
            feedbackContext: null,
          })
        if (path === '/api/faqs/19')
          return ok({
            ...faq,
            answer: '请联系值班维修人员核查。',
            source: '管理员整理',
            selfHelpAllowed: true,
            steps: [],
            notice: null,
            reportSuggestion: { categoryId: '10' },
            feedbackContext: 'fixture-context',
          })
        if (path === '/api/faqs/feedback') return ok({ recorded: true })
        if (path === '/api/notifications/feed') return route.fulfill({ status: 404, json: { code: 40401 } })
        if (path === '/api/notifications') return ok({ items: [], unread: 0 })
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
            room: '3楼西侧',
            priority: 'NORMAL',
            title: '灯管不亮',
          })
        if (path === '/api/files') return ok({ id: '5001' }, 201)
        if (path === '/api/reports') {
          submitted++
          expect(req.postDataJSON()).toMatchObject({
            building: '图书馆',
            room: '3楼西侧',
            categoryId: '10',
            source: 'RULE',
            accepted: true,
            fileIds: ['5001'],
          })
          expect(req.headers()['idempotency-key']).toBeTruthy()
          return ok(
            {
              id: '1',
              ticketNo: 'RP20261219-ABCDEF',
              fileIds: ['5001'],
              status: 'PENDING',
              slaDeadline: '2026-12-20T02:00:00Z',
            },
            201,
          )
        }
        return route.abort()
      },
    )
    const shot = async (state: string) => {
      await page.evaluate(
        (bottom) => window.scrollTo(0, bottom ? document.body.scrollHeight : 0),
        state === 'error' || (state === 'summary' && width < 1024),
      )
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
      if (process.env.REPORT_SHOTS)
        await page.screenshot({
          path: resolve(process.env.REPORT_SHOTS, state + '-' + width + '.png'),
          fullPage: width >= 768,
          animations: 'disabled',
        })
    }
    await page.goto('/')
    await expect(page).toHaveURL(/\/user\/home$/)
    await expect(page.getByRole('heading', { name: /陈同学/ })).toBeVisible()
    await shot('home')
    await page.getByRole('button', { name: '打开维修小助手' }).click()
    await expect(page.getByRole('dialog', { name: '维修小助手' })).toBeVisible()
    await shot('ai')
    await page.getByRole('button', { name: '收起维修小助手' }).click()
    await expect(page).toHaveURL(/\/user\/home$/)
    for (const [label, path] of [
      ['我的工单', 'orders'],
      ['消息中心', 'messages'],
      ['自助排查', 'help'],
    ]) {
      await page.locator('main').getByText(label, { exact: true }).click()
      if (path === 'messages') {
        await expect(page).toHaveURL(/\/user\/home\?notifications=open$/)
        await expect(page.getByRole('dialog', { name: '通知' })).toBeVisible()
        await shot(path)
        await page.keyboard.press('Escape')
        await expect(page.getByRole('dialog', { name: '通知' })).toBeHidden()
        continue
      }
      await expect(page).toHaveURL(new RegExp('/user/' + path + '$'))
      if (path === 'help') await page.getByText('宿舍突然断电怎么办？').click()
      await shot(path)
      await page.locator('header').getByText('校园报修').click()
    }
    await page.goto('/user/me')
    await expect(page.getByRole('button', { name: '退出登录' })).toBeVisible()
    await shot('me')
    await page.locator('header').getByText('校园报修').click()
    await page.locator('main').getByText('我要报修').click()
    await expect(page).toHaveURL(/\/user\/report$/, { timeout: 20000 })
    const send = page.getByRole('button', { name: '提交报修' })
    await expect(send).toBeEnabled()
    const overview = page.getByRole('region', { name: '报修摘要' })
    await expect(overview).toContainText('24 小时')
    await page.mouse.move(1, 1)
    await shot('default')
    await page.getByText('紧急', { exact: true }).first().click()
    await expect(overview).toContainText('4 小时')
    const track = page.locator('.priority [role="radiogroup"]')
    const box = (await track.boundingBox())!
    await page.mouse.move(box.x + box.width * 0.85, box.y + box.height / 2)
    await page.mouse.down()
    await page.mouse.move(box.x + box.width * 0.15, box.y + box.height / 2, { steps: 8 })
    await page.mouse.up()
    await expect(overview).toContainText('72 小时')
    await track.getByRole('radio', { name: '低' }).focus()
    await page.keyboard.press('ArrowRight')
    await expect(overview).toContainText('24 小时')
    await page.getByPlaceholder('简要概括故障').focus()
    await expect
      .poll(async () => page.getByPlaceholder('简要概括故障').evaluate((el) => el.getBoundingClientRect().bottom))
      .toBeLessThan(width < 768 ? 768 : 960)
    await page.keyboard.press('Shift+Tab')
    await send.click()
    await expect(page.getByText('请填写故障描述')).toBeVisible()
    await expect(page.locator('textarea')).toBeFocused()
    for (const message of ['请填写故障描述', '请选择故障分类']) {
      const error = page.locator('.el-form-item__error').filter({ hasText: message })
      await expect(error).toBeVisible()
      await expect
        .poll(() =>
          error.evaluate((el) => {
            const next = el.closest('.el-form-item')!.nextElementSibling!
            return next.getBoundingClientRect().top - el.getBoundingClientRect().bottom
          }),
        )
        .toBeGreaterThanOrEqual(8)
    }
    await shot('validation')
    const building = page.locator('.report-form .el-select__input:not([readonly])')
    await building.click()
    await expect(page.getByRole('option', { name: /图书馆/ })).toBeVisible()
    await expect(building).toHaveCSS('outline-style', 'none')
    await expect(page.locator('.report-form .el-select__wrapper.is-focused')).not.toHaveCSS('box-shadow', 'none')
    await page.keyboard.press('Escape')
    await page.locator('textarea').fill('图书馆3楼西侧灯管不亮')
    await page.locator('header').getByText('校园报修').click()
    await page.locator('main').getByText('我要报修').click()
    await expect(page.locator('textarea')).toHaveValue('图书馆3楼西侧灯管不亮')
    await page.getByRole('button', { name: '智能预填' }).click()
    await expect(page.getByText(/追踪号/)).toBeVisible()
    await page.getByText('采纳建议').click()
    await expect(overview).toContainText('照明')
    await expect(overview).toContainText('图书馆 · 3楼西侧')
    await page.getByPlaceholder('例如：301 室、三楼西侧').fill('301 室')
    await expect(overview).toContainText('图书馆 · 301 室')
    await page.getByPlaceholder('例如：301 室、三楼西侧').fill('3楼西侧')
    await shot('summary')
    await expect(send).toBeInViewport()
    await expect(overview).toContainText('普通')
    const file = page.locator('input[type=file]')
    await file.setInputFiles({ name: 'a.exe', mimeType: 'application/octet-stream', buffer: Buffer.from('invalid') })
    await expect(page.getByText(/请选择 JPG/)).toBeVisible()
    await shot('error')
    await file.setInputFiles({ name: '现场.jpg', mimeType: 'image/jpeg', buffer: Buffer.from([255, 216, 255]) })
    await expect(page.getByText(/已上传/)).toBeVisible()
    await page.emulateMedia({ colorScheme: 'dark' })
    await shot('dark')
    await page.emulateMedia({ colorScheme: 'light' })
    await send.click()
    await expect(page.getByRole('dialog')).toContainText('RP20261219-ABCDEF')
    await shot('success')
    await expect(page.getByText('查看工单')).toHaveAttribute('href', '/user/orders/1')
    const receipt = page.getByRole('dialog', { name: '报修已提交' })
    await expect(receipt).toContainText('图书馆 · 3楼西侧')
    await expect(receipt).toContainText('现场.jpg')
    await shot('receipt')
    await page.emulateMedia({ colorScheme: 'dark' })
    await shot('receipt-dark')
    await page.emulateMedia({ colorScheme: 'light' })
    if (width === 1440) {
      await receipt.getByText('查看工单').click()
      await expect(page).toHaveURL(/orders\/1$/)
    } else {
      if (width === 768) await receipt.getByText('再报一单').click()
      if (width === 390) await receipt.locator('.el-dialog__headerbtn').click()
      if (width === 320) await page.keyboard.press('Escape')
      await expect(receipt).toBeHidden()
      await expect(page.locator('textarea')).toHaveValue('')
    }
    await page.locator('header').getByText('校园报修').click()
    await page.locator('main').getByText('我要报修').click()
    await expect(page.getByRole('dialog')).toBeHidden()
    await expect(page.getByText('现场.jpg')).toHaveCount(0)
    await expect(overview).toContainText('待选择')
    await expect(page.locator('textarea')).toHaveValue('')
    expect(submitted).toBe(1)
  })
}

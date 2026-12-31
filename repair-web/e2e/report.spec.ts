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
    for (const [label, path] of [
      ['我的工单', 'orders'],
      ['AI 故障诊断', 'ai'],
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
      if (path === 'ai') await expect(page.getByRole('heading', { name: 'AI 故障诊断助手' })).toBeVisible()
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

test('AI 辅助草稿始终由报修人确认提交，险情不显示自助步骤', async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('bx_token', 'assistant-ui-test'))
  let uploads = 0
  let submissions = 0
  let diagnosis = 0
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const req = route.request()
      const path = new URL(req.url()).pathname
      const ok = (data: unknown, status = 200) => route.fulfill({ status, json: { code: 0, message: 'ok', data } })
      if (path === '/api/auth/me')
        return ok({
          id: 100,
          displayName: '报修人',
          username: 'reporter',
          roles: ['REPORTER'],
          permissions: [],
          mustChangePassword: false,
        })
      if (path === '/api/notifications/feed') return route.fulfill({ status: 404, json: { code: 40401 } })
      if (path === '/api/notifications') return ok({ items: [], unread: 0 })
      if (path === '/api/assistant/turn') {
        diagnosis++
        const body = req.postDataJSON()
        expect(body.images).toHaveLength(1)
        expect(body.images[0]).toMatch(/^data:image\/jpeg;base64,/)
        expect(body).not.toHaveProperty('userId')
        const emergency = diagnosis === 2
        return ok({
          sessionId: 'ui-' + diagnosis,
          status: emergency ? 'EMERGENCY' : 'SELF_SERVICE',
          causes: ['可能的照明故障'],
          steps: [{ actionId: '10', version: 1, title: '观察外部可见状态', instruction: '仅观察外部可见标识' }],
          draft: {
            title: '照明故障',
            description: '灯具异常',
            categoryId: '10',
            priority: emergency ? 'HIGH' : 'NORMAL',
          },
          source: 'FAQ',
          notice: emergency ? '停止自行处理' : '可填写报修草稿',
          traceId: 'test-trace',
        })
      }
      if (path.startsWith('/api/assistant/') && req.method() === 'DELETE') return ok({})
      if (path === '/api/reports/form-options')
        return ok({
          categories: [{ id: '10', name: '照明' }],
          buildings: [{ code: 'A', campus: '主校区', name: '图书馆' }],
          priorities: { HIGH: 4, NORMAL: 24, LOW: 72 },
          maxFiles: 3,
          maxBytes: 5242880,
        })
      if (path === '/api/emergencies/capability') return ok({ mode: 'PRODUCTION', available: true, canReport: true })
      if (path === '/api/files') {
        uploads++
        return ok({ id: '5001' }, 201)
      }
      if (path === '/api/reports') {
        submissions++
        expect(req.postDataJSON()).toMatchObject({
          title: '照明故障',
          description: '灯具异常',
          categoryId: '10',
          fileIds: ['5001'],
        })
        return ok(
          {
            id: '1',
            ticketNo: 'RP20261219-ASSIST',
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
  const selectPhoto = async () => {
    const photo = await page.evaluate(() => {
      const canvas = document.createElement('canvas')
      canvas.width = 8
      canvas.height = 8
      return canvas.toDataURL('image/png').split(',')[1]
    })
    await page
      .locator('input[type=file]')
      .setInputFiles({ name: '现场.png', mimeType: 'image/png', buffer: Buffer.from(photo, 'base64') })
  }
  const fillLocation = async () => {
    await page.getByPlaceholder('搜索或选择楼栋').click()
    await page.getByRole('option', { name: /图书馆/ }).click()
    await page.getByPlaceholder('例如：301 室、三楼西侧').fill('301')
  }
  await page.goto('/user/ai')
  await page.getByRole('textbox', { name: '故障描述或补充信息' }).fill('灯不亮')
  await selectPhoto()
  await page.getByRole('button', { name: '开始诊断' }).click()
  await expect(page.getByText('观察外部可见状态')).toBeVisible()
  expect(uploads).toBe(0)
  await page.getByRole('button', { name: '生成报修草稿' }).click()
  await expect(page.getByPlaceholder('简要概括故障')).toHaveValue('照明故障')
  await expect(page.getByText('提交时上传')).toBeVisible()
  expect(uploads).toBe(0)
  expect(submissions).toBe(0)
  await fillLocation()
  await page.getByRole('button', { name: '提交报修' }).click()
  await expect(page.getByRole('dialog', { name: '报修已提交' })).toBeVisible()
  expect(uploads).toBe(1)
  expect(submissions).toBe(1)
  await page.getByRole('button', { name: '再报一单' }).click()
  await page.locator('header').getByText('AI 助手', { exact: true }).click()
  await page.getByRole('textbox', { name: '故障描述或补充信息' }).fill('漏电')
  await selectPhoto()
  await page.getByRole('button', { name: '开始诊断' }).click()
  await expect(page.getByText('存在安全风险，请停止自行处理')).toBeVisible()
  await expect(page.getByText('观察外部可见状态')).toHaveCount(0)
  await page.getByRole('button', { name: '生成报修草稿' }).click()
  await expect(page.getByRole('button', { name: '提交紧急报修' })).toBeVisible()
  await fillLocation()
  await page.getByRole('button', { name: '提交紧急报修' }).click()
  await page.getByRole('button', { name: '取消', exact: true }).click()
  expect(uploads).toBe(1)
  expect(submissions).toBe(1)
})

import { expect, test } from '@playwright/test'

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
  await expect(page.getByRole('heading', { name: 'AI 故障诊断助手' })).toBeVisible()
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

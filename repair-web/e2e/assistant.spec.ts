import { expect, test } from '@playwright/test'

test('AI 辅助草稿始终由报修人确认提交，险情不显示知识库解决说明', async ({ page }) => {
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
          status: emergency ? 'EMERGENCY' : 'FAQ_GUIDANCE',
          reply: emergency ? '存在安全风险，请停止自行处理' : '请联系维修人员处理。',
          followupCount: 0,
          canAsk: !emergency,
          causes: ['可能的照明故障'],
          steps: [],
          faqGuidance: { faqId: '10', version: 1, question: '灯具无法点亮', answer: '请联系维修人员处理。' },
          draft: {
            title: '照明故障',
            description: '灯具异常',
            categoryId: '10',
            buildingCode: 'A',
            room: '301室',
            createdByAgent: !emergency,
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
          buildingCode: 'A',
          room: '301室',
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
      .locator('[aria-label=维修小助手] input[type=file]')
      .setInputFiles({ name: '现场.png', mimeType: 'image/png', buffer: Buffer.from(photo, 'base64') })
  }
  const fillLocation = async () => {
    await page.getByRole('combobox', { name: '楼栋' }).click()
    await page.getByRole('option', { name: /图书馆/ }).click()
    await page.getByPlaceholder('例如：301 室、三楼西侧').fill('301')
  }
  await page.goto('/user/home')
  const pet = page.getByRole('button', { name: '打开维修小助手' }).locator('img')
  await expect.poll(() => pet.evaluate((img: HTMLImageElement) => img.naturalWidth)).toBeGreaterThan(0)
  if (process.env.E2E_EVIDENCE_DIR) await page.screenshot({ path: process.env.E2E_EVIDENCE_DIR + '/pet.png' })
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await expect(page.getByRole('heading', { name: '维修小助手' })).toBeVisible()
  await page.getByRole('textbox', { name: '故障描述或补充信息' }).fill('灯不亮')
  await selectPhoto()
  await page.getByRole('button', { name: '发送消息' }).click()
  await expect(page.getByText('请联系维修人员处理。', { exact: true })).toHaveCount(1)
  await expect(page.getByText('参考常见问题：灯具无法点亮')).toBeVisible()
  await expect(page.getByText('可能的照明故障')).toHaveCount(0)
  await page.getByRole('button', { name: '收起维修小助手' }).click()
  await page.locator('header a[href="/user/report"]').first().click()
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await expect(page.getByText('请联系维修人员处理。', { exact: true })).toBeVisible()
  expect(uploads).toBe(0)
  await page.getByRole('button', { name: '提交工单' }).click()
  await expect(page.getByPlaceholder('简要概括故障')).toHaveValue('照明故障')
  await expect(page.getByPlaceholder('例如：图书馆三楼西侧的灯管一直闪烁')).toHaveValue('灯具异常')
  await expect(page.getByPlaceholder('例如：301 室、三楼西侧')).toHaveValue('301室')
  await expect(page.locator('.report-form').getByText('主校区 / 图书馆', { exact: true })).toBeVisible()
  await expect(page.getByText('查看完整报修人原话', { exact: true })).toHaveCount(0)
  await expect(page.getByText('提交时上传')).toBeVisible()
  expect(uploads).toBe(0)
  expect(submissions).toBe(0)
  await page.getByRole('button', { name: '提交报修' }).click()
  await expect(page.getByRole('dialog', { name: '报修已提交' })).toBeVisible()
  expect(uploads).toBe(1)
  expect(submissions).toBe(1)
  await page.getByRole('button', { name: '再报一单' }).click()
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await page.getByRole('textbox', { name: '故障描述或补充信息' }).fill('漏电')
  await selectPhoto()
  await page.getByRole('button', { name: '发送消息' }).click()
  await expect(page.getByText('存在安全风险，请停止自行处理')).toBeVisible()
  await expect(page.getByRole('button', { name: '提交工单' })).toBeEnabled()
  await expect(page.getByText('请联系维修人员处理。', { exact: true })).toHaveCount(0)
  await page.getByRole('button', { name: '提交工单' }).click()
  await expect(page.getByRole('button', { name: '提交紧急报修' })).toBeVisible()
  await expect(page.getByPlaceholder('简要概括故障')).toHaveValue('')
  await expect(page.getByPlaceholder('例如：301 室、三楼西侧')).toHaveValue('')
  await expect(page.getByPlaceholder('例如：图书馆三楼西侧的灯管一直闪烁')).toHaveValue('漏电')
  await expect(page.getByText(/智能体尚未生成草稿/)).toBeVisible()
  await page.locator('.el-form-item').filter({ hasText: '故障分类' }).locator('.el-select__wrapper').click()
  await page.getByRole('option', { name: '照明', exact: true }).click()
  await fillLocation()
  await page.getByRole('button', { name: '提交紧急报修' }).click()
  await page.getByRole('button', { name: '取消', exact: true }).click()
  expect(uploads).toBe(1)
  expect(submissions).toBe(1)
})
test('窄屏聊天最多两轮主动追问，自愿补充可继续更新草稿，收起保留而关闭清空', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 667 })
  await page.addInitScript(() => localStorage.setItem('bx_token', 'assistant-mobile-test'))
  const turns: Array<{ description: string; images: string[]; sessionId?: string }> = []
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const req = route.request()
      const path = new URL(req.url()).pathname
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, message: 'ok', data } })
      if (path === '/api/auth/me')
        return ok({ id: 100, displayName: '报修人', roles: ['REPORTER'], permissions: [], mustChangePassword: false })
      if (path === '/api/reports/form-options')
        return ok({
          categories: [
            { id: '10', name: '空调' },
            { id: '11', name: '电路故障' },
          ],
          buildings: [{ code: 'A', name: '宿舍三号楼' }],
          priorities: { NORMAL: 24 },
          maxFiles: 3,
          maxBytes: 5242880,
        })
      if (path === '/api/assistant/turn') {
        const input = req.postDataJSON()
        if (input.description.includes('宿舍三号楼') || input.sessionId === 'outage') {
          const first = !input.sessionId
          return ok({
            sessionId: 'outage',
            source: 'AI',
            status: first ? 'FAQ_GUIDANCE' : 'NEEDS_DISPATCH',
            reply: first ? '可以先查看电费余额及停电通知。' : '目前需要维修工现场检查。',
            faqGuidance: first
              ? {
                  faqId: '12',
                  version: 1,
                  question: '宿舍停电',
                  answer: '可以先查看电费余额及停电通知。',
                }
              : null,
            followupCount: 0,
            canAsk: true,
            draft: {
              title: '宿舍停电',
              categoryId: '11',
              description: '宿舍供电异常，用户已确认电费余额正常，需要维修工核查。',
              createdByAgent: !first,
            },
            causes: [],
            steps: [],
            notice: '',
          })
        }
        if (input.description === '请求失败') return route.abort()
        if (['普通故障', '危险操作'].includes(input.description))
          return ok({
            sessionId: 'fallback',
            status: 'NEEDS_DISPATCH',
            source: input.description === '普通故障' ? 'OFFLINE' : 'SAFETY',
            notice: '诊断暂不可用，请直接报修',
            traceId: 'private-test-trace',
            causes: ['禁止显示的原因'],
            steps: [],
            draft: { description: input.description },
          })
        if (turns.length) expect(input.sessionId).toBe('mobile-test')
        turns.push(input)
        const count = Math.min(turns.length, 2)
        const reply =
          turns.length === 1
            ? '请问是否已开启制冷？'
            : turns.length === 2
              ? '方便拍张故障位置照片吗？'
              : turns.length === 3
                ? '已整理好目前的信息，直接提交工单即可。'
                : '已更新补充信息，可以提交工单。'
        return ok({
          sessionId: 'mobile-test',
          status: turns.length <= 2 ? 'ASK_USER' : 'NEEDS_DISPATCH',
          source: 'AI',
          question: turns.length <= 2 ? reply : null,
          reply,
          followupCount: count,
          canAsk: count < 2,
          causes: [],
          steps: [],
          draft:
            turns.length >= 3
              ? {
                  title: '空调制冷故障',
                  description: turns.length === 4 ? '空调已开启制冷，但仍无法制冷。' : '空调制冷效果异常。',
                  categoryId: '10',
                  createdByAgent: true,
                }
              : {},
          notice: '',
        })
      }
      if (path.startsWith('/api/assistant/')) return ok({})
      return route.abort()
    },
  )
  await page.goto('/user/ai')
  await expect(page).toHaveURL(/\/user\/report$/)
  const panel = page.getByRole('dialog', { name: '维修小助手' })
  await expect(panel).toBeInViewport({ ratio: 1 })
  const input = panel.getByRole('textbox')
  const transfer = panel.getByRole('button', { name: '提交工单' })
  await expect(transfer).toBeEnabled()
  await expect(panel.locator('img').first()).toHaveJSProperty('complete', true)
  await input.fill('宿舍空调不制冷')
  await input.press('Enter')
  await expect(panel.getByText('请问是否已开启制冷？')).toBeVisible()
  await expect(transfer).toBeEnabled()
  await input.fill('已开启')
  await input.press('Escape')
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await expect(input).toHaveValue('已开启')
  await panel.getByRole('button', { name: '发送消息' }).click()
  await expect(panel.getByText('方便拍张故障位置照片吗？')).toBeVisible()
  await expect(transfer).toBeEnabled()
  const photo = await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = 8
    canvas.height = 8
    return canvas.toDataURL('image/png').split(',')[1]
  })
  await panel.locator('input[type=file]').setInputFiles({
    name: '空调现场.png',
    mimeType: 'image/png',
    buffer: Buffer.from(photo, 'base64'),
  })
  await panel.getByRole('button', { name: '发送消息' }).click()
  await expect(panel.getByText('已整理好目前的信息，直接提交工单即可。')).toBeVisible()
  await expect(
    panel.locator('[data-assistant-user-message]').last().getByRole('img', { name: '空调现场.png' }),
  ).toBeVisible()
  await expect(panel.locator('form').getByRole('img', { name: '空调现场.png' })).toHaveCount(0)
  await input.fill('仍然不制冷')
  await input.press('Enter')
  await expect(panel.getByText('已更新补充信息，可以提交工单。')).toBeVisible()
  expect(turns.map((turn) => turn.description)).toEqual([
    '宿舍空调不制冷',
    '已开启',
    '请根据现场照片协助判断。',
    '仍然不制冷',
  ])
  expect(turns.map((turn) => turn.images.length)).toEqual([0, 0, 1, 0])
  if (process.env.E2E_EVIDENCE_DIR) await page.screenshot({ path: process.env.E2E_EVIDENCE_DIR + '/chat.png' })
  await transfer.click()
  await expect(page.getByPlaceholder('简要概括故障')).toHaveValue('空调制冷故障')
  await expect(page.getByPlaceholder('例如：图书馆三楼西侧的灯管一直闪烁')).toHaveValue(
    '空调已开启制冷，但仍无法制冷。',
  )
  await expect(page.getByText('空调现场.png')).toBeVisible()
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await expect(panel.getByText('方便拍张故障位置照片吗？')).toHaveCount(0)
  await expect(panel.getByRole('img', { name: '空调现场.png' })).toHaveCount(0)
  await expect(input).toHaveValue('')
  await input.fill('关闭前暂存的文字')
  await panel.getByRole('button', { name: '结束并清空对话' }).click()
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await expect(input).toHaveValue('')
  await page.reload()
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  for (const text of ['普通故障', '危险操作', '请求失败']) {
    await input.fill(text)
    await input.press('Enter')
    await expect(panel.getByText(text === '危险操作' ? /请勿自行操作/ : /目前还不能确定故障原因/)).toBeVisible()
    await expect(panel).not.toContainText(/离线引导|暂不可用|追踪号|private-test-trace|禁止显示的原因/)
    await expect(transfer).toBeEnabled()
    if (text === '请求失败') {
      await transfer.click()
      await expect(page.getByPlaceholder('例如：图书馆三楼西侧的灯管一直闪烁')).toHaveValue(text)
    } else await panel.getByRole('button', { name: '重新开始' }).click()
  }
  await page.reload()
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  await input.fill('宿舍三号楼301室停电了')
  await input.press('Enter')
  await expect(panel.getByText('可以先查看电费余额及停电通知。', { exact: true })).toHaveCount(1)
  await expect(transfer).toBeEnabled()
  await input.fill('查了，没欠费')
  await input.press('Enter')
  await expect(panel.getByText('目前需要维修工现场检查。')).toBeVisible()
  await input.fill('还是没电')
  // 直接提交还没发送的文字，不要求再调用一次 Agent。
  await transfer.click()
  await expect(page.getByPlaceholder('简要概括故障')).toHaveValue('宿舍停电')
  // 即便原话里有实际楼栋和房间，也不由页面猜测；只采纳工具明确给出的字段。
  await expect(page.getByPlaceholder(/例如：301/)).toHaveValue('')
  await expect(page.getByText('搜索或选择楼栋', { exact: true })).toBeVisible()
  await expect(page.getByText('电路故障').first()).toBeVisible()
  await expect(page.getByPlaceholder('例如：图书馆三楼西侧的灯管一直闪烁')).toHaveValue(
    '宿舍供电异常，用户已确认电费余额正常，需要维修工核查。',
  )
  await expect(page.getByText('查看完整报修人原话', { exact: true })).toHaveCount(0)
})

test('模型等待中可继续输入，提前提交只转原报修页且保留所有原图与文字', async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('bx_token', 'assistant-early-transfer'))
  let diagnosis = 0
  let uploaded = 0
  let submitted = 0
  let finish: () => void = () => undefined
  const delayed = new Promise<void>((resolve) => {
    finish = resolve
  })
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const req = route.request()
      const path = new URL(req.url()).pathname
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, message: 'ok', data } })
      if (path === '/api/auth/me')
        return ok({ id: 100, displayName: '报修人', roles: ['REPORTER'], permissions: [], mustChangePassword: false })
      if (path === '/api/reports/form-options')
        return ok({
          categories: [{ id: '10', name: '空调' }],
          buildings: [{ code: 'A', name: '宿舍三号楼' }],
          priorities: { NORMAL: 24 },
          maxFiles: 3,
          maxBytes: 5242880,
        })
      if (path === '/api/assistant/turn') {
        diagnosis++
        expect(req.postDataJSON().images).toHaveLength(1)
        await delayed
        try {
          await ok({
            sessionId: 'too-late',
            status: 'ASK_USER',
            source: 'AI',
            question: '迟到的问题',
            reply: '迟到的问题',
            followupCount: 1,
            canAsk: true,
            draft: { title: '迟到的标题' },
            causes: [],
            steps: [],
            notice: '',
          })
        } catch {
          // 浏览器已取消等待；迟到响应不能覆盖已交接草稿。
        }
        return
      }
      if (path === '/api/files') uploaded++
      if (path === '/api/reports') submitted++
      if (path.startsWith('/api/assistant/')) return ok({})
      return route.abort()
    },
  )
  await page.goto('/user/home')
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  const panel = page.getByRole('dialog', { name: '维修小助手' })
  const input = panel.getByRole('textbox')
  const photo = await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = 8
    canvas.height = 8
    return canvas.toDataURL('image/png').split(',')[1]
  })
  const attach = (name: string) =>
    panel.locator('input[type=file]').setInputFiles({
      name,
      mimeType: 'image/png',
      buffer: Buffer.from(photo, 'base64'),
    })
  try {
    await input.fill('桌子下面一直有异响')
    await attach('异响现场一.png')
    await panel.getByRole('button', { name: '发送消息' }).click()
    await expect.poll(() => diagnosis).toBe(1)
    await expect(panel.getByRole('status')).toContainText('正在输入')
    await input.fill('补充：宿舍三号楼206室')
    await attach('异响现场二.png')
    await expect(input).toHaveValue('补充：宿舍三号楼206室')
    await expect(
      panel.locator('[data-assistant-user-message]').getByRole('img', { name: '异响现场一.png' }),
    ).toBeVisible()
    await expect(panel.locator('form').getByRole('img', { name: '异响现场二.png' })).toBeVisible()
    await expect(panel.getByRole('button', { name: '提交工单' })).toBeEnabled()
    await panel.getByRole('button', { name: '提交工单' }).click()
    await expect(page).toHaveURL(/\/user\/report(?:\?.*)?$/)
    await expect(page.getByPlaceholder('例如：图书馆三楼西侧的灯管一直闪烁')).toHaveValue(
      '桌子下面一直有异响\n补充：宿舍三号楼206室',
    )
    await expect(page.getByPlaceholder(/例如：301/)).toHaveValue('')
    await expect(page.getByText('搜索或选择楼栋', { exact: true })).toBeVisible()
    await expect(page.getByText(/智能体尚未生成草稿/)).toBeVisible()
    await expect(page.getByText('异响现场一.png')).toBeVisible()
    await expect(page.getByText('异响现场二.png')).toBeVisible()
    expect(diagnosis).toBe(1)
    expect(uploaded).toBe(0)
    expect(submitted).toBe(0)
  } finally {
    finish()
  }
  await expect(page.getByPlaceholder('简要概括故障')).not.toHaveValue('迟到的标题')
  await expect(panel).toHaveCount(0)
})

test('长对话交接保持模型正文不拼接原话且不显示额外提示', async ({ page }) => {
  await page.addInitScript(() => localStorage.setItem('bx_token', 'assistant-long-conversation'))
  let diagnosis = 0
  let writes = 0
  const summary = '空调持续滴水且影响正常使用，需要维修工现场核查。'
  const first = '最早现象：' + '🧊'.repeat(470)
  const middle = '补充故障经过：' + '水'.repeat(470)
  const latest = '仍在滴水：' + '雨'.repeat(460) + '最新观察：地面已经湿透。'
  await page.route(
    (url) => url.pathname.startsWith('/api/'),
    async (route) => {
      const req = route.request()
      const path = new URL(req.url()).pathname
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, message: 'ok', data } })
      if (path === '/api/auth/me')
        return ok({ id: 100, displayName: '报修人', roles: ['REPORTER'], permissions: [], mustChangePassword: false })
      if (path === '/api/reports/form-options')
        return ok({
          categories: [{ id: '10', name: '空调' }],
          buildings: [{ code: 'A', name: '宿舍三号楼' }],
          priorities: { NORMAL: 24 },
          maxFiles: 3,
          maxBytes: 5242880,
        })
      if (path === '/api/assistant/turn') {
        diagnosis++
        return ok({
          sessionId: 'long',
          status: diagnosis === 1 ? 'ASK_USER' : 'NEEDS_DISPATCH',
          source: 'AI',
          reply: diagnosis === 1 ? '可以补充故障经过吗？' : '需要维修工现场核查。',
          followupCount: 1,
          canAsk: true,
          draft: { title: '空调滴水', description: summary, categoryId: '10', createdByAgent: true },
          causes: [],
          steps: [],
          notice: '',
        })
      }
      if (path.startsWith('/api/assistant/')) return ok({})
      if (req.method() === 'POST' && ['/api/reports', '/api/files'].includes(path)) writes++
      return route.abort()
    },
  )
  await page.goto('/user/home')
  await page.getByRole('button', { name: '打开维修小助手' }).click()
  const panel = page.getByRole('dialog', { name: '维修小助手' })
  const input = panel.getByRole('textbox')
  await input.fill(first)
  await input.press('Enter')
  await expect(panel.getByText('可以补充故障经过吗？')).toBeVisible()
  await input.fill(middle)
  await input.press('Enter')
  await expect(panel.getByText('需要维修工现场核查。')).toBeVisible()
  await input.fill(latest)
  await panel.getByRole('button', { name: '提交工单' }).click()
  await expect(page.getByPlaceholder('简要概括故障')).toHaveValue('空调滴水')
  const description = page.getByPlaceholder('例如：图书馆三楼西侧的灯管一直闪烁')
  await expect(description).toHaveValue(summary)
  await expect(page.getByText(/已带入智能体生成的草稿/)).toHaveCount(0)
  await expect(page.getByText(/正文超出 1000 字上限/)).toHaveCount(0)
  await expect(page.getByText('查看完整报修人原话', { exact: true })).toHaveCount(0)
  expect(diagnosis).toBe(2)
  expect(writes).toBe(0)
})

import { expect, test, type Page } from '@playwright/test'

const png = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAGAAAABCCAIAAAAnnkRSAAABK0lEQVR42u3YMQ4BQRTG8R1xPJFwAoUTqFQKlcoJFE5AIm6hVqlER+MEoifCzn7z5o39f/1Odn958/bNhNP1UZHP6UAAEEAAAQQQQAAZpT+eunqf4GdQfKHZrRYAfa+a7EyZgX7fULmksgHF9Rp7JmsgSQ+2ZLIDkv+ebJgsgFL/uZNKpQWyHGoSMaUCyjXvyZn0QB5GYSGTEsjbKUEipQFySKNiagTk3EXCFAlUFk0TptpA5dLESdUA+huaWkyCJj1abv1DrCeDiivXijtpgAAqLd0Ui+5nw+hne/ONZAUqiC0GEEAAAUQAAsjhoNh8VNMOe1QQRw2OGjRpgABqaZO+3y5t+M7oz6SCAGKSpoIAAggggAAiAMUkHI5nFKgggAACCCCAAAKIvOUJF06ASY81gM4AAAAASUVORK5CYII=',
  'base64',
)
const photo = (name: string) => ({ name, mimeType: 'image/png', buffer: png })
const ticket = {
  id: '9',
  title: '走廊设备异常',
  ticketNo: 'FIXTURE-9',
  building: '测试楼',
  room: '201',
  categoryId: '1',
  categoryName: '公共设备',
  priority: 'NORMAL',
  status: 'PROCESSING',
  description: '仅用于离线验证',
  createdAt: '2026-12-27T09:00:00Z',
  photographs: [],
}

async function fixture(
  page: Page,
  baseURL: string,
  options: { capability?: boolean; failUpload?: number; failRegistration?: boolean; supplement?: boolean } = {},
) {
  let uploadAttempts = 0
  const requests: { key: string | undefined; body: Record<string, unknown> }[] = []
  const row = options.supplement ? { ...ticket, emergencyPhase: 'ALERT', emergencyCaseId: '96' } : ticket
  await page.addInitScript(() => localStorage.setItem('bx_token', 'emergency-photo-fixture'))
  await page.routeWebSocket('**/*', (socket) => socket.close())
  const origin = new URL(baseURL).origin
  await page.route('**/*', (route) => {
    const request = route.request()
    const url = new URL(request.url())
    if (url.origin !== origin) return route.abort()
    if (!url.pathname.startsWith('/api/')) return route.continue()
    const ok = (data: unknown) => route.fulfill({ json: { code: 0, data, message: 'ok' } })
    if (request.method() === 'POST' && url.pathname === '/api/emergencies/tickets/9/photos') {
      expect(request.headers()['content-type']).toContain('multipart/form-data; boundary=')
      uploadAttempts++
      if (uploadAttempts === options.failUpload) return route.abort()
      return ok({ id: String(40 + uploadAttempts), url: '/api/files/' + (40 + uploadAttempts) })
    }
    if (request.method() === 'POST' && url.pathname === '/api/emergencies') {
      requests.push({ key: request.headers()['idempotency-key'], body: request.postDataJSON() })
      if (options.failRegistration && requests.length === 1) return route.abort()
      return ok({ id: '96', ticketId: '9' })
    }
    if (request.method() === 'GET') {
      if (url.pathname === '/api/auth/me')
        return ok({
          id: 901,
          displayName: '合成报修人',
          roles: ['REPORTER'],
          permissions: [],
          mustChangePassword: false,
        })
      if (url.pathname === '/api/notifications') return ok({ items: [], unread: 0 })
      if (url.pathname === '/api/emergencies/capability')
        return ok({
          mode: 'PRODUCTION',
          available: true,
          canReport: true,
          ...(options.capability ? { canAttachPhotos: true } : {}),
        })
      if (url.pathname === '/api/tickets')
        return ok({ result: { items: [row], total: 1, page: 1, size: 10 }, categories: [] })
      if (url.pathname === '/api/tickets/9') return ok(row)
      if (url.pathname === '/api/tickets/9/timeline') return ok([])
    }
    return route.fulfill({ status: 404, json: { code: 40401, message: '未配置的测试接口' } })
  })
  await page.goto('/user/orders/9')
  await page.getByRole('button', { name: options.supplement ? '补充现场情况' : '报告紧急情况' }).click()
  const dialog = page.getByRole('dialog', { name: '报告紧急情况' })
  await expect(dialog).toBeVisible()
  return { dialog, requests, uploadAttempts: () => uploadAttempts }
}

async function pasteImage(page: Page) {
  await page.getByRole('textbox', { name: '现场描述' }).evaluate(
    (el, bytes) => {
      const clipboardData = new DataTransfer()
      clipboardData.items.add(new File([new Uint8Array(bytes)], '截图.png', { type: 'image/png' }))
      el.dispatchEvent(new ClipboardEvent('paste', { clipboardData, bubbles: true, cancelable: true }))
    },
    [...png],
  )
}

test.describe('紧急现场照片（纯静态夹具）', () => {
  test.beforeEach(({ baseURL }) => {
    if (!baseURL || new URL(baseURL).port === '12636') test.skip(true, '必须使用离线专用静态测试端口')
  })

  test('桌面首次登记：选择、粘贴、预览并移除，重试保留上传与请求键', async ({ page, baseURL }, testInfo) => {
    const { dialog, requests, uploadAttempts } = await fixture(page, baseURL!, {
      capability: true,
      failRegistration: true,
    })
    await expect(dialog.getByRole('button', { name: '确认紧急并登记' })).toBeDisabled()
    await dialog.getByRole('textbox', { name: '现场描述' }).fill('走廊设备出现异响。')
    await dialog.locator('input[type=file]').setInputFiles([photo('设备.png'), photo('移除.png')])
    await pasteImage(page)
    await expect(dialog.getByRole('list', { name: '待提交现场照片' }).getByRole('listitem')).toHaveCount(3)
    await dialog.getByRole('listitem').filter({ hasText: '移除.png' }).getByRole('button', { name: '移除' }).click()
    await expect(dialog.getByRole('img', { name: '截图.png预览' })).toBeVisible()
    await page.screenshot({ animations: 'disabled', path: testInfo.outputPath('登记-桌面.png') })
    await dialog.getByRole('button', { name: '确认紧急并登记' }).click()
    await expect(dialog.getByRole('alert')).toContainText('暂无法确认登记结果')
    await dialog.getByRole('button', { name: '取消' }).click()
    await expect(dialog).toHaveCount(0)
    await page.getByRole('button', { name: '报告紧急情况' }).click()
    await expect(dialog.getByRole('img', { name: '截图.png预览' })).toBeVisible()
    await expect(dialog.getByRole('textbox', { name: '现场描述' })).toHaveValue('走廊设备出现异响。')
    await dialog.getByRole('button', { name: '确认紧急并登记' }).click()
    await expect(dialog).toHaveCount(0)
    expect(uploadAttempts()).toBe(2)
    expect(requests).toHaveLength(2)
    expect(requests[0]?.key).toBeTruthy()
    expect(requests[1]).toEqual(requests[0])
    expect(requests[0]?.body.attachmentIds).toEqual(['41', '42'])
  })

  test('窄屏补充：校验格式与上限，上传部分失败后重试', async ({ page, baseURL }, testInfo) => {
    await page.setViewportSize({ width: 390, height: 750 })
    const { dialog, requests, uploadAttempts } = await fixture(page, baseURL!, {
      capability: true,
      failUpload: 2,
      supplement: true,
    })
    const input = dialog.locator('input[type=file]')
    await input.setInputFiles([photo('1.png'), photo('2.png'), photo('3.png'), photo('4.png')])
    await expect(dialog.getByRole('alert')).toContainText('最多添加3张')
    await input.setInputFiles({ name: '错误.svg', mimeType: 'image/svg+xml', buffer: Buffer.from('<svg/>') })
    await expect(dialog.getByRole('alert')).toContainText('JPG、PNG或WebP')
    await input.setInputFiles([photo('1.png'), photo('2.png')])
    await dialog.getByRole('textbox', { name: '现场描述' }).fill('补充现场现状。')
    await page.screenshot({ animations: 'disabled', path: testInfo.outputPath('补充-移动端.png') })
    await dialog.getByRole('button', { name: '确认紧急并登记' }).click()
    await expect(dialog.getByRole('alert')).toContainText('图片上传失败')
    expect(requests).toHaveLength(0)
    await dialog.getByRole('button', { name: '确认紧急并登记' }).click()
    await expect(dialog).toHaveCount(0)
    expect(uploadAttempts()).toBe(3)
    expect(requests[0]?.body.attachmentIds).toEqual(['41', '43'])
  })

  for (const capability of [true, false]) {
    test((capability ? '新版本' : '旧V15') + '不带图仍维持原请求', async ({ page, baseURL }) => {
      const { dialog, requests, uploadAttempts } = await fixture(page, baseURL!, { capability })
      await dialog.getByRole('textbox', { name: '现场描述' }).fill('无需图片。')
      if (!capability) {
        await expect(dialog.locator('input[type=file]')).toHaveCount(0)
        await pasteImage(page)
      }
      await dialog.getByRole('button', { name: '确认紧急并登记' }).click()
      await expect(dialog).toHaveCount(0)
      expect(uploadAttempts()).toBe(0)
      expect(requests[0]?.body).toEqual({
        eventKey: 'ticket-9',
        ticketId: '9',
        description: '无需图片。',
        urgentConfirmed: true,
      })
    })
  }

  test('管理员按轮次查看现场图，图片只从鉴权端点读取', async ({ page, baseURL }, testInfo) => {
    const origin = new URL(baseURL!).origin
    const requested: string[] = []
    const report = (id: string, description: string, createdAt: string) => ({
      description,
      createdAt,
      photos: [{ id, name: '照片-' + id + '.png', url: 'https://invalid.test/not-trusted.png' }],
    })
    const incident = {
      id: '96',
      ticket: '9',
      phase: 'REVIEW',
      summary: '合成待核查',
      dutyState: 'CLAIMED',
      owner: '901',
      ownerName: '合成值班人',
      level: 2,
      deadline: null,
      version: 1,
      notificationFailed: false,
      actions: ['review'],
    }
    await page.addInitScript(() => localStorage.setItem('bx_token', 'emergency-photo-fixture'))
    await page.routeWebSocket('**/*', (socket) => socket.close())
    await page.route('**/*', (route) => {
      const request = route.request()
      const url = new URL(request.url())
      if (url.origin !== origin) return route.abort()
      if (!url.pathname.startsWith('/api/')) return route.continue()
      const ok = (data: unknown) => route.fulfill({ json: { code: 0, data, message: 'ok' } })
      if (url.pathname === '/api/auth/me')
        return ok({ id: 901, displayName: '合成管理员', roles: ['ADMIN'], permissions: [], mustChangePassword: false })
      if (url.pathname === '/api/emergencies/capability')
        return ok({ mode: 'PRODUCTION', available: true, canManage: true })
      if (url.pathname === '/api/notifications' || url.pathname === '/api/admin/emergencies/notifications')
        return ok({ items: [], unread: 0 })
      if (url.pathname === '/api/admin/emergencies') return ok([incident])
      if (url.pathname === '/api/admin/emergencies/96')
        return ok({
          incident,
          descriptions: ['首次现场发现', '复查补充'],
          reports: [
            report('41', '首次现场发现', '2026-12-27T09:15:00Z'),
            report('42', '复查补充', '2026-12-27T10:15:00Z'),
          ],
          ticket,
          history: [],
          receipts: [],
          serverTime: '2026-12-27T11:15:00Z',
        })
      if (url.pathname === '/api/files/41' || url.pathname === '/api/files/42') {
        expect(request.headers().authorization).toBe('Bearer emergency-photo-fixture')
        requested.push(url.pathname)
        return route.fulfill({ contentType: 'image/png', body: png })
      }
      return route.fulfill({ status: 404, json: { code: 40401, message: '未配置的测试接口' } })
    })
    await page.goto('/admin/emergencies?case=96')
    await expect(page.getByRole('region', { name: '险情详情' })).toBeVisible()
    const first = page
      .locator('div')
      .filter({ has: page.getByText('首次现场发现', { exact: true }) })
      .filter({ has: page.getByRole('button', { name: '查看照片-41.png' }) })
      .last()
    const second = page
      .locator('div')
      .filter({ has: page.getByText('复查补充', { exact: true }) })
      .filter({ has: page.getByRole('button', { name: '查看照片-42.png' }) })
      .last()
    await expect(first.getByRole('button', { name: '查看照片-41.png' })).toBeVisible()
    await expect(first.getByRole('button', { name: '查看照片-42.png' })).toHaveCount(0)
    await expect(second.getByRole('button', { name: '查看照片-42.png' })).toBeVisible()
    expect(requested.sort()).toEqual(['/api/files/41', '/api/files/42'])
    await page.screenshot({ animations: 'disabled', path: testInfo.outputPath('核查-分轮照片.png') })
  })
})

import { expect, type Page } from '@playwright/test'

export const initialPassword = 'Init#12345'
export const account = {
  reporter: '2026031700011',
  worker: '2026031700012',
  first: '2026031700013',
  admin: '2026031700014',
  backup: '2026031700015',
}
export type Actor = keyof typeof account
export const workerName = '系统主岗维修工'
export const backupName = '系统备岗维修工'
export const building = '系统测试楼'

export interface Ticket {
  id: string
  ticketNo: string
  title: string
  status: string
  assigneeName?: string
  collaborator?: boolean
  confirmationMethod?: string
  pendingReview?: boolean
  confirmationPaused?: boolean
  confirmationDueAt?: string
  repairCompletedAt?: string
  emergencyPhase?: string
}
export interface Incident {
  id: string
  ticket: string
  phase: string
  dutyState: string
  claimantName?: string
  confirmed: boolean
}

export async function submitLogin(page: Page, who: Actor, password = initialPassword) {
  await page.getByLabel('学号 / 工号').fill(account[who])
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录', exact: true }).click()
}

export async function signIn(page: Page, who: Actor) {
  await page.goto('/login')
  await submitLogin(page, who)
  const landing = {
    reporter: /\/user\/home$/,
    worker: /\/worker\/tasks$/,
    backup: /\/worker\/tasks$/,
    admin: /\/admin\/categories$/,
    first: /\/change-password$/,
  }
  await expect(page).toHaveURL(landing[who])
}

export async function get(page: Page, path: string) {
  const token = await page.evaluate(() => localStorage.getItem('bx_token'))
  expect(token).toBeTruthy()
  return page.request.get(new URL('/api' + path, page.url()).href, {
    headers: { Authorization: 'Bearer ' + token },
  })
}

export async function read<T>(page: Page, path: string): Promise<T> {
  const response = await get(page, path)
  expect(response.ok(), path + ' returned ' + response.status()).toBe(true)
  const envelope = await response.json()
  expect(envelope.code).toBe(0)
  return envelope.data as T
}

export async function action<T>(page: Page, method: string, path: string, click: () => Promise<void>): Promise<T> {
  const [result] = await Promise.all([
    page.waitForResponse(
      (candidate) => candidate.request().method() === method && new URL(candidate.url()).pathname === '/api' + path,
    ),
    click(),
  ])
  expect(result.ok(), path + ' returned ' + result.status()).toBe(true)
  const envelope = await result.json()
  expect(envelope.code).toBe(0)
  return envelope.data as T
}

export const order = (page: Page, id: string) => read<Ticket>(page, '/tickets/' + id + '?scope=mine')
export const task = (page: Page, id: string) => read<Ticket>(page, '/worker/tasks/' + id)
export const incident = (page: Page, id: string) =>
  read<{ incident: Incident; history: { action: string }[] }>(page, '/admin/emergencies/' + id)

export async function openOrder(page: Page, id: string) {
  await page.goto('/user/orders/' + id)
  return page.getByRole('region', { name: '工单详情' })
}

export async function openTask(page: Page, id: string) {
  await page.goto('/worker/tasks?ticket=' + id)
  return page.getByRole('region', { name: '工单详情' })
}

export async function fillReport(page: Page, title: string, room: string) {
  await page.goto('/user/report')
  await page.getByRole('textbox', { name: '故障描述' }).fill('合成测试现场，楼层照明损坏，需要检查线路。')
  const form = page.locator('.report-form')
  await form.locator('.el-form-item').filter({ hasText: '故障分类' }).locator('.el-select__wrapper').click()
  await page.getByRole('option', { name: '照明', exact: true }).click()
  await form.locator('.el-select__input:not([readonly])').click()
  await page.getByRole('option', { name: new RegExp(building) }).click()
  await page.getByPlaceholder('例如：301 室、三楼西侧').fill(room)
  await page.getByPlaceholder('简要概括故障').fill(title)
}

export async function report(page: Page, title: string, room: string) {
  await fillReport(page, title, room)
  const receipt = await action<Ticket>(page, 'POST', '/reports', () =>
    page.getByRole('button', { name: '提交报修', exact: true }).click(),
  )
  await expect(page.getByRole('dialog', { name: '报修已提交' })).toContainText(receipt.ticketNo)
  return receipt
}

export async function emergencyReport(page: Page, title: string, room: string) {
  await fillReport(page, title, room)
  await page.getByText('紧急', { exact: true }).first().click()
  await page.getByRole('button', { name: '提交紧急报修' }).click()
  const receipt = await action<{ id: string; ticketId: string }>(page, 'POST', '/emergencies', () =>
    page.getByRole('button', { name: '确认登记' }).click(),
  )
  await expect(page.getByRole('dialog', { name: '紧急情况已登记' })).toContainText('尚未确认接管')
  return receipt
}

export async function finishRepair(page: Page, id: string, safe?: boolean) {
  const details = await openTask(page, id)
  await details.getByRole('button', { name: '完成维修' }).click()
  const dialog = page.getByRole('dialog', { name: '完成维修' })
  if (safe !== undefined) await dialog.getByText(safe ? '已消除' : '未消除', { exact: true }).click()
  return action<{ status: string }>(page, 'POST', '/worker/tasks/' + id + '/complete', () =>
    dialog.getByRole('button', { name: '确认完成' }).click(),
  )
}

export async function confirmRepair(page: Page, id: string) {
  const details = await openOrder(page, id)
  await details.getByRole('button', { name: '确认完成' }).click()
  await action(page, 'POST', '/tickets/' + id + '/confirm', () =>
    page.getByRole('dialog', { name: '确认维修完成' }).getByRole('button', { name: '确认完成' }).click(),
  )
  await expect(page.getByText('已确认维修完成', { exact: true })).toBeVisible()
  // 只确认的工单留在原工作区，并以实际完成状态进入待评价；旧历史深链按真实分桶重定向。
  const currentOrderUrl = new RegExp('/user/orders/' + id + '(?:\\?.*)?$')
  await expect(page).toHaveURL(currentOrderUrl)
  const confirmed = await order(page, id)
  expect(confirmed).toMatchObject({ id, status: 'COMPLETED', confirmationMethod: 'MANUAL', pendingReview: true })
  await expect(details).toContainText(confirmed.ticketNo)
  await expect(details.getByText('待评价', { exact: true })).toBeVisible()
  await expect(details.getByText('报修人已确认', { exact: true })).toBeVisible()
  await expect(details.getByRole('button', { name: '去评价', exact: true })).toBeVisible()
  await expect(details.getByRole('list', { name: '处理记录' })).toContainText('确认完成')
  await page.goto('/user/me/history/' + id)
  await expect(page).toHaveURL(currentOrderUrl)
  const reopened = page.getByRole('region', { name: '工单详情' })
  await expect(reopened).toContainText(confirmed.ticketNo)
  await expect(reopened.getByText('报修人已确认', { exact: true })).toBeVisible()
  await expect(reopened.getByRole('list', { name: '处理记录' })).toContainText('确认完成')
}

/** 被动观测原生 WebSocket，保持应用的握手和接收逻辑。 */
export function socketFrames(page: Page) {
  const frames: { type: string; revision?: string }[] = []
  page.on('websocket', (socket) => {
    if (new URL(socket.url()).pathname !== '/ws') return
    socket.on('framereceived', ({ payload }) => {
      frames.push(JSON.parse(payload.toString()) as { type: string; revision?: string })
    })
  })
  return frames
}

import assert from 'node:assert/strict'
import { readFile, mkdir, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import { chromium, expect } from '@playwright/test'

/** 只验证明确批准的 V12 合成账号和独立本地服务，不访问正常的 8080。 */
const origin = 'http://127.0.0.1:12640'
const backend = 'http://127.0.0.1:18091'
const creds = process.env.NOTIFICATION_DISMISSAL_CREDS
const evidencePath = process.env.NOTIFICATION_DISMISSAL_EVIDENCE
if (process.env.NOTIFICATION_DISMISSAL_FIXTURE !== '82011/82012' || !creds || !evidencePath)
  throw Error('须明确配置 V12 合成账号 82011/82012、隔离凭据与证据目录')
if ((await (await fetch(backend + '/actuator/health')).json()).status !== 'UP') throw Error('V12 隔离服务 18091 未就绪')
const password = JSON.parse(await readFile(creds, 'utf8')).loginPassword
if (typeof password !== 'string' || !password) throw Error('未配置隔离测试账号密码')
const evidence = resolve(evidencePath)
await mkdir(evidence, { recursive: true })
const browser = await chromium.launch({ channel: 'msedge' })
const result = {
  scope: '真实隔离浏览器、HTTP、WebSocket 与 MySQL V12；DIRECT模式，不测试RabbitMQ',
  origin,
  backend,
  fixture: '82011/82012',
  stages: [],
}
const modal = (page) => page.getByRole('dialog', { name: '通知' })
const confirm = (page) => page.getByRole('dialog', { name: '清除已读', exact: true })
const row = (page, id) => modal(page).locator('[data-notice-id="' + id + '"]')
const bell = (page) => page.getByRole('button', { name: /^通知(?:，.*条未读)?$/ })

async function login(id) {
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 940 } })
  const response = await ctx.request.post(origin + '/api/auth/login', {
    data: { employeeNo: '20269882' + id, password },
  })
  if (!response.ok()) throw Error('隔离合成账号登录失败：HTTP ' + response.status())
  const data = (await response.json()).data
  assert.equal(String(data.user.id), id, '隔离合成账号不匹配')
  assert(data.user.roles.includes('REPORTER'))
  const token = data.token
  await ctx.addInitScript((safeToken) => localStorage.setItem('bx_token', safeToken), token)
  const page = await ctx.newPage()
  const events = []
  page.on('websocket', (ws) => {
    if (new URL(ws.url()).pathname !== '/ws') return
    ws.on('framereceived', ({ payload }) => {
      try {
        const frame = JSON.parse(String(payload))
        if (frame.type === 'auth.ok' || frame.type === 'notification.changed') events.push(frame.type)
      } catch {
        // 无效帧不计入链路证据。
      }
    })
  })
  await page.goto(origin + '/user/home')
  await expect(bell(page)).toBeVisible()
  await expect.poll(() => events.includes('auth.ok'), { timeout: 15000 }).toBe(true)
  await bell(page).click()
  await expect(modal(page)).toBeVisible()
  return { page, ctx, token, events }
}

async function feed(account) {
  const response = await account.ctx.request.get(origin + '/api/notifications/feed', {
    headers: { Authorization: 'Bearer ' + account.token },
  })
  if (!response.ok()) throw Error('隔离通知读取失败：HTTP ' + response.status())
  return (await response.json()).data
}

async function snapshot(page, name) {
  await page.screenshot({ path: resolve(evidence, name + '.png'), animations: 'disabled' })
}

try {
  const [primary, second, outsider] = await Promise.all([login('82011'), login('82011'), login('82012')])
  const before = await feed(primary)
  const otherBefore = await feed(outsider)
  assert(before.dismissalEnabled === true && before.readCount === 2 && before.unread === 1)
  assert.deepEqual(before.items.map((item) => item.id).sort(), ['93201', '93202', '93203'])
  assert.deepEqual(
    before.items
      .filter((item) => item.readAt !== null)
      .map((item) => item.id)
      .sort(),
    ['93201', '93202'],
  )
  assert.deepEqual(
    otherBefore.items.map((item) => item.id),
    ['93204'],
  )
  assert(otherBefore.items[0].readAt !== null)
  result.stages.push({ step: '三个独立合成会话真实鉴权及专属通知验证', pass: true })
  await expect(row(primary.page, '93203').getByRole('button', { name: '删除已读通知' })).toHaveCount(0)
  await expect(row(second.page, '93201')).toBeVisible()
  await snapshot(primary.page, '真实删除前')
  const previousEvents = second.events.length
  await row(primary.page, '93201').getByRole('button', { name: '删除已读通知' }).click()
  await expect(row(primary.page, '93201')).toHaveCount(0)
  await expect(row(second.page, '93201')).toHaveCount(0, { timeout: 20000 })
  const single = await feed(primary)
  assert(single.readCount === 1 && single.unread === before.unread)
  assert.deepEqual(single.items.map((item) => item.id).sort(), ['93202', '93203'])
  assert.deepEqual((await feed(outsider)).items, otherBefore.items)
  result.stages.push({
    step: '单条真实软隐藏、同账号第二会话补偿、外账号及未读保持',
    pass: true,
    secondSignal: second.events.slice(previousEvents).includes('notification.changed'),
  })
  const clear = modal(primary.page).getByRole('button', { name: '清除全部已读' })
  await expect(clear).toBeEnabled()
  await clear.click()
  await expect(confirm(primary.page)).toBeVisible()
  await snapshot(primary.page, '真实批量二次确认')
  await confirm(primary.page).getByRole('button', { name: '取消' }).click()
  await expect(confirm(primary.page)).toBeHidden()
  assert.deepEqual((await feed(primary)).items, single.items)
  result.stages.push({ step: '取消二次确认不写入', pass: true })
  await clear.click()
  await expect(confirm(primary.page)).toBeVisible()
  const beforeBatchSignal = second.events.length
  await confirm(primary.page).getByRole('button', { name: '确认清除' }).click()
  await expect(confirm(primary.page)).toBeHidden()
  await expect(row(primary.page, '93202')).toHaveCount(0)
  await expect(row(second.page, '93202')).toHaveCount(0, { timeout: 20000 })
  await expect(clear).toBeDisabled()
  const after = await feed(primary)
  assert(after.readCount === 0 && after.unread === before.unread)
  assert.deepEqual(
    after.items.map((item) => item.id),
    ['93203'],
  )
  assert(after.items[0].readAt === null)
  assert.deepEqual((await feed(outsider)).items, otherBefore.items)
  await snapshot(second.page, '真实另一会话仅保留未读')
  result.stages.push({
    step: '全部已读真实软隐藏、两会话一致、他人已读与本人未读保留',
    pass: true,
    secondSignal: second.events.slice(beforeBatchSignal).includes('notification.changed'),
  })
  result.passed = true
} catch (error) {
  result.passed = false
  result.failure = error instanceof Error ? error.message : String(error)
  process.exitCode = 1
} finally {
  await writeFile(resolve(evidence, '真实清除链路.json'), JSON.stringify(result, null, 2) + '\n')
  await browser.close()
}

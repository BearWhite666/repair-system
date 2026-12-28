import assert from 'node:assert/strict'
import { readFile, mkdir, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import { chromium, expect } from '@playwright/test'

/** 有副作用的隔离验收。没有人工准备专属合成工单时不能运行。 */
const origin = 'http://127.0.0.1:12640'
const backend = 'http://127.0.0.1:18081'
const isolatedTicket = process.env.NOTIFICATION_INTEGRATION_APPROVED_FIXTURE
const credentialFile = process.env.NOTIFICATION_INTEGRATION_CREDS
if (!['91011', '91016'].includes(isolatedTicket) || !credentialFile)
  throw Error('隔离真实验收须显式确认独立合成工单 91011/91016 与隔离凭据文件')
if (!(await fetch(backend + '/actuator/health')).ok) throw Error('隔离后端 18081 尚未就绪')
const secret = JSON.parse(await readFile(credentialFile, 'utf8')).loginPassword
if (typeof secret !== 'string' || !secret) throw Error('隔离登录密码未配置')
const evidence = resolve('../.BearWhite/sdlc-workflow/build/notification/证据/前端真实隔离链路-' + isolatedTicket)
await mkdir(evidence, { recursive: true })
const browser = await chromium.launch({ channel: 'msedge' })
const results = {
  scope: '真实浏览器+真实 HTTP/WebSocket；合成账号与隔离 MySQL/RabbitMQ',
  origin,
  backend,
  ticketId: isolatedTicket,
  stages: [],
}
const bell = (page) => page.getByRole('button', { name: /^通知(?:，.*条未读)?$/ })
const noticeDialog = (page) => page.getByRole('dialog', { name: '通知' })
const screenshot = (page, name) => page.screenshot({ path: resolve(evidence, name + '.png'), animations: 'disabled' })

async function login(role, id, route) {
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 940 } })
  const response = await ctx.request.post(origin + '/api/auth/login', {
    data: { employeeNo: '20269881' + id, password: secret },
  })
  if (!response.ok()) throw Error('隔离测试账号登录失败：' + role + ' 状态 ' + response.status())
  const data = (await response.json()).data
  assert(String(data.user.id) === id && data.user.roles.includes(role), '返回身份不匹配隔离合成账号')
  const token = data.token
  // 只把令牌放入被测浏览器的内存与存储，拒绝日志、轨迹和页面正文。
  await ctx.addInitScript((safeToken) => localStorage.setItem('bx_token', safeToken), token)
  const page = await ctx.newPage()
  const events = []
  page.on('websocket', (ws) => {
    if (new URL(ws.url()).pathname !== '/ws') return
    ws.on('framereceived', ({ payload }) => {
      try {
        const data = JSON.parse(String(payload))
        if (data.type === 'auth.ok' || data.type === 'notification.changed') {
          events.push({ type: data.type, revision: data.revision })
        }
      } catch {
        // 无效帧不纳入验收证据。
      }
    })
  })
  await page.goto(origin + route)
  await expect(bell(page)).toBeVisible()
  return { page, events, ctx, token }
}

async function feed(account) {
  const r = await account.ctx.request.get(origin + '/api/notifications/feed', {
    headers: { Authorization: 'Bearer ' + account.token },
  })
  if (!r.ok()) throw Error('隔离通知 feed 请求失败，状态 ' + r.status())
  return (await r.json()).data
}

try {
  const [admin, worker, reporter, outsider] = await Promise.all([
    login('ADMIN', '81014', '/admin/dispatch?ticket=' + isolatedTicket),
    login('WORKER', '81012', '/worker/tasks'),
    login('REPORTER', '81011', '/user/orders/' + isolatedTicket),
    login('WORKER', '81013', '/worker/tasks'),
  ])
  const initial = new Map()
  for (const account of [admin, worker, reporter, outsider]) {
    await expect.poll(() => account.events.some((frame) => frame.type === 'auth.ok'), { timeout: 15000 }).toBe(true)
    const before = await feed(account)
    assert(
      before.items.every((row) => row.ticketId !== isolatedTicket),
      '隔离工单已被消费或重复运行',
    )
    initial.set(account, before.unread)
  }
  results.stages.push({ step: '四个合成会话真实鉴权', pass: true })
  const workerRadio = admin.page.locator('input[name="dispatch-worker"][value="81012"]')
  await expect(workerRadio).toBeAttached({ timeout: 15000 })
  await workerRadio.check()
  const assign = admin.page.getByRole('button', { name: /^派给/ })
  await expect(assign).toBeEnabled()
  await assign.click()
  await expect
    .poll(() => worker.events.some((frame) => frame.type === 'notification.changed'), { timeout: 20000 })
    .toBe(true)
  await expect(bell(worker.page)).toHaveAccessibleName('通知，' + (initial.get(worker) + 1) + ' 条未读', {
    timeout: 20000,
  })
  await bell(worker.page).click()
  const workerRow = (await feed(worker)).items.find(
    (row) => row.type === 'DISPATCH_ASSIGNED' && row.ticketId === isolatedTicket,
  )
  assert(workerRow && workerRow.readAt === null, '真实派单通知本人未读')
  const dispatched = noticeDialog(worker.page)
    .locator('[data-notice-id="' + workerRow.id + '"]')
    .filter({ hasText: '新任务' })
  await expect(dispatched).toHaveCount(1)
  await screenshot(worker.page, '维修工收到新任务')
  assert(
    (await feed(outsider)).items.every((row) => row.ticketId !== isolatedTicket),
    '无关维修工未收到该事件',
  )
  assert(
    outsider.events.every((event) => event.type !== 'notification.changed'),
    '隔离无关连接没有新通知提示',
  )
  await dispatched.getByRole('link', { name: '查看任务' }).click()
  await expect(worker.page).toHaveURL(origin + '/worker/tasks?ticket=' + isolatedTicket)
  await expect(worker.page.locator('#notification-selected-task')).toBeVisible()
  assert((await feed(worker)).items.find((row) => row.id === workerRow.id)?.readAt === null, '跳转不能替用户标读')
  results.stages.push({
    step: '管理员实际派单，维修工实时提醒、准确任务，其他账号隔离',
    pass: true,
    noticeId: workerRow.id,
  })
  await worker.page.getByRole('button', { name: '完成维修', exact: true }).click()
  await worker.page.getByRole('dialog', { name: '完成维修' }).getByRole('button', { name: '确认完成' }).click()
  await expect
    .poll(() => reporter.events.some((frame) => frame.type === 'notification.changed'), { timeout: 20000 })
    .toBe(true)
  await expect(bell(reporter.page)).toHaveAccessibleName('通知，' + (initial.get(reporter) + 1) + ' 条未读', {
    timeout: 20000,
  })
  await bell(reporter.page).click()
  const reporterRow = (await feed(reporter)).items.find(
    (row) => row.type === 'REPAIR_COMPLETED' && row.ticketId === isolatedTicket,
  )
  assert(reporterRow && reporterRow.readAt === null, '真实完成通知本人未读')
  const completed = noticeDialog(reporter.page)
    .locator('[data-notice-id="' + reporterRow.id + '"]')
    .filter({ hasText: '维修完成，待确认' })
  await expect(completed).toHaveCount(1)
  await screenshot(reporter.page, '报修人收到待确认通知')
  await completed.getByRole('button', { name: '标记已读' }).click()
  await expect(completed.getByText('已读', { exact: true })).toBeVisible()
  await expect(bell(reporter.page)).toHaveAccessibleName(
    initial.get(reporter) ? '通知，' + initial.get(reporter) + ' 条未读' : '通知',
  )
  assert(
    (await feed(reporter)).items.find((row) => row.id === reporterRow.id)?.readAt,
    '只读取当前本人真实持久化已读状态',
  )
  await completed.getByRole('link', { name: '查看工单' }).click()
  await expect(reporter.page).toHaveURL(origin + '/user/orders/' + isolatedTicket)
  await expect(reporter.page.getByRole('button', { name: '确认完成', exact: true })).toBeVisible()
  await screenshot(reporter.page, '报修人从通知准确进入工单')
  results.stages.push({
    step: '维修实际完成、报修人实时提醒、单条持久标读不执行验收，精确工单',
    pass: true,
    noticeId: reporterRow.id,
  })
  results.passed = true
  console.log('PASS: isolated real browser, dispatch -> worker WS -> completion -> reporter WS and own read state')
} catch (error) {
  results.passed = false
  // 不保存服务器响应、认证帧、页面存储或令牌。
  results.failure = String(error.message).slice(0, 900)
  console.error(results.failure)
  process.exitCode = 1
} finally {
  await browser.close()
  await writeFile(resolve(evidence, '真实链路证据.json'), JSON.stringify(results, null, 2) + '\n', 'utf8')
}

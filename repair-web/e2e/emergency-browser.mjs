import { chromium } from 'playwright'
import { createServer } from 'vite'
import { mkdir } from 'node:fs/promises'
import assert from 'node:assert/strict'
import { resolve } from 'node:path'

const target = 'http://127.0.0.1:18763'
const dir = resolve('../.BearWhite/sdlc-workflow/build/dispatch/证据/视觉截图')
const pass = process.env.EMERGENCY_BROWSER_PASSWORD
assert(pass)
const vite = await createServer({
  mode: 'emergency-simulation',
  server: { host: '127.0.0.1', port: 18764, strictPort: true, proxy: { '/api': { target, changeOrigin: true } } },
})
await vite.listen()
const base = 'http://127.0.0.1:18764'
const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || undefined })
const errors = []
let focus
async function open(id, path) {
  const p = await browser.newPage({ viewport: { width: 1440, height: 940 }, locale: 'zh-CN' })
  focus = p
  p.setDefaultTimeout(8000)
  p.on('pageerror', (e) => errors.push(e.message))
  await p.route('**/*', (route) =>
    route
      .request()
      .url()
      .startsWith(base + '/')
      ? route.continue()
      : route.abort(),
  )
  const result = await p.request.post(base + '/api/auth/login', {
    data: { employeeNo: '2026000000' + id, password: pass },
  })
  assert.equal(result.status(), 200)
  await p.addInitScript((t) => localStorage.setItem('bx_token', t), (await result.json()).data.token)
  await p.goto(base + path)
  return p
}
const click = (p, name) => p.getByRole('button', { name, exact: true }).first().click()
const visible = (p, text) => p.getByText(text, { exact: false }).filter({ visible: true }).first().waitFor()
async function capture(p, name, width = 1440) {
  focus = p
  await p.setViewportSize({ width, height: width === 390 ? 844 : 940 })
  await p.waitForTimeout(400)
  assert(await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), name + ' overflow')
  await p.screenshot({
    path: resolve(dir, 'emergency-' + name + '-' + width + '.png'),
    animations: 'disabled',
    fullPage: true,
  })
}
async function form(p, category, urgent = true) {
  focus = p
  await p.goto(base + '/user/report')
  await p.getByLabel('故障描述', { exact: true }).fill('开关旁有焦味，灯光闪烁。已离开现场。')
  await p.locator('.el-select').first().click()
  await p.getByRole('option', { name: category }).click()
  await p.locator('.el-select').nth(1).click()
  await p.getByRole('option', { name: /图书馆/ }).click()
  await p.getByPlaceholder(/301 室/).fill('201')
  if (urgent) await p.getByText('紧急', { exact: true }).first().click()
}
async function submit(p, expected = 202) {
  const r = p.waitForResponse((r) => r.url().endsWith('/api/emergencies') && r.request().method() === 'POST', {
    timeout: 12000,
  })
  await click(p, '提交紧急报修')
  await click(p, '确认登记')
  const res = await r
  const body = await res.json()
  assert.equal(res.status(), expected, body.message)
  return body.data
}
async function decide(p, button) {
  focus = p
  await click(p, button)
  await p.getByLabel('处理依据').fill('已复核现场与报修描述')
  await click(p, '确认提交')
  await p.getByRole('dialog').waitFor({ state: 'hidden' })
}
try {
  await mkdir(dir, { recursive: true })
  const reporter = await open(100, '/user/report')
  await form(reporter, '照明故障')
  for (const width of [1440, 768, 390]) await capture(reporter, 'report', width)
  const first = await submit(reporter)
  console.log('review registration', first)
  await visible(reporter, '紧急情况已登记')
  await reporter.getByRole('link', { name: '查看工单' }).click()
  await reporter.getByRole('button', { name: /^(报告紧急情况|补充现场情况)$/ }).click()
  await reporter.getByLabel('现场描述').fill('现场已经断电，等待核实。')
  for (const width of [1440, 768, 390]) await capture(reporter, 'supplement', width)
  await click(reporter, '提交现场情况')
  await visible(reporter, '已登记或合并')
  const admin = await open(303, '/admin/emergencies?event=' + first.id)
  await visible(admin, '现场已经断电')
  await visible(admin, '审核冻结')
  for (const width of [1440, 768, 390]) await capture(admin, 'review', width)
  const duty = await open(301, '/duty/emergencies?event=' + first.id)
  await visible(duty, '接管事件')
  await click(duty, '模拟收件箱')
  await visible(duty, '接收人 301')
  await duty.keyboard.press('Escape')
  await duty.getByRole('dialog').waitFor({ state: 'hidden' })
  await visible(duty, '主岗待接管')
  for (const width of [1440, 768, 390]) await capture(duty, 'duty', width)
  await click(duty, '接管事件')
  await visible(duty, '确认非险情')
  await decide(duty, '确认非险情')
  await visible(duty, '已恢复普通排队')
  console.log('duty cleared')
  await form(reporter, '电路故障')
  const second = await submit(reporter)
  console.log('alert registration', second)
  await admin.goto(base + '/admin/emergencies?event=' + second.id)
  await visible(admin, '优先排队')
  await capture(admin, 'alert', 768)
  await click(admin, '推进 90 秒')
  await visible(admin, '备岗待接管')
  await click(admin, '纠正误判')
  await admin.getByLabel('处理依据').fill('核实后需要复审')
  const backup = await open(302, '/duty/emergencies?event=' + second.id)
  await click(backup, '接管事件')
  await visible(backup, '备岗已接管')
  await capture(backup, 'backup', 768)
  await click(admin, '确认提交')
  await visible(admin, '草稿已保留')
  await visible(admin, '备岗已接管')
  await click(admin, '纠正误判')
  assert.equal(await admin.getByLabel('处理依据').inputValue(), '核实后需要复审')
  await capture(admin, 'correct', 390)
  await click(admin, '确认提交')
  await visible(admin, '审核冻结')
  await click(admin, '接管事件')
  await decide(admin, '核实为险情')
  await visible(admin, '优先排队')
  await click(admin, '模拟释放容量')
  await visible(admin, '已派单')
  console.log('escalation correction and assignment passed')
  await admin.setViewportSize({ width: 1440, height: 940 })
  await click(admin, '接管事件')
  await decide(admin, '处理完毕，结案')
  await visible(admin, '已结案')
  await form(reporter, '管道漏水')
  const third = await submit(reporter)
  await admin.goto(base + '/admin/emergencies?event=' + third.id)
  await visible(admin, '无法判断，待核查')
  await capture(admin, 'unknown', 1440)
  await admin.goto(base + '/admin/emergencies')
  await visible(admin, '在办事件')
  await capture(admin, 'queue', 390)
  await admin.locator('button[aria-pressed]').first().click()
  await visible(admin, '返回事件队列')
  await form(reporter, '门窗损坏')
  await submit(reporter)
  await form(reporter, '电路故障')
  await submit(reporter, 429)
  await visible(reporter, 'TEST-555-0100')
  await capture(reporter, 'limit', 390)
  await form(reporter, '照明故障', false)
  await click(reporter, '提交报修')
  await visible(reporter, '报修已提交')
  await reporter.goto(base + '/duty/emergencies')
  await reporter.waitForURL('**/user/home**')
  assert.deepEqual(errors, [])
  console.log('fallback, quota, ordinary submission and access guard passed')
} catch (e) {
  console.log('browser errors', errors)
  if (focus) console.log((await focus.locator('body').innerText()).slice(0, 550))
  throw e
} finally {
  await browser.close()
  await vite.close()
}

import assert from 'node:assert/strict'
import { mkdir, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'
import { chromium, expect } from '@playwright/test'

// 只借已运行的 Vite 提供静态代码。所有业务 HTTP/WS 均拦截，绝不提交到正式服务。
const base = process.env.PROFILE_BASE_URL || 'http://127.0.0.1:12636'
const evidence = process.env.PROFILE_SHOTS
const screenshot = async (page, key) => {
  assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), key + ': 横向溢出')
  if (evidence) await page.screenshot({ path: resolve(evidence, key + '.png'), animations: 'disabled' })
}
const png = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAONp2XQAAAAASUVORK5CYII=',
  'base64',
)
const roles = { user: 'REPORTER', worker: 'WORKER', admin: 'ADMIN' }
const results = []
if (evidence) await mkdir(evidence, { recursive: true })
const browser = await chromium.launch({ channel: 'msedge', headless: true })
const labels = { user: '验收同学', worker: '验收师傅', admin: '验收管理员' }
async function contextFor(workspace, width, duty = true) {
  const role = roles[workspace]
  const ctx = await browser.newContext({
    viewport: { width, height: width > 768 ? 920 : 850 },
    serviceWorkers: 'block',
  })
  const name = labels[workspace]
  const account = {
    id: 75,
    username: 'local-test',
    displayName: name,
    roles: [role],
    permissions: [],
    mustChangePassword: false,
    profileEnabled: true,
  }
  const data = {
    displayName: name,
    employeeNo: '20300000456',
    roles: [role],
    personType: workspace === 'user' ? 'STUDENT' : 'STAFF',
    department: '界面验收组',
    phone: null,
    email: 'initial@example.invalid',
    hasAvatar: false,
  }
  const calls = []
  const unexpected = []
  const password = 'OldSynthetic-01'
  const newPassword = 'NewSynthetic-02'
  const token = 'only-for-browser-fixture'
  const replacement = 'only-for-browser-fixture-2'
  await ctx.addInitScript((token) => {
    if (!sessionStorage.getItem('fixtureBootstrapped')) {
      sessionStorage.setItem('fixtureBootstrapped', '1')
      localStorage.setItem('bx_token', token)
    }
  }, token)
  const entries = ['PENDING_CONFIRM', 'COMPLETED', 'CANCELLED', 'REJECTED', 'PROCESSING'].map((status, i) => ({
    id: String(i + 18),
    status,
    title: ['待确认样例', '完成历史样例', '取消历史样例', '驳回历史样例', '处理中样例'][i],
    categoryId: '1',
    categoryName: '照明',
    priority: 'NORMAL',
    building: '教学楼',
    room: '102',
    ticketNo: 'RP-TEST-' + i,
    description: '界面验收故障说明',
    createdAt: '2026-12-12T02:00:00Z',
    assigneeName: '验收师傅',
    reporterName: '验收同学',
    photographs: [],
    version: 1,
  }))
  await ctx.routeWebSocket('**/*', (ws) => ws.close())
  await ctx.route('**/*', async (route) => {
    const req = route.request(),
      u = new URL(req.url()),
      p = u.pathname,
      m = req.method()
    if (u.origin !== base) return route.abort()
    if (!p.startsWith('/api/')) return m === 'GET' || m === 'HEAD' ? route.continue() : route.abort()
    calls.push({ p, m, q: Object.fromEntries(u.searchParams) })
    const ok = (data) => route.fulfill({ json: { code: 0, message: 'ok', data } })
    const fail = (status, reason) =>
      route.fulfill({ status, json: { code: status * 100 + 1, message: reason + ': 测试拒绝' } })
    if (p === '/api/auth/me') return ok(account)
    if (p === '/api/auth/change-password' && m === 'POST') {
      const b = req.postDataJSON()
      return b.oldPassword === password && b.newPassword === newPassword
        ? ok({ token: replacement, user: account })
        : fail(401, 'BAD_CREDENTIALS')
    }
    if (p === '/api/profile/me' && m === 'GET') return ok(data)
    if (p === '/api/profile/me' && m === 'PUT') {
      Object.assign(data, req.postDataJSON())
      return ok(data)
    }
    if (p === '/api/profile/me/avatar' && m === 'PUT') {
      assert(req.headers()['content-type'].startsWith('multipart/form-data;'))
      data.hasAvatar = true
      return ok(data)
    }
    if (p === '/api/profile/me/avatar' && m === 'GET')
      return data.hasAvatar
        ? route.fulfill({ contentType: 'image/png', body: png })
        : fail(404, 'PROFILE_AVATAR_MISSING')
    if (p === '/api/emergencies/capability')
      return ok({
        available: true,
        mode: 'PRODUCTION',
        canManage: role === 'ADMIN',
        canDuty: role === 'WORKER' && duty,
        canReport: true,
      })
    if (p === '/api/notifications/feed')
      return ok({
        items: [],
        cursor: '0',
        snapshotToken: 'placeholder',
        nextPageToken: null,
        chatEnabled: true,
        unread: 0,
      })
    if (p === '/api/notifications/changes')
      return ok({ items: [], nextCursor: '0', unread: 0, hasMore: false, resetRequired: false })
    if (p === '/api/notifications/ws-ticket') return fail(404, 'WEBSOCKET_TEST_DISABLED')
    if (p === '/api/worker/me/duty') return ok({ onDuty: true, configured: true, version: 1, maxLoad: 5 })
    if (p === '/api/tickets' || p === '/api/worker/tasks') {
      const q = u.searchParams
      const size = +(q.get('size') || 10),
        page = +(q.get('page') || 1),
        bucket = q.get('bucket')
      const rows = entries.filter(
        (x) => !bucket || ['COMPLETED', 'REJECTED', 'CANCELLED'].includes(x.status) === (bucket === 'history'),
      )
      return ok({
        result: { items: rows.slice((page - 1) * size, page * size), total: rows.length, size, page },
        categories: [],
      })
    }
    const match = p.match(/^\/api\/(?:tickets|worker\/tasks)\/(\d+)(\/timeline)?$/)
    if (match) {
      const x = entries.find((e) => e.id === match[1])
      return x ? ok(match[2] ? [] : x) : fail(404, 'NOT_FOUND')
    }
    if (/chat.*unread/.test(p)) return ok({ items: [], unread: 0 })
    unexpected.push(p + ' ' + m)
    return fail(404, 'UNMOCKED_REQUEST')
  })
  const page = await ctx.newPage()
  page.setDefaultTimeout(5000)
  return { page, ctx, calls, unexpected, data, password, newPassword, token, replacement }
}
const paths = {
  user: {
    profile: '/user/me/profile',
    security: '/user/me/security',
    history: '/user/me/history',
    landing: '/user/me',
    active: '/user/orders',
  },
  worker: {
    profile: '/worker/me/profile',
    security: '/worker/me/security',
    history: '/worker/me/history',
    landing: '/worker/me',
    active: '/worker/tasks',
  },
  admin: { profile: '/admin/me/profile', security: '/admin/me/security' },
}
async function run(key, scenario) {
  const only = process.env.PROFILE_CASE
  if (only === 'matrix-active' ? !/^matrix-(user|worker)-active-/.test(key) : only && !key.includes(only)) return
  try {
    await scenario()
    results.push({ key, passed: true })
    console.log(key, 'PASS')
  } catch (e) {
    results.push({ key, passed: false, error: String(e.message || e).slice(0, 1450) })
    console.error(key, 'FAIL', String(e.message || e).slice(0, 420))
  }
}
try {
  // 门禁所需三档截图；独立结果与默认交互验收分开保存。仅显式选择 matrix 时采集。
  if (['matrix', 'matrix-active'].includes(process.env.PROFILE_CASE)) {
    for (const [workspace, sections] of [
      ['user', ['profile', 'security', 'history', 'landing', 'active']],
      ['worker', ['profile', 'security', 'history', 'landing', 'active']],
      ['admin', ['profile', 'security']],
    ]) {
      for (const width of [1440, 768, 390]) {
        const { page, ctx, data } = await contextFor(workspace, width)
        try {
          for (const section of sections)
            await run('matrix-' + workspace + '-' + section + '-' + width, async () => {
              await page.goto(base + paths[workspace][section])
              if (section === 'profile')
                await expect(
                  page
                    .getByRole('button', { name: /保存修改/ })
                    .filter({ visible: true })
                    .first(),
                ).toBeVisible()
              else if (section === 'security') await expect(page.locator('input[type=password]:visible')).toHaveCount(3)
              else if (section === 'history')
                await expect(
                  page.getByText('完成历史样例', { exact: true }).filter({ visible: true }).first(),
                ).toBeVisible()
              else if (section === 'active') {
                await expect(page.getByText('待确认样例').filter({ visible: true }).first())
                  .toBeVisible({ timeout: 15000 })
                  .catch(async (error) => {
                    throw new Error(error.message + '\n' + (await page.locator('body').innerText()).slice(0, 600))
                  })
                await expect(page.getByText('完成历史样例', { exact: true })).toHaveCount(0)
              } else
                await expect(
                  page.getByText(new RegExp(data.employeeNo)).filter({ visible: true }).first(),
                ).toBeVisible()
              await page.evaluate(async () => {
                await document.fonts.ready
                await new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r)))
              })
              await screenshot(page, workspace + '-' + (section === 'landing' ? 'me' : section) + '-' + width)
            })
        } finally {
          await ctx.close()
        }
      }
    }
  }

  for (const ws of ['user', 'worker', 'admin'])
    await run('desktop-' + ws, async () => {
      const { page, ctx, data, calls, unexpected, password, newPassword, token, replacement } = await contextFor(
        ws,
        1440,
      )
      try {
        await page.goto(base + paths[ws].profile)
        await expect(page.getByText(data.employeeNo, { exact: true }).first()).toBeVisible()
        await expect(page.getByRole('button', { name: /保存/ }).first()).toBeVisible()
        await expect(page.getByText('历史工单', { exact: true }).first())[
          ws === 'admin' ? 'toBeHidden' : 'toBeVisible'
        ]()
        await screenshot(page, '桌面-' + ws + '-资料')
        if (ws === 'user') {
          await page.goto(base + paths[ws].profile)
          const emailField = page.locator('input[autocomplete=email]')
          await expect(emailField).toHaveValue('initial@example.invalid')
          await emailField.fill('saved@example.invalid')
          await page.getByRole('button', { name: /保存/ }).first().click()
          await expect.poll(() => data.email).toBe('saved@example.invalid')
          await page
            .locator('input[type=file]')
            .setInputFiles({ name: 'avatar.png', mimeType: 'image/png', buffer: png })
          await expect.poll(() => data.hasAvatar).toBe(true)
          await expect(page.locator('img[src^="blob:"]').first()).toBeVisible()
          await page.goto(base + paths[ws].security)
          const fields = page.locator('input[type=password]')
          await expect(fields).toHaveCount(3)
          await fields.nth(0).fill('IncorrectSynthetic-01')
          await fields.nth(1).fill(newPassword)
          await fields.nth(2).fill(newPassword)
          let submit = page.getByRole('button', { name: /保存|确认修改|修改密码|更新密码/ }).last()
          await submit.click()
          await expect.poll(() => calls.filter((c) => c.p === '/api/auth/change-password').length).toBe(1)
          assert.equal(new URL(page.url()).pathname, paths[ws].security)
          assert.equal(await page.evaluate(() => localStorage.getItem('bx_token')), token)
          await fields.nth(0).fill(password)
          await submit.click()
          await expect.poll(() => page.evaluate(() => localStorage.getItem('bx_token'))).toBe(replacement)
        }
        if (ws !== 'admin') {
          await page.goto(base + paths[ws].history)
          await expect(page.getByText('完成历史样例', { exact: true }).first()).toBeVisible()
          await expect(page.getByText('待确认样例', { exact: true })).toHaveCount(0)
          await expect(page.getByText('驳回历史样例', { exact: true }).first()).toBeVisible()
          const historyCalls = calls.filter((x) => x.q.bucket === 'history')
          assert(historyCalls.length > 0)
          if (ws === 'user') assert(historyCalls.every((x) => x.q.scope === 'mine'))
          await screenshot(page, '桌面-' + ws + '-历史')
        }
        assert.equal(unexpected.filter((p) => / (PUT|POST|DELETE|PATCH)$/.test(p)).length, 0)
      } finally {
        await ctx.close()
      }
    })
  for (const [ws, width, duty] of [
    ['user', 390, false],
    ['user', 320, false],
    ['worker', 390, true],
    ['worker', 320, false],
  ])
    await run('mobile-' + ws + '-' + width, async () => {
      const { page, ctx, data } = await contextFor(ws, width, duty)
      try {
        await page.goto(base + paths[ws].landing)
        await expect(page.getByText(data.employeeNo, { exact: false }).first()).toBeVisible()
        await expect(page.getByRole('heading', { name: '我', exact: true })).toHaveCount(0)
        for (const t of ws === 'user' ? ['首页', '报修', '工单', 'AI助手', '我'] : ['我的任务', '我'])
          await expect(
            page.getByRole('link', { name: t === 'AI助手' ? /^AI\s*助手$/ : t, exact: true }).last(),
          ).toBeVisible()
        if (ws === 'worker')
          await expect(page.getByRole('link', { name: '险情值班', exact: true }).last())[
            duty ? 'toBeVisible' : 'toBeHidden'
          ]()
        await expect(
          page
            .getByRole('link', { name: /联系方式/ })
            .filter({ visible: true })
            .last(),
        ).toBeVisible()
        await screenshot(page, '移动-' + ws + '-' + width)
        await page.emulateMedia({ colorScheme: 'dark' })
        await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
        await screenshot(page, '移动-' + ws + '-' + width + '-暗色')
      } finally {
        await ctx.close()
      }
    })
  await run('desktop-avatar-entry', async () => {
    const { page, ctx, data } = await contextFor('user', 1440)
    try {
      await page.goto(base + '/user/orders')
      const menu = page.getByRole('button', { name: '账号菜单' })
      await menu.click()
      await expect(page.getByRole('menuitem', { name: '退出登录' })).toBeVisible()
      await page.getByRole('menuitem', { name: '个人中心' }).click()
      await expect(page).toHaveURL(/\/user\/me(?:\/profile)?$/)
      await expect(page.getByText(data.employeeNo, { exact: true }).filter({ visible: true }).first()).toBeVisible()
    } finally {
      await ctx.close()
    }
  })

  async function exploreDeepLink(workspace) {
    const { page, ctx, calls } = await contextFor(workspace, 390)
    try {
      const reporter = workspace === 'user'
      await page.goto(base + (reporter ? '/user/orders/19' : '/worker/tasks?ticket=19'))
      await expect(page).toHaveURL(reporter ? /\/user\/me\/history\/19(?:\?|$)/ : /\/worker\/me\/history\?.*ticket=19/)
      await expect(page.getByText('完成历史样例', { exact: true }).filter({ visible: true }).first()).toBeVisible()
      assert(calls.some((c) => c.q.bucket === 'history'))
      assert.equal(await page.getByRole('button', { name: /^完成维修$|^确认完成$|^维修未解决$/ }).count(), 0)
      await screenshot(page, '历史工单深链-' + workspace)
    } finally {
      await ctx.close()
    }
  }
  for (const ws of ['user', 'worker']) await run('deep-link-' + ws, () => exploreDeepLink(ws))
  for (const ws of ['user', 'worker'])
    await run('transient-profile-' + ws, async () => {
      const { page, ctx, calls } = await contextFor(ws, 1440)
      try {
        await ctx.route('**/api/profile/me', (route) =>
          route.fulfill({ status: 503, json: { code: 50301, message: 'PROFILE_UNAVAILABLE: 合成临时故障' } }),
        )
        await page.goto(base + paths[ws].active)
        await expect(page.getByText('待确认样例', { exact: true }).filter({ visible: true }).first()).toBeVisible()
        await expect(page.getByText('完成历史样例', { exact: true })).toHaveCount(0)
        assert(calls.some((c) => c.q.bucket === 'active'))
      } finally {
        await ctx.close()
      }
    })
} finally {
  await browser.close()
  if (evidence)
    await writeFile(
      resolve(evidence, '结果.json'),
      JSON.stringify(
        {
          suite: '个人中心三角色合成浏览器独立验收',
          runAt: new Date().toISOString(),
          scope: '本机运行的前端、全业务 HTTP 和 WS 拦截、不触及业务数据',
          results,
        },
        null,
        2,
      ),
    )
}
if (results.some((t) => !t.passed)) process.exitCode = 1

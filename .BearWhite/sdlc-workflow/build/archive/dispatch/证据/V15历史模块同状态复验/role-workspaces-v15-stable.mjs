import fs from 'node:fs'
import path from 'node:path'
import { createHash } from 'node:crypto'
import { createRequire } from 'node:module'

const require = createRequire(path.resolve('repair-web/package.json'))
const { chromium, expect } = require('@playwright/test')
const origin = process.env.UI_EVIDENCE_ORIGIN; if(origin!=='http://127.0.0.1:7983')throw Error('isolated test only')
const runName = process.env.UI_EVIDENCE_RUN || 'role-workspaces'
const reportName = process.env.UI_EVIDENCE_REPORT || 'browser-role-workspaces.json'
const folder = '.BearWhite/sdlc-workflow/build/archive/category/证据'
const subjects = [
  ['/worker/tasks', 'WORKER', '我的任务'],
  ['/user/home', 'REPORTER', /，示例账号$/],
  ['/access-denied', null, '暂无访问权限'],
]
const browser = await chromium.launch({ channel: 'msedge' })
const shots = []
const interactions = []
try {
  for (const [route, role, title] of subjects.filter(([path]) => !process.env.UI_EVIDENCE_ROUTE || process.env.UI_EVIDENCE_ROUTE === path)) {
    for (const width of [1440, 768, 390]) {
      for (const state of ['default', 'forbidden']) {
        const context = await browser.newContext({
          viewport: { width, height: width === 390 ? 844 : 950 },
          reducedMotion: 'reduce',
        })
        try {
          const page = await context.newPage()
          await context.route('**/*', request => new URL(request.request().url()).origin===origin?request.fallback():request.abort())
          await context.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-workspace-role'))
          await page.route(origin + '/api/**', request => {
            const api = new URL(request.request().url()).pathname
            if (api === '/api/auth/me') {
              return request.fulfill({ json: { code: 0, data: {
                id: 700, username: 'fixture', displayName: '示例账号', roles: role ? [role] : [],
                permissions: [], mustChangePassword: false,
              } } })
            }
            if (api === '/api/worker/me/duty') return request.fulfill({ json: { code: 0, data: { configured: false, onDuty: false, version: -1, maxLoad: 5 } } })
            if (api === '/api/worker/tasks') return request.fulfill({ json: { code: 0, data: { result: { items: [], total: 0, page: 1, size: 10 } } } })
            if (api === '/api/tickets') return request.fulfill({ json: { code: 0, data: { result: { items: [], total: 0, page: 1, size: 10 }, categories: [] } } })
            if (api === '/api/emergencies/capability') return request.fulfill({ json: { code: 0, data: {
              mode: 'PRODUCTION', available: false, canManage: false, canDuty: false, canReport: false, manualReview: false,
            } } })
            // 历史角色入口以 V10 合成 HTTP 合同复验；新 feed 暂不可用时应明确降级，不连接实际服务。
            if (api === '/api/notifications/feed') return request.fulfill({ status: 404, json: { code: 40401, data: null } })
            if (api === '/api/notifications') return request.fulfill({ json: { code: 0, data: { items: [], unread: 0 } } })
            if (api === '/api/auth/logout') return request.fulfill({ json: { code: 0, data: null } })
            throw Error('Unexpected real API path during role workspace evidence: ' + api)
          })
          await page.goto(origin + (state === 'default' ? '/' : '/admin/categories'))
          await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible({timeout:20000})
          const url = new URL(page.url())
          expect(url.pathname).toBe(route)
          expect(url.searchParams.get('denied')).toBe(state === 'forbidden' ? 'admin' : null)
          const alert = page.getByRole('alert')
          if (state === 'forbidden') await expect(alert).toContainText(
            role === 'REPORTER' ? '无权访问该工作区' : '无权访问管理后台',
          )
          else await expect(alert).toHaveCount(0)
          const content = page.getByRole('main')
          if (role === 'WORKER') {
            await expect(content.getByText('暂无分配给你的工单')).toBeVisible()
            await expect(content.getByRole('button', { name: '签到上岗' })).toBeDisabled()
          } else if (role === 'REPORTER') {
            await expect(content.getByRole('link', { name: '我要报修', exact: true })).toBeVisible()
            await expect(content.getByText('还没有报修记录', { exact: true })).toBeVisible()
          } else {
            await expect(content.locator('.el-empty')).toBeVisible()
            await expect(content.getByRole('button')).toHaveCount(0)
          }
          const geometry = await page.evaluate(() => ({
            width: innerWidth, doc: document.documentElement.scrollWidth,
            icons: document.querySelectorAll('svg.iconify').length,
          }))
          expect(geometry.doc).toBeLessThanOrEqual(geometry.width)
          expect(geometry.icons).toBeGreaterThan(0)
          const picture = folder + '/视觉截图/' + runName + '/' + route.slice(1).replaceAll('/', '-') + '-' + state + '-' + width + '.png'
          fs.mkdirSync(path.dirname(picture), { recursive: true })
          await page.screenshot({ path: picture, fullPage: true, animations: 'disabled' })
          shots.push({ route, state, width, path: picture, sha256: createHash('sha256').update(fs.readFileSync(picture)).digest('hex') })
          const focusByTab = async target => {
            for (let step = 0; step < 45 && !(await target.evaluate(el => document.activeElement === el)); step++) {
              await page.keyboard.press('Tab')
            }
            await expect(target).toBeFocused()
            await expect(target).toBeInViewport({ ratio: 1 })
          }
          const exitButton = page.getByRole('button', { name: '退出登录', exact: true })
          if (role === 'REPORTER') {
            const account = page.locator('button[aria-haspopup="menu"]').filter({ hasText: '示例账号' })
            if (await account.isVisible()) {
              await focusByTab(account)
              await page.keyboard.press('Enter')
              const exit = page.getByRole('menuitem', { name: '退出登录', exact: true })
              await expect(exit).toBeVisible()
              await page.keyboard.press('ArrowDown')
              await expect(exit).toBeFocused()
              await expect(exit).toBeInViewport({ ratio: 1 })
            } else {
              await focusByTab(page.getByRole('link', { name: '我的', exact: true }))
              await page.keyboard.press('Enter')
              await expect(page).toHaveURL(/\/user\/me$/)
              await focusByTab(exitButton)
              await exitButton.press('Enter')
              const confirmation = page.getByRole('dialog', { name: '退出登录' })
              await expect(confirmation).toBeVisible(); await confirmation.evaluate(el=>Promise.all(el.getAnimations({subtree:true}).map(a=>a.finished.catch(()=>{})))); await page.waitForTimeout(150)
              const confirm = confirmation.getByRole('button', { name: '确认退出' })
              await focusByTab(confirm); await page.waitForTimeout(100); if(!(await confirm.evaluate(el=>document.activeElement===el))) await focusByTab(confirm); await expect(confirm).toBeFocused()
            }
          } else if (role === 'WORKER') {
            const workerAccount = page.getByRole('button', { name: '维修工账号菜单', exact: true })
            if (await workerAccount.isVisible()) {
              await focusByTab(workerAccount)
              await page.keyboard.press('Enter')
              const exit = page.getByRole('menuitem', { name: '退出登录', exact: true })
              await expect(exit).toBeVisible()
              for (let step = 0; step < 4 && !(await exit.evaluate(el => document.activeElement === el)); step++) {
                await page.keyboard.press('ArrowDown')
              }
              await expect(exit).toBeFocused()
              await page.keyboard.press('Enter')
            } else {
              await focusByTab(exitButton)
              await exitButton.press('Space')
            }
            const confirmation = page.getByRole('dialog', { name: '退出登录' })
            await expect(confirmation).toBeVisible(); await confirmation.evaluate(el=>Promise.all(el.getAnimations({subtree:true}).map(a=>a.finished.catch(()=>{})))); await page.waitForTimeout(150)
            const confirm = confirmation.getByRole('button', { name: '确认退出' })
            await focusByTab(confirm); await page.waitForTimeout(100); if(!(await confirm.evaluate(el=>document.activeElement===el))) await focusByTab(confirm); await expect(confirm).toBeFocused()
          } else {
            await focusByTab(exitButton)
          }
          console.log('ACTUAL KEYBOARD EXIT',route,width,state,await page.evaluate(()=>document.activeElement?.textContent)); const call = page.waitForRequest(q => q.method() === 'POST' && q.url() === origin + '/api/auth/logout')
          await page.keyboard.press('Enter')
          await call
          await expect(page).toHaveURL(/\/login$/)
          expect(await page.evaluate(() => localStorage.getItem('bx_token'))).toBeNull()
          interactions.push({ route, role, state, width, reachedByKeyboard: true, logoutConfirmed: true, geometry })
        } finally {
          await context.close()
        }
      }
    }
  }
  fs.writeFileSync(path.join(folder, reportName), JSON.stringify({
    browser: browser.version(), mode: 'isolated Edge; synthetic role identity and mocked API',
    capturedAt: new Date().toISOString(), shots, interactions,
  }, null, 2) + '\n')
  console.log('Role workspace cases passed: ' + interactions.length)
} finally {
  await browser.close()
}

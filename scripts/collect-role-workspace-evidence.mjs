import fs from 'node:fs'
import path from 'node:path'
import { createHash } from 'node:crypto'
import { createRequire } from 'node:module'

const require = createRequire(path.resolve('repair-web/package.json'))
const { chromium, expect } = require('@playwright/test')
const origin = process.env.UI_EVIDENCE_ORIGIN || 'http://127.0.0.1:5187'
const runName = process.env.UI_EVIDENCE_RUN || 'role-workspaces'
const reportName = process.env.UI_EVIDENCE_REPORT || 'browser-role-workspaces.json'
const folder = '.BearWhite/sdlc-workflow/build/archive/category/证据'
const subjects = [
  ['/worker/tasks', 'WORKER', '我的任务'],
  ['/user/report', 'REPORTER', '提交报修'],
  ['/access-denied', null, '暂无访问权限'],
]
const browser = await chromium.launch({ channel: 'msedge' })
const shots = []
const interactions = []
try {
  for (const [route, role, title] of subjects) {
    for (const width of [1440, 768, 390]) {
      for (const state of ['default', 'forbidden']) {
        const context = await browser.newContext({
          viewport: { width, height: width === 390 ? 844 : 950 },
          reducedMotion: 'reduce',
        })
        try {
          const page = await context.newPage()
          await context.route('https://*.iconify.design/**', request => request.abort())
          await context.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-workspace-role'))
          await page.route(origin + '/api/**', request => {
            const api = new URL(request.request().url()).pathname
            if (api === '/api/auth/me') {
              return request.fulfill({ json: { code: 0, data: {
                id: 700, username: 'fixture', displayName: '示例账号', roles: role ? [role] : [],
                permissions: [], mustChangePassword: false,
              } } })
            }
            if (api === '/api/auth/logout') return request.fulfill({ json: { code: 0, data: null } })
            throw Error('Unexpected real API path during role workspace evidence: ' + api)
          })
          await page.goto(origin + (state === 'default' ? '/' : '/admin/categories'))
          await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible()
          const url = new URL(page.url())
          expect(url.pathname).toBe(route)
          expect(url.searchParams.get('denied')).toBe(state === 'forbidden' ? 'admin' : null)
          const alert = page.getByRole('alert')
          if (state === 'forbidden') await expect(alert).toContainText('无权访问管理后台')
          else await expect(alert).toHaveCount(0)
          const content = page.getByRole('main')
          await expect(content.locator('.el-empty')).toBeVisible()
          await expect(content.getByRole('button')).toHaveCount(0)
          const exit = page.getByRole('button', { name: '退出登录', exact: true })
          await page.keyboard.press('Tab')
          await expect(exit).toBeFocused()
          await expect(exit).toBeInViewport({ ratio: 1 })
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
          const call = page.waitForRequest(q => q.method() === 'POST' && q.url() === origin + '/api/auth/logout')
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

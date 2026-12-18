import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
const out = process.env.UI_LOG_DIR
if (out) fs.mkdirSync(out, { recursive: true })
const require = createRequire(path.resolve('repair-web/package.json'))
const { chromium, expect } = require('@playwright/test')
const browser = await chromium.launch({ channel: 'msedge' })
const rows = []
try {
  for (const route of ['/admin/users', '/admin/users/import', '/login']) {
    const context = await browser.newContext({ viewport: { width: 390, height: 844 } })
    const page = await context.newPage()
    const counts = { submit: 0 }
    const actor = { id: '900', username: 'E-2026-0317-00001', displayName: '陈明', roles: ['ADMIN'], permissions: [], mustChangePassword: false }
    const user = { id: '12', employeeNo: 'S-2026-0317-00001', username: 'linxia', displayName: '林夏', status: 'ACTIVE', role: 'REPORTER', version: 0 }
    if (route !== '/login') await context.addInitScript(() => localStorage.setItem('bx_token', 'synthetic-control-token'))
    let release
    const pending = new Promise(resolve => { release = resolve })
    await page.route('http://127.0.0.1:5187/api/**', async request => {
      const p = new URL(request.request().url()).pathname
      const ok = data => request.fulfill({ json: { code: 0, data } })
      if (p.endsWith('/auth/me')) return ok(actor)
      if (p.endsWith('/auth/login')) { counts.submit++; await pending; return request.fulfill({ status: 401, json: { code: 40101, message: '账号或密码不正确' } }) }
      if (p.endsWith('/numbering-options')) return ok([{ orgCode: '0317', collegeName: '信息学院', departmentName: '信息学院' }])
      return ok({ items: p.endsWith('/users') ? [user] : [], total: p.endsWith('/users') ? 1 : 0, page: 1, size: 20 })
    })
    await page.goto('http://127.0.0.1:5187' + route)
    await expect(page.locator('h1')).toBeVisible()
    let controls
    if (route === '/admin/users') {
      await page.getByRole('button', { name: '新建用户', exact: true }).click()
      await expect(page.getByLabel('用户名', { exact: true })).toBeVisible()
      controls = await page.locator('.user-fields input,.user-fields select,.user-footer button').evaluateAll(elements => elements.map(el => ({ label: el.closest('label')?.textContent.trim().slice(0,20) || el.textContent, height: el.getBoundingClientRect().height })))
      expect(controls.every(c => c.height >= 44), JSON.stringify(controls)).toBe(true)
      await page.getByRole('button', { name: '取消', exact: true }).click()
      await page.getByRole('button', { name: '更多操作' }).click()
      await page.getByRole('menuitem', { name: '重置密码' }).click()
      const cancel = page.getByRole('button', { name: '取消', exact: true })
      await expect(cancel).toBeFocused()
      const box = await cancel.boundingBox()
      expect(box.height).toBeGreaterThanOrEqual(44)
      controls.push({ label: '重置确认取消', height: box.height })
    } else if (route === '/admin/users/import') {
      controls = await page.getByRole('button').filter({ hasText: /开始导入|下载 CSV/ }).evaluateAll(elements => elements.map(el => ({ label: el.textContent.trim(), height: el.getBoundingClientRect().height })))
      expect(controls.length).toBe(2)
      expect(controls.every(c => c.height >= 44)).toBe(true)
    } else {
      await page.getByLabel('学号 / 工号').fill('E-2026-0317-00001')
      await page.getByLabel('密码', { exact: true }).fill('Synthetic1!')
      const submit = page.getByRole('button', { name: '登录', exact: true })
      await submit.click()
      await expect(submit).toHaveClass(/is-loading/)
      await submit.dispatchEvent('click')
      await submit.dispatchEvent('click')
      await page.waitForTimeout(200)
      expect(counts.submit).toBe(1)
      controls = [{ label: '强制重复触发 3 次，实际请求数', requests: counts.submit }]
    }
    const tokens = await page.evaluate(() => {
      const s = getComputedStyle(document.documentElement)
      return { border: s.getPropertyValue('--bx-border-default').trim(), surface: s.getPropertyValue('--bx-color-surface').trim(), input: s.getPropertyValue('--bx-color-input-bg').trim() }
    })
    rows.push({ route, width: 390, browser: browser.version(), controls, tokens, passed: true })
    release()
    await context.close()
  }
} finally {
  await browser.close()
  const result = JSON.stringify({ measuredAt: new Date().toISOString(), api: 'synthetic, isolated', results: rows }, null, 2)
  if (out) fs.writeFileSync(path.join(out, 'ui-control-measurements.json'), result + '\n')
  else console.log(result)
}

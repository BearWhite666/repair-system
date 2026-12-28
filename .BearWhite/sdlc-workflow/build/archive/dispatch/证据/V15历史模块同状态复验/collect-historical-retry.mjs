import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
import { createHash } from 'node:crypto'

const failedOnly = [["auth", "/change-password", 390, "pending"], ["category", "/admin/categories", 390, "empty"], ["users", "/admin/users/import", 1440, "dark"], ["users", "/admin/users", 768, "conflict"], ["users", "/admin/users/import", 768, "QUEUED"], ["users", "/admin/users", 390, "error"], ["users", "/admin/users", 390, "saving"], ["users", "/admin/users", 390, "form-error"]];
const root = process.cwd()
const require = createRequire(path.join(root, 'repair-web/package.json'))
const { chromium, expect } = require('@playwright/test')
const origin = process.env.UI_EVIDENCE_ORIGIN || 'http://127.0.0.1:5187'
const runName = process.env.UI_EVIDENCE_RUN || 'current-verification'
const reportName = process.env.UI_EVIDENCE_REPORT || '浏览器验证.json'
const selected = new Set((process.env.UI_FEATURES || 'auth,category,users').split(','))
const folders = {
  auth: '.BearWhite/sdlc-workflow/build/archive/auth/证据',
  category: '.BearWhite/sdlc-workflow/build/archive/category/证据',
  users: '.BearWhite/sdlc-workflow/build/archive/users/证据',
}
const actor = { id: '900', username: '2026031700001', displayName: '陈明', roles: ['ADMIN'], permissions: [], mustChangePassword: false }
const user = { id: '12', employeeNo: '2026031700001', username: 'linxia', displayName: '林夏', phone: null, department: '信息学院', building: '一号楼', personType: 'STUDENT', status: 'ACTIVE', role: 'REPORTER', version: 0, mustChangePassword: true }
const category = { id: '1', name: '照明', description: '教室与公共区域照明设施', sortOrder: 0, status: 'ENABLED', version: 0 }
const job = { id: '20261218-import-01', status: 'COMPLETE', total: 2, processed: 2, success: 1, failed: 1, unprocessed: 0, traceId: 'synthetic-evidence' }
const jobFor = status => ({ ...job, status, ...(status === 'QUEUED' ? { processed: 0, success: 0, failed: 0, unprocessed: 2 } : status === 'RUNNING' ? { processed: 1, success: 1, failed: 0, unprocessed: 1 } : status === 'INTERRUPTED' ? { total: 3, unprocessed: 1 } : {}) })
const envelope = data => ({ code: 0, message: 'ok', data, traceId: 'synthetic-evidence' })
const paged = items => ({ items, total: items.length, page: 1, size: 20 })
const results = Object.fromEntries(Object.keys(folders).map(f => [f, { feature: f, run: runName, startedAt: new Date().toISOString(), environment: { api: 'isolated deterministic synthetic responses, no real backend or user credentials', browser: 'Microsoft Edge', origin }, shots: [], interactions: [], failures: [] }]))
const save = () => { for (const [f, r] of Object.entries(results)) { if (!selected.has(f)) continue; fs.mkdirSync(folders[f], { recursive: true }); fs.writeFileSync(path.join(folders[f], reportName), JSON.stringify(r, null, 2) + '\n') } }
const hash = file => createHash('sha256').update(fs.readFileSync(file)).digest('hex')
let browser
try {
  browser = await chromium.launch({ channel: 'msedge', headless: true })
  Object.values(results).forEach(r => r.environment.version = browser.version())
  async function setup(route, width, mode = {}) {
    const context = await browser.newContext({ viewport: { width, height: width === 390 ? 844 : 960 }, reducedMotion: 'reduce', colorScheme: mode.dark ? 'dark' : 'light' })
    const page = await context.newPage()
    await context.route('https://*.iconify.design/**', request => request.abort())
    page.setDefaultTimeout(20000)
    const loggedIn = route !== '/login'
    await context.addInitScript(({ loggedIn }) => { if (loggedIn) localStorage.setItem('bx_token', 'synthetic-evidence-token') }, { loggedIn })
    let release
    const gate = new Promise(resolve => { release = resolve })
    await page.route(origin + '/api/**', async request => {
      const url = new URL(request.request().url())
      const p = url.pathname
      const method = request.request().method()
      const ok = data => request.fulfill({ json: envelope(data) })
      const error = (status, code, message) => request.fulfill({ status, json: { code, message, traceId: 'synthetic-evidence' } })
      if (p === '/api/auth/me') return ok({ ...actor, mustChangePassword: route === '/change-password' })
      if (p === '/api/auth/logout') return ok(null)
      if (p === '/api/auth/login' || p === '/api/auth/change-password') {
        mode.submitRequests = (mode.submitRequests || 0) + 1
      if (mode.loading) await gate
        return error(p.endsWith('login') ? 401 : 503, p.endsWith('login') ? 40101 : 50000, p.endsWith('login') ? '账号或密码不正确' : '暂时无法修改，请稍后重试')
      }
      if (p === '/api/admin/users/building-options') return ok([])
      if (p === '/api/admin/users/numbering-options') return ok([{ orgCode: '0317', collegeId: 'c1', collegeName: '信息学院', departmentName: '信息学院', personType: 'STUDENT' }])
      if (p === '/api/admin/categories' && method !== 'GET') {
        if (mode.saving) await gate
        if (mode.conflict) return error(409, 40901, '分类已更新，请重新加载')
        return error(400, 40001, 'CATEGORY_NAME_DUPLICATE: 分类名称已存在')
      }
      if (p === '/api/admin/categories/1' && method === 'DELETE') return error(400, 40001, 'CATEGORY_REFERENCED: 分类已被工单引用')
      if (p.startsWith('/api/admin/categories') && method !== 'GET') return error(409, 40901, '分类已更新，请重新加载')
      if (p === '/api/admin/categories') {
        if (mode.loading) await gate
        if (mode.forbidden) return error(403, 40301, '无权访问分类管理')
        if (mode.error) return error(503, 50000, '暂时无法加载分类，请稍后重试')
        return ok(paged(mode.empty ? [] : [category]))
      }
      if (p === '/api/admin/users' && method === 'POST') {
        if (mode.saving) await gate
        if (mode.formError) return error(400, 40001, '四位组织代码无效或未启用')
        return ok(user)
      }
      if (p === '/api/admin/users/12') {
        if (mode.conflict && method === 'PUT') return error(409, 40901, '资料已更新，请刷新后重试')
        return ok(user)
      }
      if (p === '/api/admin/users') {
        if (mode.loading) await gate
        if (mode.forbidden) return error(403, 40301, '没有权限查看用户列表')
        if (mode.error) return error(503, 50000, '暂时无法加载用户列表')
        return ok(paged(mode.empty ? [] : [user]))
      }
      if (p === '/api/admin/users/import') {
        if (mode.saving) await gate
        return request.fulfill({ status: 202, json: envelope(jobFor('QUEUED')) })
      }
      if (p === '/api/admin/users/imports') {
        if (mode.loading) await gate
        if (mode.forbidden) return error(403, 40301, '没有权限查看导入记录')
        if (mode.error) return error(503, 50000, '导入记录加载失败，请重试')
        if (mode.richHistory) return ok(paged([
          { ...job, id: 'a72b1f0c-01', total: 120, processed: 120, success: 120, failed: 0 },
          { ...job, id: 'b38d2a91-02', total: 80, processed: 80, success: 77, failed: 3 },
          { ...job, id: 'c61f42ae-03', status: 'RUNNING', total: 60, processed: 24, success: 24, failed: 0, unprocessed: 36 },
          { ...job, id: 'd00e7b52-04', status: 'INTERRUPTED', total: 100, processed: 36, success: 34, failed: 2, unprocessed: 64 },
        ]))
        return ok(paged(mode.empty ? [] : [jobFor(mode.jobStatus || 'COMPLETE')]))
      }
      if (p.endsWith('/rows') || p.endsWith('/errors')) return ok(paged(url.pathname.endsWith('/errors') ? [{ line: 3, status: 'FAILED', code: 'INVALID_ORG_CODE' }] : [{ line: 2, status: 'SUCCESS', employeeNo: user.employeeNo }, { line: 3, status: 'FAILED', code: 'INVALID_ORG_CODE' }]))
      if (p.startsWith('/api/admin/users/imports/')) {
        if (mode.progressError) return error(503, 50000, '暂时无法查询任务，请重试')
        return ok(jobFor(mode.jobStatus || 'COMPLETE'))
      }
      return error(404, 40401, '未配置的合成响应')
    })
    await page.goto(origin + route, { waitUntil: 'domcontentloaded' })
    await expect(page.locator('h1')).toBeVisible({ timeout: 20000 })
    return { page, context, release }
  }
  async function shot(feature, route, state, page) {
    await page.evaluate(() => document.fonts.ready)
    await page.waitForTimeout(160)
    const width = page.viewportSize().width
    const stem = route.split('/').filter(Boolean).join('-')
    const relative = `${folders[feature]}/视觉截图/${runName}/${stem}-${state}-${width}.png`
    fs.mkdirSync(path.dirname(relative), { recursive: true })
    const geometry = await page.evaluate(() => {
      const rgb = value => (value.match(/[\d.]+/g) || []).map(Number)
      const blend = (a, b) => a.slice(0, 3).map((v, i) => v * (a[3] ?? 1) + b[i] * (1 - (a[3] ?? 1)))
      const background = el => {
        if (!el) return [255, 255, 255]
        const c = rgb(getComputedStyle(el).backgroundColor)
        return (c[3] ?? 1) === 1 ? c.slice(0, 3) : blend(c, background(el.parentElement))
      }
      const luminance = color => color.map(x => x / 255).map(x => x <= .04045 ? x / 12.92 : ((x + .055) / 1.055) ** 2.4).reduce((s,x,i) => s + x * [.2126,.7152,.0722][i], 0)
      const samples = []
      const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT)
      let node
      while ((node = walker.nextNode())) {
        const el = node.parentElement, text = node.textContent.trim(), r = el.getBoundingClientRect(), s = getComputedStyle(el)
        if (!text || !r.width || !r.height || el.closest('script,style,[aria-hidden="true"],:disabled,.is-disabled,[aria-disabled="true"]') || s.visibility === 'hidden') continue
        const bg = background(el), fg = blend(rgb(s.color), bg), x = luminance(bg), y = luminance(fg)
        samples.push({ text: text.slice(0,80), color: s.color, background: bg, ratio: +((Math.max(x,y)+.05)/(Math.min(x,y)+.05)).toFixed(2), fontSize: s.fontSize, fontWeight: s.fontWeight })
      }
      const controls = [...document.querySelectorAll(
        '.el-input__wrapper, .el-textarea__inner, .el-select__wrapper, .user-fields input, .user-fields select, .user-filters input, .user-filters select, .csv-upload',
      )].filter(el => el.getClientRects().length && getComputedStyle(el).visibility === 'visible'
        && !el.closest('[aria-hidden="true"],.is-disabled,.is-invalid,.is-error,:disabled,[aria-disabled="true"]')
        && !el.querySelector(':disabled,[aria-disabled="true"]')).map(el => {
        const style = getComputedStyle(el)
        const usesShadow = el.matches('.el-input__wrapper,.el-textarea__inner,.el-select__wrapper')
        const color = usesShadow ? style.boxShadow.match(/rgba?\([^)]+\)/)?.[0] : style.borderTopColor
        const basis = [background(el), background(el.parentElement)]
        const fg = color ? rgb(color) : []
        const ratios = fg.length ? basis.map(bg => {
          const [a,b] = [luminance(blend(fg,bg)), luminance(bg)].sort((x,y) => y-x)
          return +((a+.05)/(b+.05)).toFixed(2)
        }) : []
        return { control: el.className, color: color || null, inner: basis[0], outer: basis[1], ratios }
      })
      return { controls, viewport: innerWidth, scrollWidth: document.documentElement.scrollWidth, height: innerHeight, icons: document.querySelectorAll('svg.iconify').length, contrast: samples, unresolvedDescriptions: [...document.querySelectorAll('[aria-describedby]')].filter(el => el.getBoundingClientRect().width > 0).flatMap(el => el.getAttribute('aria-describedby').split(/\s+/).filter(id => !document.getElementById(id)).map(id => ({ control: el.id || el.getAttribute('aria-label'), missing: id }))) }
    })
    await page.screenshot({ path: relative, fullPage: true, animations: 'disabled' })
    results[feature].shots.push({ route, state, width, path: relative, sha256: hash(relative), geometry })
    if (geometry.scrollWidth > geometry.viewport) throw Error('页面横向溢出 ' + JSON.stringify(geometry))
    if (!geometry.icons) throw Error('页面缺少已注册的 Iconify 图标')
    save()
  }
  async function keyboard(feature, route, page, target) {
    if (!(await target.evaluate(el => Boolean(el.closest('[role=dialog]'))))) {
      await page.locator('body').click({ position: { x: 1, y: 1 } })
    }
    let reached = false
    for (let n = 0; n < 45; n++) {
      await page.keyboard.press('Tab')
      if (await target.evaluate(el => el === document.activeElement)) { reached = true; break }
    }
    expect(reached, 'Tab can reach target').toBe(true)
    const focus = await target.evaluate(el => {
      const r = el.getBoundingClientRect(), s = getComputedStyle(el), parent = getComputedStyle(el.parentElement)
      return { text: el.getAttribute('aria-label') || el.textContent || el.getAttribute('placeholder'), width: r.width, height: r.height, outline: s.outline, boxShadow: s.boxShadow, parentOutline: parent.outline, parentShadow: parent.boxShadow, inViewport: r.bottom > 0 && r.top < innerHeight && r.left >= 0 && r.right <= innerWidth }
    })
    expect(focus.inViewport).toBe(true)
    results[feature].interactions.push({ route, width: page.viewportSize().width, type: 'Tab traversal', focus })
    await shot(feature, route, 'keyboard', page)
  }
  async function task(feature, route, width, name, mode, action) {
    if (!selected.has(feature) || (process.env.UI_TASK && process.env.UI_TASK !== name)) return
    if (!failedOnly.some(([f,r,w,n]) => f === feature && r === route && w === width && n === name)) return
    let session
    try {
      session = await setup(route, width, mode)
      await action(session.page)
      console.log('OK', feature, route, width, name)
    } catch (error) {
      const failure = { route, width, name, error: error.message }
      results[feature].failures.push(failure)
      console.error('FAIL', feature, route, width, name, error.message.split('\n')[0])
      if (session) await shot(feature, route, 'failed-' + name, session.page).catch(() => {})
    } finally {
      if (session) { session.release(); await session.context.close() }
      save()
    }
  }
  for (const width of (process.env.UI_WIDTHS || '1440,768,390').split(',').map(Number)) {
    for (const route of ['/login', '/change-password']) {
      await task('auth', route, width, 'form', {}, async page => {
        await shot('auth', route, 'default', page)
        const target = route === '/login' ? page.getByLabel('学号 / 工号') : page.getByLabel('当前密码')
        await keyboard('auth', route, page, target)
        await page.getByRole('button', { name: route === '/login' ? '登录' : '保存并进入', exact: true }).click()
        await expect(page.locator('.el-form-item__error').first()).toBeVisible()
        await shot('auth', route, 'validation', page)
        if (route === '/login') {
          await target.fill('2026031700001')
          await page.getByLabel('密码', { exact: true }).fill('Synthetic1!')
        } else {
          await target.fill('Synthetic1!')
          await page.getByLabel('新密码', { exact: true }).fill('Changed2!')
          await page.getByLabel('确认新密码').fill('Changed2!')
        }
        await page.getByRole('button', { name: route === '/login' ? '登录' : '保存并进入', exact: true }).click()
        await expect(page.getByRole('alert').first()).toBeVisible()
        await shot('auth', route, 'error', page)
      })
      await task('auth', route, width, 'pending', { loading: true }, async page => {
        if (route === '/login') { await page.getByLabel('学号 / 工号').fill('2026031700001'); await page.getByLabel('密码', { exact: true }).fill('Synthetic1!') }
        else { await page.getByLabel('当前密码').fill('Synthetic1!'); await page.getByLabel('新密码', { exact: true }).fill('Changed2!'); await page.getByLabel('确认新密码').fill('Changed2!') }
        const button = page.getByRole('button', { name: route === '/login' ? '登录' : '保存并进入', exact: true })
        await button.click()
        await expect(button).toHaveClass(/is-loading/)
        await shot('auth', route, 'loading', page)
        await shot('auth', route, 'disabled', page)
        results.auth.interactions.push({ route, width, type: 'pending submit guard', loadingClass: true, note: 'Element Plus loading state prevents repeated clicks; loading and disabled describe the same pending UI' })
      })
    }
    for (const [feature, route] of [['category', '/admin/categories'], ['users', '/admin/users'], ['users', '/admin/users/import']]) {
      for (const state of ['loading', 'empty', 'error', 'forbidden']) {
        await task(feature, route, width, state, { [state]: true }, async page => {
          if (state === 'loading') {
            await expect(page.locator(route.endsWith('categories') ? '.el-skeleton' : '[role="status"]').first()).toBeVisible()
          } else if (state === 'empty') {
            if (route === '/admin/users') {
              await expect(page.locator('.user-table-card .empty')).toContainText('没有符合条件的用户')
              await expect(page.getByRole('button', { name: '清空筛选', exact: true })).toBeVisible()
            } else {
              await expect(page.getByText(route.endsWith('categories') ? '暂无分类' : '暂无导入记录', { exact: true }).filter({ visible: true }).first()).toBeVisible()
            }
          }
          else await expect(page.getByRole('alert').first()).toBeVisible()
          await shot(feature, route, state, page)
        })
      }
    }
    await task('category', '/admin/categories', width, 'dialogs', {}, async page => {
      await expect(page.locator('tbody td').getByText(category.name, { exact: true })).toBeVisible()
      await shot('category', '/admin/categories', 'default', page)
      if (width === 390) {
        const list = page.getByRole('region', { name: '分类列表' })
        await list.focus()
        const noOverflow = await list.evaluate(el => el.scrollWidth <= el.clientWidth)
        expect(noOverflow).toBe(true)
        const actions = []
        for (const name of ['编辑照明', '停用照明', '删除照明']) {
          const action = list.getByRole('button', { name, exact: true })
          await page.keyboard.press('Tab')
          await expect(action).toBeFocused()
          await expect(action).toBeInViewport({ ratio: 1 })
          actions.push({ name, bounds: await action.boundingBox() })
        }
        await shot('category', '/admin/categories', 'table-actions', page)
        results.category.interactions.push({ route: '/admin/categories', width, type: 'mobile row action wrapping and keyboard access', noOverflow, actions })
      }
      const create = page.getByRole('button', { name: '新增分类', exact: true })
      await keyboard('category', '/admin/categories', page, create)
      await page.keyboard.press('Enter')
      const dialog = page.getByRole('dialog')
      await expect(dialog).toBeVisible()
      for (let i = 0; i < 14; i++) { await page.keyboard.press('Tab'); expect(await dialog.evaluate(el => el.contains(document.activeElement))).toBe(true) }
      await shot('category', '/admin/categories', 'create', page)
      await dialog.getByRole('button', { name: '保存', exact: true }).click()
      await expect(dialog.getByRole('alert').first()).toBeVisible()
      await shot('category', '/admin/categories', 'validation', page)
      await page.keyboard.press('Escape')
      await expect(dialog).toBeHidden()
      await expect(create).toBeFocused()
      await page.getByRole('button', { name: '编辑照明', exact: true }).click()
      await shot('category', '/admin/categories', 'edit', page)
      await page.getByRole('button', { name: '取消', exact: true }).click()
      await page.getByRole('button', { name: '停用照明', exact: true }).click()
      await expect(page.getByRole('button', { name: '取消', exact: true })).toBeFocused()
      await shot('category', '/admin/categories', 'disable-confirm', page)
      await page.keyboard.press('Escape')
      await page.getByRole('button', { name: '删除照明', exact: true }).click()
      await shot('category', '/admin/categories', 'delete-confirm', page)
      await page.getByRole('dialog').getByRole('button', { name: '删除', exact: true }).click()
      await expect(page.getByRole('alert').filter({ hasText: '引用' })).toBeVisible()
      await shot('category', '/admin/categories', 'referenced', page)
      results.category.interactions.push({ route: '/admin/categories', width, type: 'keyboard dialog', trapEntry: true, cancelDefault: true, escapeCloses: true, focusRestored: true })
    })
    await task('category', '/admin/categories', width, 'saving', { saving: true }, async page => {
      await page.getByRole('button', { name: '新增分类', exact: true }).click()
      await page.getByLabel('分类名称', { exact: true }).fill('门禁')
      await page.getByRole('button', { name: '保存', exact: true }).click()
      await expect(page.getByRole('button', { name: '取消', exact: true })).toBeDisabled()
      await shot('category', '/admin/categories', 'disabled', page)
    })
    await task('category', '/admin/categories', width, 'write-errors', {}, async page => {
      await page.getByRole('button', { name: '新增分类', exact: true }).click()
      await page.getByLabel('分类名称', { exact: true }).fill('照明')
      await page.getByRole('button', { name: '保存', exact: true }).click()
      await expect(page.getByRole('alert').filter({ hasText: '分类名称已存在' }).first()).toBeVisible()
      await shot('category', '/admin/categories', 'duplicate', page)
      await expect(page.getByRole('alert').filter({ hasText: 'CATEGORY_NAME_DUPLICATE' })).toHaveCount(0)
      await page.getByRole('button', { name: '取消', exact: true }).click()
      await page.getByRole('button', { name: '编辑照明', exact: true }).click()
      await page.getByRole('button', { name: '保存', exact: true }).click()
      await expect(page.getByRole('button', { name: '重新加载（放弃草稿）' })).toBeVisible()
      await shot('category', '/admin/categories', 'conflict', page)
    })
    await task('users', '/admin/users', width, 'dialogs', {}, async page => {
      await expect(page.getByText('林夏', { exact: true })).toBeVisible()
      await shot('users', '/admin/users', 'default', page)
      const create = page.getByRole('button', { name: '新建用户', exact: true })
      await keyboard('users', '/admin/users', page, create)
      await page.keyboard.press('Enter')
      await expect(page.getByRole('dialog')).toBeVisible()
      for (let i = 0; i < 16; i++) { await page.keyboard.press('Tab'); expect(await page.getByRole('dialog').evaluate(el => el.contains(document.activeElement))).toBe(true) }
      await shot('users', '/admin/users', 'create', page)
      const cancel = page.getByRole('button', { name: '取消', exact: true })
      await cancel.click()
      await expect(page.getByRole('dialog')).toBeHidden()
      await page.getByRole('button', { name: '编辑', exact: true }).click()
      await shot('users', '/admin/users', 'edit', page)
      await page.getByRole('button', { name: '取消', exact: true }).click()
      await page.getByRole('button', { name: '重置密码', exact: true }).click()
      await expect(page.getByRole('button', { name: '取消', exact: true })).toBeFocused()
      await shot('users', '/admin/users', 'reset-confirm', page)
      await page.keyboard.press('Escape')
      await expect(page.getByRole('dialog')).toBeHidden()
      await page.getByRole('button', { name: '禁用', exact: true }).click()
      await expect(page.getByRole('dialog')).toContainText(user.employeeNo)
      await shot('users', '/admin/users', 'disable-confirm', page)
      results.users.interactions.push({ route: '/admin/users', width, type: 'confirmation keyboard', cancelDefault: true, escapeCloses: true })
    })
    await task('users', '/admin/users', width, 'saving', { saving: true }, async page => {
      await page.getByRole('button', { name: '新建用户', exact: true }).click()
      await page.getByLabel('用户名', { exact: true }).fill('linxia')
      await page.getByLabel('姓名', { exact: true }).fill('林夏')
      await page.getByRole('button', { name: /^所属院系/ }).click()
      await page.getByRole('option', { name: /0317/ }).click()
      await page.getByRole('button', { name: '保存', exact: true }).click()
      await expect(page.getByRole('button', { name: '取消', exact: true })).toBeDisabled()
      await shot('users', '/admin/users', 'disabled', page)
    })
    await task('users', '/admin/users', width, 'form-error', { formError: true }, async page => {
      await page.getByRole('button', { name: '新建用户', exact: true }).click()
      await page.getByLabel('用户名', { exact: true }).fill('linxia')
      await page.getByLabel('姓名', { exact: true }).fill('林夏')
      await page.getByRole('button', { name: /^所属院系/ }).click()
      await page.getByRole('option', { name: /0317/ }).click()
      await page.getByRole('button', { name: '保存', exact: true }).click()
      await expect(page.getByRole('alert').filter({ hasText: '组织代码' })).toBeVisible()
      await shot('users', '/admin/users', 'form-error', page)
    })
    await task('users', '/admin/users', width, 'conflict', { conflict: true }, async page => {
      await page.getByRole('button', { name: '编辑', exact: true }).click()
      await page.getByRole('button', { name: '保存', exact: true }).click()
      await expect(page.getByRole('alert').filter({ hasText: '资料已更新' })).toBeVisible()
      await shot('users', '/admin/users', 'conflict', page)
    })
    await task('users', '/admin/users/import', width, 'history-default', { richHistory: true }, async page => {
      await expect(page.getByText('b38d2a91', { exact: true }).filter({ visible: true })).toBeVisible()
      await shot('users', '/admin/users/import', 'default', page)
    })
    await task('users', '/admin/users/import', width, 'file', { empty: true }, async page => {
      const upload = page.getByLabel('选择 CSV')
      await expect(page.getByText('暂无导入记录')).toBeVisible()
      await page.getByRole('button', { name: '批量导入' }).click()
      await expect(page.getByRole('button', { name: '确认导入' })).toBeDisabled()
      await shot('users', '/admin/users/import', 'disabled', page)
      await keyboard('users', '/admin/users/import', page, upload)
      await upload.setInputFiles({ name: '说明.txt', mimeType: 'text/plain', buffer: Buffer.from('invalid') })
      await expect(page.getByRole('alert')).toContainText('CSV')
      await expect(upload).toHaveAttribute('aria-invalid', 'true')
      await shot('users', '/admin/users/import', 'file-error', page)
    })
    await task('users', '/admin/users/import', width, 'uploading', { saving: true }, async page => {
      await page.getByRole('button', { name: '批量导入' }).click()
      const upload = page.getByLabel('选择 CSV')
      await upload.setInputFiles({ name: '新生名单.csv', mimeType: 'text/csv', buffer: Buffer.from('username,displayName,personType,startYear,orgCode,phone,building,role,sourcePersonKey\nlinxia,林夏,STUDENT,2026,0317,,,,') })
      await expect(page.getByRole('button', { name: '导入 1 条' })).toBeEnabled()
      await shot('users', '/admin/users/import', 'selected', page)
      await page.getByRole('button', { name: '导入 1 条' }).click()
      await expect(upload).toBeDisabled()
      await shot('users', '/admin/users/import', 'uploading', page)
    })
    await task('users', '/admin/users/import', width, 'dark', { dark: true }, async page => {
      await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark')
      const button = page.getByRole('button', { name: '查看结果' })
      await expect(button).toBeVisible()
      await shot('users', '/admin/users/import', 'history-dark', page)
      await button.click()
      await expect(page.getByRole('dialog', { name: '导入结果' })).toBeVisible()
      await expect(page.getByText('四位组织代码无效或未启用')).toBeVisible()
      await shot('users', '/admin/users/import', 'detail-dark', page)
    })
    await task('users', '/admin/users/import', width, 'status-error', { progressError: true }, async page => {
      await page.getByRole('button', { name: '查看结果' }).filter({ visible: true }).first().click()
      await expect(page.getByRole('alert').filter({ hasText: '无法查询' })).toBeVisible()
      await shot('users', '/admin/users/import', 'status-error', page)
    })
    for (const status of ['QUEUED', 'RUNNING', 'COMPLETE', 'INTERRUPTED']) await task('users', '/admin/users/import', width, status, { jobStatus: status }, async page => {
      const result = page.getByRole('button', { name: /查看(进度|结果)/ }).filter({ visible: true }).first()
      await expect(result).toBeVisible()
      if (status === 'COMPLETE') await shot('users', '/admin/users/import', 'history', page)
      await result.click()
      const text = { QUEUED: '排队中', RUNNING: '导入中', COMPLETE: '处理完成', INTERRUPTED: '处理已中断' }[status]
      await expect(page.getByRole('status').filter({ hasText: text })).toBeVisible()
      await shot('users', '/admin/users/import', status.toLowerCase(), page)
      if (width === 390) {
        const bounds = await result.boundingBox()
        expect(bounds.x).toBeGreaterThanOrEqual(0)
        expect(bounds.x + bounds.width).toBeLessThanOrEqual(width)
        expect(bounds.height).toBeGreaterThanOrEqual(44)
        results.users.interactions.push({ route: '/admin/users/import', width, type: 'history action not clipped', status, bounds })
      }
    })
  }
} finally {
  if (browser) await browser.close()
  for (const result of Object.values(results)) result.finishedAt = new Date().toISOString()
  save()
  if (Object.entries(results).some(([f,r]) => selected.has(f) && r.failures.length)) process.exitCode = 1
  console.log(JSON.stringify(Object.fromEntries(Object.entries(results).map(([f,r]) => [f,{ shots:r.shots.length, interactions:r.interactions.length, failures:r.failures.length }]))))
}

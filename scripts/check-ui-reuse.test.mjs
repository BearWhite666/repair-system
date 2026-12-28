import { test } from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { checkReuse, componentUsage } from './check-ui-reuse.mjs'

function fixture(t) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'repair-ui-reuse-'))
  t.after(() => fs.rmSync(root, { recursive: true, force: true }))
  fs.mkdirSync(path.join(root, 'docs'))
  const registry = fs.readFileSync('docs/ui-assets.md', 'utf8').replaceAll('\r\n', '\n')
  fs.writeFileSync(path.join(root, 'docs/ui-assets.md'), registry)
  fs.cpSync('repair-web/src', path.join(root, 'repair-web/src'), { recursive: true })
  return root
}

test('valid rendering and routing relationships are checked for both sources', t => {
  const report = checkReuse(fixture(t))
  assert.ok(report.evidence.some(r => r.asset === 'AuthShell' && r.page.endsWith('/LoginView.vue')))
  assert.ok(report.evidence.some(r => r.asset === 'AdminLayout' && r.route === '/admin/categories'))
  assert.ok(report.evidence.some(r => r.asset === 'element-plus:ElButton' && r.page.endsWith('/LoginView.vue')))
  assert.ok(report.evidence.some(r => r.asset === '@iconify/vue:Icon'))
})
test('an unused import cannot prove component reuse', t => {
  const root = fixture(t)
  const file = path.join(root, 'repair-web/src/views/auth/LoginView.vue')
  fs.writeFileSync(file, fs.readFileSync(file, 'utf8').replaceAll('AuthShell>', 'section>'))
  assert.throws(() => checkReuse(root), /真实模板/)
})
test('a child route cannot bypass the shared layout', t => {
  const root = fixture(t)
  const file = path.join(root, 'repair-web/src/router/index.ts')
  fs.writeFileSync(file, fs.readFileSync(file, 'utf8').replace('@/views/admin/AdminLayout.vue', '@/views/admin/CategoryView.vue'))
  assert.throws(() => checkReuse(root), /实际加载/)
})
test('the shared layout must render its child route', t => {
  const root = fixture(t)
  const file = path.join(root, 'repair-web/src/views/admin/AdminLayout.vue')
  const layout = fs.readFileSync(file, 'utf8')
  const withoutOutlet = layout.replace(/<RouterView\b[^>]*?(?:\/>|>[\s\S]*?<\/RouterView>)/g, '<main />')
  assert.notEqual(withoutOutlet, layout)
  fs.writeFileSync(file, withoutOutlet)
  assert.throws(() => checkReuse(root), /RouterView/)
})

function register(root, name, declaration) {
  const part = 'repair-web/src/components/' + name + '.vue'
  fs.writeFileSync(path.join(root, part), '<template><strong>样本</strong></template>')
  const registry = path.join(root, 'docs/ui-assets.md')
  const rows = fs.readFileSync(registry, 'utf8')
  fs.writeFileSync(registry, rows.replace(/\n\n## 登记与检查/, '\n| ' + name + ' | ' + part + ' | 测试 | 已抽离 | — | ' + declaration + ' |\n\n## 登记与检查'))
}

test('new registered component is checked without adding any hard-coded rule', t => {
  const root = fixture(t)
  const consumer = 'repair-web/src/views/auth/NewPage.vue'
  register(root, 'NoticeCard', 'template:' + consumer)
  fs.writeFileSync(path.join(root, consumer), "<script setup>import LocalNotice from '../../components/NoticeCard.vue'</script><template><local-notice /></template>")
  assert.ok(checkReuse(root).evidence.some(r => r.asset === 'NoticeCard' && r.page === consumer))
  fs.writeFileSync(path.join(root, consumer), "<script setup>import LocalNotice from '../../components/NoticeCard.vue'</script><template><main /></template>")
  assert.throws(() => checkReuse(root), /NoticeCard.*真实模板/)
})

test('registered extracted assets require at least one declared consumer', t => {
  const root = fixture(t)
  register(root, 'NoticeCard', '—')
  assert.throws(() => checkReuse(root), /NoticeCard.*未声明/)
})

test('a new admin child is covered automatically and cannot bypass the declared parent', t => {
  const root = fixture(t)
  const r = path.join(root, 'repair-web/src/router/index.ts')
  const original = fs.readFileSync(r, 'utf8')
  const child = "        { path: 'reports', component: () => import('@/views/admin/ReportView.vue') },\n"
  fs.writeFileSync(path.join(root, 'repair-web/src/views/admin/ReportView.vue'), '<template><main>报修</main></template>')
  fs.writeFileSync(r, original.replace('      children: [\n', '      children: [\n' + child))
  assert.ok(checkReuse(root).evidence.some(x => x.route === '/admin/reports'))
  fs.writeFileSync(r, original.replace('  routes: [\n', '  routes: [\n' + child.replace("'reports'", "'/admin/reports'")))
  assert.throws(() => checkReuse(root), /绕过父布局/)
})

test('declared consumers must exist and unknown modes are rejected', t => {
  const root = fixture(t)
  register(root, 'NoticeCard', 'template:repair-web/src/views/NotThere.vue')
  assert.throws(() => checkReuse(root), /NotThere\.vue/)
  const registry = path.join(root, 'docs/ui-assets.md')
  fs.writeFileSync(registry, fs.readFileSync(registry, 'utf8').replace('template:repair-web/src/views/NotThere.vue', 'guess:NotThere'))
  assert.throws(() => checkReuse(root), /未知的必需用处类型/)
})

test('a library component removal leaves a stale entry', t => {
  const root = fixture(t)
  const file = path.join(root, 'repair-web/src/views/auth/LoginView.vue')
  fs.writeFileSync(file, fs.readFileSync(file, 'utf8').replace(/(<\/?)(el-button)(?=[\s>])/g, '$1button'))
  assert.throws(() => checkReuse(root), /ElButton.*LoginView.*已登记但未实际渲染/)
})

test('library components used on reachable pages must be registered', t => {
  const root = fixture(t)
  const file = path.join(root, 'repair-web/src/views/auth/LoginView.vue')
  fs.writeFileSync(file, fs.readFileSync(file, 'utf8').replace('<template>', '<template><el-switch />'))
  assert.throws(() => checkReuse(root), /ElSwitch.*LoginView.*实际渲染但未登记/)
  const registry = path.join(root, 'docs/ui-assets.md')
  const record = '| element-plus | ElSwitch | repair-web/src/views/auth/LoginView.vue |'
  fs.writeFileSync(registry, fs.readFileSync(registry, 'utf8').replace('| 库 | 组件 | 实际用处 |\n|---|---|---|', '$&\n' + record))
  assert.ok(checkReuse(root).evidence.some(r => r.asset === 'element-plus:ElSwitch'))
})

test('globally rendered controls require the mounted UI plugin', t => {
  const root = fixture(t)
  const file = path.join(root, 'repair-web/src/main.ts')
  fs.writeFileSync(file, fs.readFileSync(file, 'utf8').replace('.use(ElementPlus)', ''))
  assert.throws(() => checkReuse(root), /未由 Element Plus 实际提供/)
})

test('an imported and rendered local component cannot bypass its registration', t => {
  const root = fixture(t)
  const dir = path.join(root, 'repair-web/src/views/auth')
  fs.writeFileSync(path.join(dir, 'Notice.vue'), '<template><strong>Notice</strong></template>')
  const login = path.join(dir, 'LoginView.vue')
  fs.writeFileSync(login, fs.readFileSync(login, 'utf8').replace(/(<script setup[^>]*>)/, "$1\nimport Notice from './Notice.vue'\n").replace('<template>', '<template><Notice />'))
  assert.throws(() => checkReuse(root), /Notice.*未登记该项目组件用处/)
})

test('review follows the parent layout and its controls without importing sibling pages', t => {
  const { evidence } = checkReuse(fixture(t))
  const page = { route: '/admin/categories', source: 'repair-web/src/views/admin/CategoryView.vue' }
  const { consumers, libraryUsage } = componentUsage([page], evidence)
  assert.deepEqual(consumers.get('AdminLayout'), [page.route])
  assert.deepEqual(consumers.get('AdminHeader'), ['repair-web/src/views/admin/AdminLayout.vue'])
  assert.deepEqual(consumers.get('ThemeToggle'), ['repair-web/src/components/AdminHeader.vue'])
  assert.deepEqual(consumers.get('AdminPage'), [page.source])
  assert.ok(libraryUsage['repair-web/src/components/ThemeToggle.vue'].includes('@iconify/vue:Icon'))
  assert.ok(!consumers.has('UserImportView'))
})

test('a reused view records the standalone route as well as the embedding template', () => {
  const users = { route: '/admin/users', source: 'repair-web/src/views/admin/UserAdminView.vue' }
  const imports = { route: '/admin/users/import', source: 'repair-web/src/views/admin/UserImportView.vue' }
  const evidence = [{ asset: 'UserImportView', page: users.source, component: imports.source }]
  assert.deepEqual(componentUsage([imports], evidence).consumers.get('UserImportView'), [imports.route])
  assert.deepEqual(componentUsage([users, imports], evidence).consumers.get('UserImportView'), [users.source, imports.route])
})

test('user directory and import history share the upload dialog without embedding the history page', t => {
  const { evidence } = checkReuse(fixture(t))
  const pages = [
    { route: '/admin/users', source: 'repair-web/src/views/admin/UserAdminView.vue' },
    { route: '/admin/users/import', source: 'repair-web/src/views/admin/UserImportView.vue' },
  ]
  const { consumers } = componentUsage(pages, evidence)
  assert.deepEqual(consumers.get('UserImportDialog'), pages.map(page => page.source))
  assert.equal(consumers.has('UserImportView'), false)
})

function reviewFixture(t) {
  const root = fixture(t)
  const folder = path.join(root, '.BearWhite/sdlc-workflow/build/archive/demo/证据')
  fs.mkdirSync(folder, { recursive: true })
  const spec = 'docs/pending-specs/AuthShell.md'
  fs.mkdirSync(path.join(root, 'docs/pending-specs'))
  fs.copyFileSync(spec, path.join(root, spec))
  const source = 'repair-web/src/views/auth/LoginView.vue'
  const controls = ['element-plus:ElForm', 'element-plus:ElFormItem', 'element-plus:ElInput', 'element-plus:ElButton', '@iconify/vue:Icon']
  const component = { name: 'AuthShell', path: 'repair-web/src/components/auth/AuthShell.vue', consumers: [source],
    action: '扩展复用', reason: '共用外壳', spec, evidence: ['docs/ui-assets.md'] }
  const report = { status: 'FAIL', pages: [{ route: '/login', source }],
    reuse: { components: [component], libraryUsage: { [source]: controls } } }
  fs.writeFileSync(path.join(folder, 'UI验收.md'), '## 组件验收\nLoginView.vue 扩展复用 AuthShell，待收录 ' + spec
    + '\nElForm、ElFormItem、ElInput、ElButton、Icon。登录回归完成。')
  function verify() {
    fs.writeFileSync(path.join(folder, 'UI验收.json'), JSON.stringify(report))
    return checkReuse(root).reports
  }
  return { verify, root, folder, component, controls }
}

test('failed visual reviews still require consumer, library and Markdown evidence', t => {
  const f = reviewFixture(t)
  assert.equal(f.verify().length, 1)
  const page = f.component.consumers.pop()
  assert.throws(f.verify, /使用位置/)
  f.component.consumers.push(page)
  f.controls.pop()
  assert.throws(f.verify, /控件清单/)
  f.controls.push('@iconify/vue:Icon')
  fs.writeFileSync(path.join(f.folder, 'UI验收.md'), '组件登记通过')
  assert.throws(f.verify, /正文缺少/)
})

test('pending specifications must exist and describe sizes, states and interactions', t => {
  const f = reviewFixture(t)
  const spec = path.join(f.root, f.component.spec)
  fs.writeFileSync(spec, '## 尺寸规格\n400px\n## 状态颜色\n沿用项目语义变量\n## 交互反馈\n')
  assert.throws(f.verify, /缺少交互反馈/)
  fs.unlinkSync(spec)
  assert.throws(f.verify, /AuthShell\.md/)
})

import { test } from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { checkReuse } from './check-ui-reuse.mjs'

function fixture(t) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'repair-ui-reuse-'))
  t.after(() => fs.rmSync(root, { recursive: true, force: true }))
  fs.mkdirSync(path.join(root, 'docs'))
  fs.copyFileSync('docs/ui-assets.md', path.join(root, 'docs/ui-assets.md'))
  for (const file of [
    'App.vue', 'main.ts', 'views/UnavailableWorkspaceView.vue',
    'router/index.ts', 'components/auth/AuthShell.vue', 'views/admin/AdminLayout.vue',
    'views/admin/CategoryView.vue', 'views/admin/UserAdminView.vue', 'views/admin/UserImportView.vue',
    'views/auth/LoginView.vue', 'views/auth/ChangePasswordView.vue',
  ]) {
    const destination = path.join(root, 'repair-web/src', file)
    fs.mkdirSync(path.dirname(destination), { recursive: true })
    fs.copyFileSync(path.resolve('repair-web/src', file), destination)
  }
  return root
}

test('valid rendering and routing relationships are checked for both sources', t => {
  const report = checkReuse(fixture(t))
  assert.equal(report.evidence.filter(r => !r.asset.includes(':')).length, 5)
  assert.equal(report.libraryComponentCount, 25)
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
  fs.writeFileSync(file, fs.readFileSync(file, 'utf8').replaceAll('<RouterView />', '<main />'))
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
  assert.equal(checkReuse(root).evidence.filter(r => !r.asset.includes(':')).length, 6)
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

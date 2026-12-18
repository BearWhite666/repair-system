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

test('valid rendering and routing relationships', t => assert.equal(checkReuse(fixture(t)).evidence.length, 5))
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
  assert.equal(checkReuse(root).evidence.length, 6)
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

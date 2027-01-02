import { test } from 'node:test'
import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { checkReuse, componentUsage } from './check-ui-reuse.mjs'

function fixture(t) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'repair-ui-reuse-'))
  t.after(() => fs.rmSync(root, { recursive: true, force: true }))
  fs.mkdirSync(path.join(root, 'docs'))
  const currentRegistry = fs.readFileSync('docs/ui-assets.md', 'utf8').replaceAll('\r\n', '\n')
  // Existing fixtures keep exercising the six-column registry; schema 2 is checked separately.
  const registry = currentRegistry.replace(/^\| 名称 \|[^\n]+ \| 分类 \|\n(?:\|[^\n]+\|\n)+/m, table =>
    table.replace(/\|[^|\n]+\|$/gm, '|'))
  fs.writeFileSync(path.join(root, 'docs/ui-assets.md'), registry)
  fs.copyFileSync('docs/ui-component-candidates.md', path.join(root, 'docs/ui-component-candidates.md'))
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
test('a first-use candidate is checked without declaring it as formal', t => {
  const root = fixture(t)
  const part = 'repair-web/src/components/CandidateNotice.vue'
  const consumer = 'repair-web/src/views/auth/LoginView.vue'
  const assetTable = path.join(root, 'docs/ui-assets.md')
  const table = path.join(root, 'docs/ui-component-candidates.md')
  const originalTable = fs.readFileSync(table, 'utf8')
  const login = path.join(root, consumer)
  const originalLogin = fs.readFileSync(login, 'utf8')
  const entry = '| CandidateNotice | 候选提示 | 反馈 | 短提示 | ' + part
    + ' | CandidateNotice | template:' + consumer + ' | — |\n'
  fs.writeFileSync(path.join(root, part), '<template><strong>测试</strong></template>')
  fs.writeFileSync(table, originalTable.trimEnd() + '\n' + entry)
  const withImport = originalLogin.replace(/(<script setup[^>]*>)/, "$1\nimport CandidateNotice from '@/components/CandidateNotice.vue'\n")
  fs.writeFileSync(login, withImport)
  assert.throws(() => checkReuse(root), /CandidateNotice.*真实模板/)
  fs.writeFileSync(login, withImport.replace('<template>', '<template><CandidateNotice />'))
  assert.ok(checkReuse(root).evidence.some(r => r.asset === 'CandidateNotice' && r.page === consumer))
  assert.doesNotMatch(fs.readFileSync(assetTable, 'utf8'), /CandidateNotice/)
  fs.writeFileSync(table, originalTable)
  assert.throws(() => checkReuse(root), /CandidateNotice.*未登记/)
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
  const consumer = 'repair-web/src/views/auth/LoginView.vue'
  const markdown = fs.readFileSync(registry, 'utf8')
  const row = /^\|\s*`?element-plus`?\s*\|\s*`?ElSwitch`?\s*\|\s*(.*?)\s*\|$/m
  const existing = markdown.match(row)
  // Register the new consumer without duplicating the library component.
  const registered = existing
    ? markdown.replace(row, '| element-plus | ElSwitch | ' + existing[1].replaceAll('`', '') + '; ' + consumer + ' |')
    : markdown.replace('| 库 | 组件 | 实际用处 |\n|---|---|---|', '$&\n| element-plus | ElSwitch | ' + consumer + ' |')
  assert.notEqual(registered, markdown)
  fs.writeFileSync(registry, registered)
  assert.ok(checkReuse(root).evidence.some(r => r.asset === 'element-plus:ElSwitch' && r.page === consumer))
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
  assert.deepEqual(consumers.get('ThemeToggle'), ['repair-web/src/views/admin/AdminLayout.vue', 'repair-web/src/components/AdminHeader.vue'])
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

function reviewFixture(t, historical = false) {
  const root = fixture(t)
  const folder = path.join(root, '.BearWhite/sdlc-workflow/build', historical ? 'archive/demo/证据' : 'demo/证据')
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
  const writeReport = () => fs.writeFileSync(path.join(folder, 'UI验收.json'), JSON.stringify(report))
  function verify() {
    writeReport()
    return checkReuse(root).reports
  }
  return { verify, root, folder, component, controls, writeReport }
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


function historicalFixture(t) {
  const f = reviewFixture(t, true)
  const archive = '.BearWhite/sdlc-workflow/build/archive/demo/证据/'
  const evidence = path.join(f.root, archive, '原证据.txt')
  fs.writeFileSync(evidence, '原始证据')
  f.component.evidence.push(archive + '原证据.txt')
  f.writeReport()
  fs.writeFileSync(path.join(f.root, '.gitignore'), 'ignored.json\n')
  const git = (...args) => execFileSync('git', [
    '-c', 'core.autocrlf=false', '-c', 'core.hooksPath=.git/disabled-hooks',
    '-c', 'user.name=UI Reuse Fixture', '-c', 'user.email=ui-reuse@example.invalid', ...args,
  ], { cwd: f.root, stdio: ['ignore', 'pipe', 'pipe'], encoding: 'utf8' })
  git('init', '-q')
  git('add', '--', '.gitignore', 'docs/ui-assets.md', '.BearWhite/sdlc-workflow/build')
  git('commit', '-qm', 'Original UI evidence')
  const baseline = git('rev-parse', 'HEAD').trim()
  const index = path.join(f.root, '.BearWhite/sdlc-workflow/design/index.json')
  fs.mkdirSync(path.dirname(index), { recursive: true })
  function setBaseline(legacyUiBaseline) {
    fs.writeFileSync(index, JSON.stringify({ schemaVersion: 1, features: [], legacyUiBaseline }))
  }
  setBaseline(baseline)
  return { ...f, baseline, evidence, index, setBaseline, git }
}

test('live registered reuse may evolve without rewriting frozen reports but unregistered reuse still fails', t => {
  const f = historicalFixture(t)
  const registry = path.join(f.root, 'docs/ui-assets.md')
  const original = fs.readFileSync(registry, 'utf8')
  const consumer = 'repair-web/src/views/auth/LoginView.vue'
  const login = path.join(f.root, consumer)
  register(f.root, 'NoticeCard', 'template:' + consumer)
  fs.writeFileSync(login, fs.readFileSync(login, 'utf8')
    .replace(/(<script setup[^>]*>)/, "$1\nimport NoticeCard from '@/components/NoticeCard.vue'\n")
    .replace('<template>', '<template><NoticeCard />'))
  const result = checkReuse(f.root)
  assert.ok(result.evidence.some(e => e.asset === 'NoticeCard' && e.page === consumer))
  assert.deepEqual(result.reports, [{ feature: 'archive/demo', components: 1, libraryUses: 5 }])
  fs.writeFileSync(registry, original)
  assert.throws(() => checkReuse(f.root), /NoticeCard.*未登记该项目组件用处/)
})

test('historical reports require an available frozen Git baseline', t => {
  const f = historicalFixture(t)
  fs.unlinkSync(f.index)
  assert.throws(() => checkReuse(f.root), /缺少 feature-index\.json 或旧 design\/index\.json/)
  f.setBaseline(undefined)
  assert.throws(() => checkReuse(f.root), /缺少冻结 Git 基线/)
  f.setBaseline('HEAD')
  assert.throws(() => checkReuse(f.root), /完整 Git 提交 ID/)
  f.setBaseline('f'.repeat(40))
  assert.throws(() => checkReuse(f.root), /无法核验历史组件验收 Git 基线/)
})

test('the frozen archive rejects modified reports, missing evidence, and ignored additions', t => {
  const f = historicalFixture(t)
  const report = path.join(f.folder, 'UI验收.json')
  const original = fs.readFileSync(report)
  fs.appendFileSync(report, '\n')
  assert.throws(() => checkReuse(f.root), /历史 build 已冻结.*UI验收\.json/)
  f.git('add', '--', path.relative(f.root, report).split(path.sep).join('/'))
  fs.writeFileSync(report, original)
  assert.throws(() => checkReuse(f.root), /历史 build 已冻结.*UI验收\.json/)
  f.git('add', '--', path.relative(f.root, report).split(path.sep).join('/'))
  const evidence = fs.readFileSync(f.evidence)
  fs.unlinkSync(f.evidence)
  assert.throws(() => checkReuse(f.root), /历史 build 已冻结.*原证据\.txt/)
  fs.writeFileSync(f.evidence, evidence)
  fs.writeFileSync(path.join(f.folder, 'ignored.json'), '{}')
  assert.throws(() => checkReuse(f.root), /历史 build 已冻结.*ignored\.json/)
})

test('retired HTML sketch is recognized by reuse without permitting staged edits or missing real evidence', t => {
  const f = historicalFixture(t)
  const home = '.BearWhite/sdlc-workflow'
  const draft = home + '/build/archive/demo/temporary-preview.html'
  const report = home + '/build/archive/demo/证据/UI验收.json'
  const original = '<html>temporary sketch</html>'
  const record = JSON.parse(fs.readFileSync(path.join(f.root, report), 'utf8'))
  record.design = { baseline: [draft, path.relative(f.root, f.evidence).split(path.sep).join('/')] }
  fs.writeFileSync(path.join(f.root, draft), original)
  fs.writeFileSync(path.join(f.root, report), JSON.stringify(record))
  f.git('add', '--', draft, report)
  f.git('commit', '-qm', 'Historical sketch baseline')
  f.setBaseline(f.git('rev-parse', 'HEAD').trim())
  const manifest = path.join(f.root, home, 'ui/legacy-retired-drafts.json')
  fs.mkdirSync(path.dirname(manifest), { recursive: true })
  fs.writeFileSync(manifest, JSON.stringify({
    version: 1,
    decision: { at: '2025-02-01T09:00:00+08:00', messageRef: 'chatgpt://rooms/fixture-room/messages/fixture-owner-retirement',
      quote: '删除旧草图，不作为证据', reason: 'The actual page replaced the temporary sketch.' },
    drafts: [{ path: draft, report, sha256: createHash('sha256').update(original).digest('hex') }],
  }))
  fs.unlinkSync(path.join(f.root, draft))
  assert.deepEqual(checkReuse(f.root).reports, [{ feature: 'archive/demo', components: 1, libraryUses: 5 }])
  fs.writeFileSync(path.join(f.root, draft), '<html>unauthorized staged edit</html>')
  f.git('add', '--', draft)
  fs.unlinkSync(path.join(f.root, draft))
  assert.throws(() => checkReuse(f.root), /历史 build 已冻结.*temporary-preview\.html/)
  f.git('add', '--', draft)
  assert.deepEqual(checkReuse(f.root).reports, [{ feature: 'archive/demo', components: 1, libraryUses: 5 }])
  fs.unlinkSync(f.evidence)
  assert.throws(() => checkReuse(f.root), /历史 build 已冻结.*原证据\.txt/)
})

test('schema 2 and asset classifications retain live and frozen reuse checks', t => {
  const f = historicalFixture(t)
  const featureIndex = path.join(f.root, '.BearWhite/sdlc-workflow/feature-index.json')
  fs.writeFileSync(featureIndex, JSON.stringify({ schemaVersion: 2, features: [], legacyUiBaseline: f.baseline,
    ui: { componentCandidates: 'docs/ui-component-candidates.md' } }))
  assert.throws(() => checkReuse(f.root), /同时存在/)
  fs.unlinkSync(f.index)

  const registry = path.join(f.root, 'docs/ui-assets.md')
  const original = fs.readFileSync(registry, 'utf8')
  const classified = original.replace(/\| 名称 \|.*\r?\n(?:\|[^\r\n]*\r?\n)*/, table =>
    table.replace(/^(\|[^\r\n]*\|)(\r?)$/gm, (line, row, cr) =>
      row + (row.startsWith('| 名称 |') ? ' 分类 |' : row.startsWith('|---') ? '---|' : ' 反馈 |') + cr))
  fs.writeFileSync(registry, classified)
  assert.match(classified, /分类/)
  assert.deepEqual(checkReuse(f.root).reports, [{ feature: 'archive/demo', components: 1, libraryUses: 5 }])

  fs.writeFileSync(registry, classified.replace(' 分类 |', ' 额外列 |'))
  assert.throws(() => checkReuse(f.root), /「分类」/)
  fs.writeFileSync(registry, classified.replace(' 反馈 |', ''))
  assert.throws(() => checkReuse(f.root), /UI 资产登记行格式无效/)
  fs.writeFileSync(registry, classified)
  fs.appendFileSync(path.join(f.folder, 'UI验收.json'), '\n')
  assert.throws(() => checkReuse(f.root), /历史 build 已冻结/)
})

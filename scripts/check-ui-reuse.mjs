import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { featureIndexPath, legacyIndexPath, readProjectIndex } from './project-resource-index.mjs'
import { registryRows } from '../.agents/skills/sdlc-workflow/scripts/ui-resource-data.mjs'
import { legacyRetiredDrafts } from '../.agents/skills/sdlc-workflow/scripts/ui-manual.mjs'

const project = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const require = createRequire(path.join(project, 'repair-web/package.json'))
const ts = require('typescript')
const vueCompiler = require('@vue/compiler-sfc')
const { parse } = vueCompiler
const vueTemplate = require('@vue/compiler-dom')
const { parse: parseTemplate } = vueTemplate
const inventory = 'docs/ui-assets.md'
const candidateInventory = 'docs/ui-component-candidates.md'
const routerFile = 'repair-web/src/router/index.ts'
const frontend = 'repair-web/src/'
const build = '.BearWhite/sdlc-workflow/build'

function prop(node, name) {
  return node.properties.find(p => ts.isPropertyAssignment(p) && p.name.text === name)?.initializer
}

function imports(ast) {
  return new Map(ast.statements.flatMap(node =>
    ts.isImportDeclaration(node) && ts.isStringLiteral(node.moduleSpecifier) && node.importClause?.name
      ? [[node.importClause.name.text, node.moduleSpecifier.text]]
      : [],
  ))
}

function importTarget(from, specifier) {
  if (specifier?.startsWith('@/')) return path.posix.normalize(frontend + specifier.slice(2))
  if (specifier?.startsWith('.')) return path.posix.normalize(path.posix.join(path.posix.dirname(from), specifier))
  return null
}

function parseScript(file, code) {
  return ts.createSourceFile(file, code, ts.ScriptTarget.Latest, true, ts.ScriptKind.TS)
}

function componentTag(tag, name) {
  return tag === name || tag === name.replace(/([a-z0-9])([A-Z])/g, '$1-$2').toLowerCase()
}

function hasTag(node, name) {
  if (node.type === 1 && componentTag(node.tag, name)) return true
  return (Array.isArray(node.children) ? node.children : []).some(child => hasTag(child, name))
}

/** Read usage declarations from the same asset table consumed by the SDLC gate. */
function readInventory(markdown) {
  const assets = new Map()
  let found = false
  let columnCount = 6
  for (const line of markdown.split(/\r?\n/)) {
    const cells = line.trim().split('|').slice(1, -1).map(s => s.trim().replaceAll(String.fromCharCode(96), ''))
    if (cells[0] === '名称' && cells[1] === '路径') {
      if (cells[5] !== '必需用处') throw Error('UI 资产表缺少「必需用处」列')
      if (cells.length !== 6 && !(cells.length === 7 && cells[6] === '分类')) {
        throw Error('UI 资产表仅允许在原六列之后增加「分类」')
      }
      columnCount = cells.length
      found = true
      continue
    }
    if (!found) continue
    if (cells.length === 0) break
    if (cells.length !== columnCount) throw Error('UI 资产登记行格式无效: ' + line)
    if (cells.every(c => /^:?-+:?$/.test(c))) continue
    const [name, file, , status, review, declaration] = cells
    if (!name || assets.has(name) || !['未抽离', '已抽离', '已废弃'].includes(status)) throw Error('UI 资产名称重复或状态无效: ' + name)
    const usage = declaration && declaration !== '—' ? declaration.split(';').map(x => x.trim()) : []
    if (status === '已抽离' && !usage.length) throw Error(name + ' 已抽离但未声明必需用处')
    if (status !== '已抽离' && usage.length) throw Error(name + ' 未抽离或已废弃，不能声明必需用处')
    if (new Set(usage).size !== usage.length) throw Error(name + ' 必需用处重复')
    assets.set(name, { file, usage, review })
  }
  if (!found || !assets.size) throw Error('缺少 UI 资产登记')
  return assets
}

/** 将首用候选纳入真实渲染校验；正式规则仍只使用正式资产，不在这里晋升。 */
function registerCandidates(root, source, assets) {
  const index = readProjectIndex(root)
  const legacyCandidate = index?.schemaVersion === 2 ? undefined : candidateInventory
  const configured = index?.schemaVersion === 2 ? index.ui?.componentCandidates : index?.uiProject?.componentCandidates
  const candidateFile = configured ?? (legacyCandidate && fs.existsSync(path.resolve(root, legacyCandidate)) ? legacyCandidate : undefined)
  const columns = ['ID', '名称', '分类', '职责', '源码路径', '定位锚点', '实际使用位置', '规范引用']
  const files = new Set([...assets.values()].map(asset => asset.file))
  for (const { row } of registryRows({ read: source }, candidateFile, columns)) {
    const name = row.ID
    const file = row['源码路径']
    const review = row['规范引用']
    const usage = row['实际使用位置'].split(';').map(value => value.trim()).filter(Boolean)
    if (!row['名称'] || !row['职责'] || !row['定位锚点'] || !file) throw Error(name + ' 候选组件缺少实现信息')
    if (assets.has(name) || files.has(file)) throw Error(name + ' 候选组件 ID 或源码与既有登记冲突')
    if (usage.length !== 1 || !usage[0].startsWith('template:')) throw Error(name + ' 候选组件必须且只登记一处真实模板用处')
    assets.set(name, { file, usage, review })
    files.add(file)
  }
}

const uiLibraries = new Set(['element-plus', '@iconify/vue'])
const frameworkTags = new Set(['router-view', 'router-link', 'transition', 'transition-group',
  'keep-alive', 'teleport', 'suspense', 'slot', 'template'])

function kebab(tag) {
  return tag.replace(/([a-z0-9])([A-Z])/g, '$1-$2').toLowerCase()
}

function runtimeBindings(ast) {
  const bindings = new Map()
  for (const node of ast.statements) {
    if (!ts.isImportDeclaration(node) || !ts.isStringLiteral(node.moduleSpecifier)) continue
    const c = node.importClause
    if (!c || c.isTypeOnly) continue
    const pkg = node.moduleSpecifier.text
    if (c.name) bindings.set(kebab(c.name.text), { pkg, api: 'default', local: c.name.text })
    if (c.namedBindings && ts.isNamedImports(c.namedBindings)) {
      for (const i of c.namedBindings.elements) {
        if (!i.isTypeOnly) bindings.set(kebab(i.name.text), { pkg, api: (i.propertyName ?? i.name).text, local: i.name.text })
      }
    }
  }
  return bindings
}

function cellsFor(line) {
  return line.trim().split('|').slice(1, -1).map(x => x.trim().replaceAll(String.fromCharCode(96), ''))
}

function readLibraryUsage(markdown) {
  const rows = new Map()
  let found = false
  for (const line of markdown.split(/\r?\n/)) {
    const cells = cellsFor(line)
    if (cells.join('|') === '\u5e93|\u7ec4\u4ef6|\u5b9e\u9645\u7528\u5904') {
      if (found) throw Error('\u7ec4\u4ef6\u5e93\u767b\u8bb0\u8868\u91cd\u590d')
      found = true
      continue
    }
    if (!found) continue
    if (!cells.length) break
    if (cells.every(c => /^:?-+:?$/.test(c))) continue
    const [library, name, targets] = cells
    if (cells.length !== 3 || !uiLibraries.has(library) || !name || !targets) throw Error('\u7ec4\u4ef6\u5e93\u767b\u8bb0\u884c\u683c\u5f0f\u65e0\u6548: ' + line)
    const key = library + ':' + name
    const pages = targets.split(';').map(x => x.trim())
    if (rows.has(key) || new Set(pages).size !== pages.length || pages.some(p => !p.startsWith(frontend) || !p.endsWith('.vue'))) {
      throw Error(key + ' \u91cd\u590d\u767b\u8bb0\u6216\u9875\u9762\u8def\u5f84\u65e0\u6548')
    }
    rows.set(key, pages)
  }
  if (!found) throw Error('\u7f3a\u5c11\u7ec4\u4ef6\u5e93\u767b\u8bb0\u8868')
  return rows
}

function elementNames() {
  // Use the installed library's public component declarations, not a project-specific list.
  const types = fs.readFileSync(path.resolve(path.dirname(require.resolve('element-plus')), '../global.d.ts'), 'utf8')
  const names = [...types.matchAll(/^\s*(El[A-Z]\w*):/gm)].map(m => m[1])
  if (!names.length) throw Error('\u65e0\u6cd5\u8bfb\u53d6 Element Plus \u7ec4\u4ef6\u58f0\u660e')
  return new Map(names.map(x => [kebab(x), x]))
}

function mountedApp(source) {
  const main = frontend + 'main.ts'
  const ast = parseScript(main, source(main))
  const bindings = runtimeBindings(ast)
  const apps = []
  function walk(node) {
    if (ts.isCallExpression(node) && ts.isPropertyAccessExpression(node.expression)
      && node.expression.name.text === 'mount') {
      const plugins = new Set()
      let expr = node.expression.expression
      while (ts.isCallExpression(expr) && ts.isPropertyAccessExpression(expr.expression)) {
        const arg = expr.arguments[0]
        if (expr.expression.name.text === 'use' && arg && ts.isIdentifier(arg)) {
          const binding = bindings.get(kebab(arg.text))
          if (binding?.api === 'default') plugins.add(binding.pkg)
        }
        expr = expr.expression.expression
      }
      if (ts.isCallExpression(expr) && ts.isIdentifier(expr.expression)) {
        const create = bindings.get(kebab(expr.expression.text))
        const app = expr.arguments[0]
        const binding = app && ts.isIdentifier(app) ? bindings.get(kebab(app.text)) : null
        if (create?.pkg === 'vue' && create.api === 'createApp' && binding?.pkg.endsWith('.vue')) {
          apps.push({ file: importTarget(main, binding.pkg), plugins })
        }
      }
    }
    ts.forEachChild(node, walk)
  }
  walk(ast)
  if (apps.length !== 1 || !apps[0].file) throw Error('\u65e0\u6cd5\u6838\u5bf9\u5b9e\u9645\u6302\u8f7d\u7684 Vue \u5e94\u7528')
  return apps[0]
}

function checkRenderedLibraries(markdown, assets, source, template, records, evidence) {
  const declarations = readLibraryUsage(markdown)
  const element = elementNames()
  const app = mountedApp(source)
  const local = new Map([...assets.entries()].filter(([, x]) => x.usage.length).map(([name, asset]) => [asset.file, { name, ...asset }]))
  const seen = new Set()
  const observed = new Map()

  function visit(file) {
    if (seen.has(file)) return
    seen.add(file)
    const { ast, descriptor } = template(file)
    const runtime = runtimeBindings(parseScript(file, descriptor.scriptSetup?.content || ''))
    function node(n, routerSlot = false) {
      if (n.type === 1 && n.tagType === 1) {
        const tag = kebab(n.tag)
        // Only the Component supplied by RouterView resolves to the child routes checked below.
        if (tag === 'router-view') {
          routerSlot = n.props.some(p => p.name === 'slot' && /^\{\s*Component\s*\}$/.test(p.exp?.content ?? ''))
        }
        const routeOutlet = routerSlot && tag === 'component' && n.props.some(p =>
          p.name === 'bind' && p.arg?.content === 'is' && p.exp?.content === 'Component')
        const b = runtime.get(tag)
        let provider
        let identifier
        if (b?.pkg.endsWith('.vue')) {
          const target = importTarget(file, b.pkg)
          const asset = local.get(target)
          if (!asset?.usage.includes('template:' + file)) throw Error(file + ' \u5b9e\u9645\u6e32\u67d3 ' + n.tag + '\uff0c\u4f46\u672a\u767b\u8bb0\u8be5\u9879\u76ee\u7ec4\u4ef6\u7528\u5904')
          visit(target)
        } else if (b && uiLibraries.has(b.pkg)) {
          provider = b.pkg
          identifier = b.api
        } else if (/^el-/.test(tag)) {
          if (b || !app.plugins.has('element-plus')) throw Error(file + ' \u7684 ' + n.tag + ' \u672a\u7531 Element Plus \u5b9e\u9645\u63d0\u4f9b')
          provider = 'element-plus'
          identifier = element.get(tag)
        } else if (!frameworkTags.has(tag) && !routeOutlet) {
          throw Error(file + ' \u7684\u6a21\u677f\u7ec4\u4ef6 ' + n.tag + ' \u672a\u8bc6\u522b\uff0c\u987b\u663e\u5f0f\u767b\u8bb0\u53d7\u652f\u6301\u7684\u6765\u6e90')
        }
        if (provider) {
          if ((provider === 'element-plus' && (!identifier || !element.has(kebab(identifier))))
            || (provider === '@iconify/vue' && identifier !== 'Icon')) {
            throw Error(file + ' \u4e2d\u4e0d\u5b58\u5728\u8be5\u7ec4\u4ef6\u5e93\u7ec4\u4ef6: ' + n.tag)
          }
          const key = provider + ':' + identifier
          if (!observed.has(key)) observed.set(key, new Set())
          observed.get(key).add(file)
        }
      }
      if (Array.isArray(n.children)) n.children.forEach(child => node(child, routerSlot))
    }
    node(ast)
  }
  visit(app.file)
  for (const route of records) if (!route.redirects && route.component?.endsWith('.vue')) visit(route.component)
  for (const [key, pages] of declarations) {
    for (const page of pages) {
      if (!observed.get(key)?.has(page)) throw Error(key + ' \u5728 ' + page + ' \u5df2\u767b\u8bb0\u4f46\u672a\u5b9e\u9645\u6e32\u67d3')
      evidence.push({ asset: key, page, relation: 'library resolution + Vue template element' })
    }
  }
  for (const [key, pages] of observed) {
    for (const page of pages) {
      if (!declarations.get(key)?.includes(page)) throw Error(key + ' \u5728 ' + page + ' \u5b9e\u9645\u6e32\u67d3\u4f46\u672a\u767b\u8bb0')
    }
  }
  return observed.size
}

/** 从受审页面向内遍历模板和父布局，只收录本功能实际使用的组件。 */
export function componentUsage(pages, evidence) {
  const consumers = new Map()
  const libraryUsage = {}
  const files = new Set(pages.map(page => page.source))
  for (const file of files) {
    for (const row of evidence) {
      if (row.page !== file) continue
      if (row.route && !pages.some(page => page.route === row.route)) continue
      if (!row.component) {
        libraryUsage[file] ??= []
        libraryUsage[file].push(row.asset)
        continue
      }
      files.add(row.component)
      if (!consumers.has(row.asset)) consumers.set(row.asset, [])
      consumers.get(row.asset).push(row.route ?? file)
    }
  }
  // 组件也可能作为独立路由页出现，路由入口与嵌入它的模板分别记录。
  for (const { source, route } of pages) {
    const entry = evidence.find(row => row.component === source)
    if (!entry) continue
    if (!consumers.has(entry.asset)) consumers.set(entry.asset, [])
    consumers.get(entry.asset).push(route)
  }
  return { consumers, libraryUsage }
}

function sameEntries(actual, expected) {
  return Array.isArray(actual) && actual.length === expected.length && new Set(actual).size === actual.length
    && expected.every(value => actual.includes(value))
}

// 旧证据以迁移前 Git 快照为准，不再用后续变更过的路由、组件或资产表重新认证。
function frozenComponentReports(root, resolveFile) {
  const exists = relative => fs.existsSync(path.join(root, relative))
  const hasFiles = relative => exists(relative) &&
    fs.readdirSync(path.join(root, relative), { withFileTypes: true, recursive: true })
      .some(entry => !entry.isDirectory() && entry.name !== '.gitkeep')
  const index = readProjectIndex(root)
  if (!index) {
    if (hasFiles(build + '/archive') || exists('.agents/skills/sdlc-workflow/scripts/ui-manual.mjs')) {
      throw Error('历史组件验收缺少 feature-index.json 或旧 design/index.json，不能降级为当前源码校验')
    }
    return null
  }
  const baseline = index.legacyUiBaseline
  if (baseline == null) {
    if (hasFiles(build)) throw Error('历史组件验收缺少冻结 Git 基线 legacyUiBaseline')
    return []
  }
  if (typeof baseline !== 'string' || !/^[0-9a-f]{40}$/.test(baseline)) {
    throw Error('历史组件验收 legacyUiBaseline 必须是完整 Git 提交 ID')
  }

  const git = args => {
    try {
      return execFileSync('git', args, { cwd: root, stdio: ['ignore', 'pipe', 'pipe'], maxBuffer: 32 * 1024 * 1024 })
    } catch {
      throw Error('无法核验历史组件验收 Git 基线；请获取原始基线提交 ' + baseline)
    }
  }
  const splitPaths = buffer => buffer.toString('utf8').split('\0').filter(Boolean)
  const tree = new Set(splitPaths(git(['ls-tree', '-r', '--name-only', '-z', baseline + '^{commit}'])))
  if (tree.has(legacyIndexPath) || tree.has(featureIndexPath)) throw Error('历史组件验收基线必须早于设计索引迁移')
  // 分别核验工作区与已暂存的改动，避免工作区恢复原状后掩盖已暂存的历史改动。
  // Git 按项目规则归一行尾；未跟踪文件不以 .gitignore 放行。
  const diff = ['--no-ext-diff', '--no-renames', '--name-only', '-z', baseline, '--', build]
  const reports = new Set([...tree].filter(file => file.startsWith(build + '/archive/') && file.endsWith('/证据/UI验收.json')))
  const retired = legacyRetiredDrafts(root, baseline, reports)
  const stagedDeleted = new Set(splitPaths(git(['diff', '--cached', '--no-ext-diff', '--no-renames',
    '--diff-filter=D', '--name-only', '-z', baseline, '--', build])))
  const changes = splitPaths(git(['diff', ...diff])).filter(file => !retired.has(file))
  const staged = splitPaths(git(['diff', '--cached', ...diff]))
    .filter(file => !retired.has(file) || !stagedDeleted.has(file))
  const added = splitPaths(git(['ls-files', '--others', '-z', '--', build]))
  const changed = changes[0] ?? staged[0] ?? added[0]
  if (changed) throw Error('历史 build 已冻结：' + changed)

  const results = []
  for (const report of tree) {
    const feature = report.startsWith(build + '/') &&
      /^(\w[\w-]*|archive\/\w[\w-]*)\/证据\/UI验收\.json$/.exec(report.slice(build.length + 1))?.[1]
    if (!feature) continue
    const fail = reason => { throw Error(feature + ' 历史组件验收：' + reason) }
    const readOriginal = relative => {
      if (!tree.has(relative)) fail('缺少基线证据 ' + relative)
      const bytes = fs.readFileSync(resolveFile(relative))
      if (!git(['show', baseline + ':' + relative]).equals(bytes)) fail('冻结报告内容已变化 ' + relative)
      return bytes.toString('utf8')
    }
    const { pages, reuse } = JSON.parse(readOriginal(report))
    const markdown = readOriginal(report.slice(0, -5) + '.md')
    const section = markdown.split(/^## 组件验收\s*$/m)[1]?.split(/^## /m)[0]
    if (!section?.includes('待收录') || !section.includes('回归')) fail('正文缺少组件验收、待收录说明或回归结果')
    if (!Array.isArray(pages) || !pages.length || !Array.isArray(reuse?.components) ||
      !reuse.libraryUsage || typeof reuse.libraryUsage !== 'object') fail('缺少页面或组件使用明细')
    const components = reuse.components.filter(c => c.action !== '页面专属')
    for (const c of components) {
      if (!Array.isArray(c.evidence) || !c.evidence.length) fail(c.name + ' 缺少复用证据')
      for (const evidence of c.evidence) {
        if (!tree.has(evidence)) fail('原始证据未存入基线 ' + evidence)
        if (evidence.startsWith(build + '/')) resolveFile(evidence)
      }
    }
    results.push({ feature, components: components.length, libraryUses: Object.values(reuse.libraryUsage).flat().length })
  }
  return results
}

/** 旧工作流的未归档报告（若有），仍须从实际模板追溯复用和候选规范。 */
function checkComponentReports(root, source, resolveFile, assets, evidence) {
  const frozen = frozenComponentReports(root, resolveFile)
  if (frozen !== null) return frozen
  const active = fs.existsSync(path.join(root, build))
    ? fs.readdirSync(path.join(root, build), { withFileTypes: true }).filter(d => d.isDirectory() && d.name !== 'archive')
    : []
  const checked = []
  for (const { name: feature } of active) {
    const base = build + '/' + feature + '/证据/UI验收'
    // 未到 B3 时可没有报告。是否必须出具报告由 SDLC 阶段门禁判断。
    if (!fs.existsSync(path.join(root, base + '.json'))) continue
    const { pages, reuse } = JSON.parse(source(base + '.json'))
    const section = source(base + '.md').split(/^## 组件验收\s*$/m)[1]?.split(/^## /m)[0]
    const fail = reason => { throw Error(feature + ' 组件验收：' + reason) }
    if (!section?.includes('待收录') || !section.includes('回归')) fail('正文缺少组件验收、待收录说明或回归结果')
    if (!Array.isArray(pages) || !pages.length || !Array.isArray(reuse?.components) || !reuse.libraryUsage) fail('缺少页面或组件使用明细')
    const { consumers, libraryUsage } = componentUsage(pages, evidence)
    const components = reuse.components.filter(c => c.action !== '页面专属')
    if (!sameEntries(components.map(c => c.name), [...consumers.keys()])) fail('项目组件清单与模板或父路由不一致')
    for (const c of components) {
      const asset = assets.get(c.name)
      if (c.path !== asset.file || !sameEntries(c.consumers, consumers.get(c.name))) fail(c.name + ' 的使用位置不一致')
      if (!['直接复用', '扩展复用', '抽离复用', '新增组件'].includes(c.action) || !c.reason?.trim()
        || !Array.isArray(c.evidence) || !c.evidence.length || !section.includes(c.name)
        || !section.includes(c.action)) fail(c.name + ' 缺少复用说明或证据')
      c.evidence.forEach(resolveFile)
      const candidate = 'docs/pending-specs/' + c.name + '.md'
      const spec = asset.review.includes(candidate) ? candidate : asset.review.match(/design\.md §8\.\d+/)?.[0]
      if (!spec || c.spec !== spec || !section.includes(spec)) fail(c.name + ' 缺少候选规范或全局规范引用')
      if (spec === candidate) {
        const doc = source(candidate)
        for (const title of ['尺寸规格', '状态颜色', '交互反馈']) {
          const part = doc.split('## ' + title)[1]?.split(/^## /m)[0]
          if (!part?.trim()) fail(candidate + ' 缺少' + title)
        }
      } else {
        const design = source('.BearWhite/sdlc-workflow/ui/design.md')
        if (!design.includes('### ' + spec.split('§')[1] + ' ')) fail(c.name + ' 引用的规范小节不存在')
      }
    }
    if (!sameEntries(Object.keys(reuse.libraryUsage), Object.keys(libraryUsage))) fail('组件库使用位置不一致')
    const labels = new Set(section.match(/[A-Za-z][A-Za-z0-9]*/g))
    for (const [file, controls] of Object.entries(libraryUsage)) {
      if (!sameEntries(reuse.libraryUsage[file], controls) || !section.includes(path.posix.basename(file))
        || controls.some(control => !labels.has(control.split(':')[1]))) fail(file + ' 组件库控件清单不一致')
    }
    checked.push({ feature, components: components.length, libraryUses: Object.values(libraryUsage).flat().length })
  }
  return checked
}

export { frontend, importTarget, kebab, mountedApp, parseScript, runtimeBindings, ts, vueCompiler, vueTemplate, require as webRequire }

export function checkReuse(root = project) {
  const rootPath = fs.realpathSync(root)
  const evidence = []
  function resolveFile(relative) {
    if (path.posix.isAbsolute(relative) || relative.includes('\\') || path.posix.normalize(relative) !== relative || relative.startsWith('../')) throw Error('无效项目相对路径: ' + relative)
    const realFile = fs.realpathSync(path.resolve(rootPath, relative))
    const inside = path.relative(rootPath, realFile)
    if (inside === '..' || inside.startsWith('..' + path.sep) || path.isAbsolute(inside)) throw Error('路径不在项目内: ' + relative)
    if (!fs.statSync(realFile).isFile()) throw Error('需要项目内普通文件: ' + relative)
    return realFile
  }
  const source = relative => fs.readFileSync(resolveFile(relative), 'utf8')
  function template(relative) {
    const { descriptor, errors } = parse(source(relative), { filename: relative })
    if (errors.length || !descriptor.template || descriptor.template.src) throw Error('无有效内联 Vue 模板: ' + relative)
    return { descriptor, ast: parseTemplate(descriptor.template.content) }
  }
  function routes() {
    const ast = parseScript(routerFile, source(routerFile))
    const nodes = []
    function visit(node) {
      if (ts.isCallExpression(node) && ts.isIdentifier(node.expression) && node.expression.text === 'createRouter') nodes.push(node)
      ts.forEachChild(node, visit)
    }
    visit(ast)
    const options = nodes[0]?.arguments[0]
    if (nodes.length !== 1 || !options || !ts.isObjectLiteralExpression(options)) throw Error('路由器必须能静态解析')
    const records = []
    const routeImports = imports(ast)
    function routeComponent(expr) {
      if (!expr) return null
      if (ts.isIdentifier(expr)) return importTarget(routerFile, routeImports.get(expr.text))
      if (ts.isArrowFunction(expr) && ts.isCallExpression(expr.body)
        && expr.body.expression.kind === ts.SyntaxKind.ImportKeyword && expr.body.arguments.length === 1
        && ts.isStringLiteral(expr.body.arguments[0])) return importTarget(routerFile, expr.body.arguments[0].text)
      return null
    }
    function collect(list, parent = null) {
      if (!list || !ts.isArrayLiteralExpression(list)) throw Error('路由数组必须可静态解析')
      for (const node of list.elements) {
        if (!ts.isObjectLiteralExpression(node)) throw Error('路由条目必须可静态解析')
        const declared = prop(node, 'path')
        if (!declared || !ts.isStringLiteral(declared)) throw Error('路由 path 必须是字符串')
        const full = declared.text.startsWith('/') ? declared.text : (parent?.full.replace(/\/$/, '') || '') + '/' + declared.text
        const record = {
          full: full.replace(/\/$/, '') || '/', parent,
          component: routeComponent(prop(node, 'component')),
          redirects: !!prop(node, 'redirect'),
          hasComponent: !!(prop(node, 'component') || prop(node, 'components')),
        }
        records.push(record)
        const children = prop(node, 'children')
        if (children) collect(children, record)
      }
    }
    collect(prop(options, 'routes'))
    return records
  }

  let routeIndex
  const getRoutes = () => routeIndex ??= routes()
  const markdown = source(inventory)
  const assets = readInventory(markdown)
  registerCandidates(rootPath, source, assets)
  for (const [name, { file, usage }] of assets) {
    if (!usage.length) continue
    if (!file.startsWith(frontend) || !file.endsWith('.vue')) throw Error(name + ' 必须登记项目内 Vue 组件路径')
    template(file)
    for (const declaration of usage) {
      const colon = declaration.indexOf(':')
      const kind = declaration.slice(0, colon)
      const target = declaration.slice(colon + 1)
      if (colon < 1 || !target) throw Error(name + ' 的必需用处无效: ' + declaration)
      if (kind === 'template') {
        if (!target.startsWith(frontend) || !target.endsWith('.vue') || target === file) throw Error(name + ' 必须登记不同的 Vue 消费页面')
        const { descriptor, ast } = template(target)
        const code = descriptor.scriptSetup?.content || ''
        const candidates = [...imports(parseScript(target, code))].filter(([, specifier]) => importTarget(target, specifier) === file)
        if (!candidates.some(([tag]) => hasTag(ast, tag))) throw Error(target + ' 缺少 ' + name + ' 的真实模板渲染；只 import 不算')
        evidence.push({ asset: name, page: target, component: file, relation: 'script setup import + Vue template element' })
      } else if (kind === 'router-tree') {
        if (!/^\/[^/]+(?:\/[^/]+)*$/.test(target)) throw Error('router-tree 须填写不带尾斜杠的完整父路由')
        const records = getRoutes()
        const parents = records.filter(r => r.full === target && !r.redirects)
        if (parents.length !== 1 || parents[0].component !== file) throw Error(target + ' 未实际加载 ' + name)
        const parent = parents[0]
        if (!hasTag(template(file).ast, 'RouterView')) throw Error(name + ' 缺少 RouterView')
        const children = records.filter(r => !r.redirects && r.full.startsWith(target + '/'))
        if (!children.length) throw Error(target + ' 没有可验证的子页面')
        for (const child of children) {
          let cursor = child.parent
          while (cursor && cursor !== parent) cursor = cursor.parent
          if (!cursor) throw Error(child.full + ' 绕过父布局 ' + name)
          if (!child.hasComponent) continue
          if (!child.component) throw Error(child.full + ' 的子页面组件无法静态解析')
          template(child.component)
          evidence.push({ asset: name, route: child.full, page: child.component, component: file, relation: 'Vue Router parent with RouterView' })
        }
        if (!evidence.some(e => e.asset === name && e.route?.startsWith(target + '/'))) throw Error(target + ' 没有实际渲染的子页面')
      } else throw Error('未知的必需用处类型: ' + kind)
    }
  }
  const libraryComponentCount = checkRenderedLibraries(markdown, assets, source, template, getRoutes(), evidence)
  if (!evidence.length) throw Error('没有组件的可验证用处')
  const reports = checkComponentReports(rootPath, source, resolveFile, assets, evidence)
  return { passed: true, inventory, method: 'bidirectional asset declarations + Vue SFC / TypeScript AST', evidence, libraryComponentCount, reports, limitation: '核对静态模板关系；不判断业务组件重复、运行时可见性或编程式 UI 服务。' }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    const result = checkReuse()
    const out = process.env.UI_LOG_DIR
    if (out) {
      fs.mkdirSync(path.resolve(project, out), { recursive: true })
      fs.writeFileSync(path.resolve(project, out, 'ui-reuse-evidence.json'), JSON.stringify(result, null, 2) + '\n')
    }
    console.log('UI reuse PASS (' + result.evidence.length + ' rendering relationships, ' + result.reports.length + ' component reviews)')
  } catch (error) {
    console.error(error.message)
    process.exitCode = 1
  }
}

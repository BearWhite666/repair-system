import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
import { fileURLToPath } from 'node:url'

const project = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const require = createRequire(path.join(project, 'repair-web/package.json'))
const ts = require('typescript')
const { parse } = require('@vue/compiler-sfc')
const { baseParse } = require('@vue/compiler-dom')
const inventory = 'docs/ui-assets.md'
const routerFile = 'repair-web/src/router/index.ts'
const frontend = 'repair-web/src/'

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
  for (const line of markdown.split(/\r?\n/)) {
    const cells = line.trim().split('|').slice(1, -1).map(s => s.trim().replaceAll(String.fromCharCode(96), ''))
    if (cells[0] === '名称' && cells[1] === '路径') {
      if (cells[5] !== '必需用处') throw Error('UI 资产表缺少「必需用处」列')
      found = true
      continue
    }
    if (!found) continue
    if (cells.length === 0) break
    if (cells.every(c => /^:?-+:?$/.test(c))) continue
    if (cells.length !== 6) throw Error('UI 资产登记行格式无效: ' + line)
    const [name, file, , status, , declaration] = cells
    if (!name || assets.has(name) || !['未抽离', '已抽离', '已废弃'].includes(status)) throw Error('UI 资产名称重复或状态无效: ' + name)
    const usage = declaration && declaration !== '—' ? declaration.split(';').map(x => x.trim()) : []
    if (status === '已抽离' && !usage.length) throw Error(name + ' 已抽离但未声明必需用处')
    if (status !== '已抽离' && usage.length) throw Error(name + ' 未抽离或已废弃，不能声明必需用处')
    if (new Set(usage).size !== usage.length) throw Error(name + ' 必需用处重复')
    assets.set(name, { file, usage })
  }
  if (!found || !assets.size) throw Error('缺少 UI 资产登记')
  return assets
}

export function checkReuse(root = project) {
  const rootPath = fs.realpathSync(root)
  const evidence = []
  function source(relative) {
    if (path.posix.isAbsolute(relative) || relative.includes('\\') || path.posix.normalize(relative) !== relative || relative.startsWith('../')) throw Error('无效项目相对路径: ' + relative)
    const realFile = fs.realpathSync(path.resolve(rootPath, relative))
    const inside = path.relative(rootPath, realFile)
    if (inside === '..' || inside.startsWith('..' + path.sep) || path.isAbsolute(inside)) throw Error('路径不在项目内: ' + relative)
    return fs.readFileSync(realFile, 'utf8')
  }
  function template(relative) {
    const { descriptor, errors } = parse(source(relative), { filename: relative })
    if (errors.length || !descriptor.template || descriptor.template.src) throw Error('无有效内联 Vue 模板: ' + relative)
    return { descriptor, ast: baseParse(descriptor.template.content) }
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
  for (const [name, { file, usage }] of readInventory(source(inventory))) {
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
  if (!evidence.length) throw Error('没有已抽离组件的可验证用处')
  return { passed: true, inventory, method: 'asset declarations + Vue SFC / TypeScript AST', evidence, limitation: '核对声明的静态渲染关系；不判断业务组件重复或运行时可见性。' }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    const result = checkReuse()
    const out = process.env.UI_LOG_DIR
    if (out) {
      fs.mkdirSync(path.resolve(project, out), { recursive: true })
      fs.writeFileSync(path.resolve(project, out, 'ui-reuse-evidence.json'), JSON.stringify(result, null, 2) + '\n')
    }
    console.log('UI reuse PASS (' + result.evidence.length + ' rendering relationships)')
  } catch (error) {
    console.error(error.message)
    process.exitCode = 1
  }
}

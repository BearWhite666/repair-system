import fs from 'node:fs'
import path from 'node:path'
import {
  frontend, importTarget, kebab, mountedApp, parseScript, runtimeBindings,
  vueCompiler, vueTemplate, ts, webRequire,
} from './check-ui-reuse.mjs'

const { compileStyle } = vueCompiler
const { NodeTypes, parserOptions } = vueTemplate
const postcss = webRequire('postcss')
const selectorParser = webRequire('postcss-selector-parser')
const vueBuiltins = new Set(['component', 'keep-alive', 'suspense', 'teleport', 'transition', 'transition-group'])
const styleAttributes = new Set(['class', 'style', 'id', 'variant'])

const expression = text => {
  const statement = parseScript('binding.ts', '(' + text + ')').statements[0]
  return statement && ts.isExpressionStatement(statement) && ts.isParenthesizedExpression(statement.expression)
    ? statement.expression.expression : undefined
}
const stringValue = node => node && ts.isStringLiteralLike(node) ? node.text : undefined

function staticClasses(node) {
  const literal = stringValue(node)
  if (literal !== undefined) return { classes: literal, dynamic: false }
  if (node && ts.isArrayLiteralExpression(node)) {
    const parts = node.elements.map(staticClasses)
    return { classes: parts.map(part => part.classes).join(' '), dynamic: parts.some(part => part.dynamic) }
  }
  if (node && ts.isObjectLiteralExpression(node)) {
    const classes = []
    let dynamic = false
    for (const prop of node.properties) {
      if (!ts.isPropertyAssignment(prop) || !prop.name.text) dynamic = true
      else if (prop.initializer.kind === ts.SyntaxKind.TrueKeyword) classes.push(prop.name.text)
      else if (prop.initializer.kind !== ts.SyntaxKind.FalseKeyword) dynamic = true
    }
    return { classes: classes.join(' '), dynamic }
  }
  return { classes: '', dynamic: true }
}

// 仅收集可确定的 class；组件属主自身定义的有限分支用于定位可能受保护的内部元素。
function declaredClasses(node) {
  if (node && ts.isConditionalExpression(node)) {
    return [declaredClasses(node.whenTrue), declaredClasses(node.whenFalse)].join(' ')
  }
  if (node && ts.isObjectLiteralExpression(node)) {
    return node.properties.filter(ts.isPropertyAssignment).flatMap(prop => {
      if (prop.initializer.kind === ts.SyntaxKind.FalseKeyword) return []
      return prop.name.text ?? []
    }).join(' ')
  }
  return staticClasses(node).classes
}

function attributes(node, owned) {
  const attrs = new Map()
  const uncertain = new Set()
  const lines = new Map()
  function add(name, value, line) {
    attrs.set(name, name === 'class' && attrs.has(name) ? attrs.get(name) + ' ' + value : value)
    lines.set(name, line)
  }
  for (const prop of node.props) {
    if (prop.type === NodeTypes.ATTRIBUTE) {
      add(prop.name, prop.value?.content ?? '', prop.loc.start.line)
      continue
    }
    if (prop.name !== 'bind') continue
    const name = prop.arg?.isStatic && prop.arg.content
    if (!name) {
      uncertain.add('*')
      continue
    }
    const value = expression(prop.exp?.content ?? '')
    const literal = stringValue(value)
    if (literal !== undefined) add(name, literal, prop.loc.start.line)
    else if (name === 'class') {
      const result = staticClasses(value)
      add(name, owned ? declaredClasses(value) : result.classes, prop.loc.start.line)
      if (result.dynamic) uncertain.add(name)
    } else if (name === 'style' && value && ts.isObjectLiteralExpression(value)) {
      const declarations = []
      for (const item of value.properties) {
        if (ts.isPropertyAssignment(item) && item.name.text && !ts.isComputedPropertyName(item.name)) {
          // Vue 会把 camelCase 样式键映射成 CSS 属性。属性名足以判断越界。
          const key = item.name.text
          declarations.push(key.startsWith('--') ? key : key.replace(/[A-Z]/g, s => '-' + s.toLowerCase()))
        } else uncertain.add(name)
      }
      add('style-keys', declarations.join(' '), prop.loc.start.line)
    } else uncertain.add(name)
  }
  return { attrs, uncertain, lines }
}

function selectorNodes(selector) {
  return selectorParser().astSync(selector).nodes
}

function compounds(selector) {
  const groups = [[]]
  const relations = []
  for (const node of selector.nodes) {
    if (node.type === 'combinator') {
      const relation = node.value.trim()
      if (!['', '>'].includes(relation)) return null
      relations.push(relation)
      groups.push([])
    } else if (node.type !== 'comment') groups.at(-1).push(node)
  }
  return groups.every(group => group.length) ? { groups, relations } : null
}

function attributeMatches(attrs, attr) {
  if (!attrs.has(attr.attribute)) return false
  if (!attr.operator) return true
  let actual = attrs.get(attr.attribute)
  let expected = attr.value
  if (attr.insensitive) {
    actual = actual.toLowerCase()
    expected = expected.toLowerCase()
  }
  switch (attr.operator) {
    case '=': return actual === expected
    case '~=': return actual.split(/\s+/).includes(expected)
    case '|=': return actual === expected || actual.startsWith(expected + '-')
    case '^=': return !!expected && actual.startsWith(expected)
    case '$=': return !!expected && actual.endsWith(expected)
    case '*=': return !!expected && actual.includes(expected)
    default: return false
  }
}

function matchesSelector(selector, target) {
  const parts = compounds(selector)
  if (!parts) return undefined
  function matchesPart(attr, item) {
    const { attrs } = item
    switch (attr.type) {
      case 'universal': return !attr.namespace || undefined
      case 'tag': return !attr.namespace ? item.tag === attr.value.toLowerCase() : undefined
      case 'id': return attrs.get('id') === attr.value
      case 'class': return (attrs.get('class') ?? '').split(/\s+/).includes(attr.value)
      case 'attribute': return !attr.namespace ? attributeMatches(attrs, attr) : undefined
      case 'pseudo': {
        if (![':is', ':where', ':not'].includes(attr.value)) return undefined
        const matches = attr.nodes.map(node => matchesSelector(node, item))
        if (matches.includes(true)) return attr.value !== ':not'
        return matches.includes(undefined) ? undefined : attr.value === ':not'
      }
      default: return undefined
    }
  }
  function match(index, item) {
    if (!item) return false
    const terms = parts.groups[index].map(term => matchesPart(term, item))
    if (terms.includes(false)) return false
    let related = true
    if (index > 0 && parts.relations[index - 1] === '>') related = match(index - 1, item.parent)
    if (index > 0 && parts.relations[index - 1] === '') {
      const candidates = []
      for (let ancestor = item.parent; ancestor; ancestor = ancestor.parent) candidates.push(match(index - 1, ancestor))
      related = candidates.includes(true) ? true : candidates.includes(undefined) ? undefined : false
    }
    return related === false ? false : terms.includes(undefined) ? undefined : related
  }
  return match(parts.groups.length - 1, target)
}

function* elements(node, parent = null) {
  if (node.type === NodeTypes.ELEMENT) {
    const current = { node, parent, tag: node.tag.toLowerCase(), ...attributes(node, false) }
    yield current
    parent = current
  }
  for (const child of node.children ?? []) {
    if (typeof child === 'object') yield* elements(child, parent)
  }
}

function anchorNodes(ast, anchor) {
  const parsed = selectorNodes(anchor)
  if (parsed.length !== 1 || parsed[0].nodes.some(node =>
    !['tag', 'class', 'id', 'attribute'].includes(node.type) || node.namespace)) {
    throw Error('锚点须使用静态标签、ID、类或属性的单元素选择器：' + anchor)
  }
  return [...elements(ast)].filter(item => matchesSelector(parsed[0], item) === true).map(item => item.node)
}

function registeredOptions(ast, imported) {
  const result = new Map()
  for (const entry of ast.statements) {
    if (!ts.isExportAssignment(entry)) continue
    const options = ts.isCallExpression(entry.expression) ? entry.expression.arguments[0] : entry.expression
    if (!options || !ts.isObjectLiteralExpression(options)) continue
    const registration = options.properties.find(node => ts.isPropertyAssignment(node) && node.name.text === 'components')
    if (!registration || !ts.isObjectLiteralExpression(registration.initializer)) continue
    for (const field of registration.initializer.properties) {
      const bindingName = ts.isShorthandPropertyAssignment(field) ? field.name.text
        : ts.isPropertyAssignment(field) && ts.isIdentifier(field.initializer) ? field.initializer.text : null
      const source = bindingName && imported.get(kebab(bindingName))
      if (source && field.name.text) result.set(kebab(field.name.text), source)
    }
  }
  return result
}

function resolvedTag(node) {
  if (node.tag !== 'component') return { tag: node.tag }
  const property = node.props.find(p => p.type === NodeTypes.ATTRIBUTE && p.name === 'is')
  if (property) return { tag: property.value?.content, registeredOnly: true }
  const bound = node.props.find(p => p.name === 'bind' && p.arg?.content === 'is')
  const value = expression(bound?.exp?.content ?? '')
  // 字符串按运行时注册名解析，只有直接标识符引用 setup 的导入。
  return value && ts.isIdentifier(value)
    ? { tag: value.text, bindingOnly: true }
    : { tag: stringValue(value), registeredOnly: true }
}

function hasFallthrough(descriptor) {
  for (const block of [descriptor.script, descriptor.scriptSetup].filter(Boolean)) {
    let disabled = false
    function walk(node) {
      if (ts.isPropertyAssignment(node) && node.name.text === 'inheritAttrs'
        && node.initializer.kind === ts.SyntaxKind.FalseKeyword) disabled = true
      ts.forEachChild(node, walk)
    }
    walk(parseScript('attrs.ts', block.content))
    if (disabled) return false
  }
  return true
}

function propertyKeys(style) {
  return postcss.parse('x{' + style + '}').first.nodes.filter(node => node.type === 'decl').map(node => node.prop)
}

function slotName(node) {
  const slot = node.props.find(p => p.type === NodeTypes.DIRECTIVE && p.name === 'slot')
  if (!slot) return null
  return !slot.arg ? 'default' : slot.arg.isStatic ? slot.arg.content : undefined
}

function collectSlots(node, context, dynamic) {
  const slots = new Map()
  for (const child of node.children) {
    if (child.type !== NodeTypes.ELEMENT) continue
    const name = slotName(child)
    if (name === undefined) dynamic(child)
    else if (name !== null && child.tag === 'template') {
      const content = slots.get(name) ?? []
      slots.set(name, [...content, { node: child, context }])
    } else {
      const content = slots.get('default') ?? []
      slots.set('default', [...content, { node: child, context }])
    }
  }
  return slots
}

function sourceFiles(root, roots) {
  const project = fs.realpathSync(root)
  const inside = (directory, file) => {
    const relative = path.relative(directory, file)
    return relative && relative !== '..' && !relative.startsWith('..' + path.sep) && !path.isAbsolute(relative)
  }
  const permitted = roots.flatMap(item => {
    const candidate = path.resolve(project, item)
    if (!fs.existsSync(candidate)) return []
    const real = fs.realpathSync(candidate)
    if (!inside(project, real) || !fs.statSync(real).isDirectory()) throw Error('UI 源根须为项目内目录：' + item)
    return [real]
  })
  return file => {
    const candidate = path.join(project, file)
    if (!fs.existsSync(candidate) || !fs.statSync(candidate).isFile()) return null
    const real = fs.realpathSync(candidate)
    return inside(project, real) && permitted.some(directory => inside(directory, real)) ? real : null
  }
}

/** 按页面实际模板渲染关系核验组件采用和受保护样式。 */
export function checkUIRule({ root, rule, page, scope, exceptions, assets, sourceRoots }) {
  const issues = []
  const warnings = []
  const seen = new Set()
  const report = (list, code, file, line, message) => {
    line ??= 1
    message = message.replace(/\s+/g, ' ').trim()
    const key = JSON.stringify([code, file, line, message])
    if (seen.has(key)) return
    seen.add(key)
    list.push({ path: file, line, code, message })
  }
  const issue = (code, file, line, message) => report(issues, code, file, line, message)
  const warn = (code, file, line, message) => report(warnings, code, file, line, message)
  const filePath = sourceFiles(root, sourceRoots)
  const source = file => {
    const found = filePath(file)
    if (!found) throw Error('源码不在 UI 源根内或不存在：' + file)
    return fs.readFileSync(found, 'utf8')
  }
  const required = assets.get(rule.requiredComponent)
  const forbidden = rule.forbiddenComponents.map(id => assets.get(id))
  const protectedStyles = rule.protectedStyles.map(style => ({
    selector: style.selector, properties: style.properties, nodes: selectorNodes(style.selector),
  }))
  const protectedVariables = new Set(rule.protectedVariables)
  const styleCheck = protectedStyles.length > 0 || protectedVariables.size > 0
  const files = new Map()
  let plugins
  const globalLibraries = () => plugins ??= mountedApp(source).plugins

  function readVue(file) {
    if (files.has(file)) return files.get(file)
    const { descriptor, errors } = vueCompiler.parse(source(file), { filename: file })
    if (errors.length || descriptor.template?.src || !descriptor.template?.ast || descriptor.template.lang) {
      throw Error('无法解析内联 Vue 模板：' + file + ' ' + errors.map(error => error.message ?? error).join('；'))
    }
    const scripts = [descriptor.script, descriptor.scriptSetup].filter(Boolean).map(block => parseScript(file, block.content))
    if (scripts.some(ast => ast.parseDiagnostics.length)) throw Error('无法解析组件脚本：' + file)
    if (descriptor.script?.src) throw Error('无法核验外部 Vue 脚本：' + file)
    const registered = descriptor.script ? registeredOptions(scripts[0], runtimeBindings(scripts[0])) : new Map()
    const setup = descriptor.scriptSetup ? runtimeBindings(scripts.at(-1)) : new Map()
    const values = {
      file, descriptor, ast: descriptor.template.ast, registered, setup,
      imports: scripts.flatMap(ast => ast.statements.filter(ts.isImportDeclaration).map(node => node.moduleSpecifier.text)),
      fallthrough: hasFallthrough(descriptor),
      marker: 'data-v-ui-' + files.size,
    }
    files.set(file, values)
    return values
  }

  function component(file, { tag, registeredOnly, bindingOnly }, node, active) {
    const normalized = kebab(tag)
    const { registered, setup } = readVue(file)
    const binding = registeredOnly ? registered.get(normalized)
      : setup.get(normalized) ?? (!bindingOnly && registered.get(normalized))
    if (bindingOnly && binding?.local !== tag) return null
    const known = [required, ...forbidden]
    if (!binding) {
      if (!active) return null
      const candidates = known.filter(asset => asset.library && kebab(asset.name) === normalized)
      if (!candidates.length) return null
      try {
        const matches = candidates.filter(asset => globalLibraries().has(asset.library))
        if (matches.length !== 1) throw Error('请核对全局注册或显式导入实际组件')
        return { library: matches[0].library, name: matches[0].name }
      } catch (error) {
        issue('component-registration-unresolved', file, loc(node), '无法确认 ' + tag + ' 的组件来源：' + error.message)
        return null
      }
    }
    const target = importTarget(file, binding.pkg)
    if (target?.endsWith('.vue') || (target && filePath(target + '.vue'))) {
      if (binding.api !== 'default') throw Error('无法将具名导出认定为 Vue 默认组件：' + binding.local)
      const actual = target.endsWith('.vue') ? target : target + '.vue'
      if (!filePath(actual)) throw Error('无法读取已渲染组件：' + actual)
      return { path: actual }
    }
    return { library: binding.pkg, name: binding.api }
  }
  const sameAsset = (resolved, asset) => resolved && (
    asset.library ? resolved.library === asset.library && resolved.name === asset.name : resolved.path === asset.path)
  if (rule.allowedVariants.length) {
    if (required.path) {
      const { descriptor } = readVue(required.path)
      try {
        const bindings = vueCompiler.compileScript(descriptor, { id: 'ui-rule-variants' }).bindings
        if (bindings.variant !== 'props') {
          issue('variant-interface', required.path, 1, '允许的变体须对应属主实际声明的 variant 属性')
        }
      } catch (error) {
        issue('variant-interface', required.path, 1, '无法核验属主的 variant 接口：' + error.message)
      }
    } else {
      warn('variant-interface-unresolved', scope.path, 1, '未解析第三方组件的 variant 接口')
    }
  }
  const scopeAst = readVue(scope.path).ast
  const anchors = scope.kind === 'region' ? anchorNodes(scopeAst, scope.anchor) : []
  if (scope.kind === 'region' && anchors.length !== 1) {
    issue('scope-anchor', scope.path, anchors[0]?.loc.start.line ?? 1, '区域锚点须唯一匹配真实模板元素：' + scope.anchor)
    return { issues, warnings }
  }
  const anchor = anchors[0]
  const bypasses = new Map()
  const activeAnchors = new Set()
  let reachedScope = false
  let reachedAnchor = false
  let adopted = scope.kind === 'file' && required.path === page.path && scope.path === page.path
  const dom = []
  const owners = []
  const rendered = new Set()
  const fragmentRoots = new WeakSet()
  const dynamicSites = new Set()
  const dynamic = (file, node, message) => {
    const key = file + ':' + message
    if (dynamicSites.has(key)) return
    dynamicSites.add(key)
    warn('dynamic-ui', file, loc(node), message)
  }
  const loc = node => node.loc.start.line

  function conditionalDirective(node) {
    return node.props.find(prop => prop.type === NodeTypes.DIRECTIVE && ['if', 'else-if', 'else'].includes(prop.name))
  }

  function expand(nodes, context, parent) {
    const roots = []
    let groups = 0
    let branch = null
    let expandedFragment = false
    for (const node of nodes) {
      if (node.type !== NodeTypes.ELEMENT) {
        if ((node.type === NodeTypes.TEXT && node.content.trim()) || node.type === NodeTypes.INTERPOLATION) {
          groups += 1
          branch = null
        }
        continue
      }
      const directive = conditionalDirective(node)
      if (directive?.name === 'else-if' || directive?.name === 'else') {
        if (branch?.certain) continue
      } else {
        groups += 1
        branch = directive ? { certain: false } : null
      }
      const value = directive?.exp?.content.trim()
      if (value === 'false') continue
      if (branch && (value === 'true' || directive?.name === 'else')) branch.certain = true
      const children = render(node, context, parent)
      if (fragmentRoots.has(children)) expandedFragment = true
      roots.push(...children)
    }
    if (groups > 1 || expandedFragment) fragmentRoots.add(roots)
    return roots
  }

  function render(node, input, parent) {
    if (node.type !== NodeTypes.ELEMENT) return []
    const { file, lineage, slots } = input
    if (file === scope.path && node === anchor) reachedAnchor = true
    const active = input.active || (file === scope.path && (scope.kind === 'file' || node === anchor))
    if (active && file === scope.path) activeAnchors.add(node)
    const context = { ...input, active }
    const data = attributes(node, !!context.owner)
    const resolution = resolvedTag(node)
    const { tag } = resolution
    if (!tag) {
      if (active) dynamic(file, node, '动态组件来源无法静态确定，请核对实际渲染和受保护样式')
      return []
    }
    if (tag === 'template') return expand(node.children, context, parent)
    if (tag === 'slot') {
      const name = data.attrs.get('name') ?? 'default'
      if (data.uncertain.has('name')) {
        if (active) dynamic(file, node, '动态插槽名称无法静态确定')
        return []
      }
      const supplied = slots.get(name)
      if (!supplied) return expand(node.children, context, parent)
      const roots = expand(supplied.map(entry => entry.node), supplied[0]?.context ?? context, parent)
      for (const item of roots) item.attrs.set(readVue(file).marker + '-s', '')
      return roots
    }
    if (vueBuiltins.has(kebab(tag))) {
      if (kebab(tag) === 'teleport' && active && styleCheck) dynamic(file, node, 'Teleport 的外部祖先样式无法静态确认')
      return expand(node.children, context, kebab(tag) === 'teleport' ? null : parent)
    }
    const native = parserOptions.isNativeTag(tag)
    const resolved = native ? null : component(file, resolution, node, active)
    const isRequired = sameAsset(resolved, required) && (active ||
      (scope.kind === 'file' && resolved.path === scope.path))
    if (isRequired) {
      adopted = true
      if (styleCheck && resolved.library) warn('library-style-unresolved', file, loc(node), '第三方属主组件内部 DOM 未静态展开：' + required.id)
    }
    if (active && !context.owner) {
      for (const asset of forbidden) {
        if (!sameAsset(resolved, asset)) continue
        const key = file + ':' + node.loc.start.offset + ':' + asset.id
        bypasses.set(key, { key, file, node, asset })
      }
    }
    if (isRequired && rule.allowedVariants.length > 0) {
      const variant = data.attrs.get('variant')
      if (variant != null && !rule.allowedVariants.includes(variant)) {
        issue('variant-forbidden', file, data.lines.get('variant'), '使用允许的组件变体：' + rule.allowedVariants.join('、'))
      }
      if (data.uncertain.has('variant') || data.uncertain.has('*')) dynamic(file, node, '动态组件变体无法静态确定')
    }
    if (styleCheck && active && !context.owner && [...data.uncertain].some(key => styleAttributes.has(key) || key === '*')) {
      dynamic(file, node, '动态 class、style 或透传属性无法完整核验')
    }
    if (resolved?.path) {
      if (lineage.includes(resolved.path)) {
        if (active) dynamic(file, node, '递归组件的进一步渲染无法静态展开：' + resolved.path)
        return []
      }
      const own = isRequired ? { roots: [], file: resolved.path } : context.owner
      const children = enter(resolved.path, {
        ...context, owner: own, slots: collectSlots(node, context, child => {
          if (active) dynamic(file, child, '动态插槽名称无法静态确定')
        }), lineage,
      }, parent)
      if (!fragmentRoots.has(children)) {
        for (const item of children) {
          item.attrs.set(readVue(file).marker, '')
          if (!readVue(resolved.path).fallthrough) continue
          for (const [key, value] of data.attrs) {
            if (key === 'style' || key === 'style-keys') continue
            if (key === 'class' && item.attrs.has(key)) item.attrs.set(key, item.attrs.get(key) + ' ' + value)
            else item.attrs.set(key, value)
          }
          item.inline.push({ file, data })
        }
      } else if (styleCheck && active && !context.owner && (data.attrs.has('style') || data.attrs.has('class') || data.attrs.has('style-keys'))) {
        dynamic(file, node, '多根组件的 class 或 style 透传无法静态确定')
      }
      if (isRequired) {
        own.roots = children
        owners.push(own)
      }
      return children
    }
    if (!native) {
      if (active && !resolved && !tag.startsWith('el-') && !['RouterLink', 'RouterView'].includes(tag)) {
        dynamic(file, node, '组件来源未静态展开：' + tag)
      }
      if (styleCheck && context.owner) {
        const key = file + ':library-dom'
        if (!dynamicSites.has(key)) {
          dynamicSites.add(key)
          warn('library-dom-unresolved', file, loc(node), '属主结构内的外部组件 DOM 未静态展开')
        }
      }
      for (const content of collectSlots(node, context, child => {
        if (active) dynamic(file, child, '动态插槽名称无法静态确定')
      }).values()) {
        expand(content.map(entry => entry.node), context, parent)
      }
      return []
    }
    const item = { tag: tag.toLowerCase(), parent, file, line: loc(node), attrs: data.attrs, active, owner: context.owner, inline: [{ file, data }] }
    item.attrs.set(readVue(file).marker, '')
    dom.push(item)
    expand(node.children, context, item)
    return [item]
  }

  function enter(file, context, parent) {
    const record = readVue(file)
    rendered.add(file)
    if (file === scope.path) reachedScope = true
    return expand(record.ast.children, { ...context, file, lineage: [...context.lineage, file] }, parent)
  }

  const initialOwner = adopted ? { roots: [], file: required.path } : null
  const pageRoots = enter(page.path, { active: false, owner: initialOwner, lineage: [], slots: new Map() }, null)
  if (initialOwner) {
    initialOwner.roots = pageRoots
    owners.push(initialOwner)
  }
  if (!reachedScope || (anchor && !reachedAnchor)) {
    issue('scope-unreachable', scope.path, anchor ? loc(anchor) : 1, '区域不在登记页面的实际渲染依赖中')
    return { issues, warnings }
  }
  if (rule.requireUsage !== false && !adopted) {
    issue('component-required', scope.path, anchor ? loc(anchor) : 1, '在约束范围内实际渲染正式组件 ' + required.id)
  }
  for (const exception of exceptions) {
    const matches = anchorNodes(scopeAst, exception.anchor).filter(node => activeAnchors.has(node))
    const target = matches.length === 1 && [...bypasses.values()].find(entry =>
      entry.file === scope.path && entry.node === matches[0] && entry.asset.id === exception.component)
    if (target) bypasses.delete(target.key)
    else issue('exception-target', scope.path, matches[0] ? loc(matches[0]) : 1, '例外须唯一定位本范围内真实渲染的禁止组件：' + exception.anchor)
  }
  for (const { file, node, asset } of bypasses.values()) {
    issue('component-forbidden', file, loc(node), '使用 ' + required.id + ' 代替直接渲染 ' + asset.id)
  }
  if (!styleCheck) return { issues, warnings }

  const targets = dom.filter(node => node.owner && node.active)
  const protectedTargets = protectedStyles.map(style => {
    const matches = targets.filter(target => style.nodes.some(selector => matchesSelector(selector, target) === true))
    if (owners.length && !matches.length) {
      issue('style-target-unverified', required.path ?? scope.path, 1, '无法在属主模板验证受保护选择器：' + style.selector)
    }
    return { ...style, matches }
  })
  const variableTargets = new Set()
  for (const owner of owners) {
    for (const node of owner.roots) {
      for (let affected = node; affected; affected = affected.parent) variableTargets.add(affected)
    }
  }
  for (const node of targets) variableTargets.add(node)
  const properties = new Set(protectedStyles.flatMap(style => style.properties.map(prop => prop.toLowerCase())))
  function findings(file, line, property, matches, authoredBy, label) {
    if (protectedVariables.has(property) && [...variableTargets].some(target => target.owner?.file !== authoredBy && matches(target))) {
      issue('protected-variable', file, line, '移除对组件局部变量 ' + property + ' 的外部覆盖（' + label + '）')
    }
    if (property === 'all' || properties.has(property.toLowerCase())) {
      for (const target of protectedTargets) {
        if (property !== 'all' && !target.properties.some(prop => prop.toLowerCase() === property.toLowerCase())) continue
        if (target.matches.some(node => node.owner.file !== authoredBy && matches(node))) {
          issue('protected-style', file, line, '移除对 ' + target.selector + ' 的 ' + property + ' 外部覆盖（' + label + '）')
        }
      }
    }
  }
  for (const node of new Set([...targets, ...variableTargets])) {
    for (const { file, data } of node.inline) {
      try {
        const keys = [...propertyKeys(data.attrs.get('style') ?? ''), ...(data.attrs.get('style-keys') ?? '').split(' ').filter(Boolean)]
        for (const key of keys) findings(file, data.lines.get('style') ?? data.lines.get('style-keys'), key, target => target === node, file, '行内 style')
      } catch (error) {
        issue('css-parse', file, data.lines.get('style'), '无法解析行内 CSS：' + error.reason)
      }
    }
  }

  const processedStyles = new Set()
  function css(content, file, baseLine, authoredBy, marker, ancestors = []) {
    if (ancestors.includes(file)) return
    let ast
    try {
      ast = postcss.parse(content, { from: file })
    } catch (error) {
      issue('css-parse', file, baseLine + (error.line ?? 1) - 1, '无法解析 CSS：' + error.reason)
      return
    }
    ast.walkAtRules('import', at => {
      const linked = /^(['"])([^'"]+)\1|^url\(\s*(['"]?)([^'")\s]+)\3\s*\)/.exec(at.params)
      const target = linked && importTarget(file, linked[2] ?? linked[4])
      if (target && target.endsWith('.css') && filePath(target)) {
        css(source(target), target, 1, authoredBy, marker, [...ancestors, file])
      } else warn('css-import-unresolved', file, baseLine + at.source.start.line - 1, '外部 CSS 导入无法核验：' + at.params)
    })
    ast.walkDecls(decl => {
      const key = decl.prop
      if (key !== 'all' && !protectedVariables.has(key) && !properties.has(key.toLowerCase())) return
      if (decl.parent.type !== 'rule') return
      const cssRule = decl.parent
      const line = baseLine + decl.source.start.line - 1
      const selector = cssRule.selector
      try {
        for (let parent = cssRule.parent; parent; parent = parent.parent) {
          if (parent.type === 'rule') {
            warn('css-selector-unresolved', file, line, '嵌套 CSS 选择器未展开：' + selector)
            return
          }
          if (parent.type === 'atrule' && parent.name.endsWith('keyframes')) return
        }
        const parsed = marker ? compileStyle({ source: selector + '{}', filename: file, id: marker, scoped: true }) : null
        if (parsed?.errors.length) throw parsed.errors[0]
        const compiledSelector = parsed ? postcss.parse(parsed.code).first.selector : selector
        const selectors = selectorNodes(compiledSelector)
        const relevant = protectedVariables.has(key) ? variableTargets
          : protectedTargets.filter(target => key === 'all' || target.properties.some(prop => prop.toLowerCase() === key.toLowerCase()))
            .flatMap(target => target.matches)
        if ([...relevant].some(target => selectors.some(node => matchesSelector(node, target) === undefined))) {
          warn('css-selector-unresolved', file, line, '选择器依赖无法静态确认的结构或状态：' + selector)
        }
        findings(file, line, key, target => selectors.some(node => matchesSelector(node, target) === true), authoredBy, selector)
      } catch (error) {
        issue('css-selector-parse', file, line, '无法解析 CSS 选择器 ' + selector + '：' + error.message)
      }
    })
  }

  function localStyles(file) {
    if (processedStyles.has(file)) return
    processedStyles.add(file)
    const record = files.get(file)
    if (!record) return
    for (const block of record.descriptor.styles) {
      const line = block.loc.start.line
      if (block.lang && block.lang !== 'css') {
        issue('css-language', file, line, '未配置该样式语言的解析能力：' + block.lang)
        continue
      }
      if (block.module) {
        warn('css-module-unresolved', file, line, 'CSS Modules 编译后的类名未静态展开')
        continue
      }
      const marker = block.scoped ? record.marker : null
      if (!block.src) css(block.content, file, line, file, marker)
      else {
        const target = importTarget(file, block.src)
        if (!target || !filePath(target)) issue('css-source-unresolved', file, line, '无法读取本地样式：' + block.src)
        else css(source(target), target, 1, file, marker)
      }
    }
  }
  function scriptStyles(from, imports) {
    for (const specifier of imports) {
      const target = importTarget(from, specifier)
      if (!target || processedStyles.has(target) || !target.endsWith('.css')) continue
      processedStyles.add(target)
      if (!filePath(target)) issue('css-source-unresolved', from, 1, '无法读取导入样式：' + specifier)
      else css(source(target), target, 1, from, null)
    }
  }
  for (const file of rendered) {
    if (file !== required.path) localStyles(file)
    scriptStyles(file, files.get(file).imports)
  }
  const main = frontend + 'main.ts'
  if (filePath(main)) {
    const imports = parseScript(main, source(main)).statements.filter(ts.isImportDeclaration).map(node => node.moduleSpecifier.text)
    scriptStyles(main, imports)
  }
  return { issues, warnings }
}

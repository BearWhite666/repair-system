import path from 'node:path'
import {pathToFileURL} from 'node:url'
import {readResourceIndex} from './design-index.mjs'
import {
  checkedPath, componentRows, markdownMarkers, pageRuleDeclarations, parseRuleJSON, resourceContext,
  ResourceError, ruleRoutePages, safeRelative,
} from './ui-resource-data.mjs'

const adapterPath = 'scripts/ui-rule-adapter.mjs'
const idPattern = /^[a-z0-9]+(?:-[a-z0-9]+)*$/
const cssProperty = /^-?[a-z][a-z0-9-]*$/
const cssVariable = /^--[\w\u0080-\uffff-]+$/
const isText = value => typeof value === 'string' && !!value.trim() &&
  value === value.trim() && !/[\u0000-\u001f]/.test(value)
const hasKeys = (value, keys) => value !== null && typeof value === 'object' &&
  !Array.isArray(value) && Object.keys(value).every(key => keys.includes(key))
const distinct = values => new Set(values).size === values.length
const validList = (values, predicate) => Array.isArray(values) && values.every(predicate) && distinct(values)
const isRuleId = value => isText(value) && value.length <= 100 && idPattern.test(value)

function diagnostic(code, source, message, ruleId) {
  return {code,...source,message,...(ruleId ? {ruleId} : {})}
}

function validateRule(rule) {
  if (!hasKeys(rule, ['id','requiredComponent','forbiddenComponents','protectedStyles','protectedVariables','allowedVariants','requireUsage']) ||
      !isRuleId(rule.id) || !isText(rule.requiredComponent)) {
    return '规则必须声明有效 id 和正式组件 requiredComponent，并使用约定字段。'
  }
  const {forbiddenComponents = [], protectedStyles = [], protectedVariables = [], allowedVariants = [], requireUsage = true} = rule
  if (typeof requireUsage !== 'boolean' || !validList(forbiddenComponents,isText) ||
      forbiddenComponents.includes(rule.requiredComponent) || !validList(protectedVariables,value => isText(value) && cssVariable.test(value)) ||
      !validList(allowedVariants,isText)) return '规则的组件、变量、变体或 requireUsage 字段无效。'
  if (!Array.isArray(protectedStyles) || protectedStyles.some(style =>
    !hasKeys(style,['selector','properties']) || !isText(style.selector) ||
    !validList(style.properties,value => isText(value) && cssProperty.test(value)) || !style.properties.length) ||
    !distinct(protectedStyles.map(style => style.selector))) {
    return 'protectedStyles 必须声明不重复的选择器及其非空 CSS 属性列表。'
  }
  if (!requireUsage && !protectedStyles.length && !protectedVariables.length) {
    return 'requireUsage 为 false 时必须声明受保护的样式或变量。'
  }
  return null
}

function readRules(ctx) {
  const rules = new Map(), issues = [], seen = new Set()
  for (const {text,source} of markdownMarkers(ctx,ctx.ui.design,'ui-rule')) {
    let rule
    try {
      const match = text.match(/^ {0,3}<!--[ \t]*ui-rule:[ \t]*(\{.*\})[ \t]*-->[ \t]*$/)
      if (!match || match[1].includes('-->')) throw new Error('请使用独立单行 ui-rule 注释。')
      rule = parseRuleJSON(match[1])
    } catch (error) {
      issues.push(diagnostic('invalid-ui-rule',source,error.message))
      continue
    }
    if (isRuleId(rule.id)) {
      if (seen.has(rule.id)) {
        issues.push(diagnostic('duplicate-ui-rule',source,'规则 ID 必须唯一。',rule.id))
        rules.delete(rule.id)
        continue
      }
      seen.add(rule.id)
    }
    const invalid = validateRule(rule)
    if (invalid) issues.push(diagnostic('invalid-ui-rule',source,invalid,isRuleId(rule.id) ? rule.id : undefined))
    else rules.set(rule.id,{
      requireUsage:true,forbiddenComponents:[],protectedStyles:[],protectedVariables:[],
      allowedVariants:[],...rule,source,
    })
  }
  return {rules,issues}
}

export function ruleDetails(ctx, id) {
  const {rules,issues} = readRules(ctx)
  if (issues.length) {
    const issue = issues.find(entry => entry.ruleId === id) || issues[0]
    throw new ResourceError(issue.code,issue.message,issue)
  }
  const rule = rules.get(id)
  if (!rule) throw new ResourceError('not-found','未定位到指定 UI 规则：'+id)
  return rule
}

function validateScope(scope) {
  return hasKeys(scope,['kind','path','anchor']) && safeRelative(scope.path) && (
    scope.kind === 'file' && !Object.hasOwn(scope,'anchor') ||
    scope.kind === 'region' && isText(scope.anchor)
  )
}

function validateException(exception, rule) {
  return hasKeys(exception,['anchor','component','reason']) && isText(exception.anchor) &&
    rule.forbiddenComponents.includes(exception.component) && isText(exception.reason)
}

function validateReference(reference) {
  return hasKeys(reference,['id','scope','exceptions']) && isRuleId(reference.id) &&
    validateScope(reference.scope) && (!Object.hasOwn(reference,'exceptions') || Array.isArray(reference.exceptions))
}

function synchronous(result) {
  if (result && typeof result.then === 'function') {
    void Promise.resolve(result).catch(() => {})
    throw new Error('适配器必须同步返回')
  }
  return result
}

function resolvePage(ctx, fact, adapter) {
  const {routeSources = [],sourceRoots} = ctx.ui
  if (typeof adapter?.resolveRulePage !== 'function' || !routeSources.length) {
    throw new Error('该框架需要适配器导出同步函数 resolveRulePage，并登记路由源码。')
  }
  for (const ref of routeSources) checkedPath(ctx.root,ref,{roots:sourceRoots})
  const page = synchronous(adapter.resolveRulePage({root:ctx.root,id:fact.id,routeSources,sourceRoots}))
  if (!hasKeys(page,['path','route']) || !isText(page.route) ||
      Object.hasOwn(fact,'path') && fact.path !== page.path) {
    throw new Error('无法唯一定位页面路由，或页面声明路径与实际路由冲突。')
  }
  checkedPath(ctx.root,page.path,{roots:sourceRoots})
  return {id:fact.id,...page}
}

function collectApplications(ctx, rules, declarations, issues, {customRoutes,adapter,adapterError}) {
  const applications = []
  const pages = !customRoutes && declarations.some(({fact}) => fact?.rules?.length) ? ruleRoutePages(ctx) : new Map()
  for (const {fact,source,unique} of declarations) {
    if (!unique || !Array.isArray(fact.rules)) {
      issues.push(diagnostic('invalid-ui-rule-reference',source,'页面规则需要唯一、有效的 ui-page 声明及 rules 数组。'))
      continue
    }
    const scopes = new Set()
    let page = pages.get(fact.id)
    for (const reference of fact.rules) {
      if (!validateReference(reference)) {
        issues.push(diagnostic('invalid-ui-rule-reference',source,'页面规则需提供有效的 id、scope 和可选 exceptions 数组。'))
        continue
      }
      const {id,scope,exceptions = []} = reference
      const rule = rules.get(id)
      if (!rule) {
        issues.push(diagnostic('unknown-ui-rule',source,'页面引用没有对应的唯一有效规则定义。',id))
        continue
      }
      const key = JSON.stringify([id,scope.kind,scope.path,scope.anchor])
      if (scopes.has(key)) {
        issues.push(diagnostic('duplicate-ui-rule-reference',source,'同一规则及源码范围只能引用一次。',id))
        continue
      }
      scopes.add(key)
      const sourceRoots = ctx.ui.sourceRoots || []
      if (customRoutes && !page && sourceRoots.length) {
        try {
          if (adapterError) throw adapterError
          page = resolvePage(ctx,fact,adapter)
        } catch (error) {
          issues.push(diagnostic('unresolved-ui-rule-page',source,error.message,id))
          continue
        }
      }
      if (!page || !sourceRoots.length) {
        issues.push(diagnostic('unresolved-ui-rule-page',source,'必须从已登记路由唯一定位页面源码，并登记 UI 源根。',id))
        continue
      }
      try { checkedPath(ctx.root,scope.path,{roots:sourceRoots}) }
      catch (error) {
        if (!(error instanceof ResourceError)) throw error
        issues.push(diagnostic('invalid-ui-rule-scope',source,scope.path+'：'+error.message,id))
        continue
      }
      if (exceptions.some(exception => !validateException(exception,rule)) ||
          !distinct(exceptions.map(({anchor,component}) => JSON.stringify([anchor,component])))) {
        issues.push(diagnostic('invalid-ui-rule-exception',source,'例外须唯一声明锚点、该规则禁止的组件及理由。',id))
        continue
      }
      applications.push({rule,page,scope,exceptions,source})
    }
  }
  return applications
}

function resolveAssets(ctx, rules, issues) {
  if (!rules.size) return new Map()
  const assets = new Map(componentRows(ctx).map(asset => [asset.id,asset]))
  for (const rule of rules.values()) {
    for (const id of [rule.requiredComponent,...rule.forbiddenComponents]) {
      const asset = assets.get(id)
      try {
        if (!asset || /废弃|deprecated/i.test(asset.status)) throw new Error('组件必须是活跃正式资产')
        if (!asset.library) {
          if (!ctx.ui.sourceRoots?.length) throw new Error('项目组件需要已登记的 UI 源根')
          checkedPath(ctx.root,asset.path,{roots:ctx.ui.sourceRoots})
        }
      } catch (error) {
        issues.push(diagnostic('unresolved-ui-rule-component',rule.source,id+'：'+error.message,rule.id))
      }
    }
  }
  return assets
}

function adapterDiagnostic(entry) {
  return hasKeys(entry,['path','line','message','code']) && safeRelative(entry.path) &&
    Number.isSafeInteger(entry.line) && entry.line >= 1 && isText(entry.message) && isText(entry.code)
}

async function loadAdapter(ctx) {
  try { return {adapter:await import(pathToFileURL(checkedPath(ctx.root,adapterPath)))} }
  catch (error) {
    return {adapterError:new Error('无法加载 UI 规则适配器 '+adapterPath+'：'+error.message)}
  }
}

function runAdapter(ctx, applications, assets, issues, warnings, {adapter,adapterError}) {
  const checkUIRule = adapter?.checkUIRule
  if (typeof checkUIRule !== 'function') {
    for (const {rule,source} of applications) {
      issues.push(diagnostic('unavailable-ui-rule-adapter',source,
        adapterError?.message || 'UI 规则适配器需具名导出同步函数 checkUIRule。',rule.id))
    }
    return 0
  }
  for (const {rule,page,scope,exceptions,source} of applications) {
    try {
      const result = synchronous(checkUIRule({root:ctx.root,rule,page,scope,exceptions,assets,sourceRoots:ctx.ui.sourceRoots}))
      if (!Array.isArray(result?.issues) || !Array.isArray(result?.warnings) ||
          [...result.issues,...result.warnings].some(entry => !adapterDiagnostic(entry))) {
        throw new Error('checkUIRule 返回无效诊断')
      }
      issues.push(...result.issues.map(entry => ({...entry,ruleId:rule.id})))
      warnings.push(...result.warnings.map(entry => ({...entry,ruleId:rule.id})))
    } catch (error) {
      issues.push(diagnostic('unresolved-ui-rule',source,'无法完成源码校验：'+error.message,rule.id))
    }
  }
  return applications.length
}

export async function checkUIRules(root = process.cwd()) {
  root = path.resolve(root)
  const index = readResourceIndex(root)
  const issues = [], warnings = []
  const skip = (reason) => ({status:'ok',issues,warnings,checked:0,skipped:reason})
  if (index.issues.length) return {status:'gap',issues:index.issues.map(message =>
    diagnostic('invalid-index',{path:index.indexFile},message)),warnings,checked:0}
  if (index.format !== 'v2' || index.ui.mode === 'none') return skip('ui-rules-not-applicable')

  let checked = 0
  try {
    const ctx = resourceContext(root, () => index)
    const {rules,issues:definitionIssues} = readRules(ctx)
    const declarations = pageRuleDeclarations(ctx)
    issues.push(...definitionIssues)
    if (!rules.size && !declarations.length && !issues.length) return skip('no-ui-rules')
    const assets = resolveAssets(ctx,rules,issues)
    const customRoutes = !!ctx.ui.framework && ctx.ui.framework.toLowerCase() !== 'vue'
    const adapter = customRoutes && !issues.length && declarations.some(({fact}) => Array.isArray(fact?.rules) && fact.rules.length)
      ? await loadAdapter(ctx) : {}
    const applications = collectApplications(ctx,rules,declarations,issues,{customRoutes,...adapter})
    if (!issues.length && applications.length) {
      checked = runAdapter(ctx,applications,assets,issues,warnings,customRoutes ? adapter : await loadAdapter(ctx))
    }
  } catch (error) {
    if (!(error instanceof ResourceError)) throw error
    const {path:indexPath,line} = error.details || {}
    issues.push(diagnostic(error.code,{path:indexPath || index.indexFile,...(line ? {line} : {})},error.message))
  }
  const uniqueWarnings = [...new Map(warnings.map(w => [JSON.stringify(w), w])).values()]
  return {status:issues.length ? 'gap' : 'ok',issues,warnings:uniqueWarnings,checked}
}

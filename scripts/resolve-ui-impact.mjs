import fs from 'node:fs'
import path from 'node:path'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { createRequire } from 'node:module'
const require = createRequire(new URL('../repair-web/package.json',import.meta.url))
const ts = require('typescript')
const {parse:parseSfc} = require('@vue/compiler-sfc')
import { npmRuntimeProjection } from '../.agents/skills/sdlc-workflow/scripts/ui-source-scope.mjs'

const features = {
  auth: ['auth'], category: ['category'], users: ['users'],
  dispatch: ['dispatch','production-emergency','hazard-auto-confirm','emergency-photos'],
  progress: ['progress','profile-orders'], report: ['report','emergency-photos','hazard-auto-confirm'],
  notification: ['notification','profile-orders'], task: ['task-management','notification'],
}
export function changes(root, {UI_BASE_REF, GITHUB_REF} = process.env) {
  const git = (...args) => execFileSync('git',args,{cwd:root,encoding:'utf8',stdio:['ignore','pipe','pipe']})
  const tryGit = (...args) => { try { return git(...args).trim() } catch { return undefined } }
  const branch = tryGit('symbolic-ref','--short','HEAD') || GITHUB_REF?.replace(/^refs\/heads\//,'')
  const head = git('rev-parse','HEAD').trim()
  let base = UI_BASE_REF?.trim()
  if (!base) {
    if (!branch || ['main','master'].includes(branch)) throw Error('Main or detached HEAD needs a previous accepted UI baseline')
    const remotes = git('remote').trim().split(/\r?\n/).filter(Boolean)
    const defaults = [...new Set(remotes.flatMap(remote => {
      const target = tryGit('symbolic-ref','--short','refs/remotes/'+remote+'/HEAD')
      return target ? [target] : ['main','master'].map(b=>remote+'/'+b).filter(r=>tryGit('rev-parse','--verify',r+'^{commit}'))
    }))]
    if (new Set(defaults.map(r=>tryGit('rev-parse','--verify',r+'^{commit}'))).size > 1)
      throw Error('Conflicting remote target branches; specify UI_BASE_REF')
    base = defaults[0] || ['main','master'].find(r=>tryGit('rev-parse','--verify','refs/heads/'+r+'^{commit}'))
    if (!base) throw Error('Missing target branch; specify UI_BASE_REF')
  }
  if (!/^[A-Za-z0-9][A-Za-z0-9_./-]*$/.test(base)) throw Error('Invalid baseline')
  const ref = git('merge-base',base,'HEAD').trim()
  if (UI_BASE_REF?.trim() && (!branch || ['main','master'].includes(branch)) && ref !== git('rev-parse','--verify',base+'^{commit}').trim())
    throw Error('Main acceptance baseline must be an ancestor of HEAD')
  if (UI_BASE_REF?.trim() && ref === head) throw Error('Baseline equals HEAD; cannot prove historical acceptance scope')
  const files = (git('diff','--name-only','--no-renames','-z',ref,'--') +
    git('ls-files','--others','--exclude-standard','-z')).split('\0').filter(Boolean)
  if (ref === head && files.length === 0) throw Error('No verifiable historical difference; run all')
  // 只有测试脚本字段可单独排除。依赖、构建入口和无法读取的清单均扩大复验。
  if (files.includes('repair-web/package.json')) {
    if (npmRuntimeProjection(Buffer.from(git('show',ref+':repair-web/package.json'))) ===
        npmRuntimeProjection(fs.readFileSync(path.join(root,'repair-web/package.json'))))
      files.splice(files.indexOf('repair-web/package.json'),1)
  }
  return files
}

// 历史登记和真实 import 的反向闭包取并集；新入口、删除、动态或未登记的依赖不猜测范围。
export function affected(root, files) {
  const consumers = new Map()
  const add = (k,f) => { if (!consumers.has(k)) consumers.set(k,new Set()); consumers.get(k).add(f) }
  const archive = path.join(root,'.BearWhite/sdlc-workflow/build/archive')
  // Startup, route guards and actual layout components share their static and side-effect
  // imports. Lazy leaf route pages remain feature-scoped.
  const global = new Set()
  const incomplete = new Set()
  const local = /^(?:@\/|\.)/
  const resolveImport = (p,dep) => {
    const id = dep.startsWith('@/') ? 'repair-web/src/'+dep.slice(2) : path.posix.join(path.posix.dirname(p),dep)
    return ['', '.ts','.tsx','.js','.mjs','.vue','.css','.scss','.json','/index.ts','/index.js']
      .map(s=>id+s).find(f=>fs.existsSync(path.join(root,f)) && fs.statSync(path.join(root,f)).isFile())
  }
  function visit(p, seen, addPath, isGlobal = false) {
    if (seen.has(p)) return
    seen.add(p)
    addPath(p)
    if (!/\.(?:ts|tsx|js|mjs|vue)$/.test(p)) return
    if (!fs.existsSync(path.join(root,p))) { incomplete.add(p); return }
    const raw=fs.readFileSync(path.join(root,p),'utf8')
    let scripts=[raw]
    if (p.endsWith('.vue')) {
      const {descriptor,errors}=parseSfc(raw,{filename:p})
      if (errors.length) incomplete.add(p)
      scripts=[descriptor.script?.content,descriptor.scriptSetup?.content].filter(Boolean)
      // Vue SFC external blocks are actual source dependencies as well.
      for (const block of [descriptor.script,descriptor.scriptSetup,descriptor.template,...descriptor.styles]) {
        if (block?.src) {
          if (local.test(block.src)) dependency(block.src)
          else incomplete.add(p)
        }
      }
    }
    function dependency(dep,leafRoute=false) {
      if (!local.test(dep)) return
      const child=resolveImport(p,dep)
      if (!child || !child.startsWith('repair-web/src/')) { incomplete.add(p+" -> "+dep); return }
      if (isGlobal && leafRoute && /\/router\//.test(p) && !/Layout\.vue$/.test(child)) {
        if (!/\/views\/.*\.vue$/.test(child)) incomplete.add(p+" -> "+dep)
        return
      }
      visit(child,seen,addPath,isGlobal)
    }
    for (const script of scripts) {
      const ast=ts.createSourceFile(p.endsWith('.vue')?p+'.ts':p,script,ts.ScriptTarget.Latest,true)
      if (ast.parseDiagnostics.length) incomplete.add(p)
      function walk(node) {
        if ((ts.isImportDeclaration(node)||ts.isExportDeclaration(node)) && node.moduleSpecifier) {
          if (ts.isStringLiteral(node.moduleSpecifier)) dependency(node.moduleSpecifier.text)
          else incomplete.add(p)
        }
        if (ts.isCallExpression(node)) {
          const dynamic=node.expression.kind===ts.SyntaxKind.ImportKeyword
          const glob=ts.isPropertyAccessExpression(node.expression) &&
            node.expression.expression.kind===ts.SyntaxKind.MetaProperty && node.expression.name.text==='glob'
          const requireCall=ts.isIdentifier(node.expression) && node.expression.text==='require'
          if (dynamic||requireCall) {
            if (node.arguments.length===1 && ts.isStringLiteralLike(node.arguments[0])) {
              // A lazy route with children is itself a shell, regardless of component naming.
              const assignment=node.parent && ts.isArrowFunction(node.parent) ? node.parent.parent : undefined
              const route=assignment && ts.isPropertyAssignment(assignment) && assignment.name.getText(ast)==='component' &&
                ts.isObjectLiteralExpression(assignment.parent) ? assignment.parent : undefined
              const leafRoute=dynamic && !!route && !route.properties.some(property=>property.name?.getText(ast)==='children')
              dependency(node.arguments[0].text,leafRoute)
            }
            else incomplete.add(p)
          } else if (glob) incomplete.add(p)
        }
        ts.forEachChild(node,walk)
      }
      walk(ast)
    }
  }
  visit('repair-web/src/main.ts',global,p=>global.add(p),true)
  for (const name of fs.readdirSync(archive)) {
    const report = path.join(archive,name,'证据/UI验收.json')
    if (!fs.existsSync(report)) continue
    const r = JSON.parse(fs.readFileSync(report))
    for (const {path:p} of r.sources) add(p,name)
    const seen = new Set()
    r.pages.forEach(page=>visit(page.source,seen,p=>add(p,name)))
  }
  const names = new Set()
  for (const file of files) {
    if (/^(?:\.github\/|\.agents\/|scripts\/|repair-ai\/|repair-server\/src\/test\/|repair-server\/pom\.xml$|AGENTS\.md$|\.BearWhite\/sdlc-workflow\/(?:build\/|tests\/|traceability\.md|state\.md|architecture\/功能实现索引\.md|ui\/历史证据来源分类\.json$)|repair-web\/(?:e2e\/|playwright[.\w-]*\.ts$|tsconfig.system.json|vite.pipeline.config.ts|src\/.*\.test\.ts$))/.test(file)) continue
    const owners = consumers.get(file)
    if (incomplete.size || global.has(file) || !fs.existsSync(path.join(root,file)) || !owners?.size ||
        !file.startsWith('repair-web/src/') || /\/(styles|router)\/|\/(App\.vue|main\.ts)$/.test(file))
      return {all:true,reason:'全局或无法确定影响 '+file+(incomplete.size?' ('+[...incomplete].join(', ')+')':'')}
    for (const f of owners) {
      if (!features[f]) return {all:true,reason:'缺少功能映射 '+f}
      names.add(f)
    }
  }
  return {names:[...names],reason:names.size?'页面与共享依赖':'未检测到产品界面改动'}
}

export function selectUi(root,args) {
  const {cases} = JSON.parse(fs.readFileSync(path.join(root,'.BearWhite/sdlc-workflow/tests/测试迁移矩阵.json')))
  let scope
  if (args.length===1 && args[0]==='--all') scope={all:true,reason:'手动全量'}
  else if (args.length===2 && args[0]==='--feature' && Object.hasOwn(features,args[1])) scope={names:[args[1]],reason:'指定功能'}
  else if (args.length===1 && args[0]==='--affected') {
    try { scope=affected(root,changes(root)) } catch (e) { scope={all:true,reason:'影响分析失败，扩大复验 '+e.message} }
  } else throw Error('指定 --all、--affected 或 --feature '+Object.keys(features).join('|'))
  const selected = scope.all ? cases : cases.filter(c=>scope.names.some(n=>c.origin==='incremental'?c.feature===n:features[n].includes(path.basename(c.file,'.spec.ts'))))
  const files=[...new Set(selected.map(c=>path.basename(c.file)))]
  // 同一断言、角色和视口只选一个主题，宽屏和窄屏交替。主题/全局变更和手动全量不收缩。
  const reduced = scope.all ? selected : selected.filter(c=>{
    const {width,theme}=c.parameters
    if (!width || !theme || ![1440,768,390,320].includes(width)) return true
    const other=theme==='dark'?'light':'dark'
    const twin=selected.some(x=>x.file===c.file && x.line===c.line &&
      x.titlePath.join(' › ')===c.titlePath.join(' › ').replace(theme,other))
    return !twin || theme===([1440,390].includes(width)?'light':'dark')
  })
  return {...scope,files,count:reduced.length,selected:reduced.map(c=>c.id),
    list:reduced.map(c=>[path.basename(c.file),...c.titlePath].join(' › '))}
}
if(process.argv[1]===fileURLToPath(import.meta.url)) console.log(JSON.stringify(selectUi(process.cwd(),process.argv.slice(2))))

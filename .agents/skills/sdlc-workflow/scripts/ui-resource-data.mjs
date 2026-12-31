import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
import { readResourceIndex } from './design-index.mjs'
import { validateManualRecord } from './ui-manual.mjs'

const unclassified = '未分类'
const maxSourceBytes = 1024 * 1024
const maxWarnings = 12
const delimiters = /[;；、,，]/
const compact = (value, limit = 150) => typeof value === 'string' ? value.trim().replace(/\s+/g, ' ').slice(0, limit) : ''
const compare = (a, b) => a < b ? -1 : a > b ? 1 : 0
const sortBy = (items, field = 'id') => items.sort((a, b) => compare(a[field], b[field]))
const splitItems = value => [...new Set(String(value || '').split(delimiters).map(s => s.trim()).filter(s => s && !/^[-—]$/.test(s)))]
const own = (obj, key) => Object.prototype.hasOwnProperty.call(obj, key)

export class ResourceError extends Error {
  constructor(code, message, details) {
    super(message)
    this.code = code
    this.details = details
  }
}

export const safeRelative = ref => typeof ref === 'string' && ref.length && !path.posix.isAbsolute(ref) &&
  !/[\u0000-\u001f\\:]/.test(ref) && !ref.split('/').some(p => !p || p === '.' || p === '..')

function inside(parent, absolute) {
  const rel = path.relative(parent, absolute)
  return rel !== '..' && !rel.startsWith('..' + path.sep) && !path.isAbsolute(rel)
}

export function checkedPath(root, ref, {directory = false, roots} = {}) {
  if (!(directory && ref === '.') && !safeRelative(ref)) throw new ResourceError('invalid-path', '资源路径必须是仓库根相对路径', {path: ref})
  const realRoot = fs.realpathSync(root)
  const abs = path.resolve(root, ref)
  if (!inside(root, abs)) throw new ResourceError('invalid-path', '资源路径超出项目范围', {path: ref})
  if (roots?.length && !roots.some(r => r === '.' || ref === r || ref.startsWith(r + '/'))) {
    throw new ResourceError('out-of-scope', '资源不在声明的 UI 源码范围内', {path: ref})
  }
  let real
  try { real = fs.realpathSync(abs) } catch {
    throw new ResourceError('missing-source', '未找到资源文件', {path: ref})
  }
  if (!inside(realRoot, real)) throw new ResourceError('invalid-path', '资源链接超出项目范围', {path: ref})
  if (roots?.length && !roots.some(r => {
    try { return inside(checkedPath(root, r, {directory: true}), real) } catch { return false }
  })) throw new ResourceError('out-of-scope', '资源链接超出声明的 UI 源码范围', {path: ref})
  const stat = fs.statSync(real)
  if (!(directory ? stat.isDirectory() : stat.isFile())) throw new ResourceError('invalid-source', '资源不是所需的文件或目录', {path: ref})
  if (!directory && stat.size > maxSourceBytes) throw new ResourceError('source-too-large', '资源超出单文件读取上限', {path: ref})
  return real
}

export function resourceContext(root, loader = root=>readResourceIndex(root,{validateRequirements:false})) {
  const real = fs.realpathSync(root)
  const index = loader(real)
  if (index.issues?.length) throw new ResourceError('invalid-index', '资源索引校验失败', {
    issues: index.issues.slice(0, maxWarnings), omitted: Math.max(0, index.issues.length - maxWarnings),
  })
  const ctx = {root: real, index, ui: index.ui || {}, warnings: [], omittedWarnings: 0, cache: new Map()}
  ctx.warn = (code, source, message) => {
    if (ctx.warnings.some(w => w.code === code && w.source === source && w.message === message)) return
    if (ctx.warnings.length < maxWarnings) ctx.warnings.push({code, source: source || null, message})
    else ctx.omittedWarnings++
  }
  ctx.read = (ref, options) => {
    const abs = checkedPath(real, ref, options)
    if (!ctx.cache.has(abs)) ctx.cache.set(abs, fs.readFileSync(abs, 'utf8').replace(/^\uFEFF/, ''))
    return ctx.cache.get(abs)
  }
  ctx.optional = (ref, options) => {
    if (!ref) return null
    try { return ctx.read(ref, options) } catch (err) {
      if (!(err instanceof ResourceError)) throw err
      ctx.warn(err.code, ref, err.message)
      return null
    }
  }
  return ctx
}

function uiRoots(ctx) { return Array.isArray(ctx.ui.sourceRoots) ? ctx.ui.sourceRoots : [] }
function rowLine(value) { return value?.trim() || '' }

export function tableCells(line) {
  if (!/^\s*\|.*\|\s*$/.test(line)) return null
  const text = line.trim().slice(1, -1)
  const cells = []
  let cell = '', ticks = 0
  for (let i = 0; i < text.length; i++) {
    const char = text[i]
    if (char === '\\' && text[i + 1] === '|') { cell += '|'; i++; continue }
    if (char === '\x60') {
      let count = 1
      while (text[i + count] === '\x60') count++
      if (!ticks) ticks = count
      else if (ticks === count) ticks = 0
      cell += text.slice(i, i + count); i += count - 1; continue
    }
    if (char === '|' && !ticks) { cells.push(cleanCell(cell)); cell = ''; continue }
    cell += char
  }
  cells.push(cleanCell(cell))
  return cells
}
const cleanCell = cell => cell.trim().replace(/^\x60+|\x60+$/g, '')

const fieldAliases = {
  name: ['名称', 'Name', 'name'], path: ['路径', 'Path', 'path'],
  summary: ['复用场景', '职责', '描述', 'Description', 'description'],
  status: ['状态', 'Status', 'status'], review: ['规范审查', '规范', 'Spec', 'spec'],
  uses: ['必需用处', '实际用处', '使用位置', 'Uses', 'uses'],
  groups: ['分类', '职责分类', 'Category', 'category', 'categories'],
  library: ['库', 'Library', 'library'], component: ['组件', 'Component', 'component'],
}
const fieldIndex = (headers, key) => headers.findIndex(c => fieldAliases[key].includes(c))
const rowField = (cells, headers, key) => cells[fieldIndex(headers, key)] || ''

// Stage 2 lifecycle registries are data only. Never write or promote while reading.
export function registryRows(ctx, ref, columns) {
  if (!ref) return []
  const source=ctx.read(ref)
  const rows=[]
  const names=new Set()
  let headers=null, fence=null, tableFound=false
  for(const [idx,line] of source.split(/\r?\n/).entries()){
    const ticks=line.match(/^\s*(\x60{3,}|~{3,})/)
    if(ticks){
      if(!fence)fence=ticks[1]
      else if(ticks[1][0]===fence[0]&&ticks[1].length>=fence.length)fence=null
      headers=null;continue
    }
    if(fence)continue
    const cells=tableCells(line)
    if(!cells){headers=null;continue}
    if(cells.includes('ID')&&columns.every(c=>cells.includes(c))){
      if(cells.length!==columns.length||new Set(cells).size!==cells.length)throw new ResourceError('invalid-resource-registry','资源表列不符合约定',{path:ref,line:idx+1})
      headers=cells;tableFound=true;continue
    }
    if(!headers)continue
    if(cells.every(c=>/^:?-{2,}:?$/.test(c)))continue
    if(cells.length!==headers.length)throw new ResourceError('invalid-resource-registry','资源行列数与表头不一致',{path:ref,line:idx+1})
    const row=Object.fromEntries(headers.map((name,i)=>[name,cells[i]==='-'||cells[i]==='—'?'':cells[i]]))
    const id=row.ID
    if(!id||id.length>200||/[\u0000-\u001f]/.test(id))throw new ResourceError('invalid-resource-registry','资源 ID 无效',{path:ref,line:idx+1})
    if(names.has(id))throw new ResourceError('duplicate-resource-id','资源表重复 ID：'+id,{path:ref,line:idx+1,id})
    names.add(id)
    rows.push({row,source:{path:ref,line:idx+1}})
  }
  if(!tableFound)throw new ResourceError('invalid-resource-registry','已配置的资源表缺少约定表头',{path:ref,columns})
  return rows
}
export const resourceList=value=>[...new Set(splitItems(value).map(v=>v.replace(/^\x60+|\x60+$/g,'').trim()).filter(v=>v&&!/^[-—]$/.test(v)))]
export const resourceText=compact
export function assertReference(ctx, ref, options) {
  try {checkedPath(ctx.root,ref,options)}
  catch(err){if(err instanceof ResourceError)throw new ResourceError('invalid-resource-registry','登记资源路径无效：'+ref,{path:ref,reason:err.code});throw err}
  return ref
}
export function registrySpecSource(ctx,value){
  const match=String(value||'').match(/^([^#\s]+\.md)(?:#L([1-9]\d*))?$/i)
  if(!match)return null
  const ref=assertReference(ctx,match[1]),line=Number(match[2]||1)
  if(line>ctx.read(ref).split(/\r?\n/).length)throw new ResourceError('invalid-resource-registry','规范引用行号超出文件范围',{path:ref,line})
  return {path:ref,line}
}
export function registeredUses(ctx, values,{limit=20,token}={}) {
  return values.slice(0,limit).map(ref=>{
    const raw=ref.startsWith('template:')?ref.slice(9):ref
    const looksPath=/[/:\\]/.test(raw)||/\.[a-z0-9]{1,8}$/i.test(raw)
    let source,scope
    if(looksPath){source=assertReference(ctx,raw,token?{}:{roots:uiRoots(ctx)});scope='declared-source'}
    else {
      const page=pageRows(ctx).find(p=>p.id===raw)
      if(!page?.path)return {ref,status:'declared-unverified'}
      source=assertReference(ctx,page.path,{roots:uiRoots(ctx)});scope='declared-page'
    }
    if(token){
      const text=ctx.read(source)
      const escaped=token.replace(/[.*+?^\${}()|[\]\\]/g,'\\function componentRows(ctx) {')
      const found=text.match(new RegExp('var\\(\\s*'+escaped+'(?=\\s*[,)]|\\s*$)'))
      if(found)return {ref,path:source,line:text.slice(0,found.index).split(/\r?\n/).length,status:'static-token-reference-text',scope}
    }
    return {ref,path:source,status:'located-declaration',scope}
  })
}
function validateUsePaths(ctx,uses,{token=false}={}) {
  for(const ref of uses){
    const raw=ref.startsWith('template:')?ref.slice(9):ref
    if(/[/:\\]/.test(raw)||/\.[a-z0-9]{1,8}$/i.test(raw))assertReference(ctx,raw,token?{}:{roots:uiRoots(ctx)})
  }
}
export {validateUsePaths}
const candidateColumns=['ID','名称','分类','职责','源码路径','定位锚点','实际使用位置','规范引用']
function candidateComponents(ctx) {
  if(ctx.candidateComponents)return ctx.candidateComponents
  const result=registryRows(ctx,ctx.ui.componentCandidates,candidateColumns).map(({row,source})=>{
    const groups=resourceList(row['分类']),uses=resourceList(row['实际使用位置'])
    if(!row['名称']||!row['职责']||!row['定位锚点']||!uses.length)throw new ResourceError('invalid-resource-registry','候选组件必须有名称、职责、实现锚点和实际使用位置',{...source,id:row.ID})
    const ref=assertReference(ctx,row['源码路径'],{roots:uiRoots(ctx)})
    validateUsePaths(ctx,uses)
    return {id:row.ID,name:compact(row['名称']),path:ref,origin:'candidate',library:null,status:'未晋升',resourceStatus:'candidate',
      anchor:compact(row['定位锚点'],300),groups:groups.length?groups:[unclassified],summary:compact(row['职责']),uses,spec:compact(row['规范引用'],240)||null,source}
  })
  return ctx.candidateComponents=sortBy(result)
}
function componentSet(ctx,status='formal') {
  const formal=componentRows(ctx),candidate=candidateComponents(ctx)
  const ids=new Set(formal.map(c=>c.id))
  for(const c of candidate)if(ids.has(c.id))throw new ResourceError('duplicate-resource-id','同一组件 ID 同时登记于正式与候选表：'+c.id,{id:c.id,source:c.source})
  return status==='candidate'?candidate:formal
}


export function componentRows(ctx) {
  if (ctx.components) return ctx.components
  const source = ctx.ui.assets
  const input = ctx.optional(source)
  if (!source) ctx.warn('no-asset-source', null, '索引没有定位组件资产表')
  const items = [], seen = new Set()
  let headers, kind, inFence
  for (const [line, text] of (input || '').split(/\r?\n/).entries()) {
    const fence = text.match(/^\s*(\x60{3,}|~{3,})/)
    if (fence) { inFence = inFence ? (fence[1][0] === inFence ? null : inFence) : fence[1][0]; headers = null; continue }
    if (inFence) continue
    const cells = tableCells(text)
    if (!cells) { headers = null; continue }
    const has = key => fieldIndex(cells, key) >= 0
    if (has('name') && has('path')) { headers = cells; kind = 'project'; continue }
    if (has('library') && has('component')) { headers = cells; kind = 'library'; continue }
    if (!headers || cells.every(c => /^:?-{2,}:?$/.test(c))) continue
    if (cells.length !== headers.length) { ctx.warn('invalid-asset-row', source, '资产表第 ' + (line + 1) + ' 行列数与表头不一致'); continue }
    const get = key => rowField(cells, headers, key)
    const library = kind === 'library' ? get('library') : null
    const name = get(kind === 'library' ? 'component' : 'name')
    if (!name || (kind === 'library' && !library)) continue
    const id = library ? library + '/' + name : name
    if (seen.has(id)) throw new ResourceError('duplicate-resource-id','正式组件表重复 ID：'+id,{path:source,line:line+1,id})
    seen.add(id)
    const status = compact(get('status'), 40) || (library ? 'third-party' : 'unknown')
    const groups = splitItems(get('groups'))
    items.push({
      id, name, path: library ? null : get('path') || null, origin: kind, library, status,resourceStatus:'formal',
      groups: groups.length ? groups : [unclassified],
      summary: compact(get('summary')) || null,
      spec: compact(get('review'), 240) || null,
      uses: splitItems(get('uses')),
      source: {path: source, line: line + 1},
    })
  }
  return ctx.components = sortBy(items)
}

const deprecated = component => /废弃|deprecated/i.test(component.status)
export function groupCounts(items, values = item => [item.group]) {
  const counts = new Map()
  for (const item of items) for (const group of new Set(values(item))) counts.set(group, (counts.get(group) || 0) + 1)
  return [...counts].sort(([a], [b]) => a === unclassified ? 1 : b === unclassified ? -1 : compare(a, b)).map(([id, count]) => ({id, count}))
}
const assetRank = asset => asset.origin === 'library' ? 3 : /正式|已收录|published|stable/i.test(asset.status + ' ' + (asset.spec || '')) ? 0 :
  /已抽离|available/i.test(asset.status) ? 1 : 2
const assetOrder = (a, b) => assetRank(a) - assetRank(b) || compare(a.id, b.id)

export function componentGroups(ctx,{status='formal'}={}) {
  const candidates = componentSet(ctx,status).filter(c => !deprecated(c))
  return groupCounts(candidates, c => c.groups).map(group => ({
    ...group,
    projectCount: candidates.filter(c => c.origin !== 'library' && c.groups.includes(group.id)).length,
    libraryCount: candidates.filter(c => c.origin === 'library' && c.groups.includes(group.id)).length,
  }))
}
export function componentOverviews(ctx, group, {query,status='formal'} = {}) {
  const all = componentSet(ctx,status).filter(c => !deprecated(c))
  if (group && !all.some(item => item.groups.includes(group)) && status==='candidate' && (!ctx.ui.componentCandidates||componentSet(ctx,'formal').some(c=>c.groups.includes(group)))) return []
  if (group && !all.some(item => item.groups.includes(group))) throw new ResourceError('unknown-group', '未知组件职责分类：' + group, {groups: componentGroups(ctx,{status}).map(g => g.id).slice(0, 15)})
  const q = query?.trim().toLowerCase()
  if (query!==undefined && (!q || [...q].length<2 || q.length>80))
    throw new ResourceError('invalid-args','组件查找词必须包含 2–80 个字符')
  const rows=[]
  for (const c of all) {
    if(group&&!c.groups.includes(group))continue
    let match=null
    if(q){
      if(c.id.toLowerCase()===q)match='exact-id'
      else if(c.name.toLowerCase()===q)match='exact-name'
      else if(c.id.toLowerCase().includes(q)||c.name.toLowerCase().includes(q))match='name-or-id-fragment'
      else if(group&&c.summary?.toLowerCase().includes(q))match='group-summary-fragment'
      else continue
    }
    const {id,name,status,summary,origin,groups,resourceStatus}=c
    rows.push({asset:c,value:{id,name,status,summary,origin,groups,resourceStatus,...(match?{match}:{})}})
  }
  const rank=['exact-id','exact-name','name-or-id-fragment','group-summary-fragment']
  return rows.sort((a,b)=>rank.indexOf(a.value.match)-rank.indexOf(b.value.match)||assetOrder(a.asset,b.asset)).map(r=>r.value)
}
// JSON.parse 接受重复字段，规则声明必须只有一种解释。
export function parseRuleJSON(text) {
  const value = JSON.parse(text)
  const contexts = []
  for (const match of text.matchAll(/"(?:\\[\s\S]|[^"\\])*"|[{}\[\]]/g)) {
    const token = match[0]
    if (token === '{' || token === '[') contexts.push(new Set())
    else if (token === '}' || token === ']') contexts.pop()
    else if (/^\s*:/.test(text.slice(match.index + token.length))) {
      const key = JSON.parse(token)
      if (contexts.at(-1).has(key)) throw new Error('重复 JSON 字段：' + key)
      contexts.at(-1).add(key)
    }
  }
  return value
}

function markdownFact(ctx, ref, marker, line, number, warnMalformed = false) {
  const match = line.trim().match(new RegExp('^<!--\\s*' + marker + ':\\s*(\\{.*\\})\\s*-->$'))
  if (!match && !warnMalformed) return null
  try {
    const value = JSON.parse(match?.[1])
    if (!value || typeof value !== 'object' || Array.isArray(value)) throw Error()
    if (marker === 'ui-page' && own(value, 'rules')) parseRuleJSON(match[1])
    return {...value, source: {path: ref, line: number}}
  } catch {
    ctx.warn('invalid-metadata', ref, '无法读取 ' + marker + ' 第 ' + number + ' 行', number)
    return null
  }
}

function* visibleMarkdownLines(lines) {
  let fence = null, inComment = false, rawTag = null
  for (const [index, line] of lines.entries()) {
    if (rawTag) {
      if (new RegExp('</' + rawTag + '\\s*>','i').test(line)) rawTag = null
      continue
    }
    if (fence) {
      const close = line.match(/^ {0,3}(\x60{3,}|~{3,})[ \t]*$/)
      if (close && close[1][0] === fence[0] && close[1].length >= fence.length) fence = null
      continue
    }
    if (!inComment) {
      const open = line.match(/^ {0,3}(\x60{3,}|~{3,})(.*)$/)
      if (open && (open[1][0] === '~' || !open[2].includes('\x60'))) {
        fence = open[1]
        continue
      }
      const html = line.match(/^ {0,3}<(pre|script|style|textarea)(?=[ \t>]|$)/i)
      if (html) {
        if (!new RegExp('</' + html[1] + '\\s*>','i').test(line)) rawTag = html[1]
        continue
      }
      if (!/^(?: {4}|\t| {0,3}>)/.test(line)) yield [index,line]
      else continue
    }
    const tokens = [...line.matchAll(/\\.|\x60+|<!--|-->/g)].map(match => match[0])
    for (let i = 0; i < tokens.length; i++) {
      const token = tokens[i]
      if (inComment) { if (token === '-->') inComment = false; continue }
      if (token === '<!--') inComment = true
      if (token.startsWith('\x60')) {
        const close = tokens.indexOf(token,i+1)
        if (close !== -1) i = close
      }
    }
  }
}

export function markdownMarkers(ctx, ref, marker) {
  const input = ctx.optional(ref)
  if (!input) return []
  const prefix = new RegExp('^ {0,3}<!--[ \\t]*' + marker + '(?=[: \\t]|-->|$)')
  return [...visibleMarkdownLines(input.split(/\r?\n/))].filter(([,line]) => prefix.test(line))
    .map(([index,text]) => ({text,source:{path:ref,line:index+1}}))
}

function pageMarkdownFact(ctx, ref, line, number, warnMalformed) {
  const fact = markdownFact(ctx, ref, 'ui-page', line, number, warnMalformed)
  if ((fact && own(fact, 'rules')) || (!fact && /"rules"\s*:/.test(line))) {
    const source = {path:ref,line:number}
    ctx.ruleDeclarations.push({fact, source})
  }
  return fact
}

export function pageRuleDeclarations(ctx) {
  const facts = pageFacts(ctx)
  return ctx.ruleDeclarations.map(({fact,source}) => ({
    fact, source, unique: !!fact && facts.get(fact.id)?.fact?.source === fact.source,
  }))
}

export function ruleRoutePages(ctx) {
  return new Map(pageRows(ctx).filter(page => page.path && page.routeStatus === 'static-route' &&
    !ctx.ruleAmbiguousRoutes.has(page.id) &&
    !ctx.pageSourceConflicts.some(conflict => conflict.page === page.id)).map(page => [page.id,page]))
}

export function markdownFacts(ctx, ref, marker) {
  return markdownMarkers(ctx, ref, marker).map(({text,source}) =>
    marker === 'ui-page' ? pageMarkdownFact(ctx, ref, text, source.line, false) :
      markdownFact(ctx, ref, marker, text, source.line)).filter(Boolean)
}

function uiDesignFacts(ctx, ref) {
  const input = ctx.optional(ref)
  if (!input) return []
  const lines = input.split(/\r?\n/), rows = []
  let chapter = null
  const finish = end => {
    if (!chapter?.declarations.length) return
    const [{fact, inIntro}] = chapter.declarations
    if (chapter.declarations.length !== 1 || !inIntro) {
      ctx.warn('invalid-page-section', ref, '第 ' + chapter.line + ' 行页面章节应在小节前声明唯一的 ui-page', chapter.line)
      for (const {fact} of chapter.declarations) if (fact) rows.push({fact, design:null})
    } else if (fact) rows.push({fact, design:{
      source:{path:ref,line:chapter.line}, title:chapter.title, bodyStart:fact.source.line, sections:chapter.sections, end,
    }})
  }
  for (const [i, line] of visibleMarkdownLines(lines)) {
    const heading = line.match(/^ {0,3}(#{1,6})(?:[ \t]+|$)(.*)$/)
    if (heading) {
      const level = heading[1].length
      const title = heading[2].replace(/(?:^|[ \t]+)#+[ \t]*$/, '').trim()
      if (level <= 2) {
        finish(i)
        chapter = level === 2 && title ? {line:i + 1, title, declarations:[], sections:[], inIntro:true} : null
      } else if (chapter) {
        chapter.inIntro = false
        if (level === 3 && title) chapter.sections.push({title, index:i})
      }
    }
    if (/^ {0,3}<!--[ \t]*ui-page(?=[: \t]|$)/.test(line)) {
      const fact = pageMarkdownFact(ctx, ref, line, i + 1, true)
      if (chapter) chapter.declarations.push({fact, inIntro:chapter.inIntro})
      else {
        ctx.warn('invalid-page-section', ref, '第 ' + (i + 1) + ' 行 ui-page 未归入二级页面章节', i + 1)
        if (fact) rows.push({fact, design:null})
      }
    }
  }
  finish(lines.length)
  return rows
}

const referenceLabel = label => label.trim().replace(/\s+/g,' ').toLowerCase()
const referenceImageTarget = /^ {0,3}\[((?:\\.|[^\]\\])+)\]:[ \t]*(?:<([^>\n]+)>|(\S+))/
const markdownImage = /\\.|\x60+|<!--.*?(?:-->|$)|!\[((?:\\.|[^\]\\])*)\](?:\([ \t]*(?:<([^>\n]+)>|((?:\\.|[^\s()\\]|\([^()\s]*\))+))(?:[ \t]+(?:"[^"]*"|'[^']*'|\([^)]*\)))?[ \t]*\)|\[([^\]]*)\]|(?![([]))/g

function* imageDestinations(line, references) {
  const matches = [...line.matchAll(markdownImage)]
  for (let i=0; i<matches.length; i++) {
    const [text, alt, angle, bare, label] = matches[i]
    if (text.startsWith('\x60')) {
      const close = matches.findIndex((match,index) => index>i && match[0]===text)
      if (close!==-1) i=close
      continue
    }
    const destination = angle ?? bare ?? (alt!==undefined ? references.get(referenceLabel(label||alt)) : null)
    if (destination) yield destination
  }
}

function mockupPath(destination) {
  try {
    return decodeURIComponent(destination.replace(/\\([!-/:-@[-\x60{-~])/g,'$1').split(/[?#]/,1)[0])
      .replace(/^(?:\.\/)+/,'')
  } catch { return '' }
}

function isMockupFile(root, directory, relative) {
  if (!safeRelative(relative) || !/\.(?:svg|png|jpe?g|webp|gif|avif|bmp|apng)$/i.test(relative)) return false
  try {
    // Compare the file with the actual feature directory, including when a
    // path component is a symbolic link. Images are never loaded into memory.
    const real = fs.realpathSync(path.join(root,directory,relative))
    if (!inside(path.join(root,directory),real)) return false
    const stat = fs.statSync(real)
    return stat.isFile() && stat.size>0
  } catch { return false }
}

export function validateUiDesignMockups(root, ref) {
  const issues=[]
  const issue=(code,line,page,message)=>issues.push({code,path:ref,line,page,message})
  let input
  try { input=fs.readFileSync(checkedPath(root,ref),'utf8').replace(/^\uFEFF/,'') }
  catch { issue('invalid-ui-design',1,null,'无法读取功能 UI 设计'); return issues }
  const ctx={
    optional:()=>input, ruleDeclarations:[],
    warn:(code,source,message,line)=>issue(code,line,null,message),
  }
  const pages=uiDesignFacts(ctx,ref).filter(({design,fact})=>{
    if (!design) return false
    if (fact.id && compact(fact.id,200)===fact.id) return true
    issue('invalid-page',fact.source.line,null,'页面概要缺少有效的 id')
    return false
  })
  const visible=[...visibleMarkdownLines(input.split(/\r?\n/))]
  if (!pages.length) {
    const heading=visible.find(([,line])=>/^ {0,3}##[ \t]+/.test(line))
    issue('missing-ui-page',(heading?.[0]??0)+1,null,'功能 UI 设计缺少有效的页面章节及 ui-page 声明')
    return issues
  }
  const references=new Map()
  for(const [,line] of visible) {
    const target=line.match(referenceImageTarget)
    if(!target) continue
    const key=referenceLabel(target[1])
    if(!references.has(key)) references.set(key,target[2]??target[3])
  }
  const directory=path.posix.join(path.posix.dirname(ref),'mockups')
  const realRoot=fs.realpathSync(root)
  const seen=new Set()
  let i=0
  for (const {fact,design} of pages) {
    const page=fact.id
    if (seen.has(page)) issue('duplicate-ui-page',fact.source.line,page,'UI 设计内页面 id 重复')
    seen.add(page)
    let hasMockup=false
    while (i<visible.length && visible[i][0]<design.end) {
      const [index,line]=visible[i++]
      if(index<design.source.line||referenceImageTarget.test(line)) continue
      for (const destination of imageDestinations(line,references)) {
        const target=mockupPath(destination)
        if (!target.startsWith('mockups/')) continue
        if (isMockupFile(realRoot,directory,target.slice('mockups/'.length))) hasMockup=true
        else issue('invalid-mockup-image',index+1,page,'目标界面效果图引用无效或文件为空：'+destination)
      }
    }
    if(!hasMockup)issue('missing-mockup-image',design.source.line,page,'页面章节缺少可读取的 mockups/ 目标界面效果图')
  }
  return issues
}
function pageFacts(ctx) {
  if (ctx.pageFacts) return ctx.pageFacts
  ctx.ruleDeclarations = []
  const files = new Map()
  for (const f of ctx.index.features ?? []) {
    if (f.path) files.set(f.path, {feature:f.id, dedicated:false})
    if (ctx.index.format === 'v2' && f.uiDesignPath) files.set(f.uiDesignPath, {feature:f.id, dedicated:true})
  }
  for (const file of ctx.ui.pageSources ?? []) if (!files.has(file)) files.set(file, {feature:null, dedicated:false})
  const facts = new Map()
  for (const [ref, {feature,dedicated}] of files) {
    const rows = dedicated ? uiDesignFacts(ctx, ref) : markdownFacts(ctx, ref, 'ui-page').map(fact => ({fact, design:null}))
    for (const {fact,design} of rows) {
      const id = compact(fact.id, 200)
      if (!id || (dedicated && id !== fact.id)) { ctx.warn('invalid-page', ref, '页面概要缺少有效的 id'); continue }
      const prior = facts.get(id)
      if (prior) ctx.warn('duplicate-page', ref, '页面概要重复；省略冲突标识 ' + id)
      facts.set(id, {dedicated:dedicated || prior?.dedicated,
        fact:prior || (dedicated && !design) ? null : {...fact,feature,design}})
    }
  }
  return ctx.pageFacts = facts
}

function packageTools(ctx, from) {
  let dir = ctx.ui.packageRoot
  if (!dir && from) {
    let parent = path.posix.dirname(from)
    while (parent !== '.') {
      try { checkedPath(ctx.root, parent + '/package.json'); dir = parent; break } catch {}
      parent = path.posix.dirname(parent)
    }
  }
  dir ||= '.'
  let workspace
  try { workspace = checkedPath(ctx.root, dir, {directory: true}) } catch {
    workspace = ctx.root
  }
  if (ctx.tools && ctx.tools.dir === workspace) return ctx.tools
  const req = createRequire(path.join(workspace, 'package.json'))
  const optional = name => { try { return req(name) } catch { return null } }
  const ts = optional('typescript')
  const vue = optional('@vue/compiler-sfc')
  const dom = optional('@vue/compiler-dom')
  let options = {}
  if (ts) {
    const configRef = dir === '.' ? 'tsconfig.json' : dir + '/tsconfig.json'
    try {
      const config = checkedPath(ctx.root, configRef)
      const parsed = ts.readConfigFile(config, f => fs.readFileSync(f, 'utf8'))
      if (!parsed.error) options = parsed.config?.compilerOptions ?? {}
    } catch {}
  }
  return ctx.tools = {dir: workspace, ts, vue, dom, options}
}

function resolvedModule(ctx, spec, from, tools) {
  if (typeof spec !== 'string') return null
  const bases = []
  if (spec.startsWith('.')) bases.push(path.resolve(ctx.root, path.dirname(from), spec))
  else for (const [alias, values] of Object.entries(tools.options?.paths || {})) {
    const star = alias.indexOf('*')
    let match
    if (star < 0) match = spec === alias ? '' : null
    else {
      const start = alias.slice(0, star), end = alias.slice(star + 1)
      match = spec.startsWith(start) && spec.endsWith(end) ? spec.slice(start.length, end ? -end.length : undefined) : null
    }
    if (match !== null && Array.isArray(values)) for (const target of values) {
      if (typeof target === 'string') bases.push(path.resolve(tools.dir, tools.options.baseUrl || '.', target.replace('*', match)))
    }
  }
  if (path.extname(spec) === '') {
    const stem = tools.options?.baseUrl
    if (!spec.startsWith('.') && typeof stem === 'string') bases.push(path.resolve(tools.dir, stem, spec))
  }
  for (const base of bases) for (const suffix of ['', '.vue', '.ts', '.tsx', '.js', '.jsx', '.svelte', '/index.ts', '/index.js']) {
    const ref = path.relative(ctx.root, base + suffix).split(path.sep).join('/')
    try { checkedPath(ctx.root, ref, {roots: uiRoots(ctx)}); return ref } catch {}
  }
  return null
}

function scriptSource(ts, file, input) {
  return ts.createSourceFile(file, input, ts.ScriptTarget.Latest, true, /x$/.test(file) ? ts.ScriptKind.TSX : ts.ScriptKind.TS)
}
function astValue(ts, node) { return node && (ts.isStringLiteral(node) || ts.isNoSubstitutionTemplateLiteral(node)) ? node.text : null }
function astKey(ts, node) { return node && (ts.isIdentifier(node) || ts.isStringLiteral(node)) ? node.text : null }
function property(ts, obj, key) {
  return obj && ts.isObjectLiteralExpression(obj) ? obj.properties.find(p => ts.isPropertyAssignment(p) && astKey(ts, p.name) === key)?.initializer : undefined
}

function staticImports(ts, ast) {
  const out = new Map()
  for (const s of ast.statements) if (ts.isImportDeclaration(s) && !s.importClause?.isTypeOnly && astValue(ts,s.moduleSpecifier)) {
    const spec = astValue(ts,s.moduleSpecifier)
    if (s.importClause?.name) out.set(s.importClause.name.text, spec)
    if (s.importClause?.namedBindings && ts.isNamedImports(s.importClause.namedBindings)) {
      for (const n of s.importClause.namedBindings.elements) if (!n.isTypeOnly) out.set(n.name.text, spec)
    }
  }
  return out
}
function normalizeRole(value) {
  const key = compact(value, 50).toLowerCase()
  const roles = {
    admin: 'admin', administrator: 'admin', 管理员: 'admin', 系统管理员: 'admin', 管理端: 'admin',
    worker: 'worker', technician: 'worker', 维修工: 'worker', 维修人员: 'worker',
    user: 'user', reporter: 'user', 报修人: 'user', 普通用户: 'user',
    public: 'public', 公开: 'public',
  }
  const plain = key.replace(/[（(].*$/, '').trim()
  return own(roles, plain) ? roles[plain] : plain || null
}
function joinRoute(parent, child) {
  if (child.startsWith('/')) return child || '/'
  if (!child) return parent || '/'
  return (parent || '').replace(/\/$/, '') + '/' + child
}

function gateEvidence(ts, guard, ast) {
  if (!guard) return 'no-route-local-guard'
  const unwrapParens = node => {
    while(node && ts.isParenthesizedExpression(node))node=node.expression
    return node
  }
  const body = ts.isArrowFunction(guard) ? unwrapParens(guard.body) : null
  if (body && ts.isConditionalExpression(body) &&
      unwrapParens(body.condition).getText(ast).replace(/\s/g,'') === 'import.meta.env.DEV' &&
      unwrapParens(body.whenTrue).kind === ts.SyntaxKind.TrueKeyword) {
    const fallback = unwrapParens(body.whenFalse)
    if (fallback.kind===ts.SyntaxKind.FalseKeyword ||
      ts.isObjectLiteralExpression(fallback) && (property(ts,fallback,'name')||property(ts,fallback,'path'))) return 'development-only'
  }
  return 'conditional-navigation'
}

function vueRoutePages(ctx, source) {
  const input = ctx.optional(source, {roots: uiRoots(ctx)})
  if (!input) return []
  const tools = packageTools(ctx, source), {ts} = tools
  if (!ts || (ctx.ui.framework && ctx.ui.framework.toLowerCase() !== 'vue')) {
    ctx.warn('route-parser-unavailable', source, '此路由需要项目的 Vue/TypeScript 静态解析能力；目录以已登记的页面概要为准')
    return []
  }
  const ast = scriptSource(ts, source, input)
  if (ast.parseDiagnostics?.length) { ctx.warn('route-parse-error', source, '路由源码存在语法错误'); return [] }
  const variables = new Map(), imports = staticImports(ts, ast), arrays = []
  for (const item of ast.statements) if (ts.isVariableStatement(item)) for (const d of item.declarationList.declarations) {
    if (ts.isIdentifier(d.name) && d.initializer) variables.set(d.name.text, d.initializer)
  }
  const routerAliases = new Set()
  for (const s of ast.statements) if (ts.isImportDeclaration(s) && astValue(ts,s.moduleSpecifier)==='vue-router' &&
      s.importClause?.namedBindings && ts.isNamedImports(s.importClause.namedBindings)) {
    for (const el of s.importClause.namedBindings.elements) if ((el.propertyName ?? el.name).text === 'createRouter') routerAliases.add(el.name.text)
  }
  const unwrap = (node, used = new Set()) => {
    while (node && (ts.isParenthesizedExpression(node) || ts.isAsExpression(node) || ts.isSatisfiesExpression(node))) node = node.expression
    if (node && ts.isIdentifier(node) && !used.has(node.text) && variables.has(node.text)) return unwrap(variables.get(node.text), new Set([...used, node.text]))
    return node
  }
  const visit = node => {
    if (ts.isCallExpression(node) && ts.isIdentifier(node.expression) && routerAliases.has(node.expression.text)) {
      const value = property(ts, unwrap(node.arguments[0]), 'routes')
      if (value) arrays.push(value)
      else ctx.warn('dynamic-routes', source, '发现无法静态读取的 routes 定义')
    }
    ts.forEachChild(node, visit)
  }
  visit(ast)
  if (!arrays.length) {
    // Independent router definitions, when explicitly declared as a route source.
    for (const item of ast.statements) {
      if (ts.isExportAssignment(item) && !item.isExportEquals) arrays.push(item.expression)
      if (ts.isVariableStatement(item) && item.modifiers?.some(m => m.kind === ts.SyntaxKind.ExportKeyword)) {
        for (const d of item.declarationList.declarations) {
          if (ts.isIdentifier(d.name) && /routes$/i.test(d.name.text) && d.initializer) arrays.push(d.initializer)
        }
      }
    }
  }
  if (!arrays.length) ctx.warn('no-static-routes', source, '未识别静态 Vue 路由入口')
  const out = []
  const seenArrays = new Set()
  const readRoutes = (arrayExpr, parent = '', inheritedRole = null, layouts = []) => {
    const list = unwrap(arrayExpr)
    if (!list || !ts.isArrayLiteralExpression(list)) {
      ctx.warn('dynamic-routes', source, '路由含动态声明；目录不包含不能静态解析的路由'); return
    }
    if (seenArrays.has(list)) { ctx.warn('dynamic-routes', source, '路由声明中存在循环引用'); return }
    seenArrays.add(list)
    try { for (const el of list.elements) {
      if (ts.isSpreadElement(el)) { readRoutes(el.expression, parent, inheritedRole, layouts); continue }
      const row = unwrap(el)
      if (!row || !ts.isObjectLiteralExpression(row)) {
        ctx.warn('dynamic-routes', source, '路由含动态声明；目录不包含不能静态解析的路由'); continue
      }
      const raw = astValue(ts, property(ts,row,'path'))
      const name = astValue(ts,property(ts,row,'name'))
      if (raw === null) { ctx.warn('dynamic-routes', source, '部分路由没有静态 path'); continue }
      const route = joinRoute(parent, raw)
      const meta = unwrap(property(ts,row,'meta'))
      const exactRole = astValue(ts,property(ts,meta,'requiredRole')) ?? astValue(ts,property(ts,meta,'role'))
      const workspace = astValue(ts,property(ts,meta,'workspace'))
      const admin = property(ts,meta,'requiresAdmin')?.kind === ts.SyntaxKind.TrueKeyword
      const role = normalizeRole(exactRole || (admin ? 'admin' : workspace) || inheritedRole)
      const title = astValue(ts,property(ts,meta,'title'))
      const children = property(ts,row,'children')
      const component = property(ts,row,'component')
      let spec = component && ts.isIdentifier(component) ? imports.get(component.text) : null
      const c = unwrap(component)
      if (c && (ts.isArrowFunction(c) || ts.isFunctionExpression(c)) && ts.isCallExpression(c.body) &&
          c.body.expression.kind === ts.SyntaxKind.ImportKeyword) spec = astValue(ts,c.body.arguments[0])
      const ref = spec ? resolvedModule(ctx,spec,source,tools) : null
      if (children) readRoutes(children, route, role, ref ? [...layouts,ref] : layouts)
      if ((!name && children) || !component || property(ts,row,'redirect')) continue
      if (!spec) {
        if (!ts.isObjectLiteralExpression(component)) ctx.warn('dynamic-component', source, '部分路由组件无法静态解析')
        continue
      }
      if (!ref) ctx.warn('unresolved-component', source, '路由组件路径无法确认：' + (name || route))
      out.push({
        id: name || route, path: ref, route, title, role, layouts,
        routeGuard:gateEvidence(ts,property(ts,row,'beforeEnter'),ast),
        evidence: {path: source, line: ast.getLineAndCharacterOfPosition(el.getStart(ast)).line + 1},
      })
    }} finally { seenArrays.delete(list) }
  }
  arrays.forEach(a => readRoutes(a))
  return out
}

function navTitle(ctx, source, page) {
  if (!source || !/\.vue$/i.test(source)) return null
  ctx.navLabels ||= new Map()
  if (!ctx.navLabels.has(source)) {
    const rows = []
    const body = ctx.optional(source,{roots:uiRoots(ctx)})
    const {ts,vue} = packageTools(ctx,source)
    if (body && ts && vue) try {
      const {descriptor,errors}=vue.parse(body,{filename:source})
      if(!errors.length) for(const script of [descriptor.scriptSetup,descriptor.script].filter(Boolean)) {
        if(script.src)continue
        const ast=scriptSource(ts,source,script.content)
        const walk=n=>{
          if(ts.isObjectLiteralExpression(n)){
            const name=astValue(ts,property(ts,n,'name'))
            const route=astValue(ts,property(ts,n,'path'))
            const label=astValue(ts,property(ts,n,'label'))
            if(label&&(name||route))rows.push({name,route,label,line:script.loc.start.line+ast.getLineAndCharacterOfPosition(n.getStart(ast)).line})
          }
          ts.forEachChild(n,walk)
        }
        walk(ast)
      }
    } catch {}
    ctx.navLabels.set(source,rows)
  }
  const hits=ctx.navLabels.get(source).filter(row=>row.name ? row.name===page.id : row.route===page.route)
  if (new Set(hits.map(h=>h.label)).size!==1) return null
  return {title:hits[0].label,path:source,line:hits[0].line,basis:'layout-navigation'}
}
function routeTitle(ctx,page) {
  const navigation=(page.layouts||[]).map(source=>navTitle(ctx,source,page)).filter(Boolean)
  if(new Set(navigation.map(s=>s.title)).size===1) return navigation[0]
  const candidate=page.path && vueTemplateEvidence(ctx,page.path,{silent:true})?.headings
  return candidate && new Set(candidate.map(x=>x.title)).size===1
    ? {...candidate[0],path:page.path,basis:'static-page-heading'} : null
}

function staticActionEvidence(ctx,page,referenceCount) {
  if (!page.path) return {status:'unknown'}
  const actions=vueTemplateEvidence(ctx,page.path,{silent:true})?.actions
  if (!actions?.length) return {status:'unknown'}
  return {status:'static-action-labels',path:page.path,scope:referenceCount>1?'shared-route-source':'route-source',
    actions:actions.slice(0,3)}
}
function templateAction(n,line) {
  const tag=normalizeTag(n.tag)
  if(!/^(?:[a-z0-9]+-)*(?:button|router-link)$/.test(tag) && tag!=='a')return null
  const action=n.props.some(p=>p.type===7 && ((p.name==='on' && p.arg?.isStatic && p.arg.content==='click') ||
    (p.name==='bind' && p.arg?.isStatic && ['to','href'].includes(p.arg.content))))
    || n.props.some(p=>p.type===6 && ((p.name==='type' && p.value?.content==='submit') || ['href','to'].includes(p.name) && p.value?.content))
  if(!action)return null
  const getText=(nodes)=>nodes.map(n=>n.type===2?n.content:n.type===1?getText(n.children):'').join('')
  const hasDynamic=(nodes)=>nodes.some(n=>n.type===5 || n.type===1 && hasDynamic(n.children))
  if(hasDynamic(n.children))return null
  const label=compact(getText(n.children),72)
  if(!label || /^(?:关闭|取消|确定|确认|返回|重置|重试|刷新|是|否|close|cancel|ok|confirm|back|reset|yes|no)$/i.test(label))return null
  return {label,line}
}

function pageCategories(ctx,fact) {
  const value=fact?.category
  if(value===undefined||value===null) return {groups:[unclassified],groupBasis:'unknown',groupSource:null}
  const list=Array.isArray(value)?value:[value]
  if(!list.length || list.length>10 || list.some(label=>
    typeof label!=='string'||!label.trim()||label.trim().length>80||/[\u0000-\u001f]/.test(label)||label.trim()===unclassified)) {
    ctx.warn('invalid-page-category',fact.source.path,'页面用途分类不合法：'+fact.id)
    return {groups:[unclassified],groupBasis:'unknown',groupSource:null}
  }
  return {groups:[...new Set(list.map(label=>label.trim()))].sort(compare),groupBasis:'declared',groupSource:fact.source}
}

export function pageSourceConflict(fact, page) {
  if (!fact?.path || !page.path || fact.path === page.path || !page.evidence) return null
  return {code:'page-metadata-conflict',page:page.id,path:fact.source.path,line:fact.source.line,
    declaredPath:fact.path,actualPath:page.path,routeSource:page.evidence}
}

export function pageSourceConflicts(ctx) {
  pageRows(ctx)
  return ctx.pageSourceConflicts ?? []
}

function pageRows(ctx) {
  if (ctx.pages) return ctx.pages
  const metadata = pageFacts(ctx), discovered = new Map()
  ctx.pageSourceConflicts = []
  ctx.ruleAmbiguousRoutes = new Set()
  const routeSources = Array.isArray(ctx.ui.routeSources) ? ctx.ui.routeSources : []
  if (!routeSources.length) ctx.warn('no-route-source', null, '索引没有定位路由源码；目录以已登记的页面概要为准')
  for (const source of routeSources) for (const page of vueRoutePages(ctx, source)) {
    const old = discovered.get(page.id)
    if (old) ctx.ruleAmbiguousRoutes.add(page.id)
    if (old && (old.path !== page.path || old.route !== page.route)) {
      ctx.warn('ambiguous-route', source, '页面标识对应多个路由：' + page.id)
      discovered.set(page.id, {...old, path: null, evidence: null, role: null, ambiguous: true})
    } else if (!old) discovered.set(page.id, page)
  }
  for (const [id, {fact,dedicated}] of metadata) {
    if (discovered.has(id) || !fact) continue
    if (!fact.path && !dedicated) { ctx.warn('unverified-page', fact.source.path, '页面概要没有匹配到静态路由，且未提供明确源码：' + id); continue }
    const roots = uiRoots(ctx)
    const located = fact.path && (!dedicated || roots.length) && ctx.optional(fact.path, {roots}) !== null
    if (!located && !dedicated) continue
    discovered.set(id, {
      id, path: located ? fact.path : null, route: null, evidence: null, title: null, role: null,
    })
  }
  const referenceCounts=new Map()
  for (const p of discovered.values()) if(p.path) referenceCounts.set(p.path,(referenceCounts.get(p.path)||0)+1)
  const result = []
  for (const page of discovered.values()) {
    const entry = metadata.get(page.id)
    let fact = entry?.fact
    const pathConflict = pageSourceConflict(fact, page)
    if (pathConflict) {
      ctx.pageSourceConflicts.push(pathConflict)
      ctx.warn('page-metadata-conflict', fact.source.path, '页面概要源码与路由不一致：' + page.id)
      if (!entry.dedicated) fact = null
    }
    const scopeFeatures = (ctx.index.features || []).filter(f => page.path && f.ui?.sources?.includes(page.path))
    const featureIds = [...new Set([fact?.feature, ...scopeFeatures.map(f => f.id)].filter(Boolean))]
    const declared = scopeFeatures.filter(f => f.ui?.stage === 'accepted').map(f => f.id)
    const role = page.role || ((!entry?.dedicated || (page.path && !pathConflict)) ? normalizeRole(fact?.role) : null)
    if (page.role && fact?.role && normalizeRole(fact.role) !== page.role) ctx.warn('page-role-conflict', fact.source.path, '页面概要角色与静态路由用途不同：' + page.id)
    const fallback = !fact?.title && !page.title ? routeTitle(ctx,page) : null
    result.push({
      id: page.id, title: compact(fact?.title || page.title || fallback?.title || page.id, 100),
      titleBasis: fact?.title ? 'page-design' : page.title ? 'route-metadata' : fallback?.basis || 'route-id',
      titleSource: fact?.title ? fact.source : page.title ? page.evidence : fallback ? {path:fallback.path,line:fallback.line} : null,
      roleDetail: compact(fact?.role,100)||null,
      ...pageCategories(ctx,fact),
      summary: compact(fact?.summary) || null,
      summaryEvidence: compact(fact?.summary) ? {status:'page-design',...fact.source} : staticActionEvidence(ctx,page,referenceCounts.get(page.path)),
      path: page.path, route: page.route,
      role, roleBasis: page.role ? 'route-metadata' : role ? 'page-design' : 'unknown',
      routeGuard:page.routeGuard||'unknown',
      routeStatus: page.ambiguous ? 'ambiguous' : page.evidence ? 'static-route' : 'unverified-route',
      acceptanceStatus: declared.length ? 'recorded-unverified' : 'unknown',
      featureIds, declared, layouts:page.layouts||[], source: fact?.source || page.evidence || null, routeSource: page.evidence,
      dedicated:entry?.dedicated, design:fact?.design,
      ...(fact && own(fact, 'rules') ? {rules:fact.rules, ruleSource:fact.source} : {}),
    })
  }
  return ctx.pages = sortBy(result)
}
function filterPages(pages,{role,feature}={}) {
  const roleKey=normalizeRole(role)
  return pages.filter(p=>(!roleKey||p.role===roleKey)&&(!feature||p.featureIds.includes(feature)))
}
export function pageGroups(ctx, options={}) {
  return groupCounts(filterPages(pageRows(ctx),options),p=>p.groups)
}
export function pageOverviews(ctx, {role, feature, group} = {}) {
  const pages=pageRows(ctx)
  if(group&&!pages.some(p=>p.groups.includes(group)))
    throw new ResourceError('unknown-group','未知页面用途分类：'+group,{groups:pageGroups(ctx).map(g=>g.id).slice(0,15)})
  const selected=filterPages(pages,{role,feature}).filter(p=>!group||p.groups.includes(group))
  if(group) return selected.map(({id,title,summary,summaryEvidence,groups,groupBasis,role,routeGuard,routeStatus})=>({
    id,title,summary,groups,groupBasis,role,routeStatus,
    ...(summary===null?{summaryEvidence}:{}),...(routeGuard==='development-only'?{routeGuard}:{}),
  }))
  return selected.map(({id,title,titleBasis,titleSource,summary,summaryEvidence,path,route,role,roleBasis,routeGuard,routeStatus,acceptanceStatus,source,groups,groupBasis})=>({
    id,title,titleBasis,titleSource,summary,summaryEvidence,path,route,role,roleBasis,routeGuard,routeStatus,acceptanceStatus,source,groups,groupBasis,
  }))
}
function normalizeTag(value) {
  return value.replace(/([a-z0-9])([A-Z])/g, '$1-$2').toLowerCase()
}
function vueTemplateEvidence(ctx, ref, {silent=false}={}) {
  const cacheKey = 'template:' + ref
  ctx.templates ||= new Map()
  if (ctx.templates.has(cacheKey)) return ctx.templates.get(cacheKey)
  const body = ctx.optional(ref,{roots:uiRoots(ctx)})
  if (body === null || !/\.vue$/i.test(ref)) return null
  const tools = packageTools(ctx, ref), {ts, vue, dom} = tools
  if (!ts || !vue || !dom) { if(!silent)ctx.warn('component-parser-unavailable', ref, '未安装对应 Vue/TypeScript 模板解析依赖；不验证实际组件引用'); return null }
  let value
  try {
    const {descriptor, errors} = vue.parse(body,{filename:ref})
    if (errors.length || !descriptor.template || descriptor.template.src) throw Error('没有可静态解析的内联 Vue 模板')
    const tree = dom.parse(descriptor.template.content)
    const tags = new Set(), lines = new Map(), headings = [], actions = []
    const walk = (n,parent) => {
      if (n.type === 1) {
        const tag = normalizeTag(n.tag)
        tags.add(tag)
        const line=descriptor.template.loc.start.line + n.loc.start.line - 1
        if (!lines.has(tag)) lines.set(tag,line)
        if(actions.length<3){const fact=templateAction(n,line);if(fact&&!actions.some(a=>a.label===fact.label))actions.push(fact)}
        if (tag==='h1' && n.children.every(c=>c.type===2 || c.type===3)) {
          const title=compact(n.children.filter(c=>c.type===2).map(c=>c.content).join(''),100)
          if(title)headings.push({title,line})
        } else if (parent?.type===0 && n.tagType===1) {
          const title=compact(n.props.find(p=>p.type===6 && p.name==='title')?.value?.content,100)
          if(title)headings.push({title,line})
        }
      }
      if (Array.isArray(n.children)) n.children.forEach(c=>walk(c,n))
    }
    walk(tree)
    const tagImports = new Map()
    if (descriptor.scriptSetup) {
      const ast = scriptSource(ts,ref,descriptor.scriptSetup.content)
      for (const [name, spec] of staticImports(ts,ast)) {
        const target = resolvedModule(ctx,spec,ref,tools)
        if (target) tagImports.set(normalizeTag(name),target)
      }
    }
    value = {tags, lines, tagImports, headings, actions}
  } catch {
    if(!silent) ctx.warn('component-parse-error', ref, '无法读取此文件的实际 Vue 模板')
    else return null
    value = null
  }
  ctx.templates.set(cacheKey,value)
  return value
}

function consumerRef(use) {
  return use.startsWith('template:') ? use.slice('template:'.length) : safeRelative(use) ? use : null
}
function checkConsumer(ctx, item, use) {
  const ref = consumerRef(use)
  if (!ref) return {ref: use, status: 'declared-unverified'}
  const evidence = vueTemplateEvidence(ctx, ref)
  if (!evidence) return {path: ref, status: 'declared-unverified'}
  const {tags,lines,tagImports} = evidence
  if (item.origin === 'project') {
    const tag = [...tagImports].find(([tag,p]) => p === item.path && tags.has(tag))?.[0]
    if (tag) return {path: ref, line: lines.get(tag), status: 'static-template-use'}
  }
  const tag = normalizeTag(item.name)
  if (tags.has(tag)) return {path: ref, line: lines.get(tag), status: 'template-tag-only'}
  return {path: ref, status: 'not-verified-in-template'}
}

export function componentDetails(ctx, id, {limit = 20,status='formal'} = {}) {
  const items = componentSet(ctx,status)
  const exact = items.find(a => a.id === id)
  const byName = status==='formal'?items.filter(a => a.name === id):[]
  if (!exact && byName.length > 1) throw new ResourceError('ambiguous-id','组件名称不唯一，请使用资源 id',{candidates: byName.map(x => x.id).slice(0,15)})
  const item = exact || byName[0]
  if (!item) throw new ResourceError('not-found','未定位到指定组件：' + id)
  const {uses,...detail} = item
  if(status==='candidate'){
    const code=ctx.read(item.path,{roots:uiRoots(ctx)})
    const at=code.indexOf(item.anchor)
    return {...detail,sourceStatus:'located-candidate',code:{path:item.path,line:at<0?null:code.slice(0,at).split(/\r?\n/).length,anchor:item.anchor,anchorStatus:at<0?'declared-anchor':'literal-anchor'},specSource:registrySpecSource(ctx,item.spec),consumers:registeredUses(ctx,uses,{limit}),totalConsumers:uses.length,omittedConsumers:Math.max(0,uses.length-limit)}
  }
  const code = item.path && ctx.optional(item.path,{roots:uiRoots(ctx)})
  const match = item.spec?.match(/(?:[^\s\x60，；;]+\/)?[^\s\x60，；;]+\.md/)
  const specRef = match?.[0]?.startsWith('docs/') || match?.[0]?.startsWith('.BearWhite/') ? match[0] : null
  return {...detail, sourceStatus: item.origin === 'library' ? 'third-party' : code !== null ? 'located' : 'missing',
    code: item.path && code !== null ? {path:item.path, line:1} : null,
    specSource: specRef && ctx.optional(specRef) !== null ? {path:specRef, line:1} : null,
    consumers: uses.slice(0,limit).map(use => checkConsumer(ctx,item,use)), totalConsumers:uses.length,
    omittedConsumers:Math.max(0,uses.length-limit)}
}

function pageAcceptance(ctx, page) {
  if (!page.path || !page.declared.length) return {status:'unknown', basis:null}
  const verifiedRoute = page.routeStatus === 'static-route' ? page.route : null
  const acceptedNames = new Set((page.dedicated ? [page.id,verifiedRoute] : [page.id,page.route,page.title]).filter(Boolean))
  let verified = null, stale = false
  for (const id of page.declared) {
    const feature = ctx.index.features.find(f => f.id === id)
    if (!feature?.path) continue
    const ref = path.posix.join(path.posix.dirname(feature.path),'验收记录.json')
    const input = ctx.optional(ref)
    if (!input) continue
    try {
      const record = JSON.parse(input)
      const scope = validateManualRecord(ctx.root,feature,record)
      if (!scope.has(page.path)) continue
      // A matching fingerprint alone proves that this file was covered, not that this route/role was accepted.
      const pageScope = record.scope.some(s => acceptedNames.has(s.page) && page.role && normalizeRole(s.role) === page.role)
      if (pageScope) return {status:'verified-accepted', basis:ref}
      verified = {status:'verified-feature-source-only',basis:ref}
    } catch {
      stale = true
    }
  }
  return verified || (stale ? {status:'recorded-stale-or-invalid',basis:null} : {status:'recorded-unverified',basis:null})
}

function legacyPageDesignSections(ctx, page, resources, limit) {
  const found=[]
  for(const ref of resources) {
    const input=ctx.optional(ref.path)
    if(input===null) continue
    const lines=input.split(/\r?\n/)
    let start=-1, title='', fence=null
    for(const [i,line] of lines.entries()){
      const ticks=line.match(/^\s*(\x60{3,}|~{3,})/)
      if(ticks){
        if(!fence)fence=ticks[1]
        else if(ticks[1][0]===fence[0]&&ticks[1].length>=fence.length)fence=null
        continue
      }
      if(fence)continue
      const h=line.match(/^ {0,3}#{2,6}\s+(.+)/)
      if(!h)continue
      if(start!==-1){
        found.push({path:ref.path,line:start+1,section:title,
          excerpt:lines.slice(start+1,Math.min(i,start+1+limit)).map((text,j)=>({line:start+2+j,text:text.slice(0,220),truncated:text.length>220})),
          omittedLines:Math.max(0,i-start-1-limit)})
        break
      }
      if((page.title!==page.id && h[1].includes(page.title)) || /页面|界面|布局|交互|界面与角色|用户怎样操作|\b(?:UI|Page layout|Interaction)\b/i.test(h[1])){
        start=i;title=compact(h[1])
      }
    }
    if(start!==-1&&!found.some(x=>x.path===ref.path))found.push({path:ref.path,line:start+1,section:title,
      excerpt:lines.slice(start+1,start+1+limit).map((text,j)=>({line:start+2+j,text:text.slice(0,220),truncated:text.length>220})),
      omittedLines:Math.max(0,lines.length-start-1-limit)})
    if(found.length===3)break
  }
  return found
}

function uiPageSections(ctx, design, limit) {
  if (!design) return {designSource:null, designSections:[], omittedDesignSections:0}
  const {source,title,bodyStart,sections,end} = design
  const lines = ctx.read(source.path).split(/\r?\n/)
  const ranges = sections.map(({title,index}, i) => ({title,line:index+1,start:index+1,end:sections[i+1]?.index ?? end}))
  const introEnd = sections[0]?.index ?? end
  if (lines.slice(bodyStart,introEnd).some(line => line.trim())) {
    ranges.unshift({title,line:source.line,start:bodyStart,end:introEnd})
  }
  const designSections = ranges.slice(0,limit).map(({title,line,start,end}) => {
    let first = start, last = end
    while (first < last && !lines[first].trim()) first++
    while (last > first && !lines[last-1].trim()) last--
    return {path:source.path, line, title, content:lines.slice(first,last).join('\n')}
  })
  return {designSource:source, designSections, omittedDesignSections:Math.max(0,ranges.length-limit)}
}

export function pageDetails(ctx, id, {limit = 20} = {}) {
  const page = pageRows(ctx).find(p => p.id === id)
  if (!page) throw new ResourceError('not-found','未定位到指定页面：' + id)
  const {declared,layouts,dedicated,design,rules,ruleSource,...details} = page
  const components = page.path ? componentRows(ctx).filter(c => !deprecated(c)) : []
  const evidence = page.path ? vueTemplateEvidence(ctx,page.path) : null
  const used = []
  if (page.path) for (const c of components) {
    const refAlias = c.origin === 'project' && evidence ? [...evidence.tagImports].find(([tag,ref]) => ref===c.path && evidence.tags.has(tag))?.[0] : null
    const declaredOnPage = c.uses.some(u => consumerRef(u) === page.path)
    if (!refAlias && !declaredOnPage) continue
    const match = refAlias
      ? {path:page.path,line:evidence.lines.get(refAlias),status:'static-template-use'}
      : checkConsumer(ctx,c,'template:' + page.path)
    used.push({id:c.id,name:c.name,origin:c.origin,path:c.path,status:c.status,match})
  }
  used.sort((a,b) => (a.match.status === 'static-template-use' ? 0 : 1) - (b.match.status === 'static-template-use' ? 0 : 1) || compare(a.id,b.id))
  const featureResources = (ctx.index.features || []).filter(f => f.path && page.featureIds.includes(f.id)).map(f=>({id:f.id,path:f.path}))
  const acceptance = pageAcceptance(ctx,page)
  return {...details, ...(Array.isArray(rules) ? {rules:rules.map(rule => ({...rule,source:ruleSource}))} : {}),
    acceptanceStatus:acceptance.status, acceptanceBasis:acceptance.basis,
    layoutSource:page.source, routeLayouts:layouts.slice(0,limit), omittedRouteLayouts:Math.max(0,layouts.length-limit),
    ...(dedicated ? uiPageSections(ctx,design,limit) : {designSections:legacyPageDesignSections(ctx,page,featureResources.slice(0,limit),Math.min(limit,6))}),
    componentEvidence:evidence?'static-vue-template':dedicated&&!page.path?'unknown':'declared-only',
    components:used.slice(0,limit), totalComponents:used.length, omittedComponents:Math.max(0,used.length-limit),
    featureResources:featureResources.slice(0,limit), omittedFeatureResources:Math.max(0,featureResources.length-limit)}
}

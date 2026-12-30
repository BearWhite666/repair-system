import {groupCounts, markdownFacts, tableCells, ResourceError, registryRows, resourceList, assertReference, registeredUses, validateUsePaths, registrySpecSource} from './ui-resource-data.mjs'

const unknown = '未分类'
const compare = (a,b) => a < b ? -1 : a > b ? 1 : 0
const clean = (value, max = 150) => typeof value === 'string' ? value.trim().replace(/\s+/g,' ').slice(0,max) : ''
const tokenName = /^--[\w\u0080-\uffff-]+$/

function category(name, comments) {
  // Interpret explicit source nomenclature, never infer purposes from CSS values.
  if (/(?:^|-)(?:font|line-height|letter-spacing|leading|tracking|typography)(?:-|$)/i.test(name)) return ['字体',null]
  if (/(?:^|-)(?:space|spacing|gap)(?:-|$)/i.test(name)) return ['间距',null]
  if (/(?:^|-)(?:radius|radii|rounding)(?:-|$)/i.test(name)) return ['圆角',null]
  if (/(?:^|-)(?:shadow|elevation)(?:-|$)/i.test(name)) return ['阴影',null]
  if (/(?:^|-)(?:z-index|layer|z)(?:-|$)/i.test(name)) return ['层级',null]
  if (/(?:^|-)(?:animation|duration|transition|ease|easing|motion)(?:-|$)/i.test(name)) return ['动效',null]
  if (/(?:^|-)(?:size|width|height)(?:-|$)/i.test(name)) return ['尺寸',null]
  // Color groups are based on explicitly named semantic segments or a palette section.
  const color = /(?:^|-)(?:color|colour)(?:-|$)/i.test(name)
  if (/原始色阶|调色板|palette/i.test(comments) || /色阶/.test(comments) && /-\d+$/.test(name)) return ['颜色','原始色阶']
  if (color || /颜色|色彩|调色|表面|文字|边框|品牌|功能色|遮罩/.test(comments)) {
    if (/(?:^|-)(?:bg|background|surface|fill)(?:-|$)/i.test(name)) return ['颜色','背景']
    if (/(?:^|-)(?:text|fg|foreground)(?:-|$)/i.test(name)) return ['颜色','文字']
    if (/(?:^|-)(?:border|divider|outline|stroke)(?:-|$)/i.test(name)) return ['颜色','边框']
    if (/(?:^|-)(?:icon)(?:-|$)/i.test(name)) return ['颜色','图标']
    if (/(?:^|-)(?:success|danger|error|warn|warning|info)(?:-|$)/i.test(name)) return ['颜色','状态']
    if (/(?:^|-)(?:primary|secondary|brand|accent)(?:-|$)/i.test(name)) return ['颜色','品牌']
    if (/表面/.test(comments)) return ['颜色','背景']
    if (/文字/.test(comments)) return ['颜色','文字']
    if (/边框/.test(comments)) return ['颜色','边框']
    if (/品牌/.test(comments)) return ['颜色','品牌']
    if (/功能色/.test(comments)) return ['颜色','状态']
    if (/遮罩/.test(comments)) return ['颜色','遮罩']
    return ['颜色',unknown]
  }
  if (/字体|字重|行高|字间距/.test(comments)) return ['字体',null]
  if (/间距/.test(comments)) return ['间距',null]
  if (/圆角/.test(comments)) return ['圆角',null]
  if (/阴影/.test(comments)) return ['阴影',null]
  return [unknown,null]
}

function themeName(selector) {
  const themes = [...selector.matchAll(/\[\s*data-(?:color-)?theme\s*=\s*['"]?([\w-]+)['"]?\s*\]|\bprefers-color-scheme\s*:\s*([\w-]+)/gi)].map(m => m[1] || m[2])
  if (themes.length) return [...new Set(themes)]
  if (/(?:^|,\s*|\s):root\b/.test(selector)) return ['default']
  return null
}

// Walk CSS declaration boundaries and preserve nesting, quote/paren state and line locations.
// Token values are never executed. Unsupported token file formats are reported by the caller.
function cssDefinitions(ctx, source, text) {
  const out = [], stack = []
  let quote = '', parens = 0, section = ''
  let line = 1, segmentLine = 1, segment = '', comment = ''
  const add = () => {
    const parts = segment.match(/^\s*(--[\w\u0080-\uffff-]+)\s*:\s*([\s\S]+?)\s*$/)
    if (!parts || !stack.length) return
    const selector = stack.join(' › ')
    out.push({name:parts[1],value:parts[2].trim(),themes:themeName(selector),selector,path:source,
      line:segmentLine+(segment.slice(0,segment.indexOf(parts[1])).match(/\n/g)||[]).length,
      comments:(section + ' ' + comment).trim(),
    })
  }
  const reset = () => {segment = ''; segmentLine = line}
  for (let i=0; i<text.length; ++i) {
    const char = text[i]
    if (char === '\n') line++
    if (quote) {
      segment += char
      if (char === '\\' && i+1 < text.length) {
        segment += text[++i]
        if (text[i] === '\n') line++
      } else if (char === quote) quote = ''
      continue
    }
    if (char === '/' && text[i+1] === '*') {
      const end = text.indexOf('*/',i+2)
      if (end < 0) {ctx.warn('unclosed-css-comment',source,'Token 源包含未闭合注释'); break}
      const description = text.slice(i+2,end)
      const count = (description.match(/\n/g)||[]).length
      if (/^\s*-{3,}/.test(description)) {section = clean(description); comment=''}
      else comment = clean(description)
      segment += ' ' + '\n'.repeat(count)
      line += count
      i=end+1
      continue
    }
    if (char === "'" || char === '"') {quote=char; segment+=char; continue}
    if (char === '(') parens++
    if (char === ')' && parens) parens--
    if (parens) {segment+=char; continue}
    if (char === '{') {
      const sel = clean(segment, 300)
      if (/^--[\w-]+\s*:/.test(sel)) ctx.warn('unsupported-css-declaration',source,'部分 Token 使用嵌套 CSS 值，可能未收录')
      stack.push(sel)
      comment='';reset(); continue
    }
    if (char === ';' || char === '}') {
      add()
      if (char === '}') stack.pop()
      if(char==='}')comment='';reset(); continue
    }
    segment+=char
  }
  if (quote || parens || stack.length) ctx.warn('incomplete-css',source,'Token 源有未闭合的语法，目录可能不完整')
  return out
}

function specTokenMeanings(ctx, definitions) {
  const ref=ctx.ui.design,input=ctx.optional(ref)
  if(!input) return new Map()
  const documented=new Map()
  let fence=null,prefix=null,columns=null
  for(const [idx,line] of input.split(/\r?\n/).entries()){
    const ticks=line.match(/^\s*(\x60{3,}|~{3,})/)
    if(ticks){
      if(!fence)fence=ticks[1]
      else if(ticks[1][0]===fence[0]&&ticks[1].length>=fence.length)fence=null
      columns=null;continue
    }
    if(fence)continue
    if(/省略.{0,12}前缀|前缀.{0,12}省略|\bprefix\b.{0,100}\bomit(?:ted)?\b|\bomit(?:ted)?\b.{0,100}\bprefix\b/i.test(line)){
      const ids=[...line.matchAll(/\x60(--[\w-]+-)\x60/g)].map(m=>m[1])
      if(new Set(ids).size===1)prefix=ids[0]
      else if(ids.length>1){prefix=null;ctx.warn('ambiguous-token-prefix',ref,'规范声明多个缩写前缀，无依据选择')}
    }
    const cells=tableCells(line)
    if(!cells){columns=null;continue}
    if(/^\s*\|(?:\s*:?-+:?\s*\|)+\s*$/.test(line))continue
    const alias=(choices)=>cells.findIndex(c=>choices.includes(c.toLowerCase()))
    const idColumn=alias(['语义','token','token 名称','令牌','变量','variable','css variable'])
    const purposeColumn=alias(['用途','语义用途','用处','作用','purpose','use','usage'])
    if(idColumn>=0&&purposeColumn>=0){columns={idColumn,purposeColumn};continue}
    if(!columns)continue
    const raw=cells[columns.idColumn]||'',summary=clean(cells[columns.purposeColumn])
    const id=tokenName.test(raw)?raw:prefix&&/^[\w-]+$/.test(raw)?prefix+raw:null
    if(!id||!definitions.has(id)||!summary)continue
    const old=documented.get(id)
    if(documented.has(id)&&old?.summary!==summary){
      documented.set(id,null)
      ctx.warn('ambiguous-token-meaning',ref,'同一 Token 的用途声明冲突：'+id)
    } else if(!old) documented.set(id,{summary,source:{path:ref,line:idx+1},idBasis:raw===id?'exact-id':'documented-prefix'})
  }
  return documented
}

function runtimeTokenRows(ctx) {
  if (ctx.tokens) return ctx.tokens
  const manual = new Map(), grouped = new Map()
  for (const m of markdownFacts(ctx,ctx.ui.design,'ui-token')) {
    if (!tokenName.test(m.name) || !clean(m.group)) {
      ctx.warn('invalid-token-metadata',m.source.path,'Token 分类元数据缺少有效名称或类别'); continue
    }
    if (manual.has(m.name)) {ctx.warn('duplicate-token-metadata',m.source.path,'Token 分类元数据重复：'+m.name); manual.set(m.name,null); continue}
    manual.set(m.name,m)
  }
  const sources = ctx.ui.tokenSources ?? []
  if (!sources.length) ctx.warn('no-token-source',null,'索引没有定位 Token 源')
  for (const source of sources) {
    if (!/\.css$/i.test(source)) {
      ctx.warn('unsupported-token-source',source,'当前只投影 CSS 自定义属性；其他格式不视为不存在'); continue
    }
    const text = ctx.optional(source)
    if (text === null) continue
    for (const d of cssDefinitions(ctx,source,text)) {
      if (!grouped.has(d.name)) grouped.set(d.name,[])
      grouped.get(d.name).push(d)
    }
  }
  for (const [id,m] of manual) if (m && !grouped.has(id)) ctx.warn('token-metadata-without-source',m.source.path,'Token 元数据没有对应 CSS 声明：'+id)
  const meanings=specTokenMeanings(ctx,grouped)
  ctx.tokens = [...grouped].map(([id,definitions]) => {
    const choice = manual.get(id)
    const selected = definitions.map(d=>category(id,d.comments)).find(([g])=>g!==unknown) || [unknown,null]
    const [group,subgroup] = choice ? [clean(choice.group,70),clean(choice.subgroup,70)||null] : selected
    const meaning=meanings.get(id)
    const hasChoice=!!clean(choice?.summary)
    return {id,group,subgroup,summary:clean(choice?.summary)||meaning?.summary||null,
      semanticSource:hasChoice?choice.source:meaning?.source||null,
      semanticBasis:hasChoice?'explicit-metadata':meaning?.idBasis||null,definitions}
  }).sort((a,b)=>compare(a.id,b.id))
  return ctx.tokens
}
const tokenColumns=['ID','分类','子分类','语义','规范引用','定义文件','实际使用位置']
function registeredTokens(ctx,ref,status,runtime) {
  return registryRows(ctx,ref,tokenColumns).map(({row,source})=>{
    const id=row.ID, files=resourceList(row['定义文件']),uses=resourceList(row['实际使用位置'])
    if(!tokenName.test(id)||!files.length||status==='candidate'&&!uses.length)
      throw new ResourceError('invalid-resource-registry','Token 登记缺少真实变量、定义文件或候选实际使用位置',{...source,id})
    for(const file of files){
      assertReference(ctx,file)
      if(!ctx.ui.tokenSources?.includes(file))throw new ResourceError('invalid-resource-registry','Token 定义不在索引声明的 tokenSources：'+file,{...source,id})
    }
    validateUsePaths(ctx,uses,{token:true})
    const existing=runtime.find(x=>x.id===id)
    if(!existing || files.some(f=>!existing.definitions.some(d=>d.path===f)) || existing.definitions.some(d=>!files.includes(d.path)))
      throw new ResourceError('invalid-resource-registry','Token 登记定义文件与实际变量声明不一致：'+id,{...source,id})
    const summary=clean(row['语义'])
    return {...existing,resourceStatus:status,group:clean(row['分类'],70)||unknown,subgroup:clean(row['子分类'],70)||null,
      summary:summary||existing.summary,semanticSource:summary?source:existing.semanticSource,
      semanticBasis:summary?'registry-semantics':existing.semanticBasis,spec:clean(row['规范引用'],240)||null,
      source,definitionFiles:files,uses}
  })
}
function tokenSet(ctx,status='formal'){
  if(!ctx.tokenLifecycle){
    const runtime=runtimeTokenRows(ctx)
    const candidate=registeredTokens(ctx,ctx.ui.tokenCandidates,'candidate',runtime)
    const candidateIds=new Set(candidate.map(t=>t.id))
    const formal=ctx.ui.tokenAssets?registeredTokens(ctx,ctx.ui.tokenAssets,'formal',runtime):
      runtime.filter(t=>!candidateIds.has(t.id)).map(t=>({...t,resourceStatus:'formal'}))
    const formalIds=new Set(formal.map(t=>t.id))
    for(const c of candidate)if(formalIds.has(c.id))throw new ResourceError('duplicate-resource-id','同一 Token ID 同时登记于正式与候选表：'+c.id,{id:c.id,source:c.source})
    if(ctx.ui.tokenAssets){
      const unregistered=runtime.filter(t=>!formalIds.has(t.id)&&!candidateIds.has(t.id))
      if(unregistered.length)ctx.warn('unregistered-token',ctx.ui.tokenAssets,'存在 '+unregistered.length+' 个未登记 Token；不会自动归为正式或候选')
    }
    ctx.tokenLifecycle={formal:formal.sort((a,b)=>compare(a.id,b.id)),candidate:candidate.sort((a,b)=>compare(a.id,b.id))}
  }
  return ctx.tokenLifecycle[status]
}
export function tokenGroups(ctx,{status='formal'}={}) {return groupCounts(tokenSet(ctx,status))}
export function tokenDirectory(ctx,{group,subgroup,query,status='formal'}={}) {
  let entries=tokenSet(ctx,status).filter(t=>t.group===group)
  const knownOther=status==='candidate'?tokenSet(ctx,'formal').filter(t=>t.group===group):[]
  if(!entries.length && status==='candidate' && (!ctx.ui.tokenCandidates||knownOther.length))return {level:'entries',items:[]}
  if (!entries.length) throw new ResourceError('unknown-group','未知 Token 分类：'+group,{groups:tokenGroups(ctx,{status}).slice(0,15).map(g=>g.id)})
  const useSubgroup=entries.some(t=>t.subgroup)
  if (!subgroup && useSubgroup) return {level:'subgroups',items:groupCounts(entries,e=>[e.subgroup||unknown])}
  if (subgroup) {
    entries=entries.filter(t=>(t.subgroup||unknown)===subgroup)
    if(!entries.length&&status==='candidate'&&knownOther.some(t=>(t.subgroup||unknown)===subgroup))return {level:'entries',items:[]}
    if (!entries.length) throw new ResourceError('unknown-subgroup','未知 Token 子类：'+subgroup,{group})
  }
  const q=query?.toLowerCase()
  return {level:'entries',items:entries.filter(e=>!q || [e.id,e.summary].some(s=>s?.toLowerCase().includes(q)))
    .map(({id,group,subgroup,summary,resourceStatus})=>({id,group,subgroup,summary,resourceStatus}))}
}
export function tokenDetails(ctx,id,{limit=20,status='formal'}={}) {
  const item=tokenSet(ctx,status).find(t=>t.id===id)
  if (!item) throw new ResourceError('not-found','未定位到指定 Token：'+id)
  const {definitions,uses,...meta}=item
  return {...meta,definitions:definitions.slice(0,limit).map(({comments,name,value,...d})=>({...d,value:value.slice(0,300),valueTruncated:value.length>300})),
    totalDefinitions:definitions.length,omittedDefinitions:Math.max(0,definitions.length-limit),
    ...(uses?{specSource:registrySpecSource(ctx,item.spec),consumers:registeredUses(ctx,uses,{limit,token:id}),totalConsumers:uses.length,omittedConsumers:Math.max(0,uses.length-limit)}:{}),
    valueEvidence:'css-declarations-only'}
}

function markdownHeadings(input) {
  const headings=[],lines=input.split(/\r?\n/),stack=[]
  let fence=null
  for (const [i,line] of lines.entries()) {
    const ticks=line.match(/^\s*(\x60{3,}|~{3,})/)
    if (ticks) {
      if (!fence) fence=ticks[1]
      else if(ticks[1][0]===fence[0] && ticks[1].length>=fence.length) fence=null
      continue
    }
    if(fence) continue
    const match=line.match(/^ {0,3}(#{1,6})[ \t]+(.+?)\s*#*\s*$/)
    if(!match) continue
    const depth=match[1].length,title=clean(match[2],180)
    while(stack.length && stack.at(-1).depth>=depth) stack.pop()
    const row={id:'L'+(i+1),title,line:i+1,depth,parents:stack.map(x=>x.title)}
    headings.push(row)
    stack.push(row)
  }
  return {headings,lines}
}
export function specOverviews(ctx) {
  const input=ctx.optional(ctx.ui.design)
  if (input===null) {if(!ctx.ui.design) ctx.warn('no-spec-source',null,'索引没有定位 UI 设计规范');return []}
  return markdownHeadings(input).headings.map(({depth,...row})=>({...row,path:ctx.ui.design}))
}
export function specDetails(ctx,id,{limit=12}={}) {
  const ref=ctx.ui.design, input=ctx.optional(ref)
  if(input===null) throw new ResourceError('source-unavailable','UI 规范不可用')
  const {headings,lines}=markdownHeadings(input)
  const exact=headings.find(h=>h.id===id)
  const byTitle=headings.filter(h=>h.title===id)
  if (!exact && byTitle.length>1) throw new ResourceError('ambiguous-id','规范章节标题不唯一，请使用行号 ID',{candidates:byTitle.slice(0,15).map(h=>h.id)})
  const chosen=exact||byTitle[0]
  if(!chosen) throw new ResourceError('not-found','未定位到指定 UI 规范章节：'+id)
  const next=headings.find(h=>h.line>chosen.line)
  const end=next?.line-1 || lines.length
  return {id:chosen.id,title:chosen.title,parents:chosen.parents,path:ref,line:chosen.line,
    excerpt:lines.slice(chosen.line,Math.min(end,chosen.line+limit)).map((line,i)=>({line:chosen.line+i+1,text:line.slice(0,220),truncated:line.length>220})),
    omittedLines:Math.max(0,end-chosen.line-limit),
    children:headings.filter(h=>h.line>chosen.line && h.depth===chosen.depth+1 && h.parents.join('\n')===[...chosen.parents,chosen.title].join('\n'))
      .slice(0,limit).map(({id,title,line})=>({id,title,line}))}
}

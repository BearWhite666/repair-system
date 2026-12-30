import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import {runCatalog} from './resource-catalog.mjs'
import {runUIResourceSearch} from './ui-resource-search.mjs'
import {checkedPath, resourceContext} from './ui-resource-data.mjs'
import {tokenGroups} from './ui-token-resources.mjs'

const home='.BearWhite/sdlc-workflow/'
function fixture(t,{mode='present'}={}) {
  const root=fs.mkdtempSync(path.join(os.tmpdir(),'sdlc-resource-'))
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}))
  const write=(ref,value)=>{
    const p=path.join(root,ref)
    fs.mkdirSync(path.dirname(p),{recursive:true})
    fs.writeFileSync(p,value)
  }
  const index={schemaVersion:2,businessResources:{},features:[],
    ui:mode==='present'?{mode:'present',reason:'Non-Vue UI demonstration',framework:'other',sourceRoots:['web'],design:'ui-spec.md',assets:'ui-assets.md',pageSources:['pages.md'],tokenSources:['web/tokens.css']}:
      {mode:'none',reason:'CLI project with no human interface'}}
  const setIndex=(value=index)=>write(home+'feature-index.json',JSON.stringify(value))
  if (mode==='present') {
    write('web/Main.svelte','<main>Hello</main>')
    write('web/Table.svelte','<table></table>')
    write('web/Main.vue','<template><div/></template>')
    write('pages.md','# Pages\n<!-- ui-page: {"id":"orders","title":"Orders","path":"web/Main.svelte","role":"REPORTER","summary":"Track orders"} -->\n'+
      '\x60\x60\x60md\n<!-- ui-page: {"id":"not-a-page","path":"web/Main.svelte"} -->\n\x60\x60\x60')
    write('ui-spec.md','# UI spec\n## Layout\nOne\n## Layout\nTwo\n\x60\x60\x60md\n## Not a heading\n\x60\x60\x60\n## Tokens\n<!-- ui-token: {"name":"--project-special","group":"文字语义","subgroup":"标题","summary":"Heading role"} -->')
    write('ui-assets.md',[
      '| 名称 | 路径 | 复用场景 | 必需用处 | 状态 | 规范审查 | 分类 |',
      '| --- | --- | --- | --- | --- | --- | --- |',
      '| Table | web/Table.svelte | reusable data table | template:web/Main.svelte | 已抽离 | UI spec | 数据展示；布局 |',
      '| Z-old | web/Table.svelte | no longer use | template:web/Main.svelte | depreCated | UI spec | 数据展示 |',
      '| Legacy | web/Table.svelte | older asset | template:web/Main.svelte | 已抽离 | UI spec | - |',
      '',
      '| 库 | 组件 | 实际用处 | 分类 |',
      '| --- | --- | --- | --- |',
      '| widget-lib | Table | template:web/Main.svelte | 数据展示 |',
      '',
      '\x60\x60\x60md','| 名称 | 路径 | 分类 |','| --- | --- | --- |','| Fake | web/does-not-exist | 反馈 |','\x60\x60\x60',
    ].join('\n'))
    write('web/tokens.css',[
      '/* ---------- 基础 Token（原始色阶） ---------- */',
      ':root { --project-blue-100: #eee; }',
      '/* ---------- Semantic ---------- */',
      ":root, [data-theme='light'] { --project-color-bg: #fff; --project-space-4: 1rem; --project-special: var(--typ, rgba(0,0,0,0)); }",
      '@media (prefers-color-scheme: dark) {',
      "  [data-theme='dark'] { --project-color-bg: #000; color: var(--not-declared); }",
      '}',
      '/* --ghost-token: fake; */',
    ].join('\n'))
  }
  setIndex()
  const catalog=(...args)=>runCatalog(['--root',root,...args])
  const ui=(...args)=>catalog('--domain','ui',...args)
  const detail=(kind,id,...args)=>runUIResourceSearch(['--root',root,'--kind',kind,'--id',id,...args])
  return {root,write,setIndex,index,catalog,ui,detail}
}
test('global business locator returns design entrance and immediate dependency without reading full docs',t=>{
  const f=fixture(t)
  f.write('requirements.md','# Requirements\nThis text is intentionally not catalog output.')
  f.index.businessResources.requirements='requirements.md'
  f.index.features.push({id:'other',title:'Other',status:'planned',path:null,history:[],dependsOn:[]},
    {id:'orders',title:'Orders',status:'planned',path:null,history:[],dependsOn:['other'],summary:'Review orders',keywords:['order']})
  f.setIndex()
  const list=f.catalog('--domain','business','--list','--limit','1')
  assert.equal(list.items[0].id,'orders')
  assert.equal(list.pagination.nextOffset,1)
  assert.deepEqual(list.globalResources,[{type:'requirements',path:'requirements.md'}])
  const detail=f.catalog('--domain','business','--feature','orders')
  assert.deepEqual(detail.dependsOn,['other'])
  assert.equal(detail.ui.pageCatalog.at(-1),'orders')
  assert.ok(!JSON.stringify(detail).includes('intentionally'))
})
test('component catalog first emits group counts, expands only a selected group with pagination',t=>{
  const f=fixture(t)
  const groups=f.ui('--kind','component')
  assert.deepEqual(groups.items.find(x=>x.id==='数据展示'),{id:'数据展示',count:2,projectCount:1,libraryCount:1})
  assert.equal(groups.items.find(x=>x.id==='未分类').count,1)
  assert.ok(!JSON.stringify(groups).includes('web/Table'))
  const list=f.ui('--kind','component','--group','数据展示','--limit','1')
  assert.equal(list.items[0].id,'Table')
  assert.equal(list.pagination.nextOffset,1)
  assert.equal(f.ui('--kind','component','--group','数据展示','--offset','1','--limit','1').items[0].id,'widget-lib/Table')
  const detail=f.detail('component','Table').item
  assert.equal(detail.code.path,'web/Table.svelte')
  assert.equal(detail.consumers[0].status,'declared-unverified')
  assert.equal(f.detail('component','widget-lib/Table').item.origin,'library')
  const narrow=f.ui('--kind','component','--query','Widget-lib/Table','--limit','1')
  assert.deepEqual(narrow.items.map(c=>[c.id,c.match]),[['widget-lib/Table','exact-id']])
  assert.equal(f.ui('--kind','component','--query','does-not-exist').pagination.total,0)
  assert.throws(()=>f.ui('--kind','component','--query','T'),{code:'invalid-args'})
  assert.throws(()=>f.detail('component','Fake'),{code:'not-found'})
})
test('page catalog separates declared source from actual router, excludes fenced metadata and shows design evidence',t=>{
  const f=fixture(t)
  const p=f.ui('--kind','page','--role','报修人')
  assert.equal(p.pagination.total,1)
  assert.equal(p.items[0].id,'orders')
  assert.equal(p.items[0].routeStatus,'unverified-route')
  assert.equal(p.items[0].role,'user')
  assert.equal(p.items[0].summaryEvidence.status,'page-design')
  assert.equal(p.items[0].acceptanceStatus,'unknown')
  const d=f.detail('page','orders').item
  assert.equal(d.componentEvidence,'declared-only')
  assert.ok(d.components.every(c=>c.match.status==='declared-unverified'))
})
test('Token browsing independent of components; category -> semantic subgroup -> names -> exact theme declarations',t=>{
  const f=fixture(t)
  const g=f.ui('--kind','token','--groups')
  assert.deepEqual(g.items.find(x=>x.id==='颜色'),{id:'颜色',count:2})
  assert.ok(!JSON.stringify(g).includes('--project-color-bg'))
  const colors=f.ui('--kind','token','--group','颜色')
  assert.equal(colors.level,'subgroups')
  assert.equal(colors.items.find(x=>x.id==='背景').count,1)
  const backgrounds=f.ui('--kind','token','--group','颜色','--subgroup','背景')
  assert.deepEqual(backgrounds.items.map(t=>t.id),['--project-color-bg'])
  assert.ok(!JSON.stringify(backgrounds).includes('#fff'))
  const token=f.detail('token','--project-color-bg').item
  assert.deepEqual(token.definitions.map(t=>[t.themes,t.value,t.line]),[[['light'],'#fff',4],[['dark'],'#000',6]])
  assert.equal(f.detail('token','--project-special').item.semanticSource.path,'ui-spec.md')
  assert.throws(()=>f.detail('token','--not-declared'),{code:'not-found'})
  assert.throws(()=>f.detail('token','--ghost-token'),{code:'not-found'})
})
test('specification headings are exact and duplicates require disambiguation',t=>{
  const f=fixture(t)
  const list=f.ui('--kind','spec')
  assert.equal(list.items.some(x=>x.title==='Not a heading'),false)
  assert.throws(()=>f.detail('spec','Layout'),{code:'ambiguous-id'})
  const d=f.detail('spec','L4','--limit','1').item
  assert.deepEqual(d.excerpt,[{line:5,text:'Two',truncated:false}])
  assert.ok(d.omittedLines>0)
})
test('explicit no-UI, legacy undecided state, invalid index and bad pagination remain distinct',t=>{
  const f=fixture(t,{mode:'none'})
  assert.equal(f.ui('--kind','page').status,'no-ui')
  assert.equal(f.detail('component','x').status,'no-ui')
  fs.unlinkSync(path.join(f.root,home,'feature-index.json'))
  assert.equal(f.ui('--kind','page').status,'ui-undetermined')
  f.write(home+'feature-index.json','broken')
  assert.throws(()=>f.ui('--kind','page'),{code:'invalid-index'})
  assert.throws(()=>f.ui('--kind','page','--limit','900'),{code:'invalid-args'})
})
test('resource source reader prevents traversal, scoped escape and outside-root links',t=>{
  const f=fixture(t)
  assert.throws(()=>checkedPath(f.root,'../secrets'),{code:'invalid-path'})
  assert.throws(()=>checkedPath(f.root,'web\\Main.vue'),{code:'invalid-path'})
  assert.throws(()=>checkedPath(f.root,'pages.md',{roots:['web']}),{code:'out-of-scope'})
  const outside=fs.mkdtempSync(path.join(os.tmpdir(),'sdlc-resource-boundary-'))
  t.after(()=>fs.rmSync(outside,{recursive:true,force:true}))
  const target=path.join(f.root,'web','outside')
  try { fs.symlinkSync(outside,target,process.platform==='win32'?'junction':'dir') }
  catch (cause) { assert.equal(['EPERM','EACCES'].includes(cause.code),true); return }
  fs.writeFileSync(path.join(outside,'tokens.css'),':root { --private-color: secret; }')
  assert.throws(()=>checkedPath(f.root,'web/outside/tokens.css'),{code:'invalid-path'})
  const ctx=resourceContext(f.root,()=>({issues:[],ui:{tokenSources:['web/outside/tokens.css']}}))
  assert.deepEqual(tokenGroups(ctx),[])
  assert.equal(ctx.warnings[0].code,'invalid-path')
})

test('Token meaning matches exact ID or the explicit documented prefix without using specification values',t=>{
  const f=fixture(t)
  f.write('ui-spec.md',[
    '# UI',
    '使用 \x60--project-\x60 前缀，下表省略前缀。',
    '| 语义 | 浅色 | 深色 | 用途 |',
    '| --- | --- | --- | --- |',
    '| color-bg | invalid-document-value | never use | Table surface |',
    '| --project-space-4 | not-runtime | not-runtime | Compact gap |',
  ].join('\n').replace(/\\x60/g,'\x60'))
  const bg=f.detail('token','--project-color-bg').item
  assert.equal(bg.summary,'Table surface')
  assert.equal(bg.semanticBasis,'documented-prefix')
  assert.deepEqual(bg.semanticSource,{path:'ui-spec.md',line:5})
  assert.deepEqual(bg.definitions.map(x=>x.value),['#fff','#000'])
  assert.equal(f.detail('token','--project-space-4').item.semanticBasis,'exact-id')
  assert.equal(f.detail('token','--project-special').item.summary,null)
})

test('page categories are optional project-defined metadata, and filter the overview layer only',t=>{
  const f=fixture(t)
  for(const ref of ['web/Orders.svelte','web/Review.svelte','web/Profile.svelte','web/Legacy.svelte','web/Invalid.svelte']) f.write(ref,'<main>Fixture</main>')
  const design=home+'design/orders/详细设计.md'
  f.write(design,['# Orders','<!-- ui-page: {"id":"order-list","title":"Order list","path":"web/Orders.svelte","role":"user","summary":"Browse orders","category":["列表管理","订单服务"]} -->',
    '<!-- ui-page: {"id":"order-review","title":"Order review","path":"web/Review.svelte","role":"admin","summary":"Review orders","category":"列表管理"} -->'].join('\n'))
  f.write('pages.md',[
    '# Other pages','<!-- ui-page: {"id":"more-orders","title":"More orders","path":"web/Main.svelte","role":"user","summary":"See orders","category":"列表管理"} -->',
    '<!-- ui-page: {"id":"profile","title":"Profile","path":"web/Profile.svelte","role":"user","summary":"Edit profile","category":"设置"} -->',
    '<!-- ui-page: {"id":"old","title":"Old page","path":"web/Legacy.svelte","role":"user"} -->',
    '<!-- ui-page: {"id":"invalid","title":"Invalid category","path":"web/Invalid.svelte","role":"user","category":[123]} -->',
  ].join('\n'))
  f.index.features.push({id:'orders',title:'Orders',status:'design',path:design,history:[],dependsOn:[],ui:null})
  f.setIndex()
  const groups=f.ui('--kind','page','--groups')
  assert.equal(groups.level,'groups')
  assert.deepEqual(groups.items.find(g=>g.id==='列表管理'),{id:'列表管理',count:3})
  assert.deepEqual(groups.items.find(g=>g.id==='订单服务'),{id:'订单服务',count:1})
  assert.deepEqual(groups.items.find(g=>g.id==='未分类'),{id:'未分类',count:2})
  assert.ok(groups.items.every(g=>Object.keys(g).length===2))
  assert.ok(groups.warnings.some(w=>w.code==='invalid-page-category'))
  const list=f.ui('--kind','page','--group','列表管理','--limit','1')
  assert.equal(list.pagination.total,3)
  assert.equal(list.pagination.nextOffset,1)
  assert.equal(list.items[0].id,'more-orders')
  assert.equal(list.items[0].summary,'See orders')
  assert.ok(!Object.hasOwn(list.items[0],'path'))
  assert.equal(f.ui('--kind','page','--group','列表管理','--offset','1','--limit','1').items[0].id,'order-list')
  const narrow=f.ui('--kind','page','--group','列表管理','--role','user','--feature','orders')
  assert.deepEqual(narrow.items.map(p=>p.id),['order-list'])
  assert.equal(f.ui('--kind','page','--groups','--role','user','--feature','orders').items.find(g=>g.id==='列表管理').count,1)
  assert.equal(f.ui('--kind','page','--group','设置','--role','admin').pagination.total,0)
  assert.throws(()=>f.ui('--kind','page','--group','不存在'),{code:'unknown-group'})
  assert.throws(()=>f.ui('--kind','page','--groups','--group','列表管理'),{code:'invalid-args'})
  assert.equal(f.ui('--kind','page').pagination.total,6)
  const old=f.ui('--kind','page','--group','未分类').items.find(x=>x.id==='old')
  assert.equal(old.groupBasis,'unknown')
  const detail=f.detail('page','order-list').item
  assert.deepEqual(detail.groups,['列表管理','订单服务'])
  assert.equal(detail.groupBasis,'declared')
  assert.equal(detail.groupSource.path,design)
  assert.equal(detail.path,'web/Orders.svelte')
  assert.equal(detail.acceptanceStatus,'unknown')
})

const candidateHead='| ID | 名称 | 分类 | 职责 | 源码路径 | 定位锚点 | 实际使用位置 | 规范引用 |'
const tokenHead='| ID | 分类 | 子分类 | 语义 | 规范引用 | 定义文件 | 实际使用位置 |'
const table=(head,rows=[])=>[head,'|'+head.slice(1,-1).split('|').map(()=> '---').join('|')+'|',...rows.map(row=>'| '+row.join(' | ')+' |')].join('\n')
function lifecycle(t,{explicit=true}={}) {
  const f=fixture(t)
  const candidateComponents='component-candidates.md', formalTokens='token-assets.md',candidateTokens='token-candidates.md'
  f.index.ui.componentCandidates=candidateComponents
  f.index.ui.tokenCandidates=candidateTokens
  if(explicit)f.index.ui.tokenAssets=formalTokens
  const components=(rows)=>f.write(candidateComponents,table(candidateHead,rows))
  const formal=(rows)=>f.write(formalTokens,table(tokenHead,rows))
  const candidate=(rows)=>f.write(candidateTokens,table(tokenHead,rows))
  components([]);candidate([]);formal([])
  f.write('web/tokens.css',':root { --fixture-formal: #abc; --fixture-new: #abc; --fixture-unregistered: #def; }\n[data-theme="dark"] { --fixture-new: #012; }')
  f.write('web/Main.svelte','<section id="detail-block" style="color: var(--fixture-new)">Real detail</section>')
  const component=['detail-block','Detail Block','数据展示；弹层','Object detail layout','web/Main.svelte','detail-block','orders','—']
  const first=['--fixture-formal','颜色','背景','Formal purpose','—','web/tokens.css','—']
  const newToken=['--fixture-new','颜色','背景','Different purpose','—','web/tokens.css','orders']
  if(explicit)formal([first])
  f.setIndex()
  return {...f,component,first,newToken,components,formal,candidate,candidateComponents,formalTokens,candidateTokens}
}
test('formal and candidate lifecycle stays separated; real new registrations and promotion do not mutate on lookup',t=>{
  const f=lifecycle(t)
  const options=['--kind','component','--group','数据展示']
  assert.equal(f.ui(...options,'--status','formal').resourceStatus,'formal')
  assert.equal(f.ui(...options,'--status','candidate').pagination.total,0)
  const tokenOptions=['--kind','token','--group','颜色','--subgroup','背景']
  assert.deepEqual(f.ui(...tokenOptions).items.map(x=>x.id),['--fixture-formal'])
  assert.equal(f.ui(...tokenOptions,'--status','candidate').pagination.total,0)
  assert.throws(()=>f.detail('token','--fixture-unregistered'),{code:'not-found'})
  f.components([f.component]);f.candidate([f.newToken])
  const before=[f.candidateComponents,f.candidateTokens,'web/tokens.css'].map(p=>fs.readFileSync(path.join(f.root,p),'utf8'))
  assert.equal(f.ui(...options).items.some(c=>c.id==='detail-block'),false)
  assert.deepEqual(f.ui(...options,'--status','candidate').items.map(c=>c.id),['detail-block'])
  assert.equal(f.ui('--kind','component','--status','candidate','--groups').items.find(g=>g.id==='弹层').count,1)
  assert.deepEqual(f.ui(...tokenOptions,'--status','candidate').items.map(x=>x.id),['--fixture-new'])
  const c=f.detail('component','detail-block','--status','candidate').item
  assert.equal(c.resourceStatus,'candidate')
  assert.equal(c.origin,'candidate')
  assert.equal(c.code.path,'web/Main.svelte')
  assert.equal(c.code.line,1)
  assert.equal(c.consumers[0].path,'web/Main.svelte')
  const token=f.detail('token','--fixture-new','--status','candidate').item
  assert.equal(token.resourceStatus,'candidate')
  assert.deepEqual(token.definitions.map(d=>d.value),['#abc','#012'])
  assert.equal(token.consumers[0].status,'static-token-reference-text')
  assert.equal(token.summary,'Different purpose')
  assert.throws(()=>f.detail('component','detail-block'),{code:'not-found'})
  assert.throws(()=>f.detail('token','--fixture-new'),{code:'not-found'})
  f.detail('component','detail-block','--status','candidate')
  f.detail('token','--fixture-new','--status','candidate')
  assert.deepEqual([f.candidateComponents,f.candidateTokens,'web/tokens.css'].map(p=>fs.readFileSync(path.join(f.root,p),'utf8')),before)
  // Simulated second real usage, with explicit manual extraction/registration to formal tables.
  f.write('web/Detail.svelte','<section id="detail-block"><slot/></section>')
  f.write('web/Main.svelte','<script>import Detail from "./Detail.svelte"</script><Detail style="color: var(--fixture-new)"/>')
  f.write('web/Second.svelte','<script>import Detail from "./Detail.svelte"</script><Detail style="color: var(--fixture-new)"/>')
  f.components([])
  f.write('ui-assets.md','| 名称 | 路径 | 复用场景 | 必需用处 | 状态 | 规范审查 | 分类 |\n| --- | --- | --- | --- | --- | --- | --- |\n| detail-block | web/Detail.svelte | Object detail layout | template:web/Main.svelte;template:web/Second.svelte | 已抽离 | — | 数据展示；弹层 |')
  f.candidate([])
  f.formal([f.first,[...f.newToken.slice(0,6),'\x60web/Main.svelte\x60; \x60web/Second.svelte\x60']])
  assert.equal(f.detail('component','detail-block').item.code.path,'web/Detail.svelte')
  assert.equal(f.detail('component','detail-block').item.totalConsumers,2)
  const promoted=f.detail('token','--fixture-new').item
  assert.equal(promoted.resourceStatus,'formal')
  assert.equal(promoted.totalConsumers,2)
  assert.deepEqual(promoted.definitions,token.definitions)
  assert.deepEqual(f.ui(...tokenOptions).items.map(t=>t.id),['--fixture-formal','--fixture-new'])
  assert.equal(f.ui(...tokenOptions,'--status','candidate').pagination.total,0)
  assert.throws(()=>f.detail('token','--fixture-new','--status','candidate'),{code:'not-found'})
  assert.equal(fs.readFileSync(path.join(f.root,'web/tokens.css'),'utf8'),before[2])
})
test('legacy queries remain formal by default; unconfigured candidates and explicitly registered candidates are distinct',t=>{
  const f=fixture(t)
  assert.equal(f.ui('--kind','component','--status','candidate','--group','数据展示').registryStatus,'not-configured')
  assert.equal(f.ui('--kind','token','--status','candidate','--group','颜色','--subgroup','背景').pagination.total,0)
  assert.equal(f.detail('token','--project-color-bg').item.resourceStatus,'formal')
  f.index.ui.tokenCandidates='candidate.md'
  f.write('candidate.md',table(tokenHead,[['--project-color-bg','颜色','背景','Background','—','web/tokens.css','orders']]))
  f.setIndex()
  assert.equal(f.detail('token','--project-color-bg','--status','candidate').item.resourceStatus,'candidate')
  assert.throws(()=>f.detail('token','--project-color-bg'),{code:'not-found'})
  assert.equal(f.detail('token','--project-space-4').item.resourceStatus,'formal')
  assert.throws(()=>f.ui('--kind','page','--status','candidate'),{code:'invalid-args'})
  assert.throws(()=>f.detail('page','orders','--status','formal'),{code:'invalid-args'})
  assert.throws(()=>f.ui('--kind','component','--status','other'),{code:'invalid-args'})
})
test('duplicate lifecycle IDs and invalid registered paths fail rather than fabricate resources',t=>{
  const f=lifecycle(t)
  f.components([f.component,f.component])
  assert.throws(()=>f.ui('--kind','component','--status','candidate'),{code:'duplicate-resource-id'})
  f.components([[...f.component.slice(0,0),'Table',...f.component.slice(1)]])
  assert.throws(()=>f.ui('--kind','component'),{code:'duplicate-resource-id'})
  f.components([[...f.component.slice(0,4),'../outside.vue',...f.component.slice(5)]])
  assert.throws(()=>f.detail('component','detail-block','--status','candidate'),{code:'invalid-resource-registry'})
  f.components([])
  f.candidate([f.first.map((v,i)=>i===6?'orders':v)])
  assert.throws(()=>f.ui('--kind','token'),{code:'duplicate-resource-id'})
  f.candidate([f.newToken,f.newToken])
  assert.throws(()=>f.ui('--kind','token','--status','candidate'),{code:'duplicate-resource-id'})
  f.candidate([[...f.newToken.slice(0,5),'web/Main.svelte',f.newToken[6]]])
  assert.throws(()=>f.ui('--kind','token','--status','candidate'),{code:'invalid-resource-registry'})
  f.candidate([[...f.newToken.slice(0,6),'../outside.vue']])
  assert.throws(()=>f.detail('token','--fixture-new','--status','candidate'),{code:'invalid-resource-registry'})
  f.candidate([])
  f.index.ui.componentCandidates='../bad.md';f.setIndex()
  assert.throws(()=>f.ui('--kind','component'),{code:'invalid-index'})
})

test('global design and formal Token registry may alias the same Markdown without reading unrelated or example tables',t=>{
  const f=lifecycle(t)
  f.index.ui.tokenAssets=f.index.ui.design
  const src=f.index.ui.design
  const formalRow=['--fixture-formal','颜色','背景','—',src+'#L6','web/tokens.css','—']
  const normative=['# Global UI design','## Token semantics','声明 \x60--fixture-\x60 前缀，下表省略前缀。','| 语义 | 浅色 | 深色 | 用途 |','| --- | --- | --- | --- |','| formal | not runtime value | not runtime value | Official background role |']
  const unrelated=['## Unrelated records','| ID | 分类 | 说明 |','| --- | --- | --- |','| --fixture-unregistered | 颜色 | This is not a registered Token |']
  const example=['## Example only','\x60\x60\x60md',table(tokenHead,[f.newToken]),'\x60\x60\x60']
  const registry=['## Formal Token registry',table(tokenHead,[formalRow])]
  f.write(src,[normative.join('\n'),unrelated.join('\n'),example.join('\n'),registry.join('\n')].join('\n\n'))
  f.candidate([f.newToken]);f.setIndex()
  const before=fs.readFileSync(path.join(f.root,src),'utf8')
  const opts=['--kind','token','--group','颜色','--subgroup','背景']
  assert.deepEqual(f.ui(...opts,'--status','formal').items.map(x=>x.id),['--fixture-formal'])
  assert.deepEqual(f.ui(...opts,'--status','candidate').items.map(x=>x.id),['--fixture-new'])
  const item=f.detail('token','--fixture-formal').item
  assert.equal(item.summary,'Official background role')
  assert.deepEqual(item.semanticSource,{path:src,line:6})
  assert.deepEqual(item.specSource,{path:src,line:6})
  assert.deepEqual(item.definitions.map(d=>d.value),['#abc'])
  assert.equal(JSON.stringify(item.definitions).includes('not runtime value'),false)
  assert.throws(()=>f.detail('token','--fixture-unregistered'),{code:'not-found'})
  assert.equal(f.ui('--kind','spec').items.some(s=>s.title==='Token semantics'),true)
  assert.equal(f.detail('token','--fixture-new','--status','candidate').item.resourceStatus,'candidate')
  assert.equal(fs.readFileSync(path.join(f.root,src),'utf8'),before)
  delete f.index.ui.tokenAssets;f.setIndex()
  assert.equal(f.detail('token','--fixture-unregistered').item.resourceStatus,'formal')
  assert.throws(()=>f.detail('token','--fixture-new'),{code:'not-found'})
})

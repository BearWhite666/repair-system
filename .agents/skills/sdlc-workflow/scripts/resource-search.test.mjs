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

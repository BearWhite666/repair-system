import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import {createHash} from 'node:crypto'
import {runCatalog} from './resource-catalog.mjs'
import {runUIResourceSearch} from './ui-resource-search.mjs'
import {checkedPath, resourceContext, validateUiDesignMockups} from './ui-resource-data.mjs'
import {tokenGroups} from './ui-token-resources.mjs'
import {searchBusinessResources} from './business-resource-search.mjs'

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
  assert.ok(!Object.hasOwn(detail.ui,'uiDesignPath'))
  assert.ok(!JSON.stringify(detail).includes('intentionally'))
})

test('registered global resources can be searched without a feature and only the selected document is read',t=>{
  const f=fixture(t,{mode:'none'})
  const entries={
    requirements:home+'requirements/需求规格.md',
    research:home+'research/调研报告.md',
    technology:home+'architecture/技术调研.md',
    standards:home+'standards/工程规范.md',
    ci:home+'ci/CI设计.md',
  }
  for(const [type,ref] of Object.entries(entries))f.write(ref,'# '+type+'\n## 共同约束\nEvidence only in '+type+'.')
  f.index.businessResources=entries
  f.setIndex()
  const read=fs.readFileSync
  const bodies=new Set(Object.values(entries).map(ref=>path.join(f.root,ref)))
  const accessed=[]
  t.mock.method(fs,'readFileSync',(file,...args)=>{
    if(bodies.has(file))accessed.push(file)
    return read(file,...args)
  })
  const catalog=f.catalog('--domain','business','--list')
  assert.equal(catalog.items.length,0)
  assert.deepEqual(catalog.globalResources.map(v=>v.type),Object.keys(entries).sort())
  assert.deepEqual(accessed,[])
  for(const type of ['research','technology','standards','ci']) {
    const {code,result}=searchBusinessResources(f.root,{resource:type,section:'共同约束'})
    assert.equal(code,0)
    assert.equal(result.feature,null)
    assert.deepEqual(result.candidateFiles,[entries[type]])
    assert.match(result.sources[0].fragments[0].text,new RegExp('only in '+type))
    assert.deepEqual(accessed.splice(0),[path.join(f.root,entries[type])])
  }
  assert.equal(searchBusinessResources(f.root,{resource:'history'}).result.status,'invalid-query')
  const missing=searchBusinessResources(f.root,{resource:'research',section:'没有此章节'}).result
  assert.equal(missing.status,'no-match')
  assert.deepEqual(missing.candidateFiles,[entries.research])
  assert.deepEqual(accessed,[path.join(f.root,entries.research)])
})

test('a precise feature resource query preserves dependency links and never falls back to unrelated or unregistered bodies',t=>{
  const f=fixture(t,{mode:'none'})
  const design=home+'design/orders/详细设计.md'
  f.write(design,'# Orders\n## API-orders-99 Here only')
  f.write(home+'ci/CI设计.md','# CI\n## 流水线\nUndeclared document')
  f.write('standards.md','# 工程规范\n## API-policy-01 共同约束\n实际依据。')
  f.index.businessResources={standards:'standards.md'}
  f.index.features.push({id:'orders',title:'Orders',status:'design',path:design,history:[],dependsOn:['review']},
    {id:'review',title:'Review',status:'planned',path:null,history:[],dependsOn:[]})
  f.setIndex()
  const missing=searchBusinessResources(f.root,{feature:'orders',resource:'standards',id:'API-orders-99'}).result
  assert.equal(missing.status,'no-match')
  assert.deepEqual(missing.candidateFiles,['standards.md'])
  assert.deepEqual(missing.dependencies,[{id:'review',path:null}])
  assert.deepEqual(missing.globalConstraints,[])
  assert.equal(searchBusinessResources(f.root,{resource:'standards',id:'API-policy-01'}).code,0)
  const unregistered=searchBusinessResources(f.root,{resource:'ci'}).result
  assert.equal(unregistered.status,'no-match')
  assert.deepEqual(unregistered.candidateFiles,[])
  f.index.businessResources.ci='../outside.md'
  f.setIndex()
  assert.equal(searchBusinessResources(f.root,{resource:'ci'}).result.status,'index-error')
})

test('lookup keeps the current state card isolated and matches exact source IDs and feature slugs',t=>{
  const f=fixture(t,{mode:'none'})
  f.index.businessResources={state:home+'state.md',technology:'tech.md',requirements:'req.md'}
  f.write(home+'state.md','# 状态\n- 工作流版本: 3.0.0\n- 当前功能: login\n## 历史\n- 工作流版本: 2')
  f.write('tech.md','# 技术调研\nARC-010 不同来源\nARC-01 已选方案')
  f.write('req.md','# 需求\n## 全局约束\nAC-login-01 登录\nAC-login-web-01 其他验收')
  f.index.features.push({id:'login',title:'登录',status:'planned',path:null,history:[],dependsOn:[]})
  f.setIndex()
  const search=opts=>searchBusinessResources(f.root,opts).result
  const state=search({feature:'login',section:'state'})
  assert.deepEqual(state.sources[0].fragments.map(v=>v.text),['- 工作流版本: 3.0.0','- 当前功能: login'])
  assert.deepEqual(state.globalConstraints,[])
  assert.deepEqual(search({resource:'technology',id:'ARC-01'}).trackingIds,['ARC-01'])
  assert.deepEqual(search({resource:'requirements',feature:'login'}).trackingIds,['AC-login-01'])
})

test('mockups accept actual Markdown images in each declared page with relative paths and reference labels',t=>{
  const f=fixture(t,{mode:'none'})
  const dir=home+'design/orders/'
  const design=dir+'UI设计.md'
  f.write(dir+'mockups/订单 主状态.svg','<svg/>')
  f.write(dir+'mockups/permissions(denied).png',Buffer.alloc(1024*1024+1))
  f.write(design,[
    '# 工单',
    '## 工单清单',
    '<!-- ui-page: {"id":"orders-list"} -->',
    '### 目标界面效果图',
    '![工单主状态](<./mockups/订单 主状态.svg> "主状态")',
    '![工单主状态](./mockups/订单%20主状态.svg)',
    '![竞品](https://example.invalid/sample.png)',
    '## 工单审核',
    '<!-- ui-page: {"id":"orders-review"} -->',
    '![无权限][review]',
    '',
    '[review]: mockups/permissions(denied).png',
  ].join('\n'))
  assert.deepEqual(validateUiDesignMockups(f.root,design),[])
})

test('mockups reject examples, external screenshots, traversal, empty files, and images from other pages',t=>{
  const f=fixture(t,{mode:'none'})
  const dir=home+'design/orders/'
  const design=dir+'UI设计.md'
  f.write(dir+'mockups/ok.png','image')
  f.write(dir+'mockups/empty.png','')
  f.write(dir+'mockups/note.txt','page notes')
  f.write(dir+'outside.png','image outside mocks')
  f.write(home+'research/competitors/reference.png','competitor screenshot')
  f.write(design,[
    '# 工单',
    '## 工单清单',
    '<!-- ui-page: {"id":"orders-list"} -->',
    '### 目标界面效果图',
    '![工单清单](mockups/ok.png)',
    '## 工单审核',
    '<!-- ui-page: {"id":"orders-review"} -->',
    '~~~md',
    '![示例](mockups/ok.png)',
    '~~~',
    '在代码中 \x60![示例](mockups/ok.png)\x60',
    '<!-- ![注释](mockups/ok.png) -->',
    '    ![缩进代码](mockups/ok.png)',
    '> ![引用示例](mockups/ok.png)',
    '\\![转义语法](mockups/ok.png)',
    '![外部](https://example.invalid/mockups/ok.png)',
    '![竞品](../../research/competitors/reference.png)',
    '[普通链接](mockups/ok.png)',
    '![越界](mockups/%2E%2E/outside.png)',
    '![空文件](mockups/empty.png)',
    '![失效](mockups/missing.png)',
    '![非图片](mockups/note.txt)',
  ].join('\n'))
  const issues=validateUiDesignMockups(f.root,design)
  assert.deepEqual(issues.map(issue=>[issue.code,issue.line,issue.page]),[
    ['invalid-mockup-image',19,'orders-review'],
    ['invalid-mockup-image',20,'orders-review'],
    ['invalid-mockup-image',21,'orders-review'],
    ['invalid-mockup-image',22,'orders-review'],
    ['missing-mockup-image',6,'orders-review'],
  ])
  assert.ok(issues.every(issue=>issue.path===design))
  f.write(design,'# 工单\n## 无效页面\n~~~md\n<!-- ui-page: {"id":"sample"} -->\n~~~')
  const invalid=validateUiDesignMockups(f.root,design)
  assert.deepEqual(invalid.map(issue=>[issue.code,issue.line]),[['missing-ui-page',2]])
})

test('mockups reject a directory link redirected to a different feature',t=>{
  const f=fixture(t,{mode:'none'})
  const dir=home+'design/orders/'
  const design=dir+'UI设计.md'
  const other=home+'design/other/mockups'
  f.write(other+'/actual.png','another feature image')
  f.write(design,'# 工单\n## 清单\n<!-- ui-page: {"id":"orders-list"} -->\n![工单](mockups/actual.png)')
  try { fs.symlinkSync(path.join(f.root,other),path.join(f.root,dir,'mockups'),process.platform==='win32'?'junction':'dir') }
  catch(cause) { if (['EPERM','EACCES'].includes(cause.code)) return t.skip('目录链接权限不可用'); throw cause }
  assert.deepEqual(validateUiDesignMockups(f.root,design).map(issue=>[issue.code,issue.line]),[
    ['invalid-mockup-image',4],
    ['missing-mockup-image',2],
  ])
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

test('dedicated UI design is located by exact page ID even for same-name pages sharing source',t=>{
  const f=fixture(t)
  const business=home+'build/archive/orders/功能设计.md', uiDesignPath=home+'design/orders/UI设计.md'
  f.write(business,'# Orders\n## 页面布局\nBusiness design text belongs to the business resource.')
  const lines=[
    '# Orders UI',
    '## Orders',
    '<!-- ui-page: {"id":"orders-list","title":"Orders","path":"web/Main.svelte","summary":"List orders","category":"列表管理"} -->',
    '',
    '### 用户任务与操作路径',
    'Open the list.  ',
    '    Preserve this indentation.',
    '#### Keep nested headings',
    '\x60\x60\x60\x60md',
    '## Fenced example',
    '\x60\x60\x60\x60md',
    '<!-- ui-page: {"id":"fake-example","path":"web/Main.svelte"} -->',
    '### Fenced subheading',
    '\x60\x60\x60\x60',
    '',
    '### 交互与状态 ###',
    'Keep the search when returning.',
    '## Orders',
    '<!-- ui-page: {"id":"orders-review","title":"Orders","path":"web/Main.svelte","summary":"Review individual orders","category":"列表管理"} -->',
    '### 用户任务与操作路径',
    'Review a selected order.',
    '# Notes',
    'Unrelated end matter.',
  ]
  f.write(uiDesignPath,lines.join('\r\n'))
  f.index.legacyUiBaseline='a'.repeat(40)
  f.index.features.push({id:'orders',title:'Orders',status:'legacy',path:business,uiDesignPath,history:[],dependsOn:[],ui:{stage:'design',sources:['web/Main.svelte']}})
  f.setIndex()

  const list=f.ui('--kind','page','--group','列表管理','--feature','orders')
  assert.deepEqual(list.items.map(({id,summary})=>({id,summary})),[
    {id:'orders-list',summary:'List orders'}, {id:'orders-review',summary:'Review individual orders'},
  ])
  assert.ok(list.items.every(item=>!Object.hasOwn(item,'path')&&!Object.hasOwn(item,'designSections')))

  const details=f.detail('page','orders-list').item
  assert.deepEqual(details.designSource,{path:uiDesignPath,line:2})
  assert.deepEqual(details.summaryEvidence,{path:uiDesignPath,line:3,status:'page-design'})
  assert.deepEqual(details.designSections,[
    {path:uiDesignPath,line:5,title:'用户任务与操作路径',content:lines.slice(5,14).join('\n')},
    {path:uiDesignPath,line:16,title:'交互与状态',content:'Keep the search when returning.'},
  ])
  assert.equal(details.omittedDesignSections,0)
  assert.equal(f.detail('page','orders-list','--limit','1').item.omittedDesignSections,1)
  assert.equal(details.path,'web/Main.svelte')
  assert.equal(details.components.find(c=>c.id==='Table').match.status,'declared-unverified')
  assert.deepEqual(details.featureResources,[{id:'orders',path:business}])
  const sibling=f.detail('page','orders-review').item
  assert.equal(sibling.designSource.line,18)
  assert.deepEqual(sibling.designSections,[{path:uiDesignPath,line:20,title:'用户任务与操作路径',content:'Review a selected order.'}])
  const legacy=f.detail('page','orders').item
  assert.deepEqual(legacy.featureIds,['orders'])
  assert.ok(legacy.designSections.every(section=>section.path===business))
  assert.ok(!Object.hasOwn(legacy,'designSource'))
  assert.throws(()=>f.detail('page','Orders'),{code:'not-found'})
  assert.throws(()=>f.detail('page','fake-example'),{code:'not-found'})

  const businessDetail=searchBusinessResources(f.root,{feature:'orders',resource:'design'}).result
  assert.deepEqual(businessDetail.sources.map(source=>source.path),[business])
  const feature=f.catalog('--domain','business','--feature','orders')
  assert.deepEqual(feature.resources,[{type:'detail',path:business}])
  assert.equal(feature.ui.uiDesignPath,uiDesignPath)
  assert.ok(!JSON.stringify(f.catalog('--domain','business','--list')).includes(uiDesignPath))
})

test('planned and summary-only UI pages remain discoverable without implementation evidence',t=>{
  const f=fixture(t)
  const uiDesignPath=home+'design/next/UI设计.md'
  f.write(uiDesignPath,[
    '# Next UI',
    '## Planned',
    '<!-- ui-page: {"id":"next-list","title":"Planned","summary":"List next tasks","path":"web/Pending.vue","category":"列表管理","role":"admin","route":"/guessed","routeGuard":"development-only","components":["Table"],"acceptanceStatus":"verified-accepted"} -->',
    '### 复用资源',
    'Plan to reuse Table.',
    '## Summary only',
    '<!-- ui-page: {"id":"next-summary","title":"Summary only","summary":"A recorded overview","category":"列表管理"} -->',
    '',
  ].join('\n'))
  f.index.features.push({id:'next',title:'Next',status:'planned',path:null,uiDesignPath,history:[],dependsOn:[],ui:{stage:'accepted',sources:['web/Pending.vue']}})
  f.setIndex()

  const list=f.ui('--kind','page','--group','列表管理','--feature','next')
  assert.deepEqual(list.items.map(p=>p.id),['next-list','next-summary'])
  assert.ok(list.warnings.some(w=>w.code==='missing-source'&&w.source==='web/Pending.vue'))
  const planned=f.detail('page','next-list').item
  assert.deepEqual(planned.designSections,[{path:uiDesignPath,line:4,title:'复用资源',content:'Plan to reuse Table.'}])
  assert.deepEqual(planned.featureIds,['next'])
  assert.equal(planned.path,null)
  assert.equal(planned.route,null)
  assert.equal(planned.role,null)
  assert.equal(planned.roleBasis,'unknown')
  assert.equal(planned.routeGuard,'unknown')
  assert.equal(planned.routeSource,null)
  assert.equal(planned.acceptanceStatus,'unknown')
  assert.equal(planned.acceptanceBasis,null)
  assert.equal(planned.componentEvidence,'unknown')
  assert.deepEqual(planned.components,[])
  const summary=f.detail('page','next-summary').item
  assert.deepEqual(summary.designSource,{path:uiDesignPath,line:6})
  assert.deepEqual(summary.designSections,[])

  f.index.ui=null
  f.setIndex()
  assert.equal(f.detail('page','next-list').mode,'undesignated')
  assert.equal(f.detail('page','next-list').item.designSource.path,uiDesignPath)
  assert.equal(f.ui('--kind','component').status,'ui-undetermined')
})

test('a shared source and identical design title and role do not transfer historical page acceptance',t=>{
  const f=fixture(t)
  const dir=home+'design/orders/', uiDesignPath=dir+'UI设计.md', acceptanceBasis=dir+'验收记录.json'
  const source='web/Main.vue', body='<template><main>Existing view</main></template>'
  const declaration=(id,role)=>'<!-- ui-page: '+JSON.stringify({id,title:'Orders',path:source,role})+' -->'
  f.write(source,body)
  f.write('pages.md',['# Legacy pages',declaration('orders-old','worker')].join('\n'))
  f.write(dir+'详细设计.md','# Orders')
  f.write(uiDesignPath,['# Orders UI','## New orders page',declaration('orders-new','worker'),'### Interaction','Proposed flow.',
    '## Role to determine',declaration('orders-no-role')].join('\n'))
  f.index.features.push({id:'orders',title:'Orders',status:'design',path:dir+'详细设计.md',uiDesignPath,history:[],dependsOn:[],
    ui:{stage:'accepted',sources:[source]}})
  f.setIndex()
  const record={version:3,feature:'orders',scope:[{page:'Orders',role:'维修工',action:'Inspect existing orders'}],
    experience:{version:'fixture',sources:[{path:source,sha256:createHash('sha256').update(body).digest('hex')}]},
    confirmation:{messageRef:'chatgpt://rooms/fixture-room/messages/fixture-owner-message',quote:'本次修改验收通过',at:'2025-02-01T09:00:00+08:00',decision:'accepted'},
    unresolved:[]}
  f.write(acceptanceBasis,JSON.stringify(record))

  assert.equal(f.detail('page','orders-old').item.acceptanceStatus,'verified-accepted')
  const planned=f.detail('page','orders-new').item
  assert.equal(planned.path,source)
  assert.equal(planned.routeStatus,'unverified-route')
  assert.equal(planned.roleBasis,'page-design')
  assert.equal(planned.acceptanceStatus,'verified-feature-source-only')
  assert.equal(planned.acceptanceBasis,acceptanceBasis)
  record.scope[0].page='orders-new'
  f.write(acceptanceBasis,JSON.stringify(record))
  assert.equal(f.detail('page','orders-new').item.acceptanceStatus,'verified-accepted')
  record.scope[0].role='管理员'
  f.write(acceptanceBasis,JSON.stringify(record))
  assert.equal(f.detail('page','orders-new').item.acceptanceStatus,'verified-feature-source-only')
  record.scope[0].page='orders-no-role'
  f.write(acceptanceBasis,JSON.stringify(record))
  const unknownRole=f.detail('page','orders-no-role').item
  assert.equal(unknownRole.role,null)
  assert.equal(unknownRole.acceptanceStatus,'verified-feature-source-only')
  assert.equal(unknownRole.acceptanceBasis,acceptanceBasis)
})

test('page text after its overview is kept before or without titled subsections',t=>{
  const f=fixture(t)
  const uiDesignPath=home+'design/next/UI设计.md'
  const declaration=id=>'<!-- ui-page: '+JSON.stringify({id,title:id,summary:'A recorded overview'})+' -->'
  f.write(uiDesignPath,[
    '# Feature UI','Shared preface',
    '## With subsection', 'Before declaration', declaration('with-subsection'), '', '    Indented opening', 'A second line.  ', '',
    '### Interaction', 'A titled subsection.',
    '## Without subsection', declaration('without-subsection'), 'The only page text.', '    Retain indentation.',
    '## Overview only', declaration('overview-only'), '',
  ].join('\n'))
  f.index.features.push({id:'next',title:'Next',status:'planned',path:null,uiDesignPath,history:[],dependsOn:[]})
  f.setIndex()

  const intro=f.detail('page','with-subsection').item
  assert.deepEqual(intro.designSections,[
    {path:uiDesignPath,line:3,title:'With subsection',content:'    Indented opening\nA second line.  '},
    {path:uiDesignPath,line:10,title:'Interaction',content:'A titled subsection.'},
  ])
  assert.equal(f.detail('page','with-subsection','--limit','1').item.omittedDesignSections,1)
  assert.deepEqual(f.detail('page','without-subsection').item.designSections,[
    {path:uiDesignPath,line:12,title:'Without subsection',content:'The only page text.\n    Retain indentation.'},
  ])
  assert.deepEqual(f.detail('page','overview-only').item.designSections,[])
})

test('invalid or conflicting dedicated page declarations do not supply page chapters',t=>{
  const f=fixture(t)
  const uiDesignPath=home+'design/next/UI设计.md'
  const fact=id=>`<!-- ui-page: {"id":"${id}","title":"${id}","path":"web/Main.svelte","category":"列表管理"} -->`
  f.write('pages.md',['# Legacy',fact('duplicate'),fact('unmigrated')].join('\n'))
  f.write(uiDesignPath,[
    '# Next UI',fact('outside'),
    '## Duplicate',fact('duplicate'),'### Interaction','Conflicting metadata.',
    '## Duplicate in one section',fact('one'),fact('two'),'### Interaction','Unclear page.',
    '## Late declaration','### Interaction',fact('late'),
    '## Malformed','<!-- ui-page: {"id":"bad",} -->',
    '## Valid','<!--','## Hidden comment',fact('hidden'),'-->',fact('valid'),
    '### Interaction','~~~md','## Fake chapter','~~~','Correct details.',
  ].join('\n'))
  f.index.features.push({id:'next',title:'Next',status:'planned',path:null,uiDesignPath,history:[],dependsOn:[]})
  f.setIndex()

  const list=f.ui('--kind','page','--group','列表管理')
  assert.deepEqual(list.items.map(p=>p.id),['unmigrated','valid'])
  for(const id of ['outside','duplicate','one','two','late','bad','hidden']) assert.throws(()=>f.detail('page',id),{code:'not-found'})
  for(const code of ['duplicate-page','invalid-metadata','invalid-page-section']) assert.ok(list.warnings.some(w=>w.code===code))
  assert.equal(f.detail('page','valid').item.designSections[0].content,'~~~md\n## Fake chapter\n~~~\nCorrect details.')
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
test('候选 1→0 退出，正式 2→1 保留、1→0 退出，源码和主题定义保留', t => {
  const f = lifecycle(t)
  const lookup = (status) => f.detail('component','detail-block','--status',status).item
  const missing = status => assert.throws(() => lookup(status), {code:'not-found'})
  f.components([f.component])
  assert.equal(lookup('candidate').totalConsumers, 1)
  f.write('web/Main.svelte','<main/>')
  f.components([])
  missing('candidate')

  const source = '<section id="detail-block"><slot/></section>'
  const consumer = '<script>import Detail from "./Detail.svelte"</script><Detail style="color: var(--fixture-new)"/>'
  f.write('web/Detail.svelte',source)
  const theme = fs.readFileSync(path.join(f.root,'web/tokens.css'))
  const pages = ['web/Main.svelte','web/Second.svelte']
  for (const count of [2,1,0]) {
    // 同步修改临时页面及登记，不由检索脚本推断或删除源码。
    pages.forEach((page,i) => f.write(page, i < count ? consumer : '<main/>'))
    const uses = pages.slice(0,count)
    const row = ['detail-block','web/Detail.svelte','Object detail layout',
      uses.map(p => 'template:'+p).join(';'),'已抽离','—','数据展示']
    f.write('ui-assets.md',table('| 名称 | 路径 | 复用场景 | 必需用处 | 状态 | 规范审查 | 分类 |', count ? [row] : []))
    f.formal([f.first,[...f.newToken.slice(0,6),uses.join(';') || '—']])
    if (count) {
      const item = lookup('formal')
      assert.equal(item.resourceStatus,'formal')
      assert.deepEqual(item.consumers.map(c => c.path),uses)
    } else missing('formal')
    missing('candidate')
    assert.equal(f.detail('token','--fixture-new').item.totalConsumers,count)
  }
  assert.equal(fs.readFileSync(path.join(f.root,'web/Detail.svelte'),'utf8'),source)
  assert.deepEqual(fs.readFileSync(path.join(f.root,'web/tokens.css')),theme)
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

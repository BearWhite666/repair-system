import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import {checkUIRules} from './ui-rule-check.mjs'
import {runUIResourceSearch} from './ui-resource-search.mjs'

const home = '.BearWhite/sdlc-workflow/'
const doc = home+'design/entries/UI设计.md'
const rule = {id:'shared-panel',requiredComponent:'SharedPanel',forbiddenComponents:['ui-kit/Panel']}
const reference = {id:rule.id,scope:{kind:'region',path:'web/Entries.vue',anchor:'#content'}}
const marker = (kind,value) => '<!-- '+kind+': '+JSON.stringify(value)+' -->'

function fixture(t,{framework = 'vue',routeSources = []} = {}) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(),'sdlc-ui-rules-'))
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}))
  const write = (ref,text) => {
    const file = path.join(root,ref)
    fs.mkdirSync(path.dirname(file),{recursive:true})
    fs.writeFileSync(file,text)
  }
  const feature = {id:'entries',title:'Entries',status:'design',path:home+'design/entries/详细设计.md',
    uiDesignPath:doc,history:[],dependsOn:[]}
  write(home+'feature-index.json',JSON.stringify({schemaVersion:2,businessResources:{},features:[feature],
    ui:{mode:'present',reason:'Entries application',framework,sourceRoots:['web'],design:'ui.md',assets:'assets.md',routeSources}}))
  write(feature.path,'# Entries')
  write('web/Entries.vue','<template><main id="content"/></template>')
  write('web/SharedPanel.vue','<template><section/></template>')
  write('assets.md',[
    '| 名称 | 路径 | 状态 |','| --- | --- | --- |','| SharedPanel | web/SharedPanel.vue | 正式 |','',
    '| 库 | 组件 |','| --- | --- |','| ui-kit | Panel |',
  ].join('\n'))
  const page = fields => write(doc,'# UI\n## Entries\n'+marker('ui-page',{id:'entries',path:'web/Entries.vue',...fields})+'\n')
  page({})
  const search = (kind,id) => runUIResourceSearch(['--root',root,'--kind',kind,'--id',id])
  return {root,write,page,search}
}

test('exact rule lookup ignores fenced, commented and indented examples; page detail links to declaration',async t=>{
  const f = fixture(t)
  const definition = marker('ui-rule',rule)
  f.write('ui.md',['# Project design','~~~md',definition,'~~~ suffix',definition,'~~~',
    'Text <!-- example',definition,'-->','    '+definition,'<pre>',definition,'</pre>',
    'Inline \x60<!--\x60 text','## Shared panel',definition].join('\n'))
  const item = f.search('rule',rule.id).item
  assert.equal(item.requiredComponent,'SharedPanel')
  assert.deepEqual(item.source,{path:'ui.md',line:16})
  assert.equal((await checkUIRules(f.root)).status,'ok')
  assert.equal(Object.hasOwn(f.search('page','entries').item,'rules'),false)
  f.page({rules:[reference]})
  assert.deepEqual(f.search('page','entries').item.rules,[{...reference,source:{path:doc,line:3}}])
})

test('malformed, duplicate and empty style-only rules block with source locations',async t=>{
  const f = fixture(t)
  f.write('ui.md',[marker('ui-rule',rule),marker('ui-rule',rule),
    '<!-- ui-rule: {bad} -->','<!-- ui-rule: {"id":"other","id":"mixed","requiredComponent":"SharedPanel"} -->',
    marker('ui-rule',{...rule,id:'empty',requireUsage:false})].join('\n'))
  const result = await checkUIRules(f.root)
  assert.equal(result.status,'gap')
  assert.deepEqual(result.issues.map(({code,line})=>[code,line]),[
    ['duplicate-ui-rule',2],['invalid-ui-rule',3],['invalid-ui-rule',4],['invalid-ui-rule',5],
  ])
  f.write('ui.md',marker('ui-rule',{...rule,requireUsage:false,protectedStyles:[{selector:'.title',properties:['font-size']}]}))
  assert.equal((await checkUIRules(f.root)).status,'ok')
})

test('an enabled rule cannot pass with an unknown component, unknown rule, ambiguous page metadata or unverified route',async t=>{
  const f = fixture(t)
  f.write('ui.md',marker('ui-rule',{...rule,requiredComponent:'Unknown'}))
  f.page({rules:[{...reference,id:'unknown-rule'},reference]})
  const result = await checkUIRules(f.root)
  assert.deepEqual(result.issues.map(({code,ruleId})=>[code,ruleId]),[
    ['unresolved-ui-rule-component',rule.id],['unknown-ui-rule','unknown-rule'],['unresolved-ui-rule-page',rule.id],
  ])
  f.write('ui.md',marker('ui-rule',rule))
  f.write(doc,'# UI\n## Entries\n'+marker('ui-page',{id:'entries',rules:[reference]})+
    '\n'+marker('ui-page',{id:'entries'})+'\n')
  assert.equal((await checkUIRules(f.root)).issues[0].code,'invalid-ui-rule-reference')
  f.write(doc,'# UI\n## Entries\n<!-- ui-page: {"id":"entries","rules":[],"rules":[]} -->')
  assert.equal((await checkUIRules(f.root)).issues[0].code,'invalid-ui-rule-reference')
})

test('an unrelated project without declarations keeps its existing workflow',async t=>{
  const f = fixture(t)
  f.write('ui.md','# Project design')
  const result = await checkUIRules(f.root)
  assert.equal(result.status,'ok')
  assert.equal(result.skipped,'no-ui-rules')
  assert.throws(()=>f.search('rule','absent'),{code:'not-found'})
})

test('other frameworks require unique adapter route evidence and dispatch validated applications',async t=>{
  const f = fixture(t,{framework:'other',routeSources:['web/router.json']})
  f.write('web/router.json',JSON.stringify({entries:{path:'web/Entries.vue',route:'/entries'}}))
  f.write('ui.md',marker('ui-rule',rule))
  const exception = {anchor:'#aux',component:'ui-kit/Panel',reason:'Independent controls'}
  f.page({rules:[{...reference,exceptions:[exception]}]})
  const missing = await checkUIRules(f.root)
  assert.equal(missing.issues[0].ruleId,rule.id)
  assert.match(missing.issues[0].message,/ui-rule-adapter\.mjs/)
  f.write('scripts/ui-rule-adapter.mjs',[
    "import fs from 'node:fs'",
    "import path from 'node:path'",
    'export function resolveRulePage({root,id,routeSources}) {',
    '  return JSON.parse(fs.readFileSync(path.join(root,routeSources[0]),"utf8"))[id]',
    '}',
    'export function checkUIRule({page,scope,exceptions,assets,sourceRoots}) {',
    '  if (page.path !== scope.path || scope.anchor !== "#content" ||',
    '      exceptions[0]?.anchor !== "#aux" || sourceRoots[0] !== "web" || assets.size !== 2) throw Error("invalid arguments")',
    '  return {issues:[],warnings:[{path:page.path,line:1,code:"sample-warning",message:"Fixture diagnostic"}]}',
    '}',
  ].join('\n'))
  const result = await checkUIRules(f.root)
  assert.equal(result.status,'ok')
  assert.equal(result.checked,1)
  assert.deepEqual(result.warnings,[{path:'web/Entries.vue',line:1,code:'sample-warning',message:'Fixture diagnostic',ruleId:rule.id}])

  f.page({path:'web/SharedPanel.vue',rules:[reference]})
  assert.equal((await checkUIRules(f.root)).issues[0].code,'unresolved-ui-rule-page')

  f.page({rules:[{...reference,scope:{kind:'file',path:'ui.md'}}]})
  assert.equal((await checkUIRules(f.root)).issues[0].code,'invalid-ui-rule-scope')
  f.page({rules:[{...reference,exceptions:[{...exception,reason:''}]}]})
  assert.equal((await checkUIRules(f.root)).issues[0].code,'invalid-ui-rule-exception')
})

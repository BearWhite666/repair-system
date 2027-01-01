import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import {execFileSync} from 'node:child_process'
import {createHash} from 'node:crypto'
import {manualUiContext, originalReport, acceptedSuccessor, validateManualRecord,acceptanceQuote,messageReference} from './ui-manual.mjs'
import {checkUi} from './ui-check.mjs'
import {deliveryGaps} from './delivery-check.mjs'

const home='.BearWhite/sdlc-workflow'
function fixture(t) {
  const root=fs.mkdtempSync(path.join(os.tmpdir(),'manual-ui-'))
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}))
  const put=(file,value)=>{const p=path.join(root,file);fs.mkdirSync(path.dirname(p),{recursive:true});fs.writeFileSync(p,typeof value==='string'?value:JSON.stringify(value))}
  const sh=(...args)=>execFileSync('git',args,{cwd:root,encoding:'utf8'})
  sh('init','-q'); sh('config','user.name','Fixture');sh('config','user.email','test@example.invalid');sh('config','core.autocrlf','false')
  const page='web/src/Page.vue', old=home+'/build/archive/demo/证据/UI验收.json',target=home+'/design/demo/验收记录.json'
  put(page,'old');put(old,'{"version":2}');sh('add','--all');sh('commit','-qm','baseline')
  const baseline=sh('rev-parse','HEAD').trim()
  const entry={id:'demo',status:'design',ui:{sources:[page],stage:'accepted'}}
  const index={schemaVersion:1,legacyUiBaseline:baseline,uiProject:{mode:'present',sourceRoots:['web/src'],reason:'Fixture UI'},features:[entry]}
  const sha=s=>createHash('sha256').update(s).digest('hex')
  const r={version:3,feature:'demo',scope:[{page:'/tasks',role:'维修工',action:'完成维修'}],experience:{version:'local:fixture-1',sources:[{path:page,sha256:sha('new')}]},confirmation:{messageRef:'chatgpt://rooms/fixture-room/messages/fixture-owner-message',quote:'本次修改验收通过',at:'2025-02-01T09:00:00+08:00',decision:'accepted'},unresolved:[]}
  put(home+'/design/index.json',index);put(page,'new');put(target,r)
  const save=()=>{put(home+'/design/index.json',index);put(target,r)}
  const gaps=()=>manualUiContext(root).results.filter(x=>x.level==='GAP')
  return {root,page,entry,r,index,old,target,put,save,gaps,sha,sh}
}
test('current user receipt covers a real changed source; frozen baseline stays original',t=>{
  const f=fixture(t)
  assert.deepEqual(f.gaps(),[])
  const ctx=manualUiContext(f.root)
  assert(originalReport(f.root,ctx,f.old,Buffer.from('{"version":2}')))
  assert(!originalReport(f.root,ctx,f.old,Buffer.from('{"version":2,"status":"PASS"}')))
  assert(acceptedSuccessor(f.root,ctx,{path:f.page,sha256:f.sha('old')}))
  assert(!acceptedSuccessor(f.root,ctx,{path:f.page,sha256:f.sha('wrong')}))
})
for(const [label,change] of Object.entries({
  'same filename, new bytes':f=>f.put(f.page,'changed twice'),
  'missing or internally authored confirmation':f=>{f.r.confirmation=null;f.save()},
  'self-attestation in arbitrary local file':f=>{f.put('signed.md','owner: passed');f.r.confirmation.messageRef='signed.md';f.save()},
  'only thread and no message':f=>{f.r.confirmation.messageRef='codex://threads/00000000-aaaa-bbbb-cccc-000000000000';f.save()},
  'unresolved fix':f=>{f.r.unresolved=['列表仍错位'];f.save()},
  'pending record':f=>{f.r.confirmation.decision='pending';f.save()},
  'design not user experience':f=>{f.entry.ui.stage='design';f.save()},
  'pending with new product bytes and no receipt':f=>{f.entry.ui.stage='implementation';f.save();fs.unlinkSync(path.join(f.root,f.target))},
  'future confirmation':f=>{f.r.confirmation.at='2999-01-01T00:00:00Z';f.save()},
  'overwriting a v2 report':f=>f.put(f.old,'changed'),
  'retiring a feature does not approve new UI':f=>{f.entry.status='legacy';f.save();fs.unlinkSync(path.join(f.root,f.target))},
  'planned UI cannot have final record':f=>{f.entry.status='planned';f.save()},
  'non-UI declaration cannot hide new changes':f=>{f.entry.ui=null;f.save();fs.unlinkSync(path.join(f.root,f.target))},
  'new UI source absent from manifest':f=>f.put('web/src/New.vue','<template />'),
  'wrong feature':f=>{f.r.feature='other';f.save()},
  'declared dependency without its fingerprint':f=>{f.entry.ui.sources.push('web/src/Shell.vue');f.save()},
  'unindexed receipt':f=>f.put(home+'/design/unknown/验收记录.json',f.r),
  'v2 as new v3':f=>{f.r.version=2;f.save()},
  'infra file substituted for a page':f=>{f.entry.ui.sources=['.github/workflows/ci.yml'];f.save()},
  'path traversal in source':f=>{f.entry.ui.sources=['../../Page.vue'];f.save()},
})){
  test(label+' blocks',t=>{const f=fixture(t);change(f);assert(f.gaps().length>0,label)})
}
test('new feature cannot be injected through an active legacy folder',t=>{
 const f=fixture(t);f.put(home+'/build/new/证据/UI验收.json','{"version":2}')
 assert(checkUi(f.root).some(x=>x.level==='GAP' && x.msg.includes('新功能不能使用旧版')))
})
test('explicit removal is valid only after the real page was removed',t=>{
 const f=fixture(t); const source=f.r.experience.sources[0];source.sha256=null;source.removed=true
 assert.throws(()=>validateManualRecord(f.root,f.entry,f.r),/removed source/)
 fs.unlinkSync(path.join(f.root,f.page));f.save();assert.deepEqual(f.gaps(),[])
})

test('new untracked or staged archive files cannot become pre-migration history',t=>{
  const f=fixture(t),p=home+'/build/archive/new/证据/UI验收.json';f.put(p,'{"version":2}')
  assert(f.gaps().some(g=>g.msg.includes('frozen archive')))
  f.sh('add','--',p)
  assert(f.gaps().some(g=>g.msg.includes('frozen historical material')))
})
function retiredDraftFixture(t,{alsoEvidence=false}={}){
  const f=fixture(t),draft=home+'/build/archive/demo/design-preview.html',
    anchor=home+'/build/archive/demo/formal-reference.png',manifest=home+'/ui/legacy-retired-drafts.json'
  f.put(draft,'<html>temporary prototype</html>');f.put(anchor,'formal image')
  f.put(f.old,{version:2,design:{baseline:[draft,anchor],...(alsoEvidence?{evidence:[draft]}:{})}})
  f.sh('add','--',draft,anchor,f.old);f.sh('commit','-qm','historical design baseline')
  f.index.legacyUiBaseline=f.sh('rev-parse','HEAD').trim();f.save()
  const record={version:1,decision:{at:'2025-02-01T09:00:00+08:00',messageRef:'chatgpt://rooms/fixture-room/messages/fixture-retirement',quote:'删除旧草图，不作证据',reason:'The actual page replaced this temporary HTML sketch.'},drafts:[{path:draft,report:f.old,sha256:f.sha('<html>temporary prototype</html>')}]}
  return {...f,draft,anchor,manifest,record}
}
test('retired legacy HTML sketch can be deleted without changing the original report',t=>{
  const f=retiredDraftFixture(t)
  f.put(f.manifest,f.record);fs.unlinkSync(path.join(f.root,f.draft))
  const ctx=manualUiContext(f.root)
  assert.deepEqual(ctx.results.filter(x=>x.level==='GAP'),[])
  assert(ctx.retiredDrafts.has(f.draft))
  assert(originalReport(f.root,ctx,f.old,fs.readFileSync(path.join(f.root,f.old))))
})
test('unregistered deleted historical HTML sketch remains a frozen evidence failure',t=>{
  const f=retiredDraftFixture(t);fs.unlinkSync(path.join(f.root,f.draft))
  assert(f.gaps().some(x=>x.msg.includes('frozen historical material')))
})
test('bad fingerprint cannot retire a legacy HTML sketch',t=>{
  const f=retiredDraftFixture(t);f.record.drafts[0].sha256='0'.repeat(64)
  f.put(f.manifest,f.record);fs.unlinkSync(path.join(f.root,f.draft))
  assert(f.gaps().some(x=>x.msg.includes('fingerprint mismatch')))
})
test('retired legacy HTML sketch cannot also be acceptance evidence',t=>{
  const f=retiredDraftFixture(t,{alsoEvidence:true});f.put(f.manifest,f.record)
  fs.unlinkSync(path.join(f.root,f.draft))
  assert(f.gaps().some(x=>x.msg.includes('actual source or acceptance evidence')))
})
test('retirement never permits deletion of formal image evidence',t=>{
  const f=retiredDraftFixture(t);f.put(f.manifest,f.record)
  fs.unlinkSync(path.join(f.root,f.draft));fs.unlinkSync(path.join(f.root,f.anchor))
  assert(f.gaps().some(x=>x.msg.includes('frozen historical material')))
})

test('removing index from an installed current skill cannot downgrade to v2',t=>{
  const f=fixture(t);fs.unlinkSync(path.join(f.root,home,'design/index.json'));f.put('.agents/skills/sdlc-workflow/scripts/ui-manual.mjs','// installed')
  assert(f.gaps().some(g=>g.msg.includes('cannot downgrade')))
})

function addSuccessor(f) {
  const other='work-order', target=home+'/design/'+other+'/验收记录.json'
  const shared=f.page, oldHash=f.sha(fs.readFileSync(path.join(f.root,f.target)))
  const scopeB={page:'/order-detail',role:'报修人',action:'点击沟通'}
  const r={...f.r,feature:other,scope:[...f.r.scope,scopeB],
    experience:{version:'local:fixture-2',sources:[{path:shared,sha256:f.sha('third')}]},
    confirmation:{...f.r.confirmation,messageRef:'chatgpt://rooms/fixture-room/messages/fixture-later-owner',at:'2025-02-02T09:00:00+08:00'},
    supersedes:[{feature:'demo',receiptSha256:oldHash,sources:[shared]}]}
  f.index.features.push({id:other,status:'design',ui:{stage:'accepted',sources:[shared]}})
  f.put(shared,'third')
  const save=()=>{f.put(home+'/design/index.json',f.index);f.put(target,r)}
  save()
  return {r,save,target}
}
test('shared component can be renewed by later actual scoped owner acceptance without rewriting A',t=>{
  const f=fixture(t), old=fs.readFileSync(path.join(f.root,f.target))
  const b=addSuccessor(f)
  assert.deepEqual(f.gaps(),[])
  assert.deepEqual(fs.readFileSync(path.join(f.root,f.target)),old)
  assert.equal(manualUiContext(f.root).results.filter(x=>x.level==='OK').length,2)
  // Another feature, not a third edition of A's receipt.
  assert.notEqual(b.target,f.target)
})
for (const [label,mutate] of Object.entries({
  'a later receipt without explicit predecessor':(f,b)=>{delete b.r.supersedes;b.save()},
  'different role in predecessor scope':(f,b)=>{b.r.scope[0]={...b.r.scope[0],role:'管理员'};b.save()},
  'different action in predecessor scope':(f,b)=>{b.r.scope[0]={...b.r.scope[0],action:'浏览标题'};b.save()},
  'different page in predecessor scope':(f,b)=>{b.r.scope[0]={...b.r.scope[0],page:'/other'};b.save()},
  'predecessor receipt digest mismatch':(f,b)=>{f.r.experience.version='retroactively-modified';f.save();b.save()},
  'different source':(f,b)=>{b.r.supersedes[0].sources=['web/src/Unknown.vue'];b.save()},
  'reuse prior confirmation reference':(f,b)=>{b.r.confirmation.messageRef=f.r.confirmation.messageRef;b.save()},
  'reuse prior confirmation time':(f,b)=>{b.r.confirmation.at=f.r.confirmation.at;b.save()},
  'pending successor with user feedback':(f,b)=>{b.r.unresolved=['仍对不齐'];b.save()},
  'new source revision after successor':(f,b)=>{f.put(f.page,'unreviewed fourth')},
  'successor unrelated source fails':(f,b)=>{b.r.experience.sources.push({path:'web/src/Foo.vue',sha256:f.sha('accepted')});f.index.features[1].ui.sources.push('web/src/Foo.vue');f.put('web/src/Foo.vue','changed');b.save()},
})){
  test(label+' cannot renew earlier UI receipt',t=>{
    const f=fixture(t),b=addSuccessor(f);mutate(f,b);assert(f.gaps().length>0,label)
  })
}
function freshProject(t,source,value,{gitRepo=true}={}){
  const root=fs.mkdtempSync(path.join(os.tmpdir(),'manual-ui-fresh-'))
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}))
  const put=(file,value)=>{const p=path.join(root,file);fs.mkdirSync(path.dirname(p),{recursive:true});fs.writeFileSync(p,typeof value==='string'?value:JSON.stringify(value))}
  if(gitRepo)execFileSync('git',['init','-q'],{cwd:root})
  const index={schemaVersion:1,features:[{id:'new',status:'design',ui:null}]}
  if(source)put(source,value)
  const save=()=>put(home+'/design/index.json',index)
  save()
  return {root,put,index,save,gaps:()=>manualUiContext(root).results.filter(x=>x.level==='GAP')}
}
test('fresh pure backend project may explicitly have no UI',t=>{
  const f=freshProject(t,'service/src/Server.java','class Server {}')
  f.index.uiProject={mode:'none',reason:'only API service'}
  f.save();assert.deepEqual(f.gaps(),[])
})
test('empty project initialization without Git is not falsely marked as UI-incomplete',t=>{
  const f=freshProject(t,undefined,undefined,{gitRepo:false})
  f.index.features=[];f.save();assert.deepEqual(f.gaps(),[])
})
test('new Vue page in new Git workspace cannot pass with ui:null, with or without no-UI assertion',t=>{
  const f=freshProject(t,'new-app/src/Page.vue','<template>UI</template>')
  assert(f.gaps().some(g=>g.msg.includes('explicitly declare uiProject')))
  f.index.uiProject={mode:'none',reason:'claim only API'}
  f.save()
  assert(f.gaps().some(g=>g.msg.includes('conflicts with actual UI source')))
})
test('nonstandard frontend paths are covered by explicit roots even without Git',t=>{
  const f=freshProject(t,'desktop/entry/Main.kt','fun main(){}',{gitRepo:false})
  f.index.uiProject={mode:'present',sourceRoots:['desktop/entry'],reason:'native desktop UI'}
  f.save()
  assert(f.gaps().some(g=>g.msg.includes('desktop/entry/Main.kt')))
})
test('new root DOM source cannot be hidden by claiming no UI',t=>{
  const f=freshProject(t,'main.js','document.querySelector("button")')
  f.index.uiProject={mode:'none',reason:'claim only service'};f.save()
  assert(f.gaps().some(g=>g.msg.includes('actual UI source')))
})
test('fresh projects can accept present UI after genuine scoped receipt',t=>{
 const f=freshProject(t,'custom-view/App.ts','export const title = "hello"')
 f.index.uiProject={mode:'present',sourceRoots:['custom-view'],reason:'client application'}
 f.index.features[0].ui={stage:'accepted',sources:['custom-view/App.ts']}
 f.put(home+'/design/new/验收记录.json',{
   version:3,feature:'new',scope:[{page:'/home',role:'使用者',action:'查看首页'}],
   experience:{version:'dev:1',sources:[{path:'custom-view/App.ts',sha256:createHash('sha256').update('export const title = "hello"').digest('hex')}]},
   confirmation:{messageRef:'chatgpt://rooms/fixture-room/messages/fixture-actual-owner',at:'2025-02-01T09:00:00+08:00',decision:'accepted',quote:'体验通过'},unresolved:[]
 })
 f.save()
 assert.deepEqual(f.gaps(),[])
})
test('old archived or active build material without baseline cannot be grandfathered',t=>{
 const f=freshProject(t)
 f.put(home+'/build/example/功能设计.md','old')
 assert(f.gaps().some(g=>g.msg.includes('requires an immutable')))
})
test('even an indexed feature cannot create a parallel active legacy build directory',t=>{
 const f=fixture(t)
 f.put(home+'/build/demo/实施计划.md','shadow plan')
 assert(f.gaps().some(g=>g.msg.includes('frozen archive')))
})

test('nested backend components are not lexical UI solely due to directory names',t=>{
  const f=freshProject(t,'server/src/components/BillingService.java','class BillingService {}')
  f.put('server/src/components/service.py','import json')
  f.put('server/src/components/service.kt','class Service')
  f.put('server/src/components/service.cs','class Service {}')
  f.put('server/src/components/service.swift','struct Service {}')
  f.index.uiProject={mode:'none',reason:'pure API implementation, no UI'}
  f.save();assert.deepEqual(f.gaps(),[])
  // Explicit GUI source still conflicts even where the exact project-specific root is not declared.
  f.put('server/src/components/Window.java','import javax.swing.JFrame;')
  assert(f.gaps().some(g=>g.msg.includes('actual UI source')))
})
test('legacy acceptance establishes an existing UI, not a no-UI project',t=>{
  const f=fixture(t)
  f.index.features[0].ui=null;fs.unlinkSync(path.join(f.root,f.target))
  for(const uiProject of [null,{mode:'none',reason:'false assertion'}]){
    f.index.uiProject=uiProject;f.save()
    assert(f.gaps().some(g=>g.msg.includes('existing historical UI')))
  }
})
test('only actual final human acceptance wording may support a receipt',t=>{
  for(const q of ['确认验收通过','确认验收并归档','体验没问题','这个功能验收通过，可以上线','ok','okok','好的','通过','Accepted','Looks good'])assert(acceptanceQuote(q),q)
  for(const q of ['确认设计，开始实施','我批准实施','确认升级 V17 并启动','可以开始验收','没问题，开始实施吧','验收未通过','还没验收','不满意','not accepted','start coding',''])assert(!acceptanceQuote(q),q)
  const f=fixture(t)
  f.r.confirmation.quote='确认设计，开始实施';f.save()
  assert(f.gaps().some(g=>g.msg.includes('missing explicit owner decision')))
})

test('public redacted owner reference requires exact timestamp and private locator digest',t=>{
  const f=fixture(t), at=f.r.confirmation.at
  const privateRef=f.r.confirmation.messageRef
  const digest=f.sha(privateRef)
  const ref='项目负责人 ChatGPT 对话 '+at+'；原消息定位私下留存，SHA-256 '+digest
  assert(messageReference(privateRef))
  assert(messageReference(ref,at))
  f.r.confirmation.messageRef=ref;f.save()
  assert.deepEqual(f.gaps(),[])
  const report=home+'/design/demo/测试报告.md'
  const writeReport=(reference,when=at)=>f.put(report,[
    '- 验证版本: V1.2 工作树', '- 验证范围: 维修工指定页面', '- 验证结果: 通过，定向验证完成',
    '- 验证证据: 本地正式验证日志', '- 未验证或遗留项: 无', '- 本人确认时间: '+when,
    '- 本人确认引用: '+reference, '- 本人确认原话: 本次修改验收通过'
  ].join('\n'))
  writeReport(ref)
  assert.deepEqual(deliveryGaps(path.join(f.root,home),f.entry,'新功能或重大重构'),[])
  for(const bad of [
    '项目负责人 ChatGPT 对话 '+at,
    ref.replace('SHA-256 '+digest,'SHA-256'),
    ref.replace(digest,'0'.repeat(63)),
    ref.replace(digest,'z'.repeat(64)),
    ref.replace(at,'2025-02-01T08:00:00+08:00'),
    ref.replace('项目负责人','本地自写'),
    ref.replace('ChatGPT','任意文档'),
    ref+' 追加文本',
    'file:///self-authored.md'
  ]){
    assert(!messageReference(bad,at),bad)
    f.r.confirmation.messageRef=bad;f.save()
    assert(f.gaps().some(g=>g.msg.includes('missing explicit owner decision')),bad)
    writeReport(bad)
    assert(deliveryGaps(path.join(f.root,home),f.entry,'新功能或重大重构').some(g=>g.includes('本人确认引用')),bad)
  }
  assert(!messageReference(ref))
  assert(!messageReference(ref,'2025-02-01T10:00:00+08:00'))
})

test('资产分类新增列仅兼容不可变旧记录；不放行修改过的旧行或新记录',t=>{
  const f=fixture(t), asset='docs/ui-assets.md';
  const head='| 名称 | 路径 | 复用场景 | 状态 | 规范审查 | 必需用处 |';
  const sep='|---|---|---|---|---|---|';
  const row='| Page | web/src/Page.vue | 工单 | 正式 | 通过 | web/src/Parent.vue |';
  const tail='\r\n\r\n## 登记与检查\r\n本文档后续说明\r\n';
  const old='# UI 实现资产\r\n\r\n'+[head,sep,row].join('\r\n')+tail;
  const next='# UI 实现资产\r\n\r\n'+[head+' 分类 |',sep+'---|',row+' 数据展示 |'].join('\r\n')+tail;
  f.put(asset,old);
  f.entry.ui.sources.push(asset);
  f.r.experience.sources.push({path:asset,sha256:f.sha(old)});
  f.save();
  f.sh('add','--all');f.sh('commit','-qm','verified pre-classification records');
  const baseline=f.sh('rev-parse','HEAD').trim();
  fs.unlinkSync(path.join(f.root,home,'design/index.json'));
  const {uiProject,...legacy}=f.index;
  f.put(home+'/feature-index.json',{...legacy,schemaVersion:2,businessResources:{},
    ui:{...uiProject,assets:asset,legacyAssetRegistryBaseline:baseline}});
  f.put(asset,next);
  assert.deepEqual(f.gaps(),[]);
  for(const changed of [next.replace('正式','候选'),next.replace('Parent.vue','Other.vue'),
    next.replace('工单','库存'),next+ '附加内容\r\n',next.replaceAll('\r\n','\n')]) {
    f.put(asset,changed);
    assert(f.gaps().some(g=>g.msg.includes(asset)),JSON.stringify(changed));
  }
  f.put(asset,next);
  f.r.confirmation.quote='验收通过';
  f.put(f.target,f.r);
  assert(f.gaps().some(g=>g.msg.includes(asset)));
  f.r.experience.sources.at(-1).sha256=f.sha(next);
  f.put(f.target,f.r);
  assert.deepEqual(f.gaps(),[]);
});

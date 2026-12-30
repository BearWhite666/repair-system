import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {spawnSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import {readDesignIndex,readResourceIndex,resourceHome,designPath,under} from './design-index.mjs';
import {context} from './sdlc-context.mjs';
import {searchBusinessResources} from './business-resource-search.mjs';

const script=fileURLToPath(new URL('./sdlc-check.mjs',import.meta.url));
const baseState='# 状态\n- 工作流版本: 2\n- 当前阶段: 初始化项目\n- 阶段键: init\n- 当前功能: 无\n- 交付状态: 进行中\n- 任务类型: 新功能或重大重构\n- 下一步动作: 确认边界\n';
function temp(t){
  const root=fs.mkdtempSync(path.join(os.tmpdir(),'sdlc-design-'));
  const base=path.join(root,'.BearWhite','sdlc-workflow');
  fs.mkdirSync(base,{recursive:true});
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}));
  function write(ref,str){const p=path.join(base,ref);fs.mkdirSync(path.dirname(p),{recursive:true});fs.writeFileSync(p,str);}
  return {root,base,write,index:(features,extra={})=>write('design/index.json',JSON.stringify({schemaVersion:1,features,...extra}))};
}
const feat=(id,status='planned',patch={})=>({id,title:id,status,path:status==='design'?designPath(id):null,history:[],dependsOn:[],...(status==='design'?{ui:null}:{}),...patch});
test('未采用新协议的旧仓库可只读恢复；迁移后索引缺失不能伪装成旧项目',t=>{
  const w=temp(t);w.write('build/archive/a/功能设计.md','# 旧设计\n## 范围\n过去的行为');
  const old=readDesignIndex(w.base);assert.equal(old.present,false);assert.deepEqual(old.issues,[]);assert.equal(old.features[0].status,'legacy');
  const hit=context(w.base,{feature:'a',section:'design'});assert.equal(hit.code,0);assert.match(hit.out.join('\n'),/旧项目只读推导/);
  assert.equal(fs.existsSync(path.join(w.base,'design')),false);
  w.write('state.md',baseState);assert.match(readDesignIndex(w.base).issues.join(),/缺少 design\/index/);
});
test('一份当前设计、历史引用和计划项可共存；不创建 build 工作区或验收记录',t=>{
  const w=temp(t);w.write('requirements/需求规格.md','### REQ-a-01 能力 A\n### REQ-b-01 能力 B');
  w.write(designPath('a'),'# A\n## 目标与范围\n用户确认变更。\n## 实现方法\n调用 B。\n## 测试与验证\n异常有反馈。\n');
  w.index([feat('a','design',{dependsOn:['b']}),feat('b')]);assert.deepEqual(readDesignIndex(w.base).issues,[]);
  const res=context(w.base,{feature:'a',section:'实现方法'});assert.equal(res.code,0);assert.match(res.out.join('\n'),/详细设计\.md[\s\S]*调用 B/);assert.match(res.out.join('\n'),/跨功能依赖.*b/);
  assert.equal(fs.existsSync(path.join(w.base,'build')),false);assert.equal(fs.existsSync(path.join(w.base,'design','a','验收记录.json')),false);
});
test('索引拒绝缺失权威、同功能两个权威、越界引用和遗漏的需求或归档',t=>{
  const w=temp(t);w.write('requirements/需求规格.md','## REQ-b-01 B');w.write('build/archive/old/功能设计.md','# old');w.index([feat('a','design',{history:['../private.md']}),feat('a')]);
  const reasons=readDesignIndex(w.base).issues.join('\n');for(const re of [/权威文档/,/重复登记/,/历史资料/,/未登记功能：b/,/未登记功能：old/])assert.match(reasons,re);
  assert.equal(under(w.base,'../private.md'),false);
});
test('迁移旧功能必须保留原设计且不能同时增加 build 工作副本',t=>{
  const w=temp(t);w.write('build/archive/a/功能设计.md','# 旧设计');w.write(designPath('a'),'# 新设计');w.index([feat('a','design')]);
  assert.match(readDesignIndex(w.base).issues.join(),/遗漏历史/);w.index([feat('a','design',{history:['build/archive/a/功能设计.md']})],{legacyUiBaseline:'a'.repeat(40)});
  assert.deepEqual(readDesignIndex(w.base).issues,[]);w.write('build/a/功能设计.md','# 意外副本');assert.match(readDesignIndex(w.base).issues.join(),/工作副本/);
});
test('损坏 JSON 和缺失依赖均可诊断，不静默回退',t=>{
  const w=temp(t);w.write('design/index.json','not json');assert.match(readDesignIndex(w.base).issues.join(),/不可解析/);
  w.index([feat('a','planned',{dependsOn:['missing']})]);assert.match(readDesignIndex(w.base).issues.join(),/依赖未登记/);assert.equal(context(w.base,{feature:'a',section:'tests'}).code,1);
});
test('编号精准定位：定义优先、近似编号不算，缺失扩大范围但不返回成功',t=>{
  const w=temp(t);w.index([feat('a')]);w.write('requirements/需求规格.md','提及 REQ-a-01\n### REQ-a-01 目标\n定义正文\n## 非功能需求\n边界');
  const yes=context(w.base,{feature:'a',section:'requirements',id:'REQ-a-01'});assert.equal(yes.code,0);assert.match(yes.out.find(l=>l.startsWith('  L')),/L2/);
  const no=context(w.base,{feature:'a',section:'tests',id:'REQ-a-010'});assert.equal(no.code,1);assert.match(no.out.join('\n'),/扩大/);assert.match(no.out.join('\n'),/未定位/);
});
test('查询不修改原文，跨功能可通过间接依赖找来源，环不致无限扩展',t=>{
  const w=temp(t);w.write('requirements/需求规格.md','### REQ-a-01 A\n## 全局约束\n约束正文');w.index([feat('a','planned',{dependsOn:['b']}),feat('b','planned',{dependsOn:['c']}),feat('c','planned',{dependsOn:['a']})]);
  const old=fs.readFileSync(path.join(w.base,'design/index.json'));
  const res=context(w.base,{feature:'a',section:'requirements'});assert.equal(res.code,0);assert.match(res.out.join('\n'),/全局约束.*L2/);assert.match(res.out.join('\n'),/跨功能依赖.*b.*c/);assert.deepEqual(old,fs.readFileSync(path.join(w.base,'design/index.json')));
});
test('同名自定义章节不随意取第一处',t=>{
  const w=temp(t);w.write(designPath('a'),'# A\n## 方法\n第一种\n## 方法\n第二种');w.index([feat('a','design')]);
  const r=context(w.base,{feature:'a',section:'方法'});assert.equal(r.code,1);assert.match(r.out.join('\n'),/消歧/);
});
test('最小新版初始化不需要旧 build/；摘要与完整 JSON 同码且包含每一条 GAP/WARN',t=>{
  const w=temp(t);w.index([]);w.write('state.md',baseState);w.write('traceability.md','# 追踪\n当前尚无需求编号。');
  const call=(...args)=>{const r=spawnSync(process.execPath,[script,'--root',w.root,...args],{encoding:'utf8'});assert.ifError(r.error);return r;};
  for(const want of [0,1]){
    if(want) w.write('design/index.json','bad');
    const json=call('--json'),summary=call('--summary');assert.equal(json.status,want,json.stderr+json.stdout);assert.equal(summary.status,want);
    const j=JSON.parse(json.stdout);for(const [lev,all] of [['GAP',j.gaps],['WARN',j.warnings]])for(const s of all)assert.ok(summary.stdout.includes('['+lev+'] '+s));
    assert.doesNotMatch(summary.stdout,/\[OK\]/);assert.ok(Array.isArray(j.checks));
  }
  assert.equal(call('--unrecognized-option').status,2);
});

test('交付标记不能替代尚未得到的用户体验验收', t => {
  const w=temp(t); w.write('state.md',baseState.replace('当前功能: 无','当前功能: a').replace('交付状态: 进行中','交付状态: 已交付'));
  w.write('traceability.md','# 追踪'); w.write(designPath('a'),'# A\n## 目标与范围\n来源: 工程变更\n## 实现方法\n限制作用域\n## 测试验证\n待查');
  w.index([feat('a','design',{ui:{stage:'design',sources:['repair-web/src/views/TaskView.vue']}})]);
  const r=spawnSync(process.execPath,[script,'--root',w.root,'--json'],{encoding:'utf8'});assert.ifError(r.error);
  assert.equal(r.status,1);assert.ok(JSON.parse(r.stdout).gaps.some(g=>g.includes('声明已交付，但用户体验尚未确认')));
});

const realisticDesign='# 工单规则\n## 目标及来源\n来源：用户确认的工单查询规则 REQ-a-01，拒绝不合法数据。\n## 实现与调用\n由 AService.read(id) 校验参数并返回查询结果。\n## 状态与时序\n请求校验失败时拒绝查询，不写库。\n## 数据及权限边界\n只读既有存储，不暴露其他账号数据。\n## 测试验证\n覆盖正常数据与无权数据，预期拒绝无权的数据。\n';
const realisticReport='# 专项测试记录\n- 验证版本: fixture release 1.2.3\n- 验证范围: 只读接口合法与越权请求\n- 验证结果: 通过；两项专项测试成功\n- 验证证据: 合法请求返回成功，越权请求返回403；fixture evidence\n- 未验证或遗留项: 无\n- 本人确认时间: 2026-12-28T11:10:00+08:00\n- 本人确认引用: codex://threads/00000000-0000-4000-8000-000000000001#message-fixture_acceptance_001\n- 本人确认原话: 确认验收通过，功能正常\n';
function check(w){const r=spawnSync(process.execPath,[script,'--root',w.root,'--json'],{encoding:'utf8'});assert.ifError(r.error);return {...r,checks:JSON.parse(r.stdout)};}
function setModern(w,task='新功能或重大重构',delivery='已交付',stage='build'){
  w.write('state.md',baseState.replace('任务类型: 新功能或重大重构','任务类型: '+task).replace('交付状态: 进行中','交付状态: '+delivery).replace('阶段键: init','阶段键: '+stage).replace('当前功能: 无','当前功能: a'));
  w.write('traceability.md','# 追踪');
}
test('后端新功能不能无测试、无用户原始验收就声明交付；只填标题也不能通过',t=>{
  const w=temp(t);setModern(w);w.index([feat('a','design')]);
  w.write(designPath('a'),'# A\n## 目标与范围\n来源：用户授权。\n## 实现方法\nTODO\n## 测试验证\n待验证');
  let r=check(w);assert.equal(r.status,1);assert.ok(r.checks.gaps.some(g=>g.includes('缺少实际测试报告')));assert.ok(r.checks.gaps.some(g=>g.includes('详细设计')));
  w.write(designPath('a'),realisticDesign.replace(' REQ-a-01',''));w.write('design/a/测试报告.md',realisticReport.replace('确认验收通过，功能正常','同意实施').replace('2026-12-28T11:10:00+08:00','待验收'));
  r=check(w);assert.ok(r.checks.gaps.some(g=>g.includes('确认时间')));assert.ok(r.checks.gaps.some(g=>g.includes('本人确认原话')));
  w.write('design/a/测试报告.md',realisticReport);r=check(w);assert.equal(r.status,0,r.stdout+r.stderr);
});
test('查询/小修不会被迫制造空测试报告',t=>{
  const w=temp(t);w.index([feat('a')]);
  for(const kind of ['查询','小修']){
    setModern(w,kind);const r=check(w);assert.equal(r.status,0,r.stdout+r.stderr);
    assert.equal(fs.existsSync(path.join(w.base,'design/a/测试报告.md')),false);
  }
});
test('完整工程不能借跳过阶段逃避必要调研需求架构和详细设计',t=>{
  const w=temp(t);setModern(w,'完整软件工程','进行中');
  const p=path.join(w.base,'state.md');fs.appendFileSync(p,'- 跳过阶段: research requirements architecture ui\n');
  w.index([feat('a')],{uiProject:{mode:'none',reason:'纯服务端命令处理，不提供人机界面'}});
  const r=check(w);assert.equal(r.status,1);
  for(const msg of ['跳过阶段','research/调研报告.md','requirements/需求规格.md','architecture/架构设计.md','功能设计'])assert.ok(r.checks.gaps.some(g=>g.includes(msg)),msg+r.stdout);
});
test('完整纯非界面工程可省 UI，不省调研、需求、架构和详细设计',t=>{
  const w=temp(t);setModern(w,'完整软件工程','已交付');
  w.index([feat('a','design')],{uiProject:{mode:'none',reason:'纯服务端机器调用，无浏览器或人机界面'}});
  w.write('research/调研报告.md','# 调研\n业务边界及选型依据');w.write('requirements/需求规格.md','# 需求\n### REQ-a-01 查询\nAC-a-01 返回合法数据');
  w.write('architecture/架构设计.md','# 架构\nPKG-a-01 对应 REQ-a-01');
  w.write('architecture/接口文档.md','# 查询协议');w.write('architecture/数据库表.md','# 数据模型');
  w.write('architecture/功能实现索引.md','[唯一登记](../design/index.json)');
  for(const [view,slug] of [['业务','business'],['边界','boundary'],['异常','exception']]) w.write('requirements/flows/a/'+view+'流程图.svg','<svg viewBox="0 0 10 10"><text>FLW-a-business-01 FLW-a-'+slug+'-01</text></svg>');
  w.write('tests/测试计划.md','# 计划\nTC-a-U-01 验证 AC-a-01');
  w.write(designPath('a'),realisticDesign);w.write('design/a/测试报告.md',realisticReport);
  const source=path.join(w.root,'server','query.py');fs.mkdirSync(path.dirname(source),{recursive:true});fs.writeFileSync(source,'def query(id): return id\n');
  const r=check(w);assert.equal(r.status,0,r.stdout+r.stderr);assert.ok(r.checks.checks.some(x=>x.msg.includes('UI 不适用')));
  assert.equal(fs.existsSync(path.join(w.base,'ui')),false);
  fs.writeFileSync(path.join(w.root,'web.html'),'<button>查询</button>');
  const contradicted=check(w);assert.equal(contradicted.status,1,contradicted.stdout);assert.ok(contradicted.checks.gaps.some(g=>g.includes('UI source')));
});
test('现代不能后造伪 legacy 工作区',t=>{
  const w=temp(t);w.write('build/a/功能设计.md','# 伪旧工作区');
  w.index([feat('a','legacy',{path:'build/a/功能设计.md'})]);
  assert.match(readDesignIndex(w.base).issues.join('，'),/不可新建 build/);
});
test('按 state 查状态只读首张短卡，不误取旧快照同名字段',t=>{
  const w=temp(t);w.index([feat('a')]);
  w.write('state.md','# 状态\n- 当前阶段: 实施\n- 下一步动作: 当前验收\n## 历史快照\n- 当前阶段: 旧B6\n- 下一步动作: 不要执行旧命令\n');
  const r=context(w.base,{feature:'a',section:'state'});assert.equal(r.code,0);
  assert.match(r.out.join('\n'),/当前验收/);assert.doesNotMatch(r.out.join('\n'),/旧B6|不要执行旧命令/);
});

test('真实渠道引用和完成验收确认缺一不可；本地自写回执和批准实施均拒绝',t=>{
  const w=temp(t);setModern(w);w.index([feat('a','design')]);
  w.write(designPath('a'),realisticDesign.replace(' REQ-a-01',''));
  const p='design/a/测试报告.md';
  const ref='codex://threads/00000000-0000-4000-8000-000000000001#message-fixture_acceptance_001';
  for(const [report,expected] of [
    [realisticReport.replace(ref,'file:///tmp/self-authored.txt'),'本人确认引用'],
    [realisticReport.replace('确认验收通过，功能正常','我批准实施'),'本人确认原话'],
    [realisticReport.replace(ref,'https://example.com/self-assertion'),'本人确认引用'],
    [realisticReport.replace('确认验收通过，功能正常','确认方案并开始实施'),'本人确认原话'],
    [realisticReport.replace('确认验收通过，功能正常','ok'),'本人确认原话'],
  ]){
    w.write(p,report);const r=check(w);assert.equal(r.status,1,r.stdout);assert.ok(r.checks.gaps.some(g=>g.includes(expected)),r.stdout);
  }
  w.write(p,realisticReport.replace('确认验收通过，功能正常','后端功能手测正常，我确认最终验收通过。'));
  let r=check(w);assert.equal(r.status,0,r.stdout+r.stderr);
  w.write(p,realisticReport.replace('确认验收通过，功能正常','ok')+'- 本人确认语境: 用户实际完成后端验证，在原对话中针对本次功能最终验收问题回答。\n');
  r=check(w);assert.equal(r.status,0,r.stdout+r.stderr);
});

const repo=ref=>resourceHome+'/'+ref;
function indexV2(w,features,config={}) {
  w.write('feature-index.json',JSON.stringify({schemaVersion:2,businessResources:{},ui:null,features,...config}));
}
test('V2 索引登记全局文档与功能，并保持旧校验器的相对路径契约',t=>{
  const w=temp(t);
  const doc=designPath('a'), requirements='docs/需求.md', web='frontend';

  w.write(doc,'# 详细设计\n## 范围\n当前设计正文');
  fs.mkdirSync(path.join(w.root,web,'pages'),{recursive:true});
  fs.mkdirSync(path.join(w.root,'docs'));
  fs.writeFileSync(path.join(w.root,requirements),'# 需求\n## REQ-a-01 查看库存\n真实的需求正文');
  const feature=feat('a','design',{path:repo(doc),summary:'库存清单',keywords:['台账']});
  indexV2(w,[feature],{businessResources:{requirements},ui:{mode:'present',reason:'库存页面需要前端',sourceRoots:[web+'/pages',web+'/public'],packageRoot:web,framework:'运行时可选'}});
  const idx=readResourceIndex(w.root);
  assert.deepEqual(idx.issues,[]);
  assert.equal(idx.indexFile,repo('feature-index.json'));
  assert.equal(idx.format,'v2');
  assert.deepEqual(idx.features,[feature]);
  assert.equal(idx.businessResources.requirements,requirements);
  assert.deepEqual(idx.ui.routeSources,[]);
  assert.deepEqual(idx.ui.sourceRoots,[web+'/pages',web+'/public']);
  assert.equal(readDesignIndex(w.base).features[0].path,doc);
  const res=searchBusinessResources(w.root,{feature:'a',resource:'requirements',id:'REQ-a-01'});
  assert.equal(res.code,0);
  assert.equal(res.result.sources[0].path,requirements);
  assert.equal(res.result.sources[0].fragments[0].line,2);
  assert.match(res.result.sources[0].fragments[0].text,/需求正文/);
});

test('V2 的独立 UI 设计允许计划功能目录，同时校验本功能路径和未登记的业务设计',t=>{
  const w=temp(t), uiDoc='design/a/UI设计.md', uiDesignPath=repo(uiDoc);
  w.write(uiDoc,'# UI design');
  w.write('design/b/UI设计.md','# Other UI design');
  const a=feat('a','planned',{uiDesignPath}),b=feat('b','planned',{uiDesignPath:repo('design/b/UI设计.md')});
  indexV2(w,[a,b]);
  assert.deepEqual(readResourceIndex(w.root).issues,[]);
  assert.equal(readDesignIndex(w.base).features[0].path,null);
  assert.equal(readResourceIndex(w.root).features[0].uiDesignPath,uiDesignPath);
  for(const ref of [uiDoc,'../UI设计.md',path.join(w.base,uiDoc),b.uiDesignPath,repo('design/a/../a/UI设计.md'),null]) {
    indexV2(w,[{...a,uiDesignPath:ref},b]);
    assert.match(readResourceIndex(w.root).issues.join('\n'),/a：uiDesignPath/);
  }
  indexV2(w,[feat('a'),b]);
  assert.match(readResourceIndex(w.root).issues.join('\n'),/a：存在未登记的当前设计目录/);
  indexV2(w,[a,b]);
  fs.unlinkSync(path.join(w.base,uiDoc));
  assert.match(readResourceIndex(w.root).issues.join('\n'),/a：uiDesignPath/);
  w.write(uiDoc,'# UI design');
  w.write(designPath('a'),'# Unregistered business design');
  assert.match(readResourceIndex(w.root).issues.join('\n'),/a：存在未登记的当前设计目录/);
  indexV2(w,[feat('a','design',{path:repo(designPath('a')),uiDesignPath}),b]);
  assert.deepEqual(readResourceIndex(w.root).issues,[]);
});

test('V2 的独立 UI 设计拒绝把其他目录链接为本功能文档',t=>{
  const w=temp(t);
  w.write('design/b/UI设计.md','# Other UI design');
  fs.symlinkSync(path.join(w.base,'design','b'),path.join(w.base,'design','a'),'junction');
  indexV2(w,[feat('a','planned',{uiDesignPath:repo('design/a/UI设计.md')}),feat('b','planned',{uiDesignPath:repo('design/b/UI设计.md')})]);
  assert.match(readResourceIndex(w.root).issues.join('\n'),/a：uiDesignPath/);
});

test('新旧索引冲突不自动任选，坏索引和越界路径不退回旧模式',t=>{
  const w=temp(t);
  w.write(designPath('a'),'# Current');
  indexV2(w,[feat('a','design',{path:repo(designPath('a'))})],{businessResources:{requirements:'../another.md'}});
  assert.match(readResourceIndex(w.root).issues.join(';'),/businessResources.requirements/);
  indexV2(w,[feat('a','design')]);
  assert.match(readResourceIndex(w.root).issues.join(';'),/权威文档/);
  w.index([]);
  assert.match(readResourceIndex(w.root).issues.join(';'),/索引冲突/);
  fs.unlinkSync(path.join(w.base,'design/index.json'));
  w.write('feature-index.json','not json');
  assert.match(readResourceIndex(w.root).issues.join(';'),/索引不可解析/);
  assert.equal(searchBusinessResources(w.root,{feature:'a'}).result.status,'index-error');
});

test('新 CLI 输出有界的结构化证据，收窄精确编号不读代码块示例',t=>{
  const w=temp(t), script=fileURLToPath(new URL('./business-resource-search.mjs',import.meta.url));
  const run=(...args)=>spawnSync(process.execPath,[script,'--root',w.root,...args],{encoding:'utf8'});
  const long='字'.repeat(500);
  const doc='# 文档\n~~~md\n## REQ-a-01 误导\n~~~\n## REQ-a-01 真相\n'+long+'\n'+('行 REQ-a-01 '+long+'\n').repeat(9);
  for(const file of [designPath('a'),'requirements/需求规格.md','architecture/架构设计.md','tests/测试计划.md'])w.write(file,doc);
  const options={requirements:repo('requirements/需求规格.md'),architecture:repo('architecture/架构设计.md'),tests:repo('tests/测试计划.md')};
  indexV2(w,[feat('a','design',{path:repo(designPath('a'))})],{businessResources:options});
  const args=['--feature','a','--section','overview','--id','REQ-a-01'];
  const attempted=run(...args), result=JSON.parse(attempted.stdout);
  assert.equal(attempted.status,0);
  assert.equal(result.shown,12);
  assert.equal(result.omitted,18);
  assert.equal(result.totalMatches,30);
  assert.equal(result.sources[0].fragments[0].line,5);
  assert(result.sources.every(s=>s.fragments.length<=4&&s.fragments.every(f=>Array.from(f.text).length<=220)));
  const narrowed=run('--feature','a','--resource','design','--section','REQ-a-01 真相','--id','REQ-a-01');
  assert.equal(narrowed.status,0);
  assert.equal(JSON.parse(narrowed.stdout).totalMatches,10);
  const missingSection=run('--feature','a','--resource','design','--section','REQ-a-01 误导','--id','REQ-a-01');
  assert.equal(missingSection.status,1);
  assert.equal(JSON.parse(missingSection.stdout).status,'no-match');
  const unknown=run('--feature','not-listed');
  assert.equal(unknown.status,1);
  assert.equal(JSON.parse(unknown.stdout).status,'unknown-feature');
  const missing=run('--feature','a','--id','REQ-a-99','--resource','design');
  assert.equal(missing.status,1);
  assert.equal(JSON.parse(missing.stdout).status,'no-match');
  assert.equal(JSON.parse(missing.stdout).expanded,true);
  const legacy=fileURLToPath(new URL('./sdlc-context.mjs',import.meta.url));
  const old=spawnSync(process.execPath,[legacy,'--root',w.root,'--feature','a','--section','design','--id','REQ-a-01'],{encoding:'utf8'});
  assert.equal(old.status,0);
  assert.match(old.stdout,/L5 .*真相/);
});

import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import test from 'node:test';
import {defaultBusinessResources, resourceHome} from './design-index.mjs';
import {designGate} from './ui-design-gate.mjs';

const checker = fileURLToPath(new URL('./sdlc-check.mjs', import.meta.url));
const skill = path.resolve(path.dirname(checker), '..');
const read = ref => fs.readFileSync(path.join(skill,ref),'utf8');
const feature = (id, status='planned') => ({
  id, title:id, status, dependsOn:[], history:[], ui:null,
  path:status==='planned' ? null : resourceHome+'/design/'+id+'/详细设计.md',
});
const design = `# 登录
## 目标及来源
来源：登录验收规则 REQ-login-01
## 实现与调用
LoginService.signIn(input) 返回用户状态。
## 业务流程
校验失败时返回错误并保持未登录。
## 接口与数据
API-login-01 只为本人创建会话。
## 测试与验证
错误凭据应拒绝，禁止创建会话。
`;
const combined = '<svg viewBox="0 0 20 50"><text>FLW-login-business-01 FLW-login-boundary-01 FLW-login-exception-01</text></svg>';
const requirements = '### REQ-login-01 登录\nAC-login-01 允许进入 FLW-login-business-01\nAC-login-02 拒绝错误凭据 FLW-login-boundary-01\nAC-login-03 超时提示 FLW-login-exception-01';
const table = '| 编号 | 层级 | 覆盖的 AC/NFR | 期望 |\n|---|---|---|---|\n';
const cases = table+'| TC-login-I-01 | I | AC-login-01 | 建立会话 |\n| TC-login-I-02 | I | AC-login-02、AC-login-03 | 保持未登录 |';

function fixture(t) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(),'workflow-project-'));
  const base = path.join(root, resourceHome);
  t.after(() => fs.rmSync(root, {recursive:true, force:true}));
  const index = {schemaVersion:2, businessResources:{}, features:[], ui:null};
  function write(ref, body) {
    const file = path.join(base,ref);
    fs.mkdirSync(path.dirname(file), {recursive:true});
    fs.writeFileSync(file,body);
  }
  function doc(key,body,ref=defaultBusinessResources[key]) {
    write(ref,body);
    index.businessResources[key]=resourceHome+'/'+ref;
  }
  function run({version='3.0.0',task='新功能或重大重构',stage='build',id='login',delivery='进行中'}={}) {
    doc('state',read('assets/templates/state.md')
      .replace(/工作流版本: [^\n]+/,'工作流版本: '+version).replace('<本次任务类别>',task)
      .replace('交付状态: 进行中','交付状态: '+delivery)
      .replace('阶段键: init','阶段键: '+stage).replace('当前功能: 无','当前功能: '+id));
    write('feature-index.json',JSON.stringify(index));
    const result=spawnSync(process.execPath,[checker,'--root',root,'--json'],{encoding:'utf8'});
    assert.ifError(result.error);
    assert.notEqual(result.status,2,result.stderr);
    const json=JSON.parse(result.stdout);
    assert.equal(result.status,json.ok?0:1);
    return json;
  }
  write('traceability.md','# 追踪\n');
  function login() {
    index.features.push(feature('login','design'));
    write('design/login/详细设计.md',design);
    doc('requirements',requirements);
    write('requirements/flows/login/业务流程图.svg',combined);
    doc('tests',cases);
  }
  return {index, run, write, doc, login, base};
}

test('新建、查询、小修和独立专项入口均不强制完整工程产物',t=>{
  const w=fixture(t);
  for (const [task,stage] of [['完整软件工程','init'],['查询','build'],['小修','build'],['已有功能维护','standards'],['已有功能维护','test'],['已有功能维护','ci']]) {
    const r=w.run({task,stage,id:'无'});
    assert.deepEqual(r.gaps,[]);
    assert.equal(r.meta.workflowVersion,'3.0.0');
  }
  assert.deepEqual(fs.readdirSync(w.base).sort(),['feature-index.json','state.md','traceability.md']);
});

test('完整工程按阶段引入技术调研、规范、全局测试计划和 CI，规划中的功能不预制 TC',t=>{
  const w=fixture(t);
  w.index.features.push(feature('login'));
  w.index.ui={mode:'none',reason:'仅提供机器调用的后台服务'};
  const run=stage=>w.run({task:'完整软件工程',id:'无',stage});
  w.doc('research','# 调研');
  w.doc('requirements',requirements);
  w.write('requirements/flows/login/业务流程图.svg',combined);
  assert.deepEqual(run('requirements').gaps,[]);
  for(const key of ['architecture','api','data']) w.doc(key,'# 共享契约');
  w.write('architecture/功能实现索引.md','[索引](../feature-index.json)');
  for(const [stage,key] of [['architecture','technology'],['standards','standards'],['test','tests'],['ci','ci']]) {
    assert.deepEqual(run(stage).gaps,['缺少阶段产物: '+defaultBusinessResources[key]]);
    w.doc(key,'# 适用范围与处理方式');
    assert.deepEqual(run(stage).gaps,[]);
  }
});

test('只认精确的有效用例覆盖列，设计引用、相似编号、代码示例和退役用例均不能补缺',t=>{
  const w=fixture(t); w.login();
  assert.deepEqual(w.run().gaps,[]);
  w.write('design/login/详细设计.md',design+'TC-login-I-09 验证 AC-login-02\n');
  w.write('traceability.md','## 已退役 ID\nTC-login-I-08\n');
  w.doc('tests',table+'| TC-login-I-01 | I | AC-login-01 | 参见 AC-login-02 |\n'+
    '| TC-login-I-08 | I | AC-login-02 | 已退役 |\n'+
    'TC-login-I-03 AC-login-030\n~~~\nTC-login-I-04 AC-login-03\n~~~\n<!-- TC-login-I-05 AC-login-03 -->');
  const r=w.run();
  assert.ok(r.gaps.some(g=>g.includes('AC-login-02 缺少测试用例')),r.gaps.join());
  assert.ok(r.gaps.some(g=>g.includes('AC-login-03 缺少测试用例')),r.gaps.join());
  assert.ok(!r.gaps.some(g=>g.includes('AC-login-01 缺少测试用例')));
});

test('退役表只退役首列，不误伤替代用例，其他列的分隔符不影响解析',t=>{
  const w=fixture(t); w.login();
  w.write('traceability.md','## 已退役 ID\n| ID | 日期 | 原因 | 替代 |\n|---|---|---|---|\n| TC-login-I-08 | 2026-12-01 | 合并 | TC-login-I-02 |');
  w.doc('tests',cases.replace('I | AC-login-02','I \\| 参数 | AC-login-02'));
  assert.deepEqual(w.run().gaps,[]);
  w.doc('tests',cases.replace('覆盖的 AC/NFR','预期结果'));
  assert.ok(w.run().gaps.some(g=>g.includes('AC-login-02 缺少测试用例')));
});

test('正式交付的通过结论须有同一用例的逐项断言证据，不能用计划、跳过或其他用例代替',t=>{
  const w=fixture(t); w.login();
  const report='# 测试报告\n- 验证版本: fixture 1.2.3\n- 验证范围: 登录及异常恢复\n- 验证结果: 通过，接口测试成功\n'+
    '- 验证证据: 登录接口三条断言通过\n- 未验证或遗留项: 无\n- 本人确认时间: 2026-12-28T11:10:00+08:00\n'+
    '- 本人确认引用: codex://threads/00000000-0000-4000-8000-000000000001#message-fixture_acceptance_001\n- 本人确认原话: 确认验收通过，功能正常\n'+
    '## 2. 结果表\n| 用例 | 层级 | 实际断言对应的 AC/NFR | 执行情况 | 断言结果 | 证据路径/命令输出 |\n|---|---|---|---|---|---|\n'+
    '| TC-login-I-01 | I | AC-login-01 | 本轮执行 | 通过 | run-1.log |\n'+
    '| TC-login-I-02 | I | AC-login-02、AC-login-03 | 可信复用 | 通过 | run-2.log |';
  const check=body=>{
    w.write('design/login/测试报告.md',body);
    return w.run({delivery:'已交付'}).gaps;
  };
  assert.deepEqual(check(report),[]);
  for(const [from,to] of [['可信复用','跳过'],['TC-login-I-02','TC-login-I-01'],['run-2.log',''],['、AC-login-03',''],['通过 | run-2','失败 | run-2']]) {
    const gaps=check(report.replace(from,to));
    assert.ok(gaps.some(g=>g.includes('AC-login-03 缺少通过证据')),from+' '+gaps.join());
  }
  assert.deepEqual(w.run().gaps,[]);
});

test('用例允许明确跨功能关联，缺失的可量化指标映射不能由相似的编号顶替',t=>{
  const w=fixture(t); w.login();
  w.doc('requirements',requirements+'\nNFR-login-01 耗时目标和测量方法');
  w.doc('tests',cases+'\n| TC-perf-S-01 | S | NFR-login-010 | 满足目标 |');
  assert.ok(w.run().gaps.some(g=>g.includes('NFR-login-01 缺少')));
  w.doc('tests',cases+'\n| TC-perf-S-01 | S | NFR-login-01 | 满足目标 |');
  assert.deepEqual(w.run().gaps,[]);
});

test('旧项目允许已迁移的统一图与未迁移三图并存；当前版不能遗留旧图',t=>{
  const w=fixture(t); w.login();
  w.index.features.push(feature('old'));
  w.doc('requirements',requirements+'\n### REQ-old-01 旧功能\nAC-old-01 仍可读取');
  const views=[['业务','business'],['边界','boundary'],['异常','exception']];
  for (const [name,kind] of views) w.write('requirements/flows/old/'+name+'流程图.svg',
    '<svg viewBox="0 0 10 10"><text>FLW-old-business-01 FLW-old-'+kind+'-01</text></svg>');
  const result=w.run({version:'2'});
  assert.deepEqual(result.gaps,[]);
  assert.equal(result.meta.workflowVersion,2);
  assert.ok(w.run().gaps.some(g=>g.includes('仍有独立边界')));
  w.write('requirements/flows/login/业务流程图.svg',combined.replace('FLW-login-exception-01',''));
  assert.ok(w.run({version:'2'}).gaps.some(g=>g.includes('缺少需求引用的流程节点 FLW-login-exception-01')));
});

test('全局资料按实际登记读取，工作流按原入口找到用例，不加载默认路径的错误副本',t=>{
  const w=fixture(t); w.login();
  w.doc('tests',cases,'资料/实际用例.md');
  w.write('tests/测试计划.md','错误副本不含有效用例');
  assert.deepEqual(w.run().gaps,[]);
  w.write('资料/实际用例.md','仅登记，没有编写用例');
  assert.ok(w.run().gaps.some(g=>g.includes('AC-login-01 缺少测试用例')));
});

test('新界面需在本页嵌入目标效果图，旧项目只读检查不要求追补',t=>{
  const w=fixture(t); w.login();
  w.index.ui={mode:'present',reason:'用户通过网页表单登录',sourceRoots:['web']};
  const f=w.index.features[0];
  f.ui={stage:'design',sources:['web/Login.vue']};
  f.uiDesignPath=resourceHome+'/design/login/UI设计.md';
  w.write('design/login/UI设计.md','# 登录设计\n## 登录\n<!-- ui-page: {"id":"login"} -->\n![主状态](mockups/login.svg)');
  assert.ok(w.run().gaps.some(g=>g.includes('缺少可读取的 mockups/')));
  assert.deepEqual(w.run({version:'2'}).gaps,[]);
  w.write('design/login/mockups/login.svg','<svg viewBox="0 0 90 40"><text>Login</text></svg>');
  assert.deepEqual(w.run().gaps,[]);
});

test('单图可使用 PlantUML 图源，含边界时需具备实际判断节点',t=>{
  const w=fixture(t); w.login();
  const ref='requirements/flows/login/业务流程图.puml';
  w.write(ref,'@startuml\nstart\n:FLW-login-business-01;\n:FLW-login-boundary-01;\n:FLW-login-exception-01;\nstop\n@enduml');
  assert.ok(w.run().gaps.some(g=>g.includes('缺少带条件的判断分支')));
  w.write(ref,'@startuml\nstart\n:FLW-login-business-01;\nif (允许?) then (是)\n:继续;\nelse (否)\n:FLW-login-boundary-01;\nendif\nif (失败?) then (是)\n:FLW-login-exception-01;\nendif\nstop\n@enduml');
  assert.deepEqual(w.run().gaps,[]);
});

test('3.0.1 兼容旧项目且集成检查拦截已登记重大UI任务在确认前改代码',t=>{
  const w=fixture(t);
  const root=path.resolve(w.base,'../..');
  const run=()=>w.run({version:'3.0.1',task:'小修',stage:'build',id:'无'});
  assert.deepEqual(run().gaps,[]);
  w.login();
  const file='frontend/src/new-page.vue';
  designGate(root,'begin',{feature:'login',task:'new-page',scope:'新增页面',sources:[file]});
  assert.deepEqual(run().gaps,[]);
  fs.mkdirSync(path.dirname(path.join(root,file)),{recursive:true});
  fs.writeFileSync(path.join(root,file),'new UI');
  assert.ok(run().gaps.some(x=>x.includes('UI设计前置门禁')&&x.includes(file)));
});

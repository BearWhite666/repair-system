import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { deflateSync } from 'node:zlib';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { checkUi, hash, RUBRIC } from './ui-check.mjs';

// Synthetic valid PNGs are fixture data, never visual-review evidence.
function png(width) {
  const crc = data => { let c = 0xffffffff; for (const b of data) { c ^= b; for (let i=0;i<8;i++) c=(c>>>1)^((c&1)?0xedb88320:0); } return (c^0xffffffff)>>>0; };
  const chunk = (name,data) => { const type=Buffer.from(name); const b=Buffer.alloc(data.length+12); b.writeUInt32BE(data.length); type.copy(b,4); data.copy(b,8); b.writeUInt32BE(crc(Buffer.concat([type,data])),data.length+8); return b; };
  const head=Buffer.alloc(13); head.writeUInt32BE(width); head.writeUInt32BE(1,4); head[8]=8; head[9]=2;
  return Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),chunk('IHDR',head),chunk('IDAT',deflateSync(Buffer.alloc(width*3+1))),chunk('IEND',Buffer.alloc(0))]);
}

function fixture(t) {
  const root=fs.mkdtempSync(path.join(os.tmpdir(),'sdlc-ui-test-'));
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}));
  const base='.BearWhite/sdlc-workflow/build/demo/';
  const put=(p,data)=>{const target=path.join(root,p);fs.mkdirSync(path.dirname(target),{recursive:true});fs.writeFileSync(target,data);return target;};
  const design=base+'功能设计.md';
  put(design,'### 3.1 前端 UI 增量\n组件复用表 参考页面\n| 页面 | `/demo` |\n页面 src/Page.vue\n### 3.2 文件增量');
  put(base+'证据/视觉审查.md','独立审查证据'); put('evidence.txt','源码核对与交互证据');
  put('src/Page.vue','<Shell />');put('src/Shell.vue','<slot />');
  put('docs/ui-assets.md','| 名称 | 路径 | 复用场景 | 状态 |\n|---|---|---|---|\n| Shell | `src/Shell.vue` | 页面外壳 | 已抽离 |');
  const evidence=['evidence.txt'];
  const r={version:1,feature:'demo',status:'PASS',round:1,reviewer:'isolated-review',sources:[design,'src/Page.vue','src/Shell.vue'].map(p=>({path:p,sha256:hash(path.join(root,p))})),reuse:{passed:true,evidence,components:[{name:'Shell',path:'src/Shell.vue',action:'直接复用',reason:'共享外壳',evidence}]},pages:[{route:'/demo',source:'src/Page.vue',reference:{reason:'首次类型，按设计规范',evidence},consistency:{passed:true,evidence},slop:[0,0,0,0,0,0],rubric:RUBRIC.map(name=>({name,passed:true,evidence})),states:['default'],shots:[1440,768,390].map(width=>{const p=base+`证据/视觉截图/page-${width}.png`;return {state:'default',width,path:p,sha256:hash(put(p,png(width)))};})}],issues:[]};
  const save=()=>put(base+'证据/视觉审查.json',JSON.stringify(r));save();
  return {root,base,r,save,put,gaps:()=>checkUi(root,{strict:true}).filter(x=>x.level==='GAP')};
}

test('complete evidence passes and strict UI CLI exits successfully',t=>{const f=fixture(t);assert.deepEqual(f.gaps(),[]);const result=spawnSync(process.execPath,[fileURLToPath(new URL('./sdlc-check.mjs',import.meta.url)),'--root',f.root,'--ui-only','--json'],{encoding:'utf8'});assert.equal(result.status,0,result.stderr);assert.equal(JSON.parse(result.stdout).ok,true);});
for(const [name,mutate,expected] of [
  ['failed review',f=>{f.r.status='FAIL';},/FAIL/],
  ['missing viewport',f=>{f.r.pages[0].shots.pop();},/截图缺失/],
  ['missing state shots',f=>{f.r.pages[0].states.push('loading');},/截图缺失/],
  ['high slop',f=>{f.r.pages[0].slop=[2,2,0,0,0,0];},/Slop/],
  ['low rubric',f=>{f.r.pages[0].rubric[0].passed=false;f.r.pages[0].rubric[1].passed=false;},/Rubric/],
  ['P0',f=>{f.r.issues=[{id:'i1',level:'P0',status:'open',evidence:['evidence.txt']}];},/P0/],
  ['unaccepted P1',f=>{f.r.issues=[{id:'i1',level:'P1',status:'open',evidence:['evidence.txt']}];},/P1/],
  ['acceptance without user evidence',f=>{f.r.status='ACCEPTED';},/证据路径/],
  ['changed source',f=>f.put('src/Shell.vue','changed'),/源文件已变更/],
  ['changed screenshot',f=>f.put(f.r.pages[0].shots[0].path,png(390)),/PNG/],
  ['missing asset',f=>f.put('docs/ui-assets.md',''),/登记不一致/],
  ['missing comparison',f=>{f.r.pages[0].consistency.passed=false;},/一致性/],
  ['third review',f=>{f.r.round=3;},/轮次/],
  ['unreviewed route',f=>{const p=f.base+'功能设计.md';f.put(p,'### 3.1 前端 UI 增量\n组件复用表 参考页面\n| 页面 | `/other` |\nPage.vue');f.r.sources[0].sha256=hash(path.join(f.root,p));},/路由未审查/],
  ['path outside project',f=>{f.r.reuse.evidence=['../outside.txt'];},/ENOENT|项目内/],
]) test(name,t=>{const f=fixture(t);mutate(f);f.save();assert.match(f.gaps().map(x=>x.msg).join('\n'),expected);});
test('accepted P1 with explicit user evidence remains distinct from PASS',t=>{const f=fixture(t);f.r.status='ACCEPTED';f.r.acceptance=['evidence.txt'];f.r.issues=[{id:'i1',level:'P1',status:'accepted',evidence:['evidence.txt'],acceptance:['evidence.txt']}];f.save();assert.deepEqual(f.gaps(),[]);});
test('all archives block when evidence is missing',t=>{const f=fixture(t);fs.rmSync(path.join(f.root,f.base+'证据/视觉审查.json'));const build=path.join(f.root,'.BearWhite/sdlc-workflow/build');fs.mkdirSync(path.join(build,'archive'));fs.renameSync(path.join(build,'demo'),path.join(build,'archive/demo'));assert(checkUi(f.root).some(x=>x.level==='GAP'));assert(checkUi(f.root,{strict:true}).some(x=>x.level==='GAP'));});
test('malformed JSON is a gap',t=>{const f=fixture(t);f.put(f.base+'证据/视觉审查.json','{');assert(f.gaps().length);});
test('new component registration remains valid at archive time',t=>{const f=fixture(t);f.r.reuse.components[0].action='新增组件';f.save();assert.deepEqual(f.gaps(),[]);});
test('a failed rubric dimension needs a linked acceptance',t=>{const f=fixture(t);f.r.pages[0].rubric[0].passed=false;f.save();assert.match(f.gaps()[0].msg,/接受记录/);});
test('contract states cannot be omitted from declared matrix',t=>{const f=fixture(t);const p=f.base+'功能设计.md';f.put(p,'### 3.1 前端 UI 增量\n组件复用表 参考页面\n| 页面 | `/demo` | Loading |\nPage.vue');f.r.sources[0].sha256=hash(path.join(f.root,p));f.save();assert.match(f.gaps()[0].msg,/状态未审查/);});
test('failed UI CLI returns a nonzero exit code',t=>{const f=fixture(t);f.r.status='FAIL';f.save();const result=spawnSync(process.execPath,[fileURLToPath(new URL('./sdlc-check.mjs',import.meta.url)),'--root',f.root,'--ui-only','--json'],{encoding:'utf8'});assert.equal(result.status,1);assert.equal(JSON.parse(result.stdout).ok,false);});
test('archive relocation passes after evidence paths are updated',t=>{const f=fixture(t);const next='.BearWhite/sdlc-workflow/build/archive/demo/';fs.mkdirSync(path.join(f.root,'.BearWhite/sdlc-workflow/build/archive'));fs.renameSync(path.join(f.root,f.base),path.join(f.root,next));for(const s of f.r.sources)s.path=s.path.replace(f.base,next);for(const s of f.r.pages[0].shots)s.path=s.path.replace(f.base,next);f.put(next+'证据/视觉审查.json',JSON.stringify(f.r));assert.deepEqual(f.gaps(),[]);});
test('invalid asset status blocks evidence',t=>{const f=fixture(t);f.put('docs/ui-assets.md','| Shell | src/Shell.vue | 页面外壳 | 状态未知 |');assert(f.gaps().some(g=>g.msg.includes('状态无效')));});

test('explicit Empty N/A does not require an empty state, but never waives Loading', t => {
  const f = fixture(t);
  const p = f.base + '功能设计.md';
  const contract = "### 3.1 前端 UI 增量\n组件复用表 参考页面\n| 页面 | `/demo` | ";
  f.put(p, contract + '表单无 Empty 态（N/A） |\nPage.vue');
  f.r.sources[0].sha256 = hash(path.join(f.root,p));
  f.save();
  assert.deepEqual(f.gaps(), []);
  f.put(p, contract + 'Loading；Empty 态（N/A） |\nPage.vue');
  f.r.sources[0].sha256 = hash(path.join(f.root,p));
  f.save();
  assert.match(f.gaps()[0].msg, /状态未审查.*loading/);
});
test('awaiting acceptance still validates the full evidence and blocks the gate', t => {
  const f = fixture(t);
  f.r.status = 'FAIL';
  f.r.pendingAcceptance = { technicalReady: true };
  f.save();
  assert.match(f.gaps()[0].msg, /等待用户明确接受.*FAIL/);
  const removed = f.r.pages[0].shots.pop();
  f.save();
  assert.match(f.gaps()[0].msg, /截图缺失/);
  f.r.pages[0].shots.push(removed);
  f.r.status = 'ACCEPTED';
  f.save();
  assert.match(f.gaps()[0].msg, /证据路径/);
});

function modern(f, mode = 'baseline') {
  f.r.version = 2;
  delete f.r.round;
  delete f.r.reviewer;
  for (const page of f.r.pages) {
    delete page.slop;
    delete page.rubric;
    page.viewports = [1440, 768, 390];
    page.stateEvidence = {};
  }
  f.r.design = { mode, baseline: ['evidence.txt'], evidence: ['evidence.txt'] };
  f.r.automation = ['style', 'unit', 'browser'].map(kind => ({ kind, command: 'synthetic fixture command', passed: true, evidence: ['evidence.txt'] }));
  f.save();
}

test('v2 baseline evidence passes without scores, reviewer or round', t => {
  const f = fixture(t);
  modern(f);
  f.r.pages[0].states.push('loading');
  f.r.pages[0].stateEvidence.loading = ['evidence.txt'];
  f.save();
  assert.deepEqual(f.gaps(), []);
  delete f.r.pages[0].stateEvidence.loading;
  f.save();
  assert.match(f.gaps()[0].msg, /证据路径/);
});

test('v2 requires user approval for a design change and all three viewports', t => {
  const f = fixture(t);
  modern(f, 'design-change');
  assert.match(f.gaps()[0].msg, /证据路径/);
  f.r.design.approval = ['evidence.txt'];
  f.r.pages[0].viewports = [390];
  f.save();
  assert.match(f.gaps()[0].msg, /关键设计需要三档/);
  f.r.pages[0].viewports = [1440, 768, 390];
  f.save();
  assert.deepEqual(f.gaps(), []);
});

test('v2 blocks failed browser automation', t => {
  const f = fixture(t);
  modern(f);
  f.r.automation.find(x => x.kind === 'browser').passed = false;
  f.save();
  assert.match(f.gaps()[0].msg, /browser/);
});

test('v2 project policy rejects unpinned old evidence but leaves exact historical records untouched', t => {
  const f = fixture(t);
  const state = '.BearWhite/sdlc-workflow/state.md';
  const report = path.join(f.root, f.base + '证据/视觉审查.json');
  f.put(state, '- UI 证据协议: 2\n');
  assert.match(f.gaps()[0].msg, /v2/);
  f.put(state, '- UI 证据协议: 2\n- UI v1 历史快照: demo:' + hash(report) + '\n');
  assert.deepEqual(f.gaps(), []);
  f.r.reviewer = 'changed';
  f.save();
  assert.match(f.gaps()[0].msg, /v2/);
});

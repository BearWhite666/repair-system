import test from 'node:test'
import assert from 'node:assert/strict'
import { affected, selectUi, changes } from './resolve-ui-impact.mjs'
const root=process.cwd()
test('工程改动不重新拍摄页面',()=>assert.deepEqual(affected(root,['.github/workflows/ci.yml','repair-web/src/a.test.ts','repair-web/playwright.config.ts']).names,[]))
test('共享视图复验全部已登记消费方',()=>{
  const owners=affected(root,['repair-web/src/views/worker/WorkerTasksView.vue'])
  assert.ok(owners.all || ['task','notification','dispatch'].every(f=>owners.names.includes(f)))
})
test('未知或全局影响扩大复验',()=>{
  for(const f of ['repair-web/src/missing.vue','repair-web/src/styles/tokens.css','repair-web/package.json'])
    assert.equal(affected(root,[f]).all,true)
})
test('手动全量保留全部实例，定向压缩同角色同视口主题组合',()=>{
  const {cases}=JSON.parse(fs.readFileSync(path.join(root,".BearWhite/sdlc-workflow/tests/测试迁移矩阵.json"),'utf8'))
  assert.equal(selectUi(root,['--all']).count,cases.length)
  const selected=selectUi(root,['--feature','notification'])
  const notificationCount=cases.filter(c=>c.origin==='incremental'?c.feature==='notification':['notification.spec.ts','profile-orders.spec.ts'].includes(path.basename(c.file))).length
  assert.ok(selected.count>0 && selected.count<notificationCount)
  assert.throws(()=>selectUi(root,['--feature','typo']))
})

import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { execFileSync } from 'node:child_process'
test('actual global startup side effects and route shells require every feature and theme',()=>{
  assert.deepEqual(affected(root,['repair-web/src/views/auth/LoginView.vue']).names,['auth'])
  for (const file of ['theme.ts','icons.ts','router/guard.ts','components/AdminHeader.vue','views/user/UserLayout.vue']) {
    assert.equal(affected(root,['repair-web/src/'+file]).all,true,file)
  }
})
test('clean committed feature uses the target merge-base; main and unknown baselines cannot no-op',()=>{
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'repair-ui-base-'))
  const git=(...args)=>execFileSync('git',args,{cwd:dir,encoding:'utf8',stdio:['ignore','pipe','pipe']}).trim()
  const write=(file,value)=>fs.writeFileSync(path.join(dir,file),value)
  try {
    git('init','-b','main'); git('config','user.email','test@example.invalid');git('config','user.name','Test')
    write('base.txt','baseline');git('add','.');git('commit','-m','baseline')
    const baseline=git('rev-parse','HEAD')
    assert.throws(()=>changes(dir,{}),/previous accepted/)
    git('switch','-c','feature')
    write('feature.txt','committed product change');git('add','.');git('commit','-m','feature')
    assert.equal(git('status','--porcelain'),'')
    assert.deepEqual(changes(dir,{}),['feature.txt'])
    assert.deepEqual(changes(dir,{UI_BASE_REF:baseline}),['feature.txt'])
    assert.throws(()=>changes(dir,{UI_BASE_REF:'missing-ref'}))
    git('switch','main')
    write('main.txt','new main change');git('add','.');git('commit','-m','main')
    assert.throws(()=>changes(dir,{}),/previous accepted/)
    assert.throws(()=>changes(dir,{UI_BASE_REF:'main'}),/equals HEAD/)
    assert.throws(()=>changes(dir,{UI_BASE_REF:'feature'}),/ancestor of HEAD/)
    assert.deepEqual(changes(dir,{UI_BASE_REF:baseline}),['main.txt'])
    git('switch','--detach','HEAD')
    assert.throws(()=>changes(dir,{}),/previous accepted/)
    assert.throws(()=>changes(dir,{GITHUB_REF:'refs/heads/main'}),/previous accepted/)
  } finally { fs.rmSync(dir,{recursive:true,force:true}) }
})

test('computed startup import and unresolved local dependency conservatively widen every product change',()=>{
  const dir=fs.mkdtempSync(path.join(os.tmpdir(),'repair-ui-graph-'))
  try {
    fs.mkdirSync(path.join(dir,'repair-web/src'),{recursive:true})
    fs.mkdirSync(path.join(dir,'.BearWhite/sdlc-workflow/build/archive'),{recursive:true})
    const main=path.join(dir,'repair-web/src/main.ts')
    fs.writeFileSync(path.join(dir,'repair-web/src/theme.ts'),'export const theme=1')
    for (const source of ["import('./missing')","const id='./theme'; import(id)"]) {
      fs.writeFileSync(main,source)
      assert.equal(affected(dir,['repair-web/src/theme.ts']).all,true)
      assert.match(affected(dir,['repair-web/src/theme.ts']).reason,/main\.ts/)
    }
  } finally {fs.rmSync(dir,{recursive:true,force:true})}
})

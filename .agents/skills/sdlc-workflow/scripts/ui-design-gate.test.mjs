import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { designGate, designGateIssues } from './ui-design-gate.mjs'
const base='.BearWhite/sdlc-workflow/design/kb'
function fixture(t){
  const root=fs.mkdtempSync(path.join(os.tmpdir(),'ui-gate-'))
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}))
  const write=(p,s)=>{fs.mkdirSync(path.dirname(path.join(root,p)),{recursive:true});fs.writeFileSync(path.join(root,p),s)}
  const call=(phase,args={})=>designGate(root,phase,{feature:'kb',task:'index-dialog',...args})
  write('frontend/src/Knowledge.vue','old')
  write(base+'/mockups/old.svg','<svg xmlns="http://www.w3.org/2000/svg"><text>old</text></svg>')
  write(base+'/UI设计.md','![旧图](mockups/old.svg)')
  const start=()=>call('begin',{scope:'索引同步弹窗整体重构',sources:['frontend/src/Knowledge.vue','frontend/src/New.vue']})
  const propose=()=>call('propose',{images:['mockups/new.svg']})
  const newArt=()=>{write(base+'/mockups/new.svg','<svg xmlns="http://www.w3.org/2000/svg"><text>new</text></svg>');write(base+'/UI设计.md','![新图](mockups/new.svg)')}
  const approval=()=>({at:new Date().toISOString(),reference:'codex://threads/12345678-1234-1234-1234-123456789abc#message-abcdef12',quote:'确认方案，开始开发'})
  return {root,write,call,start,propose,newArt,approval}
}
test('必须先生成本轮新图并展示确认，旧图/改名旧图不能复用',t=>{
  const f=fixture(t);f.start()
  assert.throws(()=>f.call('check'),/尚未确认/)
  assert.throws(()=>f.call('propose',{images:['mockups/old.svg']}),/未生成本轮新效果图/)
  f.write(base+'/mockups/new.svg',fs.readFileSync(path.join(f.root,base+'/mockups/old.svg')))
  f.write(base+'/UI设计.md','![旧图改名](mockups/new.svg)')
  assert.throws(f.propose,/未生成本轮新效果图/)
  f.newArt();assert.equal(f.propose().status,'proposed')
  assert.throws(()=>f.call('check'),/尚未确认/)
  assert.throws(()=>f.call('approve',{...f.approval(),quote:'先看参考图'}),/明确设计确认/)
  assert.equal(f.call('approve',f.approval()).status,'approved')
  assert.equal(f.call('check').status,'ready')
  f.write('frontend/src/Knowledge.vue','new')
  assert.deepEqual(designGateIssues(f.root),[])
  assert.equal(f.call('finish').status,'implemented')
})
test('确认前改实现文件、添加新文件都被门禁和集成检查拦截',t=>{
  const f=fixture(t);f.start();f.newArt();f.propose()
  f.write('frontend/src/New.vue','unapproved')
  assert.throws(()=>f.call('approve',f.approval()),/修改实现文件/)
  assert.match(designGateIssues(f.root)[0],/frontend\/src\/New.vue/)
  assert.throws(()=>f.call('finish'),/未经确认/)
})
test('确认后变更目标图或方案，开发前必须重新确认',t=>{
  const f=fixture(t);f.start();f.newArt();f.propose();f.call('approve',f.approval())
  f.write(base+'/UI设计.md','![不同方案](mockups/new.svg)')
  assert.throws(()=>f.call('check'),/UI设计已变更/)
  f.write(base+'/mockups/new.svg','<svg>revised</svg>')
  assert.match(designGateIssues(f.root)[0],/效果图已变更/)
  f.propose();assert.throws(()=>f.call('check'),/尚未确认/)
})
test('旧项目、小修无需补历史确认；相对路径不能越过项目',t=>{
  const f=fixture(t)
  assert.deepEqual(designGateIssues(f.root),[])
  assert.throws(()=>f.call('begin',{scope:'测试',sources:['../outside.vue']}),/实现文件/)
})

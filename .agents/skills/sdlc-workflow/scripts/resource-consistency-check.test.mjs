import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import {checkResourceConsistency} from './resource-consistency-check.mjs'
import {pageSourceConflict} from './ui-resource-data.mjs'

const home='.BearWhite/sdlc-workflow/'
const doc=home+'design/orders/UI设计.md'
function fixture(t) {
  const root=fs.mkdtempSync(path.join(os.tmpdir(),'sdlc-resource-consistency-'))
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}))
  const write=(ref,text)=>{
    const file=path.join(root,ref)
    fs.mkdirSync(path.dirname(file),{recursive:true})
    fs.writeFileSync(file,text)
  }
  write(home+'design/orders/详细设计.md','# Orders')
  write(doc,'# Orders UI\n## List\n<!-- ui-page: {"id":"orders","title":"Orders","summary":"List orders"} -->\n')
  const feature={id:'orders',title:'Orders',status:'design',path:home+'design/orders/详细设计.md',uiDesignPath:doc,history:[],dependsOn:[]}
  const index={schemaVersion:2,businessResources:{},ui:null,features:[feature]}
  const save=()=>write(home+'feature-index.json',JSON.stringify(index))
  return {root,index,feature,save}
}

test('registered UI design passes; missing registration fails without altering files',t=>{
  const f=fixture(t)
  f.save()
  const before=fs.readFileSync(path.join(f.root,doc))
  assert.equal(checkResourceConsistency(f.root).status,'ok')
  delete f.feature.uiDesignPath
  f.save()
  const result=checkResourceConsistency(f.root)
  assert.equal(result.status,'gap')
  assert.deepEqual(result.issues.map(i=>[i.code,i.path]),[['unregistered-ui-design',doc]])
  assert.deepEqual(fs.readFileSync(path.join(f.root,doc)),before)
})

test('no-UI projects must not register UI designs',t=>{
  const f=fixture(t)
  f.index.ui={mode:'none',reason:'Command line application'}
  f.save()
  assert.deepEqual(checkResourceConsistency(f.root).issues.map(i=>i.code),['ui-mode-conflict'])
  delete f.feature.uiDesignPath
  fs.unlinkSync(path.join(f.root,doc))
  f.save()
  assert.equal(checkResourceConsistency(f.root).status,'ok')
})

test('only a demonstrable path conflict produces source evidence',()=>{
  const fact={path:'web/Wrong.vue',source:{path:doc,line:3}}
  const route={id:'orders',path:'web/Orders.vue',evidence:{path:'web/router.ts',line:8}}
  assert.deepEqual(pageSourceConflict(fact,route),{
    code:'page-metadata-conflict',page:'orders',path:doc,line:3,
    declaredPath:'web/Wrong.vue',actualPath:'web/Orders.vue',routeSource:route.evidence,
  })
  assert.equal(pageSourceConflict({...fact,path:route.path},route),null)
  assert.equal(pageSourceConflict(fact,{...route,path:null}),null)
})

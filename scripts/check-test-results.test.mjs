import assert from 'node:assert/strict'
import test from 'node:test'
import { verifyJava, verifySystem } from './check-test-results.mjs'

import fs from 'node:fs'
const contract=JSON.parse(fs.readFileSync(new URL('./java-test-contract.json',import.meta.url),'utf8'))
const xmlSuite=(name, methods)=>'<?xml version="1.0" encoding="UTF-8"?>'+
  '<testsuite xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" name="'+name+'" tests="'+methods.length+'" errors="0" failures="0" skipped="0">'+
  '<properties><property name="jdk" value="17 &amp; 21"/></properties>'+
  methods.map(method=>'<testcase name="'+method+'" classname="'+(name.endsWith('.ArchitectureTest')?'ArchitectureTest':name)+'" time="0.001"><system-out><![CDATA[log <testcase name="fake"/>]]></system-out></testcase>').join('')+
  '</testsuite>'
const xmlGroup=group=>Object.entries(contract[group]).map(([name,methods])=>xmlSuite(name,methods))
test('Surefire architecture names must be the actual eight methods, not eight duplicate demos',()=>{
  const [ok]=xmlGroup('architecture')
  assert.deepEqual(verifyJava('architecture',[ok]),{ArchitectureTest:8})
  const name=Object.keys(contract.architecture)[0]
  const methods=contract.architecture[name]
  for(const bad of [
    xmlSuite(name,Array(8).fill('demo')),
    xmlSuite(name,[...methods.slice(1),'renamed']),
    ok.replace('classname="ArchitectureTest"','classname="OtherTest"'),
    ok.replace('skipped="0"','skipped="1"'),
    ok.replace('tests="8"','tests="9"'),
    ok.replace('<testcase ','<!-- <testcase ').replace('</testcase>','</testcase> -->'),
    ok.replace('<testcase ','<properties><testcase ').replace('</testcase>','</testcase></properties>'),
    ok.replace('<system-out>','<failure/><system-out>'),
    ok.replace('<properties>','<properties><!DOCTYPE x>'),
  ]) assert.throws(()=>verifyJava('architecture',[bad]))
  assert.throws(()=>verifyJava('architecture',[]))
  assert.throws(()=>verifyJava('architecture',[ok,ok]))
  assert.throws(()=>verifyJava('backend',[ok]))
})
test('all integration risk identities and parameterized indexes are required, log/comment tags never count',()=>{
  const reports=xmlGroup('integration')
  assert.equal(Object.values(verifyJava('integration',reports)).reduce((s,n)=>s+n,0),78)
  const category=reports.findIndex(x=>x.includes('.CategoryMySqlIntegrationTest'))
  const report=reports[category]
  for(const replacement of [
    report.replace('deleteReferences(int)[4]','deleteReferences(int)[5]'),
    report.replace('deleteReferences(int)[4]','deleteReferences(int)[3]'),
    report.replace('rolesCannotManage(String)[2]','rolesCannotManage(String)[1]'),
    report.replace('<testcase ','<!-- <testcase ').replace('</testcase>','</testcase> -->'),
    report.replace('name="CategoryMySqlIntegrationTest"','name="Wrong"').replace('classname="edu.campus.repair.controller.CategoryMySqlIntegrationTest"','classname="wrong.CategoryMySqlIntegrationTest"'),
  ]){
    const bad=reports.slice();bad[category]=replacement
    assert.throws(()=>verifyJava('integration',bad))
  }
  assert.throws(()=>verifyJava('integration',reports.slice(1)))
})
test('V21 hazard state machine successor methods cannot be replaced by obsolete identities',()=>{
  const name='edu.campus.repair.controller.ProductionEmergencyControllerTest'
  const replacements={
    confirmedHazardClosesWithRepairAndRetainsVerificationHistory:'confirmedHazardClosesOnlyForActualAssigneeAndCurrentVersion',
    routingAndReviewCloseWithRepairAndLateCallbacksDoNotReviveThem:'routingReviewAndLegacyOptionsNeverCloseIncidents',
    unverifiedAlertClosesRegardlessOfLegacyFlagAndAutomaticAcceptanceStillWorks:'unclearedHazardRemainsLinkedAfterRepair',
    reworkAllowsNewIncidentWithoutReopeningHistory:'unrelatedMethod',
  }
  const reports=xmlGroup('backend')
  const idx=reports.findIndex(report=>report.includes('name="'+name+'"'))
  assert.ok(idx>=0)
  for(const [current,obsolete] of Object.entries(replacements)){
    const bad=reports.slice()
    bad[idx]=xmlSuite(name,contract.backend[name].map(method=>method===current?obsolete:method))
    assert.throws(()=>verifyJava('backend',bad),new RegExp('Missing required method .*#'+current))
  }
})
test('all baseline backend method names pass in the real Surefire structure',()=>{
  const reports=xmlGroup('backend')
  // 233 旧必需实例；Agent 风险回归及两项人工派单容量/资格契约登记后为 256。
  assert.equal(Object.values(verifyJava('backend',reports)).reduce((s,n)=>s+n,0),256)
})
test('Agent 职责更新后的真实风险契约不能用废弃名称冒充', () => {
  const name='edu.campus.repair.service.AssistantServiceTest'
  const reports=xmlGroup('backend')
  const idx=reports.findIndex(report=>report.includes('name="'+name+'"'))
  for (const [current,obsolete] of Object.entries({identityRedactionRetainsReportLocation:'identityAndLocationRedaction',
    independentRiskIsOwnedByAgent:'independentRiskShortCircuit',
    modelRiskDoesNotAutomaticallyRaisePriority:'modelRiskSuppressesStepsWithoutAutomaticHighPriority',
    dynamicSearchAndCurrentFaqVerification:'publishedActionsAndCategoryAreRechecked'})) {
    const bad=reports.slice()
    bad[idx]=xmlSuite(name,contract.backend[name].map(method=>method===current?obsolete:method))
    assert.throws(()=>verifyJava('backend',bad),new RegExp('Missing required method .*#'+current))
  }
})
test('系统旅程必须逐条执行一次且真实通过', () => {
  const specs = Array.from({length:17},(_,i)=>({file:'system/a.spec.ts',title:'SYS-'+String(i+1).padStart(2,'0')+' 旅程',
    tests:[{expectedStatus:'passed',status:'expected',results:[{status:'passed'}]}]}))
  const r={specs,stats:{expected:17}}
  assert.equal(verifySystem(r).length,17)
  assert.throws(()=>verifySystem({...r,specs:specs.slice(1)}))
  specs[0].tests[0].results.push({status:'passed'})
  assert.throws(()=>verifySystem(r))
})

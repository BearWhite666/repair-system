from pathlib import Path
from datetime import datetime,timezone
import json,hashlib,struct,copy
root=Path(r'C:\Development\Projects\repair-system'); archive=root/'.BearWhite/sdlc-workflow/build/archive'; out=Path(__file__).resolve().parent
modules=['auth','category','users','progress','report','dispatch']
def rel(p):return p.relative_to(root).as_posix()
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def load(p):return json.loads(p.read_text(encoding='utf8'))
def save(p,v):p.write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n',encoding='utf8',newline='\n')
def width(p):
 x=p.read_bytes();assert x[:8]==b'\x89PNG\r\n\x1a\n';return struct.unpack('>I',x[16:20])[0]
status=load(out/'execution-summary.json');expected={'view-mark-custom':26,'old-dispatch':7,'old-report-progress':11,'old-users':4,'old-emergency':1};assert set(status)==set(expected) and status['view-mark-custom']['exitCode']==1 and all(v.get('exitCode')==0 for k,v in status.items() if k!='view-mark-custom'),status
old_custom=load(out/'view-mark-compat.json');rerun=load(out/'rerun/view-mark-compat.json');assert len(old_custom['results'])==26 and sum(x['passed'] for x in old_custom['results'])==24 and len(rerun['results'])==2 and all(x['passed'] and x['readHits']==1 and x['marked'] for x in rerun['results'])
failed=[(x['route'],x['mode']) for x in old_custom['results'] if not x['passed']]; assert set(failed)=={('/admin/dispatch','new-success'),('/admin/categories','new-success')}
assert {(x['route'],x['mode']) for x in rerun['results']}==set(failed)
merged=[x for x in old_custom['results'] if x['passed']]+rerun['results'];assert len(merged)==26 and all(x['passed'] for x in merged)
v11={'results':merged}
for a in old_custom['results']+rerun['results']:
 for x in a['captures']:
  p=root/x['path'];assert sha(p)==x['sha256'] and width(p)==a['width'],x
for job,c in expected.items():
 if job=='view-mark-custom':continue
 st=load(out/(job+'.json'))['stats'];assert st['expected']==c and st['unexpected']==st['skipped']==st['flaky']==0,(job,st)
before=load(out/'source-before.json');after=load(out/'source-after.json');doc_drift={x for x in set(before)|set(after) if before.get(x)!=after.get(x)};allowed_docs={'docs/pending-specs/NoticeList.md','docs/pending-specs/NotificationCenter.md'};assert doc_drift<=allowed_docs,doc_drift;assert all(before.get(x)==h for x,h in after.items() if x not in doc_drift),'runtime source changed during regression';assert all(sha(root/x)==h for x,h in after.items()),'source after evidence changed'
allowed={'repair-web/src/api/notification.ts','repair-web/src/api/dispatch.ts','repair-web/src/stores/notifications.ts','repair-web/src/components/NoticeList.vue','repair-web/src/components/NotificationCenter.vue','repair-web/src/views/user/UserOrdersView.vue','repair-web/src/views/worker/WorkerTasksView.vue','repair-web/src/views/admin/AdminDispatchView.vue','repair-web/src/views/ProductionEmergencyView.vue',*allowed_docs}
common=[rel(out/'view-mark-compat.json'),rel(out/'view-mark-compat-initial.mjs'),rel(out/'view-mark-compat.mjs'),rel(out/'rerun/view-mark-compat.json'),rel(out/'execution-summary.json'),rel(out/'source-before.json'),rel(out/'source-after.json'),rel(out/'ui-reuse-evidence.json')]
case_evidence={'auth':[],'category':['old-dispatch'],'users':['old-users'],'progress':['old-report-progress'],'report':['old-report-progress'],'dispatch':['old-dispatch','old-emergency','old-report-progress']}
route_groups={'auth':set(),'category':{'/admin/categories','/worker/tasks','/user/report'},'users':{'/admin/users','/admin/users/import'},'progress':{'/user/orders','/user/home'},'report':{'/user/report','/user/home','/user/messages','/user/orders'},'dispatch':{'/admin/dispatch','/worker/tasks','/user/orders','/admin/emergencies','/duty/emergencies','/user/report'}}
reportlog={}
for m in modules:
 d=archive/m/'证据'; base=d/'UI验收.json'; md=d/'UI验收.md'; original=load(base); r=copy.deepcopy(original)
 prev=d/'P1-V12查看标读前-UI验收.json'; prev_md=d/'P1-V12查看标读前-UI验收.md'; assert not prev.exists() and not prev_md.exists()
 changes=[]
 for s in r['sources']:
  latest=after[s['path']]
  if s['sha256']!=latest:
   assert s['path'] in allowed,(m,s['path']);changes.append({'path':s['path'],'before':s['sha256'],'after':latest});s['sha256']=latest
 if not changes:
  assert m=='auth'
  for pg in r['pages']:
   for shot in pg['shots']:
    a=root/shot['path'];assert sha(a)==shot['sha256'] and width(a)==shot['width']
  reportlog[m]={'changedSources':0,'standard':sum(len(x['shots']) for x in r['pages']),'extra320':0,'refreshed':0,'retained':sum(len(x['shots']) for x in r['pages']),'reason':'Auth runtime and evidence source fingerprint identical; no source hash refresh or new user acceptance'};continue
 bypath={}; preserved=0; updated=0; standard=0; extra=0
 for pg in r['pages']:
  for key in ('shots','responsiveExtra'):
   for shot in pg.get(key,[]):
    old=root/shot['path'];assert sha(old)==shot['sha256'] and width(old)==shot['width'],(m,shot)
    if key=='shots':standard+=1
    else:extra+=1
    replacement=None; route=pg['route'];state=shot['state']; w=shot['width']
    # Exact original historical test/fixture repeated for visual states containing the shared notification modal.
    if route=='/admin/dispatch' and state in {'notifications','notifications-read'}:replacement=out/'notice'/f"notice-{'open' if state=='notifications' else 'read'}-{w}.png"
    elif route=='/worker/tasks' and state=='notices':replacement=out/'dispatch'/f'worker-notices-{w}.png'
    elif route=='/user/home' and state=='legacy-notification-entry':replacement=out/'report'/f'messages-{w}.png'
    if replacement:
     assert replacement.is_file() and width(replacement)==w,(m,shot,replacement)
     old_path=shot['path'];shot['path']=rel(replacement);shot['sha256']=sha(replacement);bypath[old_path]=shot['path'];updated+=1
    else:preserved+=1
  if route_groups[m]:
   path0=pg['route'].replace('/:id?',''); targeted=any(x['route']==path0 for x in v11['results']) or (m=='report' and pg['route']=='/user/home')
   if targeted:
    for state,refs in pg['stateEvidence'].items():
     pg['stateEvidence'][state]=[bypath.get(x,x) for x in refs]
     if state in {'notifications','notifications-read','notices','legacy-notification-entry'} and rel(out/'view-mark-compat.json') not in refs:pg['stateEvidence'][state].append(rel(out/'view-mark-compat.json'))
 rec={'feature':m,'status':'PASS','recordedAt':datetime.now(timezone.utc).isoformat(),'scope':'V12 view-read correction: success only when new capability and precise target authorized; V11/V12-old and V10 remain manual; synthetic browser tests only, not deployment/new user acceptance','oldTechnicalSnapshot':rel(prev),'oldTechnicalSnapshotSha256':sha(base),'oldTechnicalMarkdown':rel(prev_md),'oldTechnicalMarkdownSha256':sha(md),'changedSources':changes,'allCurrentSourceFingerprintsMatch':True,'reuseAstEvidence':rel(out/'ui-reuse-evidence.json'),'runtimeSourceStableDuringExecution':True,'documentationFinalizedDuringExecution':sorted(doc_drift),'standardScreens':standard,'extra320Screens':extra,'replacedVisibleModalScreens':updated,'preservedScreens':preserved,'oldAndNewPngActualWidthAndShaChecked':True,'retainedBoundary':'V12 new readGenerationEnabled true only after authorized exact target fetch; V11/old V12/V10 manual fallback. User current behavior supersedes prior no-auto-read only for supported success. Unaffected historical states retained because shared visual markup/layout unchanged, direct target and closed states rechecked. Original user acceptance preserved.','browserEvidence':common+[rel(out/(x+'.json')) for x in case_evidence[m]],'viewTargetCases':[{'route':x['route'],'width':x['width'],'pass':x['passed'],'mode':x['mode'],'captures':x['captures']} for x in v11['results'] if x['route'] in route_groups[m]],'newUserAcceptance':False}
 rp=d/'P1-V12查看标读历史复验.json'; assert not rp.exists()
 # Preserve exact original snapshots; atomic preparation, then replace current reports.
 prev.write_bytes(base.read_bytes());prev_md.write_bytes(md.read_bytes())
 assert sha(prev)==rec['oldTechnicalSnapshotSha256'] and sha(prev_md)==rec['oldTechnicalMarkdownSha256']
 for auto in r['automation']:
  if auto['kind']=='browser':auto['evidence']+=[x for x in rec['browserEvidence']+[rel(rp)] if x not in auto['evidence']]
 r['reuse']['evidence'] += [rel(rp),rel(out/'ui-reuse-evidence.json')];r['p1V12ViewReadHistoricalRegression']={'record':rel(rp),'previousSnapshot':rel(prev),'previousSnapshotSha256':sha(prev),'newUserAcceptance':False,'retestScope':'新能力授权详情成功才标读；旧V11/V12与V10保留手动；用户最新语义仅替代当时对应交互。新增主证据见notification报告','status':'PASS'}
 assert r['acceptance']==original['acceptance'] and r.get('historicalAcceptance')==original.get('historicalAcceptance') and r['issues']==original['issues']
 save(rp,rec);save(base,r)
 md.write_text(md.read_text(encoding='utf8')+'\n\n## P1 V12 查看成功后标读微增量：历史页面兼容复验\n\n旧版技术验收原文件已逐字保留为 [查看标读前JSON](P1-V12查看标读前-UI验收.json) 与 [原文](P1-V12查看标读前-UI验收.md)。现行技术 PASS 覆盖隔离新能力精确授权查看后标读、失败不标，V11/旧V12及V10无能力手动兼容与原模态和历史回归。原查看不标读是历史语义，不再用于判定新能力。受影响视觉状态同夹具重拍，其余经源边界与实测验证复用原图，原用户确认不扩大、不代签。详见 [完整影响和复验核对](P1-V12查看标读历史复验.json)。\n',encoding='utf8',newline='\n')
 reportlog[m]={'changedSources':len(changes),'standard':standard,'extra320':extra,'refreshed':updated,'retained':preserved,'rec':rel(rp)}
save(out/'historical-seal.json',{'results':reportlog,'viewCases':26,'initialPassed':24,'rerunPassed':2,'initialFixtureFailure':'Mobile admin target full-screen hides bell; actual read correct; rerun real return control and badge/reopen passed both','historicalTargetedBrowserCases':23,'allOldAndNewPngSHAAndWidthChecked':True,'runtimeSourceStableBeforeAfter':True,'documentationFinalizedDuringExecution':sorted(doc_drift),'currentSourcesMatch':True,'noNewUserAcceptance':True,'isolation':{'origin':'http://127.0.0.1:5202','proxy':'http://127.0.0.1:1','noRuntimeDBOr8080':True},'reviewedSamples':['rerun/screens/admin-dispatch-new-success-reopen.png','screens/user-orders-new-success-reopen.png','screens/duty-emergencies-new-success-reopen.png'],'browserEvidence':common})
print(json.dumps(reportlog,ensure_ascii=False,indent=2))

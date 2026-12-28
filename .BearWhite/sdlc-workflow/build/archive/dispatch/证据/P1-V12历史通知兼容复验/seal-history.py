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
status=load(out/'execution-summary.json');expected={'v11-custom':24,'old-dispatch':7,'old-report-progress':11,'old-users':4,'old-emergency':1,'auth-synthetic':1};assert set(status)==set(expected) and all(x.get('exitCode')==0 for x in status.values()),status
v11=load(out/'v11-compat.json');assert len(v11['results'])==24 and all(x['pass'] and x['auth'] for x in v11['results'])
for a in v11['results']:
 for x in a['captures']:
  p=root/x['path'];assert sha(p)==x['sha256'] and width(p)==a['width'],x
for job,c in expected.items():
 if job=='v11-custom':continue
 s=load(out/(job+'.json'))['stats'];assert s['expected']==c and s['unexpected']==s['skipped']==s['flaky']==0,(job,s)
before=load(out/'source-before.json'); after=load(out/'source-after.json'); doc_drift={x for x in set(before)|set(after) if before.get(x)!=after.get(x)};assert doc_drift=={'docs/pending-specs/NoticeList.md','docs/pending-specs/NotificationCenter.md'},doc_drift
assert all(before.get(x)==h for x,h in after.items() if x not in doc_drift),'runtime source changed during regression'
assert all(sha(root/x)==h for x,h in after.items()),'source after evidence changed'
# Exact inverse proves global icon-only change.
icons='repair-web/src/icons.ts'; previous=next(s['sha256'] for s in load(archive/'auth/证据/UI验收.json')['sources'] if s['path']==icons)
raw=(root/icons).read_bytes(); reverse=raw.replace(b"import trash from '@iconify-icons/ph/trash'\n",b'').replace(b'  trash,\n',b'');assert hashlib.sha256(reverse).hexdigest()==previous
# Six shared runtime files plus two intentionally finalized specification documents changed; no runtime drift during tests.
allowed={icons,'repair-web/src/components/NotificationCenter.vue','repair-web/src/components/NoticeList.vue','repair-web/src/api/notification.ts','repair-web/src/stores/notificationFeed.ts','repair-web/src/stores/notifications.ts',*doc_drift}
common=[rel(out/'v11-compat.json'),rel(out/'v11-compat.mjs'),rel(out/'execution-summary.json'),rel(out/'source-before.json'),rel(out/'source-after.json'),rel(out/'ui-reuse-evidence.json')]
case_evidence={'auth':['auth-synthetic'],'category':['old-dispatch'],'users':['old-users'],'progress':['old-report-progress'],'report':['old-report-progress'],'dispatch':['old-dispatch','old-emergency','old-report-progress']}
route_groups={'auth':set(),'category':{'/admin/categories','/worker/tasks','/user/report'},'users':{'/admin/users','/admin/users/import'},'progress':{'/user/orders','/user/home'},'report':{'/user/report','/user/home','/user/messages','/user/orders'},'dispatch':{'/admin/dispatch','/worker/tasks','/user/orders','/admin/emergencies','/duty/emergencies','/user/report'}}
reportlog={}
for m in modules:
 d=archive/m/'证据'; base=d/'UI验收.json'; md=d/'UI验收.md'; original=load(base); r=copy.deepcopy(original)
 prev=d/'P1-V12前-UI验收.json'; prev_md=d/'P1-V12前-UI验收.md'; assert not prev.exists() and not prev_md.exists()
 changes=[]
 for s in r['sources']:
  latest=after[s['path']]
  if s['sha256']!=latest:
   assert s['path'] in allowed,(m,s['path']);changes.append({'path':s['path'],'before':s['sha256'],'after':latest});s['sha256']=latest
 assert changes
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
     if state in {'notifications','notifications-read','notices','legacy-notification-entry'} and rel(out/'v11-compat.json') not in refs:pg['stateEvidence'][state].append(rel(out/'v11-compat.json'))
 rec={'feature':m,'status':'PASS','recordedAt':datetime.now(timezone.utc).isoformat(),'scope':'V12 source revision with V11 capability absent and existing V10 compatibility; synthetic browser tests only, not deployment or new user acceptance','oldTechnicalSnapshot':rel(prev),'oldTechnicalSnapshotSha256':sha(base),'oldTechnicalMarkdown':rel(prev_md),'oldTechnicalMarkdownSha256':sha(md),'changedSources':changes,'allCurrentSourceFingerprintsMatch':True,'reuseAstEvidence':rel(out/'ui-reuse-evidence.json'),'runtimeSourceStableDuringExecution':True,'documentationFinalizedDuringExecution':sorted(doc_drift),'iconExactInverseVerified':{'before':previous,'reverseHash':hashlib.sha256(reverse).hexdigest(),'removedOnly':["import trash from '@iconify-icons/ph/trash'","  trash,"]},'standardScreens':standard,'extra320Screens':extra,'replacedVisibleModalScreens':updated,'preservedScreens':preserved,'oldAndNewPngActualWidthAndShaChecked':True,'retainedBoundary':'V12 only opt-in when feed advertises dismissalEnabled:true/readCount; without capability, current shared component retains mark/read/import and hides deletion. Unaffected historical state images retained because route, page, roles, token styles, layouts and old runtime source fingerprint (other than these six) unchanged; two candidate specification documents were finalized while tests ran, no runtime drift. Old user acceptance/history untouched.','browserEvidence':common+[rel(out/(x+'.json')) for x in case_evidence[m]],'v11TargetCases':[{'route':x['route'],'width':x['width'],'pass':x['pass'],'captures':x['captures']} for x in v11['results'] if x['route'] in route_groups[m]],'newUserAcceptance':False}
 rp=d/'P1-V12历史兼容复验.json'; assert not rp.exists()
 # Preserve exact original snapshots; atomic preparation, then replace current reports.
 prev.write_bytes(base.read_bytes());prev_md.write_bytes(md.read_bytes())
 assert sha(prev)==rec['oldTechnicalSnapshotSha256'] and sha(prev_md)==rec['oldTechnicalMarkdownSha256']
 for auto in r['automation']:
  if auto['kind']=='browser':auto['evidence']+=[x for x in rec['browserEvidence']+[rel(rp)] if x not in auto['evidence']]
 r['reuse']['evidence'] += [rel(rp),rel(out/'ui-reuse-evidence.json')];r['p1V12HistoricalRegression']={'record':rel(rp),'previousSnapshot':rel(prev),'previousSnapshotSha256':sha(prev),'newUserAcceptance':False,'retestScope':'V11无删除能力及V10原通知兼容；新增功能专属证据见现行notification报告','status':'PASS'}
 assert r['acceptance']==original['acceptance'] and r.get('historicalAcceptance')==original.get('historicalAcceptance') and r['issues']==original['issues']
 save(rp,rec);save(base,r)
 md.write_text(md.read_text(encoding='utf8')+'\n\n## P1 V12 删除已读增量：历史页面兼容复验\n\n旧版技术验收原文件已逐字保留为 [V12前JSON](P1-V12前-UI验收.json) 与 [原文](P1-V12前-UI验收.md)。现行技术 PASS 仅覆盖隔离V11无删除能力、V10原模态和关联历史回归。受影响视觉状态同夹具重拍，其余经源边界与实测验证复用原图，原用户确认不扩大、不代签。详见 [完整影响和复验核对](P1-V12历史兼容复验.json)。\n',encoding='utf8',newline='\n')
 reportlog[m]={'changedSources':len(changes),'standard':standard,'extra320':extra,'refreshed':updated,'retained':preserved,'rec':rel(rp)}
save(out/'historical-seal.json',{'results':reportlog,'v11Cases':24,'v11Screens':48,'historicalTargetedBrowserCases':24,'allOldAndNewPngSHAAndWidthChecked':True,'runtimeSourceStableBeforeAfter':True,'documentationFinalizedDuringExecution':sorted(doc_drift),'currentSourcesMatch':True,'noNewUserAcceptance':True,'isolation':{'origin':'http://127.0.0.1:5201','proxy':'http://127.0.0.1:1','noRuntimeDBOr8080':True},'reviewedSamples':['admin-dispatch-320-open.png','worker-tasks-390-read.png','user-home-390-open.png','admin-users-1440-open.png'],'browserEvidence':common})
print(json.dumps(reportlog,ensure_ascii=False,indent=2))

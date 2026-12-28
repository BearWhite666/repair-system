from pathlib import Path
from datetime import datetime,timezone
import json,hashlib,struct,copy,re,os
dry=os.environ.get("HISTORY_SEAL_DRY") == "1"
root=Path(r'C:\Development\Projects\repair-system');archive=root/'.BearWhite/sdlc-workflow/build/archive';out=Path(__file__).resolve().parent;final=out/'final-targeted';last=out/'final-worker-detail';mods=['auth','category','users','progress','report','dispatch']
def rel(p):return p.relative_to(root).as_posix()
def load(p):return json.loads(p.read_text(encoding='utf8'))
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(p,v):p.write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n',encoding='utf8',newline='\n')
def width(p):b=p.read_bytes();assert b[:8]==b'\x89PNG\r\n\x1a\n';return struct.unpack('>I',b[16:20])[0]
initial=load(out/'execution-summary.json');latest=load(final/'execution-summary.json');assert initial['role-collector']['exitCode']==1 and initial['role-matrix']['exitCode']==1;assert initial['users']['exitCode']==1;assert all(v['exitCode']==0 for k,v in initial.items() if k not in ['role-collector','role-matrix','users']),initial;assert all(v['exitCode']==0 for v in latest.values()),latest; last_status=load(last/'execution-summary.json');assert set(last_status)=={'view-mark','dispatch','production','users'} and all(v['exitCode']==0 for v in last_status.values()),last_status
for d,n,c in [(out,'dispatch',20),(out,'production',15),(out,'report-progress',11),(out,'users',18),(final,'dispatch',20),(final,'production',15),(final,'users',19),(last,'dispatch',20),(last,'production',15),(last,'users',19)]:
 t=load(d/(n+'.json'))['stats'];assert t['expected']==c and t['unexpected']==(1 if d==out and n=='users' else 0) and t['skipped']==t['flaky']==0,(d,n,t)
roles=load(final/'historical-role-shell.json');views=load(final/'view-mark-compat.json');assert len(roles['results'])==16 and all(x['passed'] for x in roles['results']);assert len(views['results'])==26 and all(x['passed'] for x in views['results']);
last_view=load(last/'view-mark-compat.json');assert len(last_view['results'])==5 and all(x['passed'] for x in last_view['results']);
for data in (roles,views,last_view):
 for x in data['results']:
  for a in x.get('shots',x.get('captures',[])):
   z=root/a['path'];assert sha(z)==a['sha256'] and width(z)==x['width'],a
collector={m:load(archive/m/'证据/P1-维修工统一控制台-历史浏览器.json') for m in ['auth','category','users']};assert all(not x['failures'] for x in collector.values());assert {m:len(x['shots']) for m,x in collector.items()}=={'auth':36,'category':46,'users':93}
role_file=archive/'category/证据/P1-维修工统一控制台-最终历史角色浏览器.json';role_coll=load(role_file);assert len(role_coll['shots'])==len(role_coll['interactions'])==18
allshots={}
for m,x in collector.items():
 for a in x['shots']:
  z=root/a['path'];assert sha(z)==a['sha256'] and width(z)==a['width'];allshots[(m,a['route'],a['state'],a['width'])]=z
for x in role_coll['shots']:
 z=root/x['path'];assert sha(z)==x['sha256'] and width(z)==x['width'];allshots[('role',x['route'],x['state'],x['width'])]=z
midb=load(final/'source-before.json');mida=load(final/'source-after.json');mid_drift={x for x in set(mida)|set(midb) if mida.get(x)!=midb.get(x) and not x.startswith('docs/')};assert mid_drift<={'repair-web/src/views/worker/WorkerTasksView.vue'},mid_drift
b=load(last/'source-before.json');a=load(last/'source-after.json');runtime_drift={x for x in set(a)|set(b) if a.get(x)!=b.get(x) and not x.startswith('docs/')};assert not runtime_drift,runtime_drift
for x,h in a.items():assert sha(root/x)==h,(x,'current drift')
old_run_drift={k:[v,load(out/'source-after.json').get(k)] for k,v in load(out/'source-before.json').items() if load(out/'source-after.json').get(k)!=v}
allowed_runtime={'repair-web/src/router/index.ts','repair-web/src/router/guard.ts','repair-web/src/views/admin/AdminLayout.vue','repair-web/src/components/AdminHeader.vue','repair-web/src/views/user/OrderRow.vue','repair-web/src/views/worker/WorkerTasksView.vue','repair-web/src/views/ProductionEmergencyView.vue','repair-web/src/views/EmergencyView.vue','repair-web/e2e/dispatch.spec.ts','repair-web/e2e/production-emergency.spec.ts','scripts/collect-role-workspace-evidence.mjs'}
assert all(k in allowed_runtime or k.startswith('docs/') for k in old_run_drift),old_run_drift
ast=load(out/'actual-ast.json');assert ast['passed'] and len(ast['evidence'])==214
inventory={}
for l in (root/'docs/ui-assets.md').read_text(encoding='utf8').splitlines():
 if l.startswith('| ') and '`repair-web/src/' in l:
  cells=[c.strip() for c in l.strip('|').split('|')];
  if len(cells)!=6 or not cells[1].startswith('`repair-web/src/'):continue
  name=cells[0];file=cells[1].strip('`');spec=re.search(r'docs/pending-specs/[^\s；，|]+\.md',cells[4]) or re.search(r'design\.md §8\.\d+',cells[4]);
  if spec:inventory[name]=(file,spec.group(0))
def usage(pages):
 consumers={};libs={};files=list(dict.fromkeys(x['source'] for x in pages));routes={x['route'] for x in pages}
 for f in files:
  for row in ast['evidence']:
   if row.get('page')!=f or ('route'in row and row['route'] not in routes):continue
   if 'component' not in row:libs.setdefault(f,[]).append(row['asset']);continue
   if row['component'] not in files:files.append(row['component'])
   consumers.setdefault(row['asset'],[]).append(row.get('route',f))
 for p in pages:
  entry=next((z for z in ast['evidence'] if z.get('component')==p['source']),None)
  if entry:consumers.setdefault(entry['asset'],[]).append(p['route'])
 assert all(len(x)==len(set(x)) for x in consumers.values())
 return consumers,libs
# exact screenshot name + width from passed matching feature; no cross-feature ambiguity
folders={
 'auth':[], 'category':['report'], 'users':[], 'progress':['progress'], 'report':['report','progress'], 'dispatch':['dispatch','notice','dispatch-empty','dispatch-history','emergency','emergency-matrix','emergency-review','emergency-timeline','progress','report','acceptance']}
def findshot(m,page,shot):
 route=page['route'];state=shot['state'];w=shot['width'];name=Path(shot['path']).name
 if (m,route,state,w) in allshots:return allshots[(m,route,state,w)]
 if m=='category' and ('role',route,state,w) in allshots:return allshots[('role',route,state,w)]
 if route=='/worker/tasks' and state in {'default','notices','forbidden','repair-complete-selection','repair-complete-linked'}:
  # source WorkerTasks changed again; require latest test captures, not earlier screenshots.
  special={'default':f'worker-tasks-{w}.png','notices':f'worker-notices-{w}.png','forbidden':f'worker-tasks-forbidden-{w}.png','repair-complete-selection':f'repair-complete-selection-{w}.png','repair-complete-linked':f'repair-complete-linked-{w}.png'}[state]
  q=(last/('emergency' if state.startswith('repair') else 'dispatch')/special)
  assert q.exists(),(m,route,state,w,q)
  return q
 if m=='users':
  for d in [final/'users-run',out/'users-run']:
   for q in d.rglob(name):
    if q.is_file() and width(q)==w and not ('at-768-' in str(q) and d==out/'users-run'):return q
 if m in ['report','progress','dispatch','category']:
  if route=='/user/orders/:id?':fs=['progress','acceptance','emergency-matrix']
  elif route=='/user/report':fs=['report','emergency-matrix']
  elif route.startswith('/user/'):fs=['report','progress']
  else:fs=folders[m]
  for fold in fs:
   for d in [final/fold,out/fold]:
    q=d/name
    if q.is_file() and width(q)==w:return q
 return None
common=[rel(out/'actual-ast.json'),rel(out/'execution-summary.json'),rel(final/'execution-summary.json'),rel(final/'source-before.json'),rel(final/'source-after.json'),rel(last/'source-before.json'),rel(last/'source-after.json'),rel(last/'execution-summary.json'),rel(last/'view-mark-compat.json'),rel(final/'historical-role-shell.json'),rel(final/'view-mark-compat.json'),rel(out/'键盘退出初轮诊断.md'),rel(role_file)]
for d,ns in [(out,['dispatch','production','report-progress','users']),(final,['dispatch','production','users']),(last,['dispatch','production','users'])]:common.extend(rel(d/(n+'.json')) for n in ns)
records={}
for m in mods:
 d=archive/m/'证据';bf=d/'UI验收.json';mf=d/'UI验收.md';orig=load(bf);cur=copy.deepcopy(orig);prev=d/'P1-worker-shell前-UI验收.json';prevmd=d/'P1-worker-shell前-UI验收.md';assert not prev.exists() and not prevmd.exists()
 changes=[];added=[];sources={x['path']:x for x in cur['sources']}
 for x in cur['sources']:
  h=sha(root/x['path']);
  if h!=x['sha256']:
   assert x['path'] in allowed_runtime or x['path'].startswith('docs/'),(m,x['path'])
   changes.append({'path':x['path'],'before':x['sha256'],'after':h});x['sha256']=h
 consumers,libs=usage(cur['pages']);old_components={x['name']:x for x in orig['reuse']['components'] if x['action']!='页面专属'};new_components=[];rp=d/'P1-worker-shell历史技术复验.json'
 for name,used in consumers.items():
  asset,spec=inventory[name];old=old_components.get(name);reason=(old or {}).get('reason') or '按实际Vue模板和路由父子组件抽离复用。'
  if name=='AdminLayout':reason='管理端与已授权维修工工作区共用实际AdminLayout父壳、侧栏、移动抽屉、主题、个人资料与退出，不复制外壳。'
  if name=='AdminHeader':reason='实际共享同一顶栏和通知入口；按当前工作区上下文显示帮助/身份，不扩大角色权限。'
  if name=='NotificationCenter':reason='从真实AdminHeader或UserLayout承载唯一通知模态，worker context不访问管理导入，保留代际标读和旧能力兼容。'
  if name=='OrderRow':reason='实际报修/维修工作区复用工单行模板；维修任务的真实状态和长标题按角色上下文展示。'
  new_components.append({'name':name,'path':asset,'action':(old or {}).get('action','扩展复用'),'reason':reason,'consumers':used,'spec':spec,'evidence':[rel(out/'actual-ast.json'),rel(rp)]})
  for path0 in [asset,spec] if spec.startswith('docs/') else [asset]:
   if path0 not in sources:
    x={'path':path0,'sha256':sha(root/path0)};cur['sources'].append(x);sources[path0]=x;added.append(x)
 new_components+=[x for x in orig['reuse']['components'] if x['action']=='页面专属'];cur['reuse']['components']=new_components;cur['reuse']['libraryUsage']=libs;cur['reuse']['evidence']+=[rel(out/'actual-ast.json'),rel(rp)]
 bypath={};updated=retained=std=extra=0;retainedstates=[]
 for page in cur['pages']:
  for key in ['shots','responsiveExtra']:
   for shot in page.get(key,[]):
    old=root/shot['path'];assert sha(old)==shot['sha256'] and width(old)==shot['width'],(m,shot)
    if key=='shots':std+=1
    else:extra+=1
    q=findshot(m,page,shot)
    if q:
     assert width(q)==shot['width'];prior=shot['path'];shot['path']=rel(q);shot['sha256']=sha(q);bypath[prior]=shot['path'];updated+=1
    else:
     # No fallback allowed for changed worker shell/worker screenshot, duty content from full run expected.
     assert page['route'] not in ['/worker/tasks','/duty/emergencies'],(m,page['route'],shot)
     retained+=1;retainedstates.append({'route':page['route'],'state':shot['state'],'width':shot['width'],'path':shot['path']})
  for state,e in page['stateEvidence'].items():page['stateEvidence'][state]=[bypath.get(x,x) for x in e]
 for auto in cur['automation']:
  if auto['kind']=='browser':auto['evidence'] += [x for x in common+[rel(rp)] if x not in auto['evidence']]
 rec={'feature':m,'status':'PASS','recordedAt':datetime.now(timezone.utc).isoformat(),'scope':'Actual shared admin/worker shell and historical regression using isolated real browser; no user re-acceptance or production writes','changedSources':changes,'addedActualReuseSources':added,'sourceFingerprintAllCurrent':True,'standardScreensVerified':std,'extra320Verified':extra,'sameStateRealScreensReplaced':updated,'preservedUnchangedLayoutStates':retained,'retainedStates':retainedstates,'allOldAndNewImageHashActualWidthChecked':True,'oldTechnicalSnapshot':rel(prev),'oldTechnicalSnapshotSha256':sha(bf),'oldTechnicalMarkdown':rel(prevmd),'oldTechnicalMarkdownSha256':sha(mf),'runtimeSourceFinalRoundStable':True,'lastDetailLayoutSourceDriftBeforeTargetedRerun':sorted(mid_drift),'initialSourceDriftBeforeSpecificFinalReruns':old_run_drift,'sharedAST214':rel(out/'actual-ast.json'),'browserEvidence':common,'notes':['Initial 175 auth/category/users screenshots real; final shared logout key fix did not change visual shell, role collector and matrix final rerun. Worker tasks visual screenshots based on last exact state, long-title and narrow detail-header fix. Full initial admin/worker dispatch20 and production15; prior final actually repeated full dispatch20/production15/users19, last changed header repeated full dispatch20/production15 plus five notification worker cases and users19. Counts are separate repeats, do not add to unique previous test counts. Reporter progress7/report4 initial layout unaffected by final AdminLayout/Worker source fixes.','Initial role matrix 12/16 because old mobile fixture searched sidebar; final actual drawer16/16. Real keyboard exit failure fixed via tooltip triggerKeys, final actual keyboard collector18/18. Initial users18/19 and exact768 rerun pass.','No current user acceptance and no real DB/backend access. Prior visual acceptance valid for its historical scope only.']}
 if not dry:
  prev.write_bytes(bf.read_bytes());prevmd.write_bytes(mf.read_bytes());assert sha(prev)==rec['oldTechnicalSnapshotSha256'] and sha(prevmd)==rec['oldTechnicalMarkdownSha256']
 assert cur.get('acceptance')==orig.get('acceptance') and cur.get('historicalAcceptance')==orig.get('historicalAcceptance') and cur.get('issues')==orig.get('issues')
 cur['p1WorkerUnifiedShellRegression']={'record':rel(rp),'previousSnapshot':rel(prev),'previousSnapshotSha256':rec['oldTechnicalSnapshotSha256'],'newUserAcceptance':False,'status':'PASS'}
 if not dry:save(rp,rec);save(bf,cur)
 text=mf.read_text(encoding='utf8');match=re.search(r'^## 组件验收\s*$',text,re.M);assert match;start=match.start();after=re.search(r'^## ',text[match.end():],re.M);end=match.end()+after.start() if after else len(text);section='## 组件验收\n\n依据实际 AST 模板及父子路由关系核验本功能的共享组件，候选仍待收录。旧用户接受仅原版范围。本次隔离浏览器回归及最新实拍详见结构化证据，技术PASS不代替本人确认。\n\n| 组件 | 实际使用方 | 处理方式 | 规范 / 待收录 | 理由 |\n|---|---|---|---|---|\n'
 for c in new_components:
  if c['action']=='页面专属':continue
  section+=f"| {c['name']} | {'；'.join(c['consumers'])} | {c['action']} | {c['spec']} | {c['reason']} |\n"
 section+='\n### 实际组件库控件\n\n| 页面 | 实际解析的库控件 |\n|---|---|\n';
 for path0,controls in libs.items():section+=f"| {path0} | {'、'.join(controls)} |\n"
 section+='\n'
 text=text[:start]+section+text[end:]+ '\n\n## P1 维修工统一控制台历史复验\n\n旧技术报告逐字保留：[原JSON](P1-worker-shell前-UI验收.json)、[原文](P1-worker-shell前-UI验收.md)。现行六模块独立真实隔离浏览器、共享角色菜单和新旧通知行为技术PASS，受影响状态真实重拍，历史用户确认不扩大。详见[复验核对](P1-worker-shell历史技术复验.json)。\n'
 if not dry:mf.write_text(text,encoding='utf8',newline='\n')
 records[m]={'changedSourceCount':len(changes),'newComponentSources':len(added),'standard':std,'extra320':extra,'updated':updated,'retained':retained,'rec':rel(rp)}
if not dry:save(out/'historical-seal.json',{'modules':records,'collectorShots':175,'finalRoleCollector':18,'finalRoleMatrix':16,'finalViewMark':26,'initialFullBrowser':{'dispatch':20,'production':15,'reportProgress':11,'users18PlusFinalRerun1':19},'finalAffectedBrowser':{'dispatchFull':20,'productionFull':15,'usersFull':19},'lastWorkerDetailBrowser':{'dispatchFull':20,'productionFull':15,'viewWorker':5,'usersFull':19},'runtimeSourceFinalRoundStable':True,'authSourceAndEvidenceUpdated':True,'noNewUserAcceptance':True,'actualAST214':rel(out/'actual-ast.json'),'isolation':{'origin':'http://127.0.0.1:5203','proxy':'http://127.0.0.1:1','noRuntimeDBOr8080':True},'browserEvidence':common})
print(json.dumps(records,ensure_ascii=False,indent=2))

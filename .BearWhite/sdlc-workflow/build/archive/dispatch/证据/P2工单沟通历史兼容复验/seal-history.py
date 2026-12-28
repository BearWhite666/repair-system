from pathlib import Path
from datetime import datetime,timezone
import hashlib,json,struct,copy,re,os
root=Path(r'C:\Development\Projects\repair-system');archive=root/'.BearWhite/sdlc-workflow/build/archive';out=Path(__file__).resolve().parent;f=out/'final';z=out/'final-after-chat-geometry';mods=['auth','category','users','progress','report','dispatch']
rel=lambda p:p.relative_to(root).as_posix()
load=lambda p:json.loads(p.read_text(encoding='utf-8-sig'))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
def save(p,v):p.write_text(json.dumps(v,ensure_ascii=False,indent=2)+'\n',encoding='utf8',newline='\n')
def width(p):b=p.read_bytes();assert b[:8]==b'\x89PNG\r\n\x1a\n';return struct.unpack('>I',b[16:20])[0]
dry=os.getenv('P2_SEAL_DRY','1')=='1'
ast=load(root/'.BearWhite/sdlc-workflow/build/notification/证据/P2双端沟通/ui-reuse-evidence.json');assert ast['passed'] and len(ast['evidence'])==229
astfile=out/'actual-ast.json'
if not dry:astfile.write_bytes((root/'.BearWhite/sdlc-workflow/build/notification/证据/P2双端沟通/ui-reuse-evidence.json').read_bytes())
def passed(q,n):t=load(q)['stats'];assert t['expected']==n and t['unexpected']==t['flaky']==t['skipped']==0,(q,t)
for d,n,c in [(f,'dispatch',20),(f,'report-progress',11),(f,'users',19),(z,'production-rerun',1),(z,'worker-dispatch',4),(z,'focus-banner',4),(z,'reporter-progress',7)]:passed(d/(n+'.json'),c)
pt=load(f/'production.json')['stats'];assert pt['expected']==14 and pt['unexpected']==1
roles=load(f/'historical-role-shell.json');views=load(f/'view-mark-compat.json');guard=load(z/'legacy-v12-chat-capability-final.json');assert len(roles['results'])==16 and all(a['passed'] for a in roles['results']);assert len(views['results'])==26 and all(a['passed'] for a in views['results']);assert len(guard['results'])==8 and all(a['passed'] for a in guard['results']);
rolefile=archive/'category/证据/P2工单沟通-最终历史角色浏览器-稳定.json';rolecoll=load(rolefile);assert len(rolecoll['shots'])==len(rolecoll['interactions'])==18
coll={m:load(archive/m/'证据/P2工单沟通-历史浏览器.json') for m in ('auth','category','users')};assert {m:len(v['shots']) for m,v in coll.items()}=={'auth':36,'category':46,'users':93};assert all(not v['failures'] for v in coll.values())
shots={}
for m,d in coll.items():
 for item in d['shots']:
  p=root/item['path'];assert width(p)==item['width'] and sha(p)==item['sha256'];shots[(m,item['route'],item['state'],item['width'])]=p
for item in rolecoll['shots']:
 p=root/item['path'];assert width(p)==item['width'] and sha(p)==item['sha256'];shots[('role',item['route'],item['state'],item['width'])]=p
before=load(z/'source-before.json');after=load(z/'source-after.json');assert all(after.get(k)==v for k,v in before.items() if not k.startswith('docs/'));assert all(sha(root/k)==v for k,v in after.items() if not k.startswith('docs/'))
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

def findshot(m,page,shot):
 route=page['route'];state=shot['state'];w=shot['width'];name=Path(shot['path']).name
 if route=='/worker/tasks':
  names={'default':f'worker-tasks-{w}.png','notices':f'worker-notices-{w}.png','forbidden':f'worker-tasks-forbidden-{w}.png','repair-complete-selection':f'repair-complete-selection-{w}.png','repair-complete-linked':f'repair-complete-linked-{w}.png','detail-heading-auto-focus':f'task-heading-no-outline-{w}.png','detail-action-keyboard-focus':f'task-button-keyboard-focus-{w}.png','duty-banner-removed':f'worker-task-without-duty-banner-{w}.png'}
  name=names[state]
  for b in (z,f,out):
   for folder in ('focus-banner','dispatch','emergency'):
    p=b/folder/name
    if p.is_file() and width(p)==w:return p
 if (m,route,state,w) in shots:return shots[(m,route,state,w)]
 if m=='category' and ('role',route,state,w) in shots:return shots[('role',route,state,w)]
 if m=='users':
  for b in (f,out):
   for p in (b/'users-run').rglob(name):
    if width(p)==w:return p
 if route=='/user/orders/:id?':folders=['progress','acceptance','emergency-matrix']
 elif route=='/user/report':folders=['report','emergency-matrix']
 elif route.startswith('/user/'):folders=['report','progress']
 elif route=='/duty/emergencies':folders=['emergency-matrix','emergency','emergency-review']
 else:folders=['dispatch','notice','dispatch-empty','dispatch-history','emergency','emergency-matrix','emergency-review','emergency-timeline','progress','report','acceptance']
 for b in (z,f,out):
  for folder in folders:
   p=b/folder/name
   if p.is_file() and width(p)==w:return p
 return None
common=[rel(astfile),rel(rolefile),rel(f/'role-collector-stable.log'),rel(f/'role-collector-stable.mjs'),rel(f/'role-debug.log'),rel(f/'historical-role-shell.json'),rel(f/'view-mark-compat.json'),rel(z/'legacy-v12-chat-capability-final.json'),rel(z/'legacy-v12-chat-capability-final.mjs'),rel(f/'legacy-v12-chat-capability.json'),rel(f/'production-emergency-移除横幅前测试原文.txt')]
for b,ns in [(out,['execution-summary','source-before','source-after','dispatch','production','report-progress','users']),(f,['execution-summary','source-before','source-after','dispatch','production','report-progress','users','focus-banner']),(z,['execution-summary','source-before','source-after','production-rerun','worker-dispatch','focus-banner','reporter-progress'])]:common += [rel(b/(n+'.json')) for n in ns]
assert all((root/x).exists() for x in common if x!=rel(astfile))
prepared=[];summary={}
for m in mods:
 d=archive/m/'证据';bf=d/'UI验收.json';mf=d/'UI验收.md';orig=load(bf);cur=copy.deepcopy(orig);prev=d/'P2工单沟通前-UI验收.json';prevmd=d/'P2工单沟通前-UI验收.md';rp=d/'P2工单沟通历史兼容复验.json';assert not any(p.exists() for p in [prev,prevmd,rp])
 changes=[];added=[];sources={x['path']:x for x in cur['sources']}
 def addsrc(path):
  if path not in sources:
   x={'path':path,'sha256':sha(root/path)};cur['sources'].append(x);sources[path]=x;added.append(x)
 for x in cur['sources']:
  h=sha(root/x['path']);
  if h!=x['sha256']:
   changes.append({'path':x['path'],'before':x['sha256'],'after':h});x['sha256']=h
 consumers,libs=usage(cur['pages']);oldcs={x['name']:x for x in orig['reuse']['components'] if x['action']!='页面专属'};newcs=[]
 for name,used in consumers.items():
  asset,spec=inventory[name];old=oldcs.get(name);reason=(old or {}).get('reason') or '真实模板/路由引用的共享抽离组件；聊天入口按显式能力条件显示，不扩展旧用户验收。';newcs.append({'name':name,'path':asset,'action':(old or {}).get('action','扩展复用'),'reason':reason,'consumers':used,'spec':spec,'evidence':[rel(astfile),rel(rp)]})
  for path in [asset,spec] if spec.startswith('docs/') else [asset]:addsrc(path)
 if 'NotificationCenter' in consumers or 'TicketChatPanel' in consumers:
  for path in ['repair-web/src/stores/chat.ts','repair-web/src/api/chat.ts']:addsrc(path)
 newcs+=[x for x in orig['reuse']['components'] if x['action']=='页面专属'];cur['reuse']['components']=newcs;cur['reuse']['libraryUsage']=libs;cur['reuse']['evidence']+=[rel(astfile),rel(rp)]
 updated=[];retained=[];bypath={}
 for page in cur['pages']:
  for typ in ('shots','responsiveExtra'):
   for shot in page.get(typ,[]):
    p=root/shot['path'];assert sha(p)==shot['sha256'] and width(p)==shot['width'];q=findshot(m,page,shot)
    if not q:retained.append({'route':page['route'],'state':shot['state'],'width':shot['width'],'path':shot['path']});continue
    old=copy.deepcopy(shot);shot['path']=rel(q);shot['sha256']=sha(q);bypath[old['path']]=shot['path'];updated.append({'route':page['route'],'state':shot['state'],'width':shot['width'],'type':typ,'before':old,'after':copy.deepcopy(shot)})
  for state,e in page['stateEvidence'].items():page['stateEvidence'][state]=[bypath.get(x,x) for x in e]
  if page['route'] in ['/worker/tasks','/user/orders/:id?']:page['consistency']['evidence']=list(dict.fromkeys(page['consistency']['evidence']+[rel(z/'legacy-v12-chat-capability-final.json'),rel(rp)]))
 for row in cur['automation']:
  if row['kind']=='browser':row['evidence']=list(dict.fromkeys(row['evidence']+common+[rel(rp)]))
 for key in ('acceptance','historicalAcceptance'):assert orig.get(key)==cur.get(key)
 record={'feature':m,'status':'PASS','scope':'P2 shared component source changes, old V12 without chatEnabled or chatAvailable; isolated synthetic Edge only, no production writes, no personal acceptance expansion','previousSnapshot':rel(prev),'previousSnapshotSha256':sha(bf),'previousMarkdown':rel(prevmd),'previousMarkdownSha256':sha(mf),'changedSources':changes,'addedSources':added,'sameStateFreshScreenshotReferences':updated,'preservedUnchangedStateReferences':retained,'allCurrentSourceHashesAndPngWidthsChecked':True,'actualAST':rel(astfile),'browserEvidence':common,'notes':['HMR of chat.test.ts caused initial navigation invalidation; frozen independent no-HMR rerun retains those failures.','Legacy role keyboard animation focus timing: two timeouts retained; exact diagnostic single passed and stable full 18/18 Tab+Enter/POST/token clear.','Old production 14/15, outdated assertion expected previously removed duplicate duty banner; original test byte-preserved, current real mobile navigation still selects event #99 and original claim/version/review/error assertions1/1.','Legacy V12 chat capability absent, original notice view/mark intact and forged chat=1 unable to expose contact CTA, send action or call any chat endpoint 8/8.','Final 5206 cold after new P2 mobile-chat-only geometry fix verifies affected old role details and original screen states.','Historical user confirmation remains previous explicit scope, not new P2 acceptance.']}
 cur['p2LegacyChatCompatibility']={'status':'PASS','record':rel(rp),'historicalAcceptanceUnchanged':True,'previousSnapshotSha256':sha(bf),'actualBrowserLegacyCases':8}
 summary[m]={'sourceChanges':len(changes),'added':len(added),'replaced':len(updated),'retained':len(retained),'retainedStates':retained,'report':rel(rp)};print(m,len(changes),len(added),len(updated),'retained',len(retained),flush=True)
 prepared.append((bf,mf,prev,prevmd,rp,cur,record))
print(json.dumps(summary,ensure_ascii=False,indent=2))
if not dry:
 for bf,mf,prev,prevmd,rp,cur,record in prepared:
  prev.write_bytes(bf.read_bytes());prevmd.write_bytes(mf.read_bytes());save(rp,record);save(bf,cur);mf.write_bytes(prevmd.read_bytes()+('\n\n## P2 工单内沟通旧 V12 兼容复验\n\n旧版[结构化报告](P2工单沟通前-UI验收.json)、[原文](P2工单沟通前-UI验收.md)逐字保存；新实际共享组件结构、旧V12聊天能力缺失且伪造深链不显示/调用聊天，原通知与险情业务不变。实际浏览器、组件AST、截图与指纹复核见[兼容复验](P2工单沟通历史兼容复验.json)，既有用户验收范围保留，不替代P2个人验收。\n').encode('utf8'))
 save(out/'historical-seal.json',summary)

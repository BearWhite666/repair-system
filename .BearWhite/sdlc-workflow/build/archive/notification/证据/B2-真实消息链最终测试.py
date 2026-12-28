
from pathlib import Path
import json,os,subprocess,time,sys,datetime,hashlib
import requests,websocket
P=Path(__file__).resolve().parent
C=json.loads((P/'test-only-credentials.json').read_text())
B=json.loads((Path.home()/'AppData/Local/Temp/repair-notice-it-8d10eb462f8b/e2e.json').read_text(encoding='utf-8-sig'))
assert B['vhost']=='repair-notice-it-e2e-8d10eb462f8b'
O=json.loads((P/'ownership.json').read_text())
assert O['mysqlPort']==11317 and O['redisPort']==16397
assert set(O['apps'])=={'18081','18082'}
BASE='/api/notifications'
RESULT=[]
def done(name,data=None):
 RESULT.append({'name':name,'status':'PASS','evidence':data})
 print('PASS',name,flush=True)
def sql(q):
 env=os.environ.copy();env['MYSQL_PWD']=C['appPassword']
 r=subprocess.run(['mysql','--no-defaults','--protocol=tcp','--host=127.0.0.1','--port=11317','--user='+C['appUsername'],'--database=repair_p1_it','--batch','--raw','--skip-column-names'],
   input=q.encode('utf8'),stdout=subprocess.PIPE,stderr=subprocess.PIPE,env=env,creationflags=subprocess.CREATE_NO_WINDOW,timeout=12)
 assert r.returncode==0,'isolated SQL failed (not echoing raw error)'
 return r.stdout.decode('utf8').strip().splitlines()
def login(uid,port):
 s=requests.Session();s.trust_env=False
 s.base=f'http://127.0.0.1:{port}'
 r=s.post(s.base+'/api/auth/login',json={'employeeNo':f'20269881{uid:05d}','password':C['loginPassword']},timeout=8)
 a=r.json();assert r.status_code==200 and a['code']==0,('login',uid,r.status_code,a.get('code'))
 s.headers['Authorization']='Bearer '+a['data']['token']
 return s
def call(s,m,path,body=None,valid=True):
 r=s.request(m,s.base+path,json=body,timeout=8)
 try:a=r.json()
 except Exception:raise AssertionError(('response not json',m,path,r.status_code)) from None
 if valid:
  assert r.status_code==200 and a['code']==0,(path,r.status_code,a.get('code'))
  return a['data']
 assert r.status_code>=400 or a.get('code')!=0,(path,'unexpected success')
 return [r.status_code,a.get('code')]
def feed(s,query=''):
 return call(s,'GET',BASE+'/feed'+query)
def await_feed(s,key):
 start=time.monotonic()
 for i in range(45):
  f=feed(s)
  if any(n['eventKey']==key for n in f['items']):
   return f,next(n for n in f['items'] if n['eventKey']==key),round((time.monotonic()-start)*1000,1)
  time.sleep(.25)
 raise AssertionError(('event not delivered',key))
def queue_count(key):
 return sql("SELECT COUNT(*) FROM notification WHERE event_key='"+key+"'")
def ws_connect(port,origin=None):
 return websocket.create_connection(f'ws://127.0.0.1:{port}/ws',timeout=5,origin=origin or f'http://127.0.0.1:{port}',http_proxy_host=None)
def recv(w):
 return json.loads(w.recv())
def issue(s):
 v=call(s,'POST',BASE+'/ws-ticket')
 assert set(v)=={'ticket','expiresIn'} and isinstance(v['expiresIn'],int) and v['expiresIn']>0
 return v['ticket']
def wsauth(s,port):
 t=issue(s);w=ws_connect(port)
 w.send(json.dumps({'type':'auth','ticket':t}))
 a=recv(w);assert a=={'type':'auth.ok'},a
 return w,t
def await_signal(w,rev):
 deadline=time.monotonic()+10
 while time.monotonic()<deadline:
  w.settimeout(max(.1,deadline-time.monotonic()))
  a=recv(w)
  if a.get('type')=='notification.changed':
   assert set(a)=={'type','revision'},a
   assert isinstance(a['revision'],str) and a['revision'].isdigit(),('WS revision must be decimal string',type(a['revision']).__name__)
   if int(a['revision'])>=int(rev):return a['revision']
 raise AssertionError('WS notification.changed missing')
def assert_no_signal(w):
 w.settimeout(1.2)
 try:
  a=recv(w)
  assert a.get('type')!='notification.changed', 'unexpected unauthorized signal'
 except websocket.WebSocketTimeoutException: pass
 finally: w.settimeout(5)
def broker(*args):
 env=os.environ.copy();env.update(IT_MQ_VHOST=B['vhost'],IT_MQ_USER=B['username'],IT_MQ_PASS=B['password'])
 cp=str(P/'mq-lib'/'*')+os.pathsep+str(P)
 r=subprocess.run(['java','-cp',cp,'BrokerProbe',*args],env=env,cwd=P,stdout=subprocess.PIPE,stderr=subprocess.PIPE,creationflags=subprocess.CREATE_NO_WINDOW,timeout=15)
 assert r.returncode==0,'isolated broker probe failed'
 return r.stdout.decode('utf8').strip().splitlines()[-1]
def assign(admin,ticket):
 return call(admin,'POST',f'/api/admin/tickets/{ticket}/dispatch',{'version':0,'workerId':'81002'})
sockets=[]
try:
 assert sql('SELECT @@port,DATABASE()')==['11317\trepair_p1_it']
 admin=login(81004,18081);w1=login(81002,18081);w2=login(81002,18082);other=login(81003,18082);reporter=login(81001,18081);otherreporter=login(81005,18082)
 f=feed(w1)
 assert f['unread']==1 and f['cursor']=='2' and [n['id'] for n in f['items']]==['92002','92001']
 assert feed(other)['unread']==1 and [n['id'] for n in feed(other)['items']]==['92003']
 assert feed(reporter)['unread']==0 and feed(admin)['unread']==0
 p1=feed(w1,'?limit=1');assert p1['nextPageToken']
 p2=feed(w1,'?limit=1&pageToken='+requests.utils.quote(p1['nextPageToken'],safe=''))
 assert [r['id'] for r in p1['items']+p2['items']]==['92002','92001']
 d=call(w1,'GET',BASE+'/changes?after=0')
 assert d['resetRequired'] and not d['items']
 legacy=call(w1,'GET',BASE);assert legacy['unread']==1 and legacy['items'][0]['read']==False
 assert call(w1,'GET','/api/worker/tasks/91002')['id']=='91002'
 denied=call(other,'GET','/api/worker/tasks/91002',valid=False)
 done('migration HTTP projections, pagination, delta reset, exact authorized task',{'oldNoticeIds':['92002','92001'],'foreignTaskDenied':denied})
 try:
  bad=ws_connect(18081,'http://127.0.0.1:9999')
  bad.close()
  raise AssertionError('unapproved origin upgraded')
 except websocket.WebSocketBadStatusException as e:assert e.status_code==403,e.status_code
 invalid=ws_connect(18081);invalid.send(json.dumps({'type':'subscribe','userId':'81002'}))
 a=recv(invalid);assert a.get('code')==40101,a;invalid.close()
 s1,t=wsauth(w1,18081);sockets.append(s1)
 replay=ws_connect(18082);replay.send(json.dumps({'type':'auth','ticket':t}));a=recv(replay);assert a.get('code')==40101,a;replay.close()
 s2,_=wsauth(w2,18082);sockets.append(s2)
 so,_=wsauth(other,18082);sockets.append(so)
 s1.send(json.dumps({'type':'subscribe','userId':'81003'}));a=recv(s1);assert a.get('code')==40301 and set(a)=={'type','code'},a
 done('WS origin, first-frame auth, cross-node single-use ticket and forbidden subscription')
 start=time.monotonic();assign(admin,91001);f,new,lat=await_feed(w1,'assigned:91001:1')
 assert f['unread']==2 and new['targetKind']=='WORKER_TASK' and new['title']=='IT pending dispatch'
 x1=await_signal(s1,f['cursor']);x2=await_signal(s2,f['cursor'])
 assert x1==x2==f['cursor']
 assert_no_signal(so)
 assert len(feed(other)['items'])==1 and feed(reporter)['unread']==0
 assert queue_count('assigned:91001:1')==['1']
 assert sql("SELECT state FROM dispatch_event WHERE event_key='assigned:91001:1'")==['DELIVERED']
 assert call(w1,'GET','/api/worker/tasks/91001')['id']=='91001'
 done('actual assignment -> Outbox -> RabbitMQ -> database -> both nodes WS',{'recipientCount':1,'rev':f['cursor'],'httpWaitMs':lat,'totalObservedMs':round((time.monotonic()-start)*1000,1)})
 denied=call(other,'PUT',BASE+'/'+new['id']+'/read',{},valid=False)
 snap=feed(w1);cross=call(other,'PUT',BASE+'/read-all',{'snapshotToken':snap['snapshotToken']},valid=False)
 assert feed(w1)['cursor']==snap['cursor'] and feed(other)['unread']==1
 call(w2,'PUT',BASE+'/92002/read',{})
 after_read=feed(w1);assert after_read['unread']==1 and int(after_read['cursor'])==int(snap['cursor'])+1
 await_signal(s1,after_read['cursor']);await_signal(s2,after_read['cursor'])
 call(w1,'PUT',BASE+'/92002/read',{})
 assert feed(w1)['cursor']==after_read['cursor']
 changes=call(w1,'GET',BASE+'/changes?after='+snap['cursor'])
 assert changes['items'][0]['kind']=='READ' and changes['items'][0]['noticeId']=='92002'
 done('single read, both-device convergence, idempotence, cross-account denial',{'otherReadDenied':denied,'otherTokenDenied':cross})
 old=feed(w1)
 assign(admin,91004);f,newer,lat=await_feed(w1,'assigned:91004:1')
 assert f['unread']==2
 out=call(w2,'PUT',BASE+'/read-all',{'snapshotToken':old['snapshotToken']})
 assert out['affected']==1 and out['unread']==1
 f=feed(w1);assert next(n for n in f['items'] if n['id']==newer['id'])['readAt'] is None
 cursor=out['cursor']
 out2=call(w1,'PUT',BASE+'/read-all',{'snapshotToken':old['snapshotToken']})
 assert out2['affected']==0 and out2['cursor']==cursor
 fresh=call(w1,'PUT',BASE+'/read-all',{'snapshotToken':f['snapshotToken']});assert fresh['affected']==1 and fresh['unread']==0
 assert feed(other)['unread']==1
 delta=call(w2,'GET',BASE+'/changes?after='+old['cursor'])
 assert [n['kind'] for n in delta['items']]==['CREATED','READ_THROUGH','READ_THROUGH']
 done('read-all snapshot preserves subsequent message, repeated token is idempotent',{'olderAffected':1,'afterNewMessageUnread':1,'finalUnread':0})
 s1.close();s2.close();sockets.remove(s1);sockets.remove(s2)
 rev=feed(w1)['cursor']
 assign(admin,91005);f,offline,_=await_feed(w1,'assigned:91005:1')
 delta=call(w2,'GET',BASE+'/changes?after='+rev)
 assert delta['resetRequired']==False and any(n['kind']=='CREATED' and n['noticeId']==offline['id'] for n in delta['items'])
 snew,_=wsauth(w2,18082);sockets.append(snew)
 done('offline HTTP delta recovery then WS reconnect',{'missedNotificationRecovered':True,'cursor':delta['nextCursor']})
 prev=sql("SELECT id,created_seq,read_at FROM notification WHERE event_key='assigned:91001:1'")
 oldrev=feed(w1)['cursor']
 payload=json.dumps({'schemaVersion':1,'eventKey':'assigned:91001:1','receiverId':81002,'ticketId':91001,'type':'DISPATCH_ASSIGNED','caseId':None},separators=(',',':'))
 confirm=broker('publish',payload);assert confirm=='CONFIRMED'
 time.sleep(1.3)
 assert queue_count('assigned:91001:1')==['1'] and sql("SELECT id,created_seq,read_at FROM notification WHERE event_key='assigned:91001:1'")==prev
 assert feed(w1)['cursor']==oldrev
 done('true RabbitMQ duplicate after read does not mutate row or revision',{'publisherConfirmed':True,'rows':1})
 deadbefore=int(broker('deadCount'))
 assert broker('publish','{"schemaVersion":0}')=='CONFIRMED'
 for i in range(12):
  dead=int(broker('deadCount'))
  if dead>deadbefore: break
  time.sleep(.25)
 assert dead==deadbefore+1 and feed(w1)['cursor']==oldrev
 done('true malformed frame isolated to durable dead queue without feed mutation',{'deadBefore':deadbefore,'deadAfter':dead})
 # Real worker complete and reporter rework paths, no external messaging service.
 c=call(w1,'POST','/api/worker/tasks/91004/complete',{'version':1})
 assert c['status']=='PENDING_CONFIRM'
 for i in range(40):
  ff=feed(reporter)
  if any(x['ticketId']=='91004' and x['type']=='REPAIR_COMPLETED' for x in ff['items']):break
  time.sleep(.25)
 else:raise AssertionError('completion notice missing')
 z=call(reporter,'POST','/api/tickets/91004/rework',{'version':2,'reason':'IT regression, synthetic'})
 assert z['status']=='PROCESSING'
 for i in range(40):
  ff=feed(w1)
  if any(x['ticketId']=='91004' and x['type']=='TICKET_REWORK_REQUESTED' for x in ff['items']):break
  time.sleep(.25)
 else:raise AssertionError('rework notice missing')
 assert sql("SELECT status,assignee_id,version,confirmation_due_at FROM ticket WHERE id=91004")==['PROCESSING\t81002\t3\tNULL']
 assert sql("SELECT TIMESTAMPDIFF(HOUR,repair_completed_at,confirmation_due_at) FROM ticket WHERE id=91002")==['360']
 done('repair completion and rework deliver to proper recipients; V10 deadline and original assignee conserved')
 # Emulate a transfer fixture in disposable DB only: historical own notification visible but not new target details.
 sql("UPDATE ticket SET assignee_id=81003 WHERE id=91001")
 oldrow=next(n for n in feed(w1)['items'] if n['id']==new['id'])
 assert oldrow.get('eventKey')=='notice:'+new['id'] and oldrow.get('targetKind')=='NONE' and oldrow.get('title') is None and oldrow.get('ticketNo') is None and oldrow.get('ticketId') is None and oldrow.get('caseId') is None, 'former assignee historical notification leaks target data'
 legacyrow=next(n for n in call(w1,'GET',BASE)['items'] if n['id']==new['id']);assert legacyrow.get('ticketId') is None and legacyrow.get('ticketNo') is None
 denied=call(w1,'GET','/api/worker/tasks/91001',valid=False);assert denied==call(w1,'GET','/api/worker/tasks/999999999',valid=False)
 assert call(other,'GET','/api/worker/tasks/91001')['id']=='91001'
 done('withdrawn assignment degrades former recipient historical notice and denies worker detail (isolated fixture transfer)',{'formerDetailDenied':denied})
 call(w2,'POST','/api/auth/logout')
 snew.send(json.dumps({'type':'ping'}))
 a=recv(snew)
 while a.get('type')=='notification.changed':a=recv(snew)
 assert a.get('code')==40101,a
 denied=call(w2,'GET',BASE+'/feed',valid=False)
 done('revoked token closes realtime session and rejects HTTP',{'httpDenied':denied})
except BaseException as e:
 RESULT.append({'name':'uncompleted check','status':'FAIL','errorType':type(e).__name__,'error':str(e)[:300]})
 raise
finally:
 for w in sockets:
  try:w.close()
  except Exception:pass
 proof={'status':'PASS' if all(x['status']=='PASS' for x in RESULT) else 'INCOMPLETE','runAt':datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=8))).isoformat(),
 'isolation':{'mysql':11317,'redis':16397,'appPorts':[18081,18082],'rabbitVhost':B['vhost'],'mode':'AMQP','syntheticOnly':True},
 'jarSha256':hashlib.sha256((P/'app-release'/'target'/'repair-server-0.1.0-SNAPSHOT.jar').read_bytes()).hexdigest(),
 'sourceManifestSha256':hashlib.sha256((P/'app-release-source-sha.json').read_bytes()).hexdigest(),'results':RESULT}
 (P/'system-e2e-release-proof.json').write_text(json.dumps(proof,indent=2),encoding='utf8')

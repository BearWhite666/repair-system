
from pathlib import Path
import json,os,subprocess,time,datetime,hashlib
import requests,websocket
P=Path(__file__).resolve().parent;C=json.loads((P/'synthetic-credentials.json').read_text());O=json.loads((P/'ownership.json').read_text())
assert O['mysqlPort']==11428 and O['redisPort']==16428 and O['appPort']==18091
BASE='/api/notifications';URL='http://127.0.0.1:18091';RESULT=[];sockets=[]
def done(name,detail=None):
 RESULT.append({'name':name,'status':'PASS','detail':detail})
 print('PASS',name,flush=True)
def sql(q):
 e=os.environ.copy();e['MYSQL_PWD']=C['dbPassword']
 r=subprocess.run(['mysql','--no-defaults','--protocol=tcp','--host=127.0.0.1','--port=11428','--user='+C['dbUsername'],'--database=repair_clear_it','--batch','--raw','--skip-column-names'],input=q.encode('utf8'),env=e,stdout=subprocess.PIPE,stderr=subprocess.PIPE,creationflags=subprocess.CREATE_NO_WINDOW,timeout=15)
 assert r.returncode==0,'isolated SQL failed'
 return r.stdout.decode('utf8').strip().splitlines()
def login(uid):
 s=requests.Session();s.trust_env=False
 r=s.post(URL+'/api/auth/login',json={'employeeNo':f'20269882{uid:05d}','password':C['loginPassword']},timeout=8);a=r.json()
 assert r.status_code==200 and a['code']==0,('login',uid,r.status_code,a['code'])
 s.headers['Authorization']='Bearer '+a['data']['token']
 return s
def call(s,method,path,body=None,valid=True,headers=None):
 r=s.request(method,URL+path,json=body,headers=headers,timeout=10)
 try:a=r.json()
 except Exception:raise AssertionError(('non JSON response',method,path,r.status_code)) from None
 if valid:
  assert r.status_code in (200,202) and a['code']==0,(method,path,r.status_code,a.get('code'))
  return a['data']
 assert r.status_code>=400 or a.get('code')!=0,(method,path,'unexpected success')
 return {'status':r.status_code,'code':a.get('code'),'message':a.get('message'),'data':a.get('data')}
def feed(s,q=''):return call(s,'GET',BASE+'/feed'+q)
def delete(s,id,seq,valid=True):return call(s,'DELETE',BASE+'/'+str(id)+'?createdSeq='+str(seq),valid=valid)
def clear(s,token,valid=True):return call(s,'PUT',BASE+'/clear-read',{'snapshotToken':token},valid=valid)
def ws(s):
 t=call(s,'POST',BASE+'/ws-ticket')['ticket']
 w=websocket.create_connection('ws://127.0.0.1:18091/ws',timeout=6,origin=URL,http_proxy_host=None)
 w.send(json.dumps({'type':'auth','ticket':t}))
 assert json.loads(w.recv())=={'type':'auth.ok'}
 sockets.append(w);return w
def signal(w,rev):
 deadline=time.monotonic()+9
 while time.monotonic()<deadline:
  w.settimeout(max(.1,deadline-time.monotonic()))
  a=json.loads(w.recv())
  if a.get('type')=='notification.changed':
   assert set(a)=={'type','revision'} and isinstance(a['revision'],str)
   if int(a['revision'])>=int(rev):return a['revision']
 raise AssertionError('missing realtime revision')
def old_row(id):
 return sql(f'SELECT id,receiver_user_id,event_key,created_seq,read_at,read_seq,deleted_at,deleted_seq FROM notification WHERE id={id}')[0].split('\t')
def hide_count():return int(sql("SELECT COUNT(*) FROM audit_log WHERE action='NOTICE_HIDE' AND actor_user_id BETWEEN 82001 AND 82005")[0])
def ids(d):return [x['id'] for x in d['items']]
try:
 assert sql('SELECT @@port,DATABASE()')==['11428\trepair_clear_it']
 w1,w2,other,report=login(82002),login(82002),login(82003),login(82001)
 a=feed(w1);assert a['dismissalEnabled'] is True and a['unread']==1 and a['readCount']==3 and a['cursor']=='7'
 assert set(ids(a))=={'93001','93002','93003','93004'}
 assert feed(other)['readCount']==1 and feed(report)['readCount']==1
 original=old_row(93001);original_event=sql("SELECT event_key,receiver_user_id,ticket_id,state,attempts FROM dispatch_event ORDER BY event_key")
 original_counts=sql("SELECT COUNT(*) FROM notification WHERE receiver_user_id BETWEEN 82001 AND 82005")[0];assert original_counts=='6'
 m1,m2=ws(w1),ws(w2)
 first=delete(w1,93001,1);assert first['affected']==1 and first['unread']==1 and first['readCount']==2 and first['cursor']=='8'
 assert signal(m1,'8')==signal(m2,'8')=='8'
 assert '93001' not in ids(feed(w2))
 old_hidden=old_row(93001);assert old_hidden[:6]==original[:6] and old_hidden[-2]!='NULL' and old_hidden[-1]=='8'
 assert hide_count()==1
 repeat=delete(w2,93001,1);assert repeat['affected']==0 and repeat['cursor']=='8' and hide_count()==1
 unread=delete(w1,93002,3,False);assert unread['status']==409
 foreign=delete(w1,93005,1,False);missing=delete(w1,999999,1,False);assert foreign['status']==missing['status']==404 and foreign['code']==missing['code']
 assert feed(w1)['unread']==1 and feed(other)['readCount']==1 and old_row(93005)[-1]=='NULL'
 assert '93001' not in ids(call(w1,'GET',BASE))
 delta=call(w2,'GET',BASE+'/changes?after=7&supportsHidden=true')
 assert delta['resetRequired'] is False and delta['readCount']==2 and len(delta['items'])==1
 hidden=delta['items'][0];assert hidden['kind']=='HIDDEN' and hidden['noticeId']=='93001' and hidden['hiddenCreatedSeq']=='1' and hidden['notice'] is None
 legacy=call(w2,'GET',BASE+'/changes?after=7');assert legacy['resetRequired'] is True
 done('single soft-hide + same-generation repeat, unread/foreign protection, both-device WS and negotiated/legacy delta',{'first':first,'repeat':repeat,'hiddenKind':hidden['kind']})
 old=feed(w1);assert old['cursor']=='8' and old['readCount']==2
 cross=clear(other,old['snapshotToken'],False);assert cross['status']==400 and feed(other)['readCount']==1
 tampered=clear(w1,old['snapshotToken']+'A',False);assert tampered['status']==400
 call(w2,'PUT',BASE+'/93002/read',{})
 now=feed(w1);assert now['readCount']==3 and now['unread']==0 and now['cursor']=='9'
 assert old_row(93002)[5]=='9'
 bulk=clear(w1,old['snapshotToken']);assert bulk['affected']==2 and bulk['readCount']==1 and bulk['unread']==0 and bulk['cursor']=='11'
 assert signal(m1,'11')==signal(m2,'11')=='11'
 assert ids(feed(w2))==['93002'] and old_row(93002)[-1]=='NULL'
 assert hide_count()==3
 again=clear(w2,old['snapshotToken']);assert again['affected']==0 and again['cursor']=='11' and hide_count()==3
 changes=call(w2,'GET',BASE+'/changes?after=8&supportsHidden=true')
 assert [i['revision'] for i in changes['items']]==['9','10','11'] and [i['kind'] for i in changes['items']]==['READ','HIDDEN','HIDDEN']
 assert call(w2,'GET',BASE+'/changes?after=8')['resetRequired'] is True
 done('snapshot bulk excludes just-read old unread; cross-account/tampered token refused; repeated no-op',{'affected':bulk['affected'],'newReadRetained':True,'cursor':bulk['cursor']})
 # The hazard notification was hidden by bulk. Use only test fixture clock to put the prior delivered event in the actual 30s merge window.
 assert old_row(93003)[-1]!='NULL'
 sql("UPDATE dispatch_event SET created_at=CURRENT_TIMESTAMP(3),available_at=CURRENT_TIMESTAMP(3) WHERE event_key='emergency:94001:1:0:EMERGENCY_SUPPLEMENT' AND receiver_user_id=82002")
 pre=feed(w1); before_case=sql('SELECT version,phase FROM emergency_case WHERE id=94001')[0]
 body={'eventKey':'cl12-evt-hazard','ticketId':'92011','description':'Synthetic fresh hazard detail, isolated only','urgentConfirmed':True,'newDanger':True}
 receipt=call(report,'POST','/api/emergencies',body,headers={'Idempotency-Key':'cl12-fresh-detail'})
 after=feed(w1);row=next(x for x in after['items'] if x['id']=='93003')
 assert row['createdSeq']=='12' and row['readAt'] is None and after['unread']==1 and after['readCount']==1 and after['cursor']=='12'
 assert row['eventKey']=='emergency:94001:1:0:EMERGENCY_SUPPLEMENT'
 actual=old_row(93003);assert actual[3]=='12' and actual[4]==actual[5]=='NULL' and actual[-1] in ('10','11')
 assert hide_count()==3 and sql("SELECT COUNT(*) FROM notification WHERE event_key='emergency:94001:1:0:EMERGENCY_SUPPLEMENT' AND receiver_user_id=82002")==['1']
 assert sql("SELECT COUNT(*) FROM dispatch_event WHERE event_key='emergency:94001:1:0:EMERGENCY_SUPPLEMENT' AND receiver_user_id=82002")==['1']
 assert signal(m1,'12')==signal(m2,'12')=='12'
 stale=delete(w2,93003,4,False);assert stale['status']==409
 assert '93003' in ids(feed(w2)) and feed(w2)['unread']==1
 rep=call(report,'POST','/api/emergencies',body,headers={'Idempotency-Key':'cl12-fresh-detail'})
 assert feed(w1)['cursor']=='12' and hide_count()==3
 delta=call(w2,'GET',BASE+'/changes?after=11&supportsHidden=true')
 assert len(delta['items'])==1 and delta['items'][0]['kind']=='CREATED' and delta['items'][0]['notice']['id']=='93003'
 assert sql('SELECT version,phase FROM emergency_case WHERE id=94001')[0]!=before_case
 done('actual legal emergency supplement reopens same ID/new unread; stale generation rejected; duplicate request no change',{'newRevision':'12','noticeId':'93003','oldHideAuditKept':True,'staleDeleteStatus':stale['status']})
 # Verify old table row/event cardinality and business tickets unaffected by clear operations.
 assert sql("SELECT COUNT(*) FROM notification WHERE receiver_user_id BETWEEN 82001 AND 82005")==[original_counts] and hide_count()==3
 assert sql("SELECT event_key,receiver_user_id,ticket_id,state,attempts FROM dispatch_event ORDER BY event_key")==original_event
 assert sql("SELECT TIMESTAMPDIFF(HOUR,repair_completed_at,confirmation_due_at) FROM ticket WHERE id=92012")==['360']
 done('no physical row or Outbox key/state loss; original V10 360h deadline')
 # Additional synthetic 55 readable rows for other isolated receiver; use normal monotonic revisions.
 statements=['START TRANSACTION;']
 for i in range(55):
  n=93100+i;created=3+2*i;read=created+1;key=f'cl:bulk:{i}'
  statements.append(f"INSERT INTO notification(id,receiver_user_id,ticket_id,event_key,event_type,created_at,read_at,created_seq,read_seq) VALUES({n},82003,92013,'{key}','DISPATCH_ASSIGNED',CURRENT_TIMESTAMP(3),CURRENT_TIMESTAMP(3),{created},{read});")
  statements.append(f"INSERT INTO notification_change(receiver_user_id,revision,kind,notice_id,created_at) VALUES(82003,{created},'CREATED',{n},CURRENT_TIMESTAMP(3)),(82003,{read},'READ',{n},CURRENT_TIMESTAMP(3));")
 statements.append("UPDATE notification_feed_state SET current_rev=112 WHERE receiver_user_id=82003;COMMIT;")
 sql('\n'.join(statements))
 paged=feed(other,'?limit=20');assert len(paged['items'])==20 and paged['readCount']==56 and paged['nextPageToken']
 oldpager=paged['nextPageToken']
 total_before=int(sql("SELECT COUNT(*) FROM notification WHERE receiver_user_id BETWEEN 82001 AND 82005")[0])
 allclear=clear(other,paged['snapshotToken']);assert allclear['affected']==56 and allclear['readCount']==0 and allclear['unread']==0 and allclear['cursor']=='168'
 assert int(sql("SELECT COUNT(*) FROM notification WHERE receiver_user_id BETWEEN 82001 AND 82005")[0])==total_before and hide_count()==59
 assert feed(other)['items']==[] and feed(other)['readCount']==0
 stalePage=feed(other,'?limit=20&pageToken='+requests.utils.quote(oldpager,safe=''));assert stalePage['items']==[]
 cur=112;revisions=[];count=0
 while True:
  d=call(other,'GET',BASE+'/changes?after='+str(cur)+'&limit=20&supportsHidden=true')
  assert not d['resetRequired']
  assert all(i['kind']=='HIDDEN' for i in d['items'])
  revisions.extend(int(i['revision']) for i in d['items']);count+=len(d['items']);cur=int(d['nextCursor'])
  if not d['hasMore']:break
 assert count==56 and revisions==list(range(113,169))
 assert call(other,'GET',BASE+'/changes?after=112')['resetRequired'] is True
 assert feed(w1)['unread']==1
 done('56 cross-page bulk clear + 3 delta pages + stale page no revival, physical rows kept',{'cleared':56,'deltaRows':56,'readRowsRetained':True})
except BaseException as e:
 RESULT.append({'name':'uncompleted check','status':'FAIL','errorType':type(e).__name__,'error':str(e)[:500]})
 raise
finally:
 for w in sockets:
  try:w.close()
  except Exception:pass
 proof={'status':'PASS' if all(x['status']=='PASS' for x in RESULT) else 'INCOMPLETE','runAt':datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=8))).isoformat(),
 'isolation':{'mysql':11428,'redis':16428,'appPort':18091,'mode':'DIRECT','syntheticOnly':True,'rabbitConnected':False},
 'jarSha256':hashlib.sha256((P/'app-src/target/repair-server-0.1.0-SNAPSHOT.jar').read_bytes()).hexdigest(),
 'sourceManifestSha256':hashlib.sha256((P/'app-source-sha.json').read_bytes()).hexdigest(),'results':RESULT}
 (P/'clear-system-proof.json').write_text(json.dumps(proof,indent=2),encoding='utf8')

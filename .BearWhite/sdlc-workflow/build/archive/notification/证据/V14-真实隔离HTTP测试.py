import pathlib,json,pymysql,requests,hashlib,io,time
from PIL import Image
T=pathlib.Path(r'C:\temp\repair-completion-v14-it-20261227');C=json.loads((T/'private/credentials.json').read_text());B=json.loads((T/'candidate-final.json').read_text())
db=pymysql.connect(host='127.0.0.1',port=11459,user=C['dbUsername'],password=C['dbPassword'],database='repair_completion_it',autocommit=True,charset='utf8mb4');q=db.cursor()
def sql(x,a=()):q.execute(x,a);return q.fetchall() if q.description else None
assert sql('SELECT @@port,DATABASE()')==((11459,'repair_completion_it'),)
URL='http://127.0.0.1:18201'
def session(uid):
 s=requests.Session();s.trust_env=False;r=s.post(URL+'/api/auth/login',json={'employeeNo':f'20269882{uid:05d}','password':C['loginPassword']},timeout=10);assert r.status_code==200 and r.json()['code']==0,('login',uid,r.status_code);s.headers['Authorization']='Bearer '+r.json()['data']['token'];return s
def req(s,m,p,body=None,expect=200,files=None):
 r=s.request(m,URL+p,json=body,files=files,timeout=15)
 assert r.status_code==expect,(m,p,r.status_code,expect)
 a=r.json()
 if expect==200:assert a['code']==0,(m,p,a.get('code'));return a['data']
 return {'code':a['code'],'status':r.status_code}
def png(rgb):
 b=io.BytesIO();Image.new('RGB',(16,16),rgb).save(b,'PNG');return b.getvalue()
raw=png((40,170,80));raw2=png((10,90,220))
def upload(s,t,v,bytes=raw,expect=200):
 return req(s,'POST',f'/api/worker/tasks/{t}/repair/uploads?version={v}',expect=expect,files={'file':('synthetic-repair.png',bytes,'image/png')})
def complete(s,t,body,expect=200):return req(s,'POST',f'/api/worker/tasks/{t}/complete',body,expect)
def timeline(s,t,worker=False):
 return req(s,'GET',f'/api/worker/tasks/{t}/timeline' if worker else f'/api/tickets/{t}/timeline')
def rounds(s,t,worker=False):
 return [x for x in timeline(s,t,worker) if x['action']=='REPAIR_COMPLETED']
def readfile(s,i,expect=200):
 r=s.get(URL+f'/api/files/{i}',timeout=8);assert r.status_code==expect,(i,r.status_code,expect)
 if expect==200:assert 'no-store' in r.headers.get('Cache-Control','');return r.content
def row(t):return sql('SELECT status,version FROM ticket WHERE id=%s',(t,))[0]
def snapshot(t):
 return {'ticket':sql('SELECT status,version,completed_at,confirmation_due_at FROM ticket WHERE id=%s',(t,)),'logs':sql('SELECT id,action,repair_note FROM ticket_log WHERE ticket_id=%s ORDER BY id',(t,)),'attachments':sql('SELECT id,state,stage,repair_log_id,repair_version FROM file_attachment WHERE ticket_id=%s ORDER BY id',(t,)),'outbox':sql('SELECT event_key,receiver_user_id,state FROM dispatch_event WHERE ticket_id=%s ORDER BY event_key,receiver_user_id',(t,)),'emergency':sql('SELECT id,phase,version,duty_state FROM emergency_case WHERE ticket_id=%s',(t,))}
results=[]
def ok(name,d):results.append({'name':name,'status':'PASS','detail':d});print('PASS',name,flush=True)
w=session(87103);r=session(87101);o=session(87104);other=session(87102);collab=session(87105);admin=session(87106)
# Existing P2 detail/photo and chat data intact; collaborators may read, not upload/complete.
assert readfile(r,97281)==readfile(w,97281)==readfile(r,97282)
assert row(96128)==('ASSIGNED',1)
assert upload(o,96128,1,expect=403)['code']==40301
assert upload(collab,96128,1,expect=403)['code']==40301
assert upload(admin,96128,1,expect=403)['code']==40301
assert upload(w,96128,0,expect=409)['status']==409
assert upload(w,96128,1,b'fake-image',expect=400)['status']==400
first=upload(w,96128,1)['id'];cross=upload(o,96122,1)['id'];expired=upload(w,96128,1)['id'];unused=upload(w,96128,1)['id']
assert readfile(w,first)==raw
readfile(r,first,403);readfile(o,first,403)
sql('UPDATE file_attachment SET expires_at=DATE_SUB(UTC_TIMESTAMP(3),INTERVAL 1 DAY) WHERE id=%s',(expired,))
pre=snapshot(96128)
for ids in ([first,cross],[first,expired],[first,'97281'],[first,'97282'],[first,first],[first,unused,expired,cross]):
 assert complete(w,96128,{'version':1,'repairNote':'Do not persist this failed attempt','photoIds':ids},400)['status']==400
 assert snapshot(96128)==pre
assert complete(w,96128,{'version':1,'repairNote':'x'*501,'photoIds':[first]},400)['status']==400 and snapshot(96128)==pre
ok('scope, invalid uploads, cross-user/ticket/expired/legacy image and duplicate rollback',{'invalidAttempts':7,'allTicketLogPhotoOutboxUnchanged':True})
# First round exact version/payload. Valid original files never repurpose.
body={'version':1,'repairNote':'  Synthetic round one evidence  ','photoIds':[first]}
d=complete(w,96128,body);assert row(96128)==('PENDING_CONFIRM',2)
a=rounds(r,96128);b=rounds(w,96128,True)
assert len(a)==len(b)==1 and a[0]['repairEvidence']==b[0]['repairEvidence']
assert a[0]['repairEvidence']['note']=='Synthetic round one evidence' and [x['id'] for x in a[0]['repairEvidence']['photographs']]==[first]
assert readfile(r,first)==readfile(w,first)==readfile(collab,first)==readfile(admin,first)==raw
readfile(other,first,403)
rstate=sql('SELECT state,stage,repair_log_id,repair_version FROM file_attachment WHERE id=%s',(first,))[0];assert rstate[0:2]==('BOUND','REPAIR') and rstate[2] is not None and rstate[3]==1
assert sql('SELECT state,stage,repair_log_id FROM file_attachment WHERE id IN (97281,97282) ORDER BY id')==(('BOUND','CREATE',None),('BOUND','CHAT',None))
after=snapshot(96128)
assert complete(w,96128,body)['version']==2
assert complete(w,96128,{'version':1})['version']==2
for bad in ({'version':1,'repairNote':'Synthetic round one evidence'},{'version':1,'photoIds':[first]},{'version':1,'repairNote':'','photoIds':[]},{'version':1,'repairNote':'changed','photoIds':[first]}):
 assert complete(w,96128,bad,409)['status']==409
assert row(96128)==('PENDING_CONFIRM',2) and len(rounds(r,96128))==1
ok('first round, exact replay and full evidence comparison',{'repairLog':rstate[2],'firstPhoto':first,'sameTimelineProjection':True,'partialDifferentReplay409':True,'legacyReplayCompatible':True})
# Genuine reporter rework then next round; old pending upload and prior bound photo are not reusable.
rr=req(r,'POST','/api/tickets/96128/rework',{'version':2,'reason':'Synthetic issue still exists'});assert row(96128)==('PROCESSING',3),rr
pre2=snapshot(96128)
for f in (first,unused):
 assert complete(w,96128,{'version':3,'repairNote':'Invalid new round','photoIds':[f]},400)['status']==400
 assert snapshot(96128)==pre2
nextPhoto=upload(w,96128,3,raw2)['id'];second={'version':3,'repairNote':'Synthetic round two evidence','photoIds':[nextPhoto]}
assert complete(w,96128,second)['version']==4 and row(96128)==('PENDING_CONFIRM',4)
x=rounds(r,96128);y=rounds(w,96128,True);assert len(x)==len(y)==2
assert [v['repairEvidence'] for v in x]==[v['repairEvidence'] for v in y]
by={v['repairEvidence']['note']:[p['id'] for p in v['repairEvidence']['photographs']] for v in x}
assert by=={'Synthetic round one evidence':[first],'Synthetic round two evidence':[nextPhoto]}
assert readfile(r,nextPhoto)==raw2 and readfile(r,first)==raw
assert sql('SELECT repair_log_id,repair_version FROM file_attachment WHERE id=%s',(nextPhoto,))[0][1]==3
assert complete(w,96128,body,409)['status']==409
# Confirm latest then revoke historical worker access using exact synthetic relation update.
req(r,'POST','/api/tickets/96128/confirm',{'version':4});assert row(96128)[0]=='COMPLETED'
sql('UPDATE ticket SET assignee_id=87104 WHERE id=96128');sql('DELETE FROM ticket_collaborator WHERE ticket_id=96128')
readfile(w,first,403);readfile(collab,nextPhoto,403);readfile(o,first,200)
req(w,'GET','/api/worker/tasks/96128/timeline',expect=404)
ok('real rework and isolated second completion round, historical worker revocation',{'twoEvidenceRounds':True,'oldRoundTempRejected':True,'oldBoundPhotoRejected':True,'originalLogsRemain':True})
# Legacy version-only path still works, no fabricated evidence object.
assert complete(w,96126,{'version':1})['version']==2 and row(96126)==('PENDING_CONFIRM',2)
legacy=rounds(r,96126)
assert len(legacy)==1 and (legacy[0].get('repairEvidence') is None or legacy[0]['repairEvidence']=={'note':None,'photographs':[]})
ok('old client completion compatible',{'newFieldsAbsent':True,'oneCompleteLog':True})
# True and false alert closure: explicit evidence requires current branch, invalid photo rolls back hazard.
dp=upload(w,96123,1)['id']
beforeAlert=snapshot(96123)
assert complete(w,96123,{'version':1,'repairNote':'Alert no explicit result','photoIds':[dp]},400)['status']==400 and snapshot(96123)==beforeAlert
assert complete(w,96123,{'version':1,'dangerCleared':True,'caseId':'94123','caseVersion':0,'photoIds':[dp]},409)['status']==409 and snapshot(96123)==beforeAlert
assert complete(w,96123,{'version':1,'dangerCleared':True,'caseId':'94123','caseVersion':1,'photoIds':[dp,cross]},400)['status']==400 and snapshot(96123)==beforeAlert
done=complete(w,96123,{'version':1,'dangerCleared':True,'caseId':'94123','caseVersion':1,'repairNote':'Danger cleared','photoIds':[dp]})
assert row(96123)==('PENDING_CONFIRM',2) and sql('SELECT phase,duty_state,active_ticket FROM emergency_case WHERE id=94123')[0]==('RESOLVED','CLOSED',None)
assert rounds(r,96123)[0]['repairEvidence']['photographs'][0]['id']==dp
fd=complete(w,96124,{'version':1,'dangerCleared':False,'caseId':'94124','caseVersion':1,'repairNote':'Danger persists','photoIds':[]})
assert row(96124)==('PENDING_CONFIRM',2)
phase=sql('SELECT phase,duty_state,active_ticket,version FROM emergency_case WHERE id=94124')[0]
assert phase[:3]==('ALERT','CLAIMED',96124) and phase[3]==2
assert sql("SELECT COUNT(*) FROM emergency_log WHERE case_id=94124 AND action='REPAIR_FOLLOWUP'")[0][0]==1
assert rounds(r,96124)[0]['repairEvidence']['note']=='Danger persists'
ok('real danger clear vs follow-up and failed evidence rollback',{'trueCaseResolved':True,'falseCaseRemainsAlert':True,'invalidEvidenceRollback':True})
proof={'status':'PASS','sourceManifestSHA':B['sourceManifestSHA'],'jarSHA':B['jarSHA'],'groups':results,'syntheticOnly':True,'directModeNoProductionMQ':True,'port':18201}
(T/'e2e-v14-proof.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof));db.close()

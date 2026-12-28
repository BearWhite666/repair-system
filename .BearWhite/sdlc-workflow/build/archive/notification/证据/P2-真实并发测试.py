import pathlib,json,pymysql,requests,threading,concurrent.futures,uuid,time,io,hashlib
from PIL import Image
T=pathlib.Path(r'C:\temp\repair-ticket-chat-it-20261227');C=json.loads((T/'private/credentials.json').read_text());B=json.loads((T/'backend-candidate.json').read_text())
db=pymysql.connect(host='127.0.0.1',port=11439,user=C['dbUsername'],password=C['dbPassword'],database='repair_chat_it',autocommit=True);q=db.cursor()
def sql(s,args=()):q.execute(s,args);return q.fetchall()
assert sql('SELECT @@port,DATABASE()')[0]==(11439,'repair_chat_it')
def session(uid,port):
 s=requests.Session();s.trust_env=False;s.base=f'http://127.0.0.1:{port}';r=s.post(s.base+'/api/auth/login',json={'employeeNo':f'20269882{uid:05d}','password':C['loginPassword']},timeout=8);assert r.status_code==200;s.headers['Authorization']='Bearer '+r.json()['data']['token'];return s
r1=session(86101,18101);r2=session(86101,18102);w=session(86103,18102)
base='/api/tickets/96103/chat/'
def call(s,method,p,body=None,files=None):return s.request(method,s.base+base+p,json=body,files=files,timeout=12)
def data(r):assert r.status_code==200 and r.json()['code']==0,(r.status_code,r.json().get('code'));return r.json()['data']
def race(a,b):
 barrier=threading.Barrier(2)
 def run(s,payload):barrier.wait(timeout=4);return call(s,'POST','messages',payload)
 with concurrent.futures.ThreadPoolExecutor(2) as ex:return [f.result() for f in [ex.submit(run,r1,a),ex.submit(run,r2,b)]]
def wait_events(mid,n=1):
 end=time.monotonic()+15
 while time.monotonic()<end:
  states=sql("SELECT state,COUNT(*) FROM dispatch_event WHERE event_key=%s GROUP BY state",('chat:'+mid,))
  if states==(('DELIVERED',n),):return True
  time.sleep(.2)
 raise AssertionError(states)
before=sql('SELECT COUNT(*) FROM ticket_chat_message WHERE ticket_id=96103')[0][0]
same={'clientMessageId':'parallel-same-key','text':'Synthetic concurrent same message'}
a,b=race(same,same);ma,mb=data(a),data(b);assert ma==mb
assert sql("SELECT COUNT(*) FROM ticket_chat_message WHERE ticket_id=96103 AND client_message_id='parallel-same-key'")[0][0]==1
assert wait_events(ma['id'])
assert sql("SELECT COUNT(*) FROM notification WHERE event_key=%s",('chat:'+ma['id'],))[0][0]==1
raw=io.BytesIO();Image.new('RGB',(11,11),(95,35,150)).save(raw,'PNG')
up=data(call(r1,'POST','uploads',files={'file':('concurrent.png',raw.getvalue(),'image/png')}))
f=up['id'];ca,cb=race({'clientMessageId':'race-image-a','imageId':f},{'clientMessageId':'race-image-b','imageId':f})
assert sorted([ca.status_code,cb.status_code])==[200,400],(ca.status_code,cb.status_code)
winner=data(next(x for x in (ca,cb) if x.status_code==200))
assert sql('SELECT COUNT(*) FROM ticket_chat_message WHERE attachment_id=%s',(f,))[0][0]==1
assert sql('SELECT stage,state FROM file_attachment WHERE id=%s',(f,))[0]==('CHAT','BOUND')
assert wait_events(winner['id'])
# Signed old page cannot acknowledge the real subsequently arriving message.
old=data(call(r1,'GET','messages'));oldId=old['items'][-1]['id']
new=data(call(w,'POST','messages',{'clientMessageId':'after-old-read-proof','text':'Synthetic after signed page'}));newId=new['id'];assert int(newId)>int(oldId)
stale=call(r2,'PUT','read',{'throughId':newId,'readToken':old['readToken']});assert stale.status_code==400
read=data(call(r2,'PUT','read',{'throughId':oldId,'readToken':old['readToken']}));assert read['readThrough']==oldId and read['unread']>=1
fresh=data(call(r1,'GET','messages?after='+oldId));assert fresh['items'][0]['id']==newId and fresh['unread']>=1
assert sql('SELECT COUNT(*) FROM ticket_chat_message WHERE ticket_id=96103')[0][0]==before+3
proof={'status':'PASS','sourceManifestSHA':B['sourceManifestSHA'],'jarSHA':B['jarSHA'],'sameKeyConcurrentBothHTTP200OneMessage':True,'sameKeyPerRecipientOutboxAndNotificationOne':True,'sameAttachmentConcurrentOneSuccessOne400':True,'sameAttachmentPhysicalOneBinding':True,'oldReadTokenRefusesActualNewerMessage':True,'signedOldReadLeavesNewUnread':True,'syntheticTicket':96103,'syntheticMessagesAdded':3}
(T/'e2e-chat-concurrency.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof));db.close()

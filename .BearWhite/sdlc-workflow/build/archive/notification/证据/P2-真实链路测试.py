import pathlib,json,hashlib,time,os,requests,websocket,pymysql,uuid,io,secrets
from PIL import Image
T=pathlib.Path(r'C:\temp\repair-ticket-chat-it-20261227');P=T/'private';C=json.loads((P/'credentials.json').read_text());B=json.loads((T/'backend-candidate.json').read_text())
SQL=pymysql.connect(host='127.0.0.1',port=11439,user=C['dbUsername'],password=C['dbPassword'],database='repair_chat_it',autocommit=True,charset='utf8mb4')
Q=SQL.cursor();Q.execute('SELECT @@port,DATABASE()');assert Q.fetchone()==(11439,'repair_chat_it')
def sql(query,args=()):
 Q.execute(query,args);return Q.fetchall() if Q.description else None
def wait(f,t=15):
 stop=time.monotonic()+t
 while time.monotonic()<stop:
  v=f()
  if v:return v
  time.sleep(.2)
 raise AssertionError('timed out awaiting durable effect')
def login(uid,port):
 s=requests.Session();s.trust_env=False;s.base=f'http://127.0.0.1:{port}'
 r=s.post(s.base+'/api/auth/login',json={'employeeNo':f'20269882{uid:05d}','password':C['loginPassword']},timeout=10)
 a=r.json();assert r.status_code==200 and a['code']==0,('login',uid,r.status_code,a['code']);s.headers['Authorization']='Bearer '+a['data']['token'];return s
def req(s,m,path,body=None,expect=200,files=None):
 r=s.request(m,s.base+path,json=body,files=files,timeout=15)
 assert r.status_code==expect,(m,path,r.status_code,expect)
 a=r.json()
 if expect==200:assert a['code']==0,(m,path,a.get('code'));return a['data']
 return {'code':a['code'],'status':r.status_code}
def path(tail='',ticket=96101):return f'/api/tickets/{ticket}/chat/'+tail.lstrip('/')
def send(s,text=None,image=None,key=None,ticket=96101,expect=200):
 d={'clientMessageId':key or str(uuid.uuid4())}
 if text is not None:d['text']=text
 if image is not None:d['imageId']=image
 return req(s,'POST',path('messages',ticket),d,expect)
def messages(s,ticket=96101,suffix=''):return req(s,'GET',path('messages',ticket)+suffix)
def unread(s,ticket=96101):return next((i['unread'] for i in req(s,'GET','/api/chat/unread')['items'] if i['ticketId']==str(ticket)),0)
def read(s,d,through=None,ticket=96101,expect=200):return req(s,'PUT',path('read',ticket),{'throughId':through or d['items'][-1]['id'],'readToken':d['readToken']},expect)
def feed(s):return req(s,'GET','/api/notifications/feed')
def note(s,mid):
 return next((n for n in feed(s)['items'] if n['eventKey']=='chat:'+mid and n['type']=='CHAT_MESSAGE'),None)
def ws(s):
 ticket=req(s,'POST','/api/notifications/ws-ticket')['ticket'];url=s.base.replace('http:','ws:')+'/ws'
 w=websocket.create_connection(url,origin='http://127.0.0.1:12641',timeout=8,http_proxy_host=None)
 w.send(json.dumps({'type':'auth','ticket':ticket}));assert json.loads(w.recv())=={'type':'auth.ok'};return w
def hint(w,typ='chat.changed',timeout=15):
 end=time.monotonic()+timeout;received=[]
 while time.monotonic()<end:
  w.settimeout(max(.1,end-time.monotonic()));a=json.loads(w.recv());received.append(a)
  if a['type']=='chat.changed':assert a=={'type':'chat.changed'}
  if a['type']=='notification.changed':assert set(a)=={'type','revision'} and isinstance(a['revision'],str)
  if a['type']==typ:return a
 raise AssertionError(('expected hint',typ))
def quiet(w,t=.8):
 w.settimeout(t)
 try:a=json.loads(w.recv());raise AssertionError(('unexpected signal to outsider',a.get('type')))
 except websocket.WebSocketTimeoutException:pass
def file(s,fid,expected=200):
 r=s.get(s.base+'/api/files/'+str(fid),timeout=10);assert r.status_code==expected,(fid,r.status_code,expected)
 if expected==200:assert 'no-store' in r.headers.get('Cache-Control','');return r.content
 return None
results=[]
def ok(name,detail):results.append({'name':name,'status':'PASS','details':detail});print('PASS',name,flush=True)
sockets=[]
try:
 reporter=login(86101,18101);reporter2=login(86101,18102);worker=login(86103,18102);collab=login(86104,18101);outsider=login(86105,18102);admin=login(86106,18101);other=login(86102,18102)
 assert req(admin,'GET','/api/chat/unread')=={'enabled':False,'items':[]}
 detail=req(worker,'GET','/api/worker/tasks/96101')
 assert detail['reporterName']=='Chat Reporter A' and detail['chatAvailable'] is True and any(x['id']=='97101' for x in detail['photographs'])
 assert len(req(worker,'GET','/api/worker/tasks/96101/timeline'))>=1
 assert file(worker,97101)==file(collab,97101)==(P/'uploads/chat-it-original-96101').read_bytes()
 for s in (outsider,other,admin):assert req(s,'GET',path('messages'),expect=403)['code']==40301
 assert messages(reporter)['items']==[] and unread(worker)==unread(reporter)==0
 assert feed(worker)['chatEnabled'] is True
 ok('authorized detail and legacy image, chat boundaries, capability',{'workerDetail':True,'originalPhoto':True,'outsiderDenied':True,'adminNoChat':True})
 wr,wr2,ww,wc,wo=ws(reporter),ws(reporter2),ws(worker),ws(collab),ws(outsider);sockets.extend([wr,wr2,ww,wc,wo])
 m=send(reporter,'Synthetic text from reporter',key='p2-chat-text-a');mid=m['id']
 assert m['senderId']=='86101' and m['senderRole']=='REPORTER' and m['text']=='Synthetic text from reporter'
 for w in [wr,wr2,ww,wc]:hint(w)
 quiet(wo)
 nw=wait(lambda:note(worker,mid));nc=wait(lambda:note(collab,mid))
 assert nw['targetKind']=='WORKER_CHAT' and nc['targetKind']=='WORKER_CHAT' and nw['ticketId']=='96101'
 assert note(reporter,mid) is None and note(outsider,mid) is None
 assert unread(worker)==unread(collab)==1 and unread(reporter)==0
 assert sql("SELECT COUNT(*) FROM dispatch_event WHERE event_key=%s AND state='DELIVERED'",('chat:'+mid,))[0][0]==2
 again=send(reporter,'Synthetic text from reporter',key='p2-chat-text-a');assert again==m
 assert send(reporter,'Different retry body',key='p2-chat-text-a',expect=409)['status']==409
 assert sql('SELECT COUNT(*) FROM ticket_chat_message WHERE ticket_id=96101')[0][0]==1
 ok('real two-node text -> Outbox, Rabbit durable notices, private hints, exact retry',{'messageId':mid,'twoRecipients':True,'noSelfOrStray':True,'duplicateOneMessage':True})
 # Same account's read hint across two nodes: reporter2 receives reply after a real disconnect.
 oldpage=messages(worker);assert oldpage['unread']==1 and oldpage['items'][-1]['id']==mid
 wr2.close();sockets.remove(wr2)
 reply=send(worker,'Synthetic reply from worker',key='p2-chat-reply-b');rid=reply['id'];hint(wr)
 assert wait(lambda:note(reporter,rid))['targetKind']=='USER_CHAT'
 assert unread(reporter)==1
 reconnect=ws(reporter2);sockets.append(reconnect)
 delta=messages(reporter2,suffix='?after='+mid);assert [x['id'] for x in delta['items']]==[rid]
 # Read token is bound to account and response, not notification read state.
 assert read(reporter,delta,through=str(int(rid)+9000),expect=400)['status']==400
 assert read(worker,delta,through=rid,expect=400)['status']==400
 fake=dict(delta);fake['readToken']=delta['readToken']+'X';assert read(reporter,fake,through=rid,expect=400)['status']==400
 assert read(reporter,delta,through=rid,ticket=96103,expect=400)['status']==400
 applied=read(reporter,delta);assert applied['unread']==0 and applied['readThrough']==rid
 hint(reconnect);assert unread(reporter2)==0
 assert note(reporter,rid)['readAt'] is None
 assert read(reporter,delta)['readThrough']==rid
 assert unread(worker)==1
 ok('offline HTTP recovery, signed cursor, cross-device read, notice independence',{'replyId':rid,'sameUserOtherNode':True,'noReadThroughBeyondProof':True,'bellReadIndependent':True})
 # Genuine PNG from memory. TEMP only uploader, BOUND after atomic send to current members.
 img=Image.new('RGB',(16,16),(20,120,220));buf=io.BytesIO();img.save(buf,'PNG');raw=buf.getvalue()
 rejected=req(worker,'POST',path('uploads'),expect=400,files={'file':('fake.png',b'not an image','image/png')})
 up=req(worker,'POST',path('uploads'),files={'file':('synthetic.png',raw,'image/png')});fid=up['id']
 assert file(worker,fid)==raw
 file(reporter,fid,403)
 assert send(reporter,'wrong owner',image=fid,key='p2-chat-image-owner',expect=400)['status']==400
 # Use owner with other authorized chat only if available; outsider cannot bind same attachment.
 assert send(worker,image=fid,key='p2-chat-image',ticket=96103,expect=400)['status']==400
 image=send(worker,image=fid,key='p2-chat-image');iid=image['id'];assert image['image']['id']==fid and image['text'] is None
 assert file(reporter,fid)==file(collab,fid)==raw
 file(outsider,fid,403);file(admin,fid,403)
 assert send(worker,image=fid,key='p2-chat-image')==image
 assert send(worker,image=fid,key='p2-chat-image-rebind',expect=400)['status']==400
 assert sql("SELECT state,stage,ticket_id FROM file_attachment WHERE id=%s",(fid,))[0]==('BOUND','CHAT',96101)
 assert wait(lambda:note(reporter,iid))['targetKind']=='USER_CHAT'
 ok('real image upload/atomic bind and authenticated download',{'imageId':fid,'ownerTempOnly':True,'sameTicketOnly':True,'oneBind':True,'payloadSHA':hashlib.sha256(raw).hexdigest()})
 # Legal 3MiB–5MiB actual PNG exercised if feature supports stipulated size.
 data=os.urandom(1150*1050*3);big=Image.frombytes('RGB',(1150,1050),data);bb=io.BytesIO();big.save(bb,'PNG',compress_level=0);legal=bb.getvalue();assert 3*1024*1024<len(legal)<5*1024*1024
 bigUp=req(reporter,'POST',path('uploads'),files={'file':('large.png',legal,'image/png')});assert file(reporter,bigUp['id'])==legal
 oversize=Image.frombytes('RGB',(1450,1250),os.urandom(1450*1250*3));ob=io.BytesIO();oversize.save(ob,'PNG',compress_level=0);tooBig=ob.getvalue();assert len(tooBig)>5*1024*1024
 oversized=reporter.post(reporter.base+path('uploads'),files={'file':('oversize.png',tooBig,'image/png')},timeout=15)
 assert oversized.status_code in (400,413)
 ok('actual 3-5MiB legal image boundary',{'bytes':len(legal),'uploaded':True,'oversizedRejected':True})
 # terminal existing ticket remains readable only; unassigned reporter has no send.
 assert messages(reporter,96104)['canSend'] is False
 assert send(reporter,'terminal',ticket=96104,expect=409)['status']==409
 assert messages(other,96105)['canSend'] is False
 assert send(other,'unassigned',ticket=96105,expect=409)['status']==409
 pending=send(worker,'Pending confirmation still chat',ticket=96103,key='p2-pending-valid');assert pending['senderRole']=='WORKER'
 missing=req(outsider,'GET',path('messages',999999),expect=403);assert missing['code']==40301
 # Simulated reassignment only by owned fixture SQL; HTTP access verifies current relation and old notice redaction.
 sql('UPDATE ticket SET assignee_id=86105 WHERE id=96101');sql('DELETE FROM ticket_collaborator WHERE ticket_id=96101')
 assert req(worker,'GET',path('messages'),expect=403)['code']==40301
 assert req(collab,'GET',path('messages'),expect=403)['code']==40301
 file(worker,fid,403);file(collab,fid,403);file(worker,97101,403)
 hist=messages(outsider);assert set(x['id'] for x in hist['items'])=={mid,rid,iid}
 former=next(n for n in feed(worker)['items'] if n['id']==nw['id'])
 assert former['targetKind']=='NONE' and former['title'] in (None,'') and former['ticketNo'] in (None,'') and former['ticketId'] is None and 'chat:' not in (former['eventKey'] or '')
 assert unread(worker)==0 and unread(collab)==0
 ok('pending/terminal/other scopes, reassignment revokes old history/photo and redacts notice',{'terminalReadOnly':True,'newWorkerHistory':True,'oldWorkerRestricted':True})
 # Preserve original history and prove no unexpected recipient.
 assert sql('SELECT COUNT(*) FROM ticket_chat_message WHERE ticket_id=96101')[0][0]==3
 assert sql("SELECT COUNT(*) FROM dispatch_event WHERE event_key LIKE 'legacy-it-%%' AND state='DELIVERED'")[0][0]==4
 assert sql('SELECT COUNT(*) FROM notification WHERE id BETWEEN 98101 AND 98104')[0][0]==4
 assert sql('SELECT read_seq,deleted_seq FROM notification WHERE id=98101')[0]==(2,3)
 ok('legacy V12 read/dismiss and delivery history preserved',{'legacyNotice4':True,'hiddenGenerationPreserved':True})
 proof={'status':'PASS','sourceManifestSHA':B['sourceManifestSHA'],'jarSHA':B['jarSHA'],'groups':results,'isolatedPorts':[11439,16439,18101,18102],'syntheticOnly':True}
 (T/'e2e-chat-proof.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof))
finally:
 for w in sockets:
  try:w.close()
  except Exception:pass
 SQL.close()

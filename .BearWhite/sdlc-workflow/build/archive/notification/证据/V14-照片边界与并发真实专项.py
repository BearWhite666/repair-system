import pathlib,json,pymysql,requests,threading,concurrent.futures,time,io,os,hashlib
from PIL import Image
T=pathlib.Path(r'C:\temp\repair-v14-boundary-it-20261227');P=T/'private';C=json.loads((P/'creds.json').read_text());B=json.loads((T/'candidate.json').read_text())
db=pymysql.connect(host='127.0.0.1',port=11469,user='root',password=C['dbPassword'],database='repair_v14_boundary_it',autocommit=True);q=db.cursor()
def sql(s,a=()):q.execute(s,a);return q.fetchall() if q.description else None
assert sql('SELECT @@port,DATABASE()')==((11469,'repair_v14_boundary_it'),)
URL='http://127.0.0.1:18211'
def login():
 s=requests.Session();s.trust_env=False;r=s.post(URL+'/api/auth/login',json={'employeeNo':'2026988288122','password':C['loginPassword']},timeout=10);assert r.status_code==200;s.headers['Authorization']='Bearer '+r.json()['data']['token'];return s
a,b=login(),login()
def png(w,h,random=True):
 im=Image.frombytes('RGB',(w,h),os.urandom(w*h*3)) if random else Image.new('RGB',(w,h),(70,120,90))
 out=io.BytesIO();im.save(out,'PNG',compress_level=0 if random else 6);return out.getvalue()
raw=png(18,18,False);legal=png(1300,1250);oversize=png(1450,1250)
assert 3*1024*1024<len(legal)<=5*1024*1024 and len(oversize)>5*1024*1024
def up(s,t,payload=raw):return s.post(URL+f'/api/worker/tasks/{t}/repair/uploads?version=1',files={'file':('boundary.png',payload,'image/png')},timeout=20)
def complete(s,t,d):return s.post(URL+f'/api/worker/tasks/{t}/complete',json=d,timeout=15)
def data(r):assert r.status_code==200 and r.json()['code']==0,(r.status_code,r.json().get('code'));return r.json()['data']
def files():return sorted([x.name for x in (P/'uploads').iterdir() if x.is_file()])
def dbattachments():return sql('SELECT id,ticket_id,state,stage,repair_version,repair_log_id,size_bytes FROM file_attachment ORDER BY id')
def race(fn1,fn2):
 barrier=threading.Barrier(2)
 def run(fn):barrier.wait(timeout=5);return fn()
 with concurrent.futures.ThreadPoolExecutor(2) as e:
  fs=[e.submit(run,fn1),e.submit(run,fn2)];return [f.result() for f in fs]
def assert_one(t,i):
 log=sql("SELECT id FROM ticket_log WHERE ticket_id=%s AND action='REPAIR_COMPLETED'",(t,));assert len(log)==1
 bind=sql("SELECT id,state,stage,repair_log_id,repair_version FROM file_attachment WHERE id=%s",(i,));assert bind==((int(i),'BOUND','REPAIR',log[0][0],1),)
 assert sql("SELECT COUNT(*) FROM dispatch_event WHERE event_key=%s",('repair:'+str(t)+':2',))[0][0]==1
 assert sql('SELECT status,version FROM ticket WHERE id=%s',(t,))==(('PENDING_CONFIRM',2),)
 return log[0][0]
before=files();dbBefore=dbattachments();valid=data(up(a,96221,legal));validId=valid['id']
download=a.get(URL+'/api/files/'+validId,timeout=20);assert download.status_code==200 and download.content==legal
assert len(files())==len(before)+1 and len(dbattachments())==len(dbBefore)+1
filesBefore=files();rowsBefore=dbattachments()
r=up(a,96221,oversize);assert r.status_code in (400,413)
assert files()==filesBefore and dbattachments()==rowsBefore
print('PASS valid',len(legal),'oversize rejected',len(oversize),flush=True)
# same exact body concurrent on one photo
one=data(up(a,96222))['id'];body={'version':1,'repairNote':'Concurrent identical evidence','photoIds':[one]}
r1,r2=race(lambda:complete(a,96222,body),lambda:complete(b,96222,body));assert r1.status_code==r2.status_code==200 and data(r1)==data(r2)
log1=assert_one(96222,one);print('PASS same evidence',log1,flush=True)
# conflicting bodies concurrent on same image: exactly one legitimate write and conflict.
two=data(up(a,96223))['id'];x={'version':1,'repairNote':'Concurrent note A','photoIds':[two]};y={'version':1,'repairNote':'Concurrent note B','photoIds':[two]}
s1,s2=race(lambda:complete(a,96223,x),lambda:complete(b,96223,y));assert sorted([s1.status_code,s2.status_code])==[200,409],(s1.status_code,s2.status_code)
good=x if s1.status_code==200 else y;log2=assert_one(96223,two);assert sql('SELECT repair_note FROM ticket_log WHERE id=%s',(log2,))[0][0]==good['repairNote']
print('PASS conflicting evidence one winner',log2,flush=True)
# racing valid upload vs completion: upload may commit before completion or fail after; after complete older version necessarily fails, never creates bound image.
three=data(up(a,96224))['id'];body3={'version':1,'repairNote':'Concurrent upload boundary','photoIds':[three]}
u,c=race(lambda:up(a,96224),lambda:complete(b,96224,body3));assert c.status_code==200 and u.status_code in (200,409)
log3=assert_one(96224,three)
if u.status_code==200:
 late=data(u)['id'];assert sql("SELECT state,stage,repair_log_id,repair_version FROM file_attachment WHERE id=%s",(late,))==(('TEMP','REPAIR_TEMP',None,1),)
 assert complete(a,96224,{'version':1,'repairNote':'Concurrent upload boundary','photoIds':[three,late]}).status_code==409
rowsBefore=dbattachments();filesBefore=files();assert up(a,96224).status_code==409 and dbattachments()==rowsBefore and files()==filesBefore
assert_one(96224,three)
print('PASS competing upload',u.status_code,'stale version rejected',flush=True)
proof={'status':'PASS','sourceManifestSHA':B['sourceManifestSHA'],'jarSHA':B['jarSHA'],'legalPNGBytes':len(legal),'legalUploadAndDownloadExact':True,'legalSha256':hashlib.sha256(legal).hexdigest(),'oversizePNGBytes':len(oversize),'oversizeHttpStatus':r.status_code,'oversizeNoNewDbRowOrFile':True,'sameEvidenceRaceBothHTTP200OneLogBindingAndOutbox':True,'differentEvidenceRaceExactly200And409OneLogBindingAndOutbox':True,'uploadConcurrentCompletionStatus':u.status_code,'completedVersionUpload409AndNoNewDbRowOrFile':True,'competingUploadNeverBoundToCompletedRound':True,'syntheticOnly':True,'directNoProductionMQ':True,'isolatedPort':18211}
(T/'boundary-concurrency-proof.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof));db.close()

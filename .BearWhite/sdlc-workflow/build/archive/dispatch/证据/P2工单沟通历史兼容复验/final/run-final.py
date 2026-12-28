from pathlib import Path
import os,json,hashlib,subprocess,urllib.request,time,socket,concurrent.futures
root=Path(r'C:\Development\Projects\repair-system');web=root/'repair-web';ev=Path(__file__).resolve().parent
with socket.socket() as sock:sock.settimeout(.3);assert sock.connect_ex(('127.0.0.1',5205))!=0,'port occupied'
env=os.environ.copy();env.update({'VITE_API_TARGET':'http://127.0.0.1:1','VITE_NOTIFICATION_API_TARGET':'http://127.0.0.1:1','VITE_NOTIFICATION_ALLOW_ACTIVE':'false','WORKER_HISTORY_ORIGIN':'http://127.0.0.1:5205','WORKER_HISTORY_OUT':str(ev),'VIEW_HISTORICAL_ORIGIN':'http://127.0.0.1:5205','VIEW_HISTORICAL_OUT':str(ev),'E2E_BASE_URL':'http://127.0.0.1:5205','UI_EVIDENCE_ORIGIN':'http://127.0.0.1:5205','UI_EVIDENCE_RUN':'P2-chat-legacy-v12-final-20261227','UI_EVIDENCE_REPORT':'P2工单沟通-最终历史浏览器.json','CI':''})
for var,s in [('DISPATCH_SHOTS','dispatch'),('DISPATCH_NOTICE_SHOTS','notice'),('DISPATCH_EMPTY_SHOTS','dispatch-empty'),('DISPATCH_HISTORY_SHOTS','dispatch-history'),('REPORT_SHOTS','report'),('PROGRESS_SHOTS','progress'),('ACCEPTANCE_SHOTS','acceptance'),('EMERGENCY_SHOTS','emergency'),('EMERGENCY_MATRIX_SHOTS','emergency-matrix'),('EMERGENCY_REVIEW_SHOTS','emergency-review'),('EMERGENCY_TIMELINE_SHOTS','emergency-timeline')]:
 folder=ev/s;folder.mkdir(exist_ok=True);env[var]=str(folder)
paths=set()
for m in ['auth','category','users','progress','report','dispatch']:
 d=json.loads((root/f'.BearWhite/sdlc-workflow/build/archive/{m}/证据/UI验收.json').read_text(encoding='utf8'));paths.update(x['path'] for x in d['sources'])
def hashall():return {x:hashlib.sha256((root/x).read_bytes()).hexdigest() for x in sorted(paths) if (root/x).is_file()}
(ev/'source-before.json').write_text(json.dumps(hashall(),ensure_ascii=False,indent=2),encoding='utf8')
vo=(ev/'vite.stdout.log').open('wb');ve=(ev/'vite.stderr.log').open('wb');vite=subprocess.Popen(['node',str(web/'node_modules/vite/bin/vite.js'),'--config',r'C:/temp/repair-p2-historical-isolated-vite.ts','--host','127.0.0.1','--port','5205','--strictPort'],cwd=web,env=env,stdout=vo,stderr=ve,creationflags=subprocess.CREATE_NO_WINDOW)
results={}
try:
 for _ in range(100):
  if vite.poll() is not None:raise RuntimeError('vite early exit')
  try:
   if urllib.request.urlopen('http://127.0.0.1:5205',timeout=1).status==200:break
  except Exception:time.sleep(.3)
 else:raise RuntimeError('vite not started')
 def run(name,args,cwd,extra_env=None):
  a=env.copy();a.update(extra_env or {});start=time.time();print('start',name,flush=True)
  with (ev/(name+'.log')).open('wb') as out:
   pr=subprocess.run(args,cwd=cwd,env=a,stdout=out,stderr=subprocess.STDOUT,timeout=700,creationflags=subprocess.CREATE_NO_WINDOW)
  print('done',name,pr.returncode,flush=True);return name,{'exitCode':pr.returncode,'seconds':round(time.time()-start,2)}
 cli=str(web/'node_modules/@playwright/test/cli.js')
 jobs=[('legacy-v12-chat',['node',str(ev/'legacy-v12-chat-capability.mjs')],root,None),('role-matrix',['node',str(ev/'historical-role-shell.mjs')],root,None),('view-mark',['node',str(ev/'view-mark-compat.mjs')],root,None),('role-collector',['node','scripts/collect-role-workspace-evidence.mjs'],root,{'UI_EVIDENCE_REPORT':'P2工单沟通-最终历史角色浏览器.json'}),('dispatch',['node',cli,'test','e2e/dispatch.spec.ts','--workers=1','--output',str(ev/'dispatch-run'),'--reporter=json'],web,{'PLAYWRIGHT_JSON_OUTPUT_FILE':str(ev/'dispatch.json')}),('production',['node',cli,'test','e2e/production-emergency.spec.ts','--workers=1','--output',str(ev/'production-run'),'--reporter=json'],web,{'PLAYWRIGHT_JSON_OUTPUT_FILE':str(ev/'production.json')}),('report-progress',['node',cli,'test','e2e/report.spec.ts','e2e/progress.spec.ts','--workers=1','--output',str(ev/'report-run'),'--reporter=json'],web,{'PLAYWRIGHT_JSON_OUTPUT_FILE':str(ev/'report-progress.json')}),('users',['node',cli,'test','e2e/users.spec.ts','--workers=1','--output',str(ev/'users-run'),'--reporter=json'],web,{'PLAYWRIGHT_JSON_OUTPUT_FILE':str(ev/'users.json')})]
 with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
  for f in concurrent.futures.as_completed(pool.submit(run,*job) for job in jobs):
   try:name,res=f.result();results[name]=res
   except Exception as e:results[str(len(results))]={'error':repr(e)}
   (ev/'execution-summary.json').write_text(json.dumps(results,ensure_ascii=False,indent=2),encoding='utf8')
finally:
 vite.terminate();vite.wait(timeout=15);Path(r'C:/temp/repair-p2-historical-isolated-vite.ts').unlink(missing_ok=True);vo.close();ve.close();(ev/'source-after.json').write_text(json.dumps(hashall(),ensure_ascii=False,indent=2),encoding='utf8');print('own isolated Vite stopped',vite.pid,flush=True)

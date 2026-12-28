import fs from 'node:fs';import path from 'node:path';import {createHash} from 'node:crypto';import {createRequire} from 'node:module';
const root=process.cwd(),origin=process.env.WORKER_HISTORY_ORIGIN,out=process.env.WORKER_HISTORY_OUT
if(origin!=='http://127.0.0.1:5203'||!out)throw Error('isolated origin required')
const {chromium,expect}=createRequire(path.resolve('repair-web/package.json'))('@playwright/test');const browser=await chromium.launch({channel:'msedge'});const results=[];let failures=0
const subjects=[
 {label:'worker-landing',roles:['WORKER'],cap:true,start:'/',expected:'/worker/tasks',workspace:'worker',menuDuty:true,width:1440},
 {label:'worker-no-duty',roles:['WORKER'],cap:false,start:'/worker/tasks',expected:'/worker/tasks',workspace:'worker',menuDuty:false,width:1440},
 {label:'worker-cap-error',roles:['WORKER'],cap:'error',start:'/worker/tasks',expected:'/worker/tasks',workspace:'worker',menuDuty:false,width:390},
 {label:'worker-duty-deeplink',roles:['WORKER'],cap:true,start:'/duty/emergencies?event=88',expected:'/duty/emergencies',workspace:'worker',menuDuty:true,width:390},
 {label:'worker-duty-noauth',roles:['WORKER'],cap:false,start:'/duty/emergencies?event=88',expected:'/worker/tasks',workspace:'worker',menuDuty:false,width:1440},
 {label:'worker-duty-failed-cap',roles:['WORKER'],cap:'error',start:'/duty/emergencies?event=88',expected:'/worker/tasks',workspace:'worker',menuDuty:false,width:320},
 {label:'worker-admin-forbidden',roles:['WORKER'],cap:true,start:'/admin/categories',expected:'/worker/tasks',workspace:'worker',menuDuty:true,width:768},
 {label:'admin-landing',roles:['ADMIN'],cap:true,start:'/',expected:'/admin/categories',workspace:'admin',width:1440},
 {label:'admin-worker-denied',roles:['ADMIN'],cap:true,start:'/worker/tasks?ticket=77',expected:'/admin/categories',workspace:'admin',width:390},
 {label:'admin-duty-denied',roles:['ADMIN'],cap:true,start:'/duty/emergencies?event=88',expected:'/admin/categories',workspace:'admin',width:1440},
 {label:'dual-landing',roles:['ADMIN','WORKER'],cap:true,start:'/',expected:'/admin/categories',workspace:'admin',width:1440},
 {label:'dual-worker-context',roles:['ADMIN','WORKER'],cap:true,start:'/worker/tasks?ticket=77',expected:'/worker/tasks',workspace:'worker',menuDuty:true,width:1440},
 {label:'dual-duty-context',roles:['ADMIN','WORKER'],cap:true,start:'/duty/emergencies?event=88',expected:'/duty/emergencies',workspace:'worker',menuDuty:true,width:390},
 {label:'reporter-landing',roles:['REPORTER'],cap:false,start:'/',expected:'/user/home',workspace:'reporter',width:1440},
 {label:'reporter-worker-denied',roles:['REPORTER'],cap:true,start:'/worker/tasks?ticket=77',expected:'/user/home',workspace:'reporter',width:390},
 {label:'reporter-duty-denied',roles:['REPORTER'],cap:true,start:'/duty/emergencies?event=88',expected:'/user/home',workspace:'reporter',width:1440},
]
const row={id:'77',ticketNo:'RP-SHELL-77',title:'独立维修任务',building:'教学楼A栋',room:'301',categoryId:'11',categoryName:'水电',category:'水电',status:'ASSIGNED',priority:'NORMAL',version:1,createdAt:'2026-12-27T09:20:00Z',description:'合成任务详情'}
const stamp='2026-12-27T09:30:00Z',incident={id:'88',ticket:'77',phase:'REVIEW',summary:'独立值班险情',dutyState:'CLAIMED',primaryId:'700',backup:null,owner:'700',claimant:'700',level:1,deadline:null,version:1,notificationFailed:false,actions:[]}
const write=()=>fs.writeFileSync(path.join(out,'historical-role-shell.json'),JSON.stringify({scope:'isolated real Edge, all HTTP/WS synthetic, no production; role/routing/navigation ownership and old admin/reporter surfaces',origin,browser:browser.version(),results},null,2)+'\n')
try{for(const t of subjects){const ctx=await browser.newContext({viewport:{width:t.width,height:940},reducedMotion:'reduce'}),page=await ctx.newPage();let requests=[],login=false,ws=false;const rec={...t,passed:false,shots:[]}
 await ctx.addInitScript(()=>{localStorage.setItem('bx_token','synthetic-worker-shared-shell');localStorage.setItem('bx_theme','light')})
 await ctx.route('**/*',r=>new URL(r.request().url()).origin===origin?r.fallback():r.abort())
 await page.routeWebSocket(u=>u.pathname==='/ws',s=>s.onMessage(raw=>{if(JSON.parse(String(raw)).type==='auth'){ws=true;s.send(JSON.stringify({type:'auth.ok'}))}}))
 await page.route(u=>u.pathname.startsWith('/api/'),r=>{const q=r.request(),u=new URL(q.url()),a=u.pathname,m=q.method(),ok=data=>r.fulfill({json:{code:0,data}});requests.push({path:a,method:m});
 if(a==='/api/auth/me')return ok({id:700,username:'isolated-role',displayName:'独立合成角色',roles:t.roles,permissions:[],mustChangePassword:false});
 if(a==='/api/emergencies/capability')return t.cap==='error'?r.fulfill({status:503,json:{code:50301,message:'独立能力暂不可用'}}):ok({mode:'PRODUCTION',available:true,canManage:t.roles.includes('ADMIN'),canDuty:t.cap,canReport:t.roles.includes('REPORTER'),manualReview:true});
 if(a==='/api/notifications/feed'){const n=t.workspace==='worker'?{type:'DISPATCH_ASSIGNED',targetKind:'WORKER_TASK'}:t.workspace==='admin'?{type:'DISPATCH_PENDING',targetKind:'ADMIN_DISPATCH'}:{type:'REPAIR_COMPLETED',targetKind:'USER_ORDER'};return ok({items:[{id:'601',eventKey:'role:notice',...n,ticketId:'77',ticketNo:'RP-SHELL-77',title:'独立历史通知',readAt:null,createdAt:stamp,createdSeq:'1'}],unread:1,readCount:0,cursor:'1',snapshotToken:'scope-synthetic',nextPageToken:null,dismissalEnabled:true,readGenerationEnabled:true})}
 if(a==='/api/notifications/ws-ticket')return ok({ticket:'isolated-ws',expiresIn:30}); if(a==='/api/notifications/changes')return ok({items:[],unread:1,readCount:0,nextCursor:'1',hasMore:false,resetRequired:false});
 if(a==='/api/admin/users/imports')return ok({items:[{id:'isolated-import',status:'COMPLETE',success:2,failed:0,createdAt:stamp}],total:1,page:1,size:15});
 if(a==='/api/worker/me/duty')return ok({configured:true,onDuty:true,version:1,maxLoad:5});
 if(a==='/api/worker/tasks'||a==='/api/tickets')return ok({categories:[],result:{items:[row],total:1,page:1,size:10}});
 if(a==='/api/worker/tasks/77'||a==='/api/tickets/77')return ok(row);if(a.endsWith('/timeline'))return ok([]);
 if(a==='/api/worker/me/emergencies'||a==='/api/admin/emergencies')return ok([incident]);if(a==='/api/admin/emergencies/88')return ok({incident,descriptions:['合成详情'],ticket:row,history:[],receipts:[],serverTime:stamp});
 if(a==='/api/admin/categories')return ok({items:[{id:'11',name:'水电',sortOrder:1,status:'ENABLED',version:1}],total:1,page:1,size:15});
 if(a==='/api/auth/logout')return ok(null);
 if(a==='/api/notifications'||a==='/api/admin/emergencies/notifications')return ok({items:[],unread:0});
 return r.fulfill({status:404,json:{code:40401,message:'未配置独立合成接口'}})})
 const snap=async(tag)=>{const f=path.join(out,'role-screens',t.label+'-'+tag+'.png');fs.mkdirSync(path.dirname(f),{recursive:true});await page.screenshot({path:f,fullPage:true,animations:'disabled'});rec.shots.push({tag,path:path.relative(root,f).replaceAll('\\','/'),sha256:createHash('sha256').update(fs.readFileSync(f)).digest('hex')})}
 try{await page.goto(origin+t.start);await expect.poll(()=>new URL(page.url()).pathname).toBe(t.expected);const bell=page.getByRole('button',{name:/^通知[，,]?/});await expect(bell).toHaveCount(1);await expect(bell).toHaveAccessibleName('通知，1 条未读');await expect.poll(()=>ws).toBe(true)
 const side=page.locator('#admin-sidebar'); if(t.workspace==='worker'){
  await expect(side).toBeVisible();const nav=side.getByRole('navigation',{name:'维修导航'});await expect(nav.getByRole('link',{name:'我的任务'})).toHaveCount(1);await expect(nav.getByRole('link',{name:'险情值班'})).toHaveCount(t.menuDuty?1:0);await expect(nav.getByRole('link',{name:'故障分类'})).toHaveCount(0);await expect(nav.getByRole('link',{name:'用户管理'})).toHaveCount(0);await expect(nav.getByRole('link',{name:'派单管理'})).toHaveCount(0);
  if(t.width===1440)expect(Math.round((await side.boundingBox()).width)).toBe(236);else if(t.width<768){await page.getByRole('button',{name:'打开导航'}).click();const drawer=page.getByRole('navigation',{name:'移动端维修导航'});await expect(drawer.getByRole('link',{name:'我的任务'})).toBeVisible();await expect(drawer.getByRole('link',{name:'险情值班'})).toHaveCount(t.menuDuty?1:0);await snap('drawer');await page.keyboard.press('Escape');await expect(drawer).not.toBeVisible()}
 }else if(t.workspace==='admin'){await expect(side).toBeVisible();const nav=side.getByRole('navigation',{name:'管理导航'});await expect(nav.getByRole('link',{name:'故障分类'})).toHaveCount(1);await expect(nav.getByRole('link',{name:'我的任务'})).toHaveCount(0)}else await expect(side).toHaveCount(0);
 await snap('workspace');await bell.click();const dialog=page.getByRole('dialog',{name:'通知'});await expect(dialog).toBeVisible();await expect(dialog.locator('[data-notice-id="601"]')).toBeVisible();if(t.workspace==='admin')await expect(dialog.locator('[data-import-id="isolated-import"]')).toBeVisible();else await expect(dialog.locator('[data-import-id]')).toHaveCount(0);await snap('notification');await page.keyboard.press('Escape');await expect(dialog).not.toBeVisible();
 expect(requests.some(x=>x.path.startsWith('/api/admin/users/imports'))).toBe(t.workspace==='admin');expect(requests.some(x=>x.method==='PUT'||x.method==='DELETE'||x.path.endsWith('/complete')||x.path.endsWith('/read'))).toBe(false)
 if(t.start.includes('/duty')&&t.expected!=='/duty/emergencies')expect(requests.some(x=>x.path==='/api/admin/emergencies/88')).toBe(false);
 if(t.workspace!=='worker')expect(requests.some(x=>x.path==='/api/worker/tasks/77')).toBe(false);
 rec.geometry=await page.evaluate(()=>({viewport:innerWidth,document:document.documentElement.scrollWidth}));expect(rec.geometry.document).toBeLessThanOrEqual(rec.geometry.viewport);rec.passed=true
 }catch(err){failures++;rec.error=String(err);await snap('failure').catch(()=>{})}finally{rec.requests=requests;results.push(rec);write();await ctx.close()}
 }}finally{await browser.close()};console.log(`historical role shell: ${results.length-failures}/${results.length}`);if(failures)process.exitCode=1

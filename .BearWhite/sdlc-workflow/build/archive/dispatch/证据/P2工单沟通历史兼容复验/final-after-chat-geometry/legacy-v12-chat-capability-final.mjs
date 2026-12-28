import fs from 'node:fs'
import path from 'node:path'
import { createHash } from 'node:crypto'
import { createRequire } from 'node:module'
const root=process.cwd(), out=process.env.VIEW_HISTORICAL_OUT, origin=process.env.VIEW_HISTORICAL_ORIGIN
if(!out||origin!=='http://127.0.0.1:5206') throw Error('isolated origin required')
const {chromium,expect}=createRequire(path.resolve('repair-web/package.json'))('@playwright/test')
const entries=[{route:'/admin/dispatch',role:'ADMIN',name:'ADMIN_DISPATCH',type:'DISPATCH_PENDING',api:'/api/admin/dispatch/queue/77',query:/\/admin\/dispatch\?ticket=77/},
 {route:'/worker/tasks',role:'WORKER',name:'WORKER_TASK',type:'DISPATCH_ASSIGNED',api:'/api/worker/tasks/77',query:/\/worker\/tasks\?ticket=77/},
 {route:'/user/orders',role:'REPORTER',name:'USER_ORDER',type:'REPAIR_COMPLETED',api:'/api/tickets/77',query:/\/user\/orders\/77/},
 {route:'/duty/emergencies',role:'WORKER',name:'EMERGENCY_CASE',type:'EMERGENCY_SUPPLEMENT',api:'/api/admin/emergencies/88',query:/\/duty\/emergencies\?event=88/},
 {route:'/admin/categories',role:'ADMIN',name:'ADMIN_DISPATCH',type:'DISPATCH_PENDING',api:'/api/admin/dispatch/queue/77',query:/\/admin\/dispatch\?ticket=77/},
 {route:'/user/messages',role:'REPORTER',name:'USER_ORDER',type:'REPAIR_COMPLETED',api:'/api/tickets/77',query:/\/user\/orders\/77/},
 {route:'/admin/emergencies',role:'ADMIN',name:'EMERGENCY_CASE',type:'EMERGENCY_SUPPLEMENT',api:'/api/admin/emergencies/88',query:/\/admin\/emergencies\?event=88/}]
// No live traffic; each case owns all API and socket responses.
const browser=await chromium.launch({channel:'msedge'});const results=[];let fails=0
const sha=p=>createHash('sha256').update(fs.readFileSync(p)).digest('hex')
const write=()=>fs.writeFileSync(path.join(out,'legacy-v12-chat-capability-final.json'),JSON.stringify({browser:browser.version(),origin,scope:'current V12 read/clear capability but absent chatEnabled AND chatAvailable; old ordinary notice navigates, preserves auto-read, forged chat query fails closed; fresh 4 widths, isolated all requests',results},null,2)+'\n')
const row={id:'77',ticketNo:'RP-VIEW-77',title:'来自通知第77号真实合成详情',building:'教学楼A栋',room:'301',categoryId:'11',categoryName:'水电',category:'水电',reason:'WAITING',status:'ASSIGNED',priority:'NORMAL',version:1,createdAt:'2026-12-27T09:20:00Z',description:'合成测试详情'}
const unrelated={...row,id:'19',title:'无关列表首行'};const stamp='2026-12-27T09:30:00Z'
try{
 for(const e of entries.filter(e=>['/worker/tasks','/user/orders'].includes(e.route))) for(const mode of ['new-success']) for(const width of [1440,768,390,320]){
  const ctx=await browser.newContext({viewport:{width,height:950},reducedMotion:'reduce'}),page=await ctx.newPage();
  let marked=false,api=[],auth=false,rev=2,changes=[],socket,detailHits=0,readHits=0,readBeforeDetails=false
  const capable=mode.startsWith('new-'),v12=mode!=='V11',notice={id:'601',eventKey:'view:601',type:e.type,targetKind:e.name,ticketId:'77',ticketNo:'RP-VIEW-77',caseId:e.name==='EMERGENCY_CASE'?'88':null,title:'合成当前未读通知',readAt:null,createdAt:stamp,createdSeq:'2'}
  const historical={...notice,id:'602',eventKey:'view:602',createdSeq:'1',readAt:stamp,title:'合成原已读通知'}
  const feed=()=>({items:[{...notice,readAt:marked?stamp:null},historical],unread:marked?0:1,cursor:String(rev),snapshotToken:'snap-'+rev,nextPageToken:null,...(v12?{dismissalEnabled:true,readCount:marked?2:1}:{}),...(capable?{readGenerationEnabled:true}:{})})
  await ctx.addInitScript(()=>localStorage.setItem('bx_token','synthetic-worker-view-compat-5206'))
  await ctx.route('**/*',async r=>new URL(r.request().url()).origin===origin?r.fallback():r.abort())
  await page.routeWebSocket(u=>u.pathname==='/ws',ws=>{socket=ws;ws.onMessage(raw=>{if(JSON.parse(String(raw)).type==='auth'){auth=true;ws.send(JSON.stringify({type:'auth.ok'}))}})})
  await page.route(u=>u.pathname.startsWith('/api/'),async r=>{
    const q=r.request(),u=new URL(q.url()),a=u.pathname,method=q.method(), ok=data=>r.fulfill({json:{code:0,data}})
    api.push({path:a,method,createdSeq:u.searchParams.get('createdSeq')})
    if(a==='/api/auth/me')return ok({id:700,username:'fixture',displayName:'合成账号',roles:[e.role],permissions:[],mustChangePassword:false})
    if(a==='/api/notifications/feed')return ok(feed())
    if(a==='/api/notifications/ws-ticket')return ok({ticket:'view-isolated-one-time',expiresIn:30})
    if(a==='/api/notifications/changes')return ok({items:changes.filter(c=>Number(c.revision)>Number(u.searchParams.get('after'))),unread:marked?0:1,nextCursor:String(rev),hasMore:false,resetRequired:false,...(v12?{readCount:marked?2:1}:{})})
    if(a==='/api/notifications/601/read'&&method==='PUT'){
      readHits++;readBeforeDetails=detailHits===0;
      if(!capable||u.searchParams.get('createdSeq')!=='2')return r.fulfill({status:400,json:{code:40001,message:'unexpected synthetic generation'}})
      if(mode==='new-mark-fail')return r.fulfill({status:503,json:{code:50301,message:'synthetic mark failure'}})
      marked=true;changes.push({kind:'READ',notice:{...notice,readAt:stamp},noticeId:'601',revision:String(++rev),readThroughSeq:null});socket?.send(JSON.stringify({type:'notification.changed',revision:String(rev)}));return ok({read:true})
    }
    if(a===e.api){detailHits++;if(mode==='new-denied')return r.fulfill({status:403,json:{code:40301,message:'合成拒绝查看',reason:'TARGET_UNAVAILABLE'}})
      if(e.name==='EMERGENCY_CASE')return ok({incident:{id:'88',ticket:'77',phase:'REVIEW',summary:'合成险情详情',dutyState:'CLAIMED',primaryId:'700',backup:null,owner:'700',claimant:'700',level:1,deadline:null,version:1,notificationFailed:false,actions:[]},descriptions:['真实合成险情详情'],ticket:row,history:[],receipts:[],serverTime:stamp})
      return ok(row)}
    if(a.endsWith('/timeline'))return ok([])
    if(a.endsWith('/dispatch-candidates'))return ok({items:[],version:1,reason:'NO_CANDIDATE'})
    if(a==='/api/admin/dispatch/queue')return ok({items:[unrelated],total:1,page:1,size:15})
    if(a==='/api/worker/tasks'||a==='/api/tickets')return ok({result:{items:[unrelated],total:1,page:1,size:10},categories:[]})
    if(a==='/api/admin/users/imports')return ok({items:[{id:'import-isolated',status:'COMPLETE',success:2,failed:0,createdAt:'2026-12-27T08:00:00Z'}],total:1,page:1,size:15})
    if(a==='/api/emergencies/capability')return ok({mode:'PRODUCTION',available:true,canManage:e.role==='ADMIN',canDuty:e.role==='WORKER',canReport:e.role==='REPORTER',manualReview:true})
    if(a==='/api/worker/me/duty')return ok({configured:true,onDuty:true,version:1,maxLoad:5})
    if(a==='/api/admin/emergencies'||a==='/api/worker/me/emergencies'||a==='/api/admin/dispatch/history')return ok([])
    if(a==='/api/admin/categories')return ok({items:[],total:0,page:1,size:15})
    if(a==='/api/admin/dispatch/workers')return ok({items:[],total:0,categories:[],buildings:[]})
    return r.fulfill({status:404,json:{code:40401,message:'isolated unset mock endpoint'}})
  })
  const rec={route:e.route,role:e.role,mode,width,passed:false,captures:[]}, label=e.route.slice(1).replaceAll('/','-')+'-legacy-chat-'+width
  const capture=async at=>{let f=path.join(out,'legacy-capability-screens',label+'-'+at+'.png');fs.mkdirSync(path.dirname(f),{recursive:true});await page.screenshot({path:f,fullPage:true,animations:'disabled'});rec.captures.push({stage:at,path:path.relative(root,f).replaceAll('\\','/'),sha256:sha(f)})}
  try{
   await page.goto(origin+e.route); const bell=page.getByRole('button',{name:/^通知[，,]?/});await expect(bell).toHaveAccessibleName('通知，1 条未读'); const modal=page.getByRole('dialog',{name:'通知'});
   if(e.route!=='/user/messages')await bell.click();else await expect(page).toHaveURL(/\/user\/home\?notifications=open$/)
   await expect(modal).toBeVisible(); await expect(modal.locator('[data-notice-id="601"]')).toBeVisible(); expect(readHits).toBe(0); await expect.poll(()=>auth).toBe(true)
   await capture('open');const one=modal.locator('[data-notice-id="601"]'); await one.getByRole('link').click();await expect(page).toHaveURL(e.query);await expect.poll(()=>detailHits).toBeGreaterThan(0)
   if(mode==='new-success'||mode==='new-mark-fail')await expect.poll(()=>readHits).toBe(1);else await page.waitForTimeout(350)
   expect(readBeforeDetails).toBe(false);if(mode==='new-success' && e.name==='ADMIN_DISPATCH' && width===390){await capture('target-before-back');await page.getByText('返回待派单',{exact:true}).click();await expect(bell).toBeVisible()}if(mode==='new-success'){await expect(bell).toHaveAccessibleName('通知');expect(marked).toBe(true)}else{await expect(bell).toHaveAccessibleName('通知，1 条未读');expect(marked).toBe(false);if(mode!=='new-mark-fail')expect(readHits).toBe(0)}
   await expect(modal).not.toBeVisible(); await capture('target');await bell.click();await expect(modal).toBeVisible();await expect(modal.locator('[data-notice-id="601"]')).toBeVisible();await expect(modal.locator('[data-notice-id="602"] .notice-read')).toBeVisible();if(mode==='new-success')await expect(modal.locator('[data-notice-id="601"] .notice-read')).toBeVisible();else await expect(modal.locator('[data-notice-id="601"] .notice-mark')).toBeVisible();await capture('reopen');
   const reads=api.filter(x=>x.path.endsWith('/read')&&x.method==='PUT'); expect(reads.every(x=>x.createdSeq==='2')).toBe(true);expect(api.every(x=>!/\/chat(?:\/|$)/.test(x.path))).toBe(true);const chatLabel=e.role==='WORKER'?'联系报修人':'联系维修工'; await expect(page.getByRole('button',{name:chatLabel,exact:false})).toHaveCount(0);await page.keyboard.press('Escape');await expect(modal).not.toBeVisible();
   const forged=e.role==='WORKER'?'/worker/tasks?ticket=77&chat=1':'/user/orders/77?chat=1';const d0=detailHits;await page.goto(origin+forged);await expect.poll(()=>detailHits).toBeGreaterThan(d0);await expect(page.getByRole('region',{name:'工单详情'}).getByRole('heading',{name:row.title,exact:true})).toBeVisible();
   await expect(page.getByRole('button',{name:chatLabel,exact:false})).toHaveCount(0);await expect(page.getByRole('button',{name:/^发送$/})).toHaveCount(0);expect(api.every(x=>!/\/chat(?:\/|$)/.test(x.path))).toBe(true);await capture('forged-query-guard');rec.passed=true
  }catch(err){fails++;rec.error=String(err);await capture('failure').catch(()=>{})}finally{rec.api=api;rec.detailHits=detailHits;rec.readHits=readHits;rec.marked=marked;results.push(rec);write();await ctx.close()}
 }
}finally{await browser.close()}
console.log(`view mark compatibility ${results.length-fails}/${results.length}`);if(fails)process.exitCode=1

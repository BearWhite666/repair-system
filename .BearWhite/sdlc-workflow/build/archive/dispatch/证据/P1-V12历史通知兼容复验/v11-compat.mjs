import fs from 'node:fs'
import path from 'node:path'
import { createHash } from 'node:crypto'
import { createRequire } from 'node:module'
const root=process.cwd(), here=path.dirname(new URL(import.meta.url).pathname.replace(/^\/(\w:)/,'$1'))
const out=process.env.V12_HISTORICAL_OUT
if(!out || process.env.V12_HISTORICAL_ORIGIN!=='http://127.0.0.1:5201') throw Error('Isolated origin required')
const origin=process.env.V12_HISTORICAL_ORIGIN
const {chromium,expect}=createRequire(path.resolve('repair-web/package.json'))('@playwright/test')
const subjects=[
 ['/admin/dispatch','ADMIN',[1440,768,390,320]], ['/worker/tasks','WORKER',[1440,768,390,320]],
 ['/user/home','REPORTER',[1440,768,390,320]], ['/user/messages','REPORTER',[1440,390]],
 ['/user/orders','REPORTER',[1440,390]], ['/user/report','REPORTER',[390]],
 ['/admin/categories','ADMIN',[1440,390]], ['/admin/users','ADMIN',[1440,390]],
 ['/admin/users/import','ADMIN',[390]], ['/admin/emergencies','ADMIN',[390]], ['/duty/emergencies','WORKER',[390]],
]
const browser=await chromium.launch({channel:'msedge'}); const results=[]; let fails=0
const sha=p=>createHash('sha256').update(fs.readFileSync(p)).digest('hex')
const write=()=>fs.writeFileSync(path.join(out,'v11-compat.json'),JSON.stringify({browser:browser.version(),origin,scope:'V11 feed without dismissalEnabled/readCount; all API/WS traffic intercepted, proxy cannot connect active backend',results},null,2)+'\n')
try{
 for(const [route,role,widths] of subjects) for(const width of widths){
  const ctx=await browser.newContext({viewport:{width,height:950},reducedMotion:'reduce'}); const page=await ctx.newPage(); let calls=[], revision=2,changes=[],readCount=0,auth=false, failed=[]
  const type=role==='ADMIN'?'DISPATCH_PENDING':role==='WORKER'?'DISPATCH_ASSIGNED':'REPAIR_COMPLETED'
  const kind=role==='ADMIN'?'ADMIN_DISPATCH':role==='WORKER'?'WORKER_TASK':'USER_ORDER'
  const stamp='2026-12-27T09:30:00Z'
  let entries=[{id:'601',eventKey:'synthetic:601',type,targetKind:kind,ticketId:'77',ticketNo:'RP-V11-77',caseId:null,title:'独立合成待阅通知',readAt:null,createdAt:stamp,createdSeq:'2'},{id:'602',eventKey:'synthetic:602',type,targetKind:kind,ticketId:'78',ticketNo:'RP-V11-78',caseId:null,title:'独立合成历史已读通知',readAt:stamp,createdAt:'2026-12-27T09:20:00Z',createdSeq:'1'}]
  const unread=()=>entries.filter(i=>!i.readAt).length
  const addChanges=(kind,notice)=>{revision++;changes.push({kind,notice,noticeId:notice?.id??null,revision:String(revision),readThroughSeq:null})}
  const snapshot=()=>({items:entries,unread:unread(),cursor:String(revision),snapshotToken:'v11-snap-'+revision,nextPageToken:null})
  await ctx.addInitScript(()=>localStorage.setItem('bx_token','isolated-v11-historical-fixture'))
  await ctx.route('**/*',async req=>{if(new URL(req.request().url()).origin!==origin){failed.push('external blocked');return req.abort()}return req.fallback()})
  let socket
  await page.routeWebSocket(u=>u.pathname==='/ws',ws=>{socket=ws;ws.onMessage(raw=>{if(JSON.parse(String(raw)).type==='auth'){auth=true;ws.send(JSON.stringify({type:'auth.ok'}))}})})
  await page.route(u=>u.pathname.startsWith('/api/'),async r=>{
    const request=r.request(),u=new URL(request.url()),a=u.pathname,method=request.method(),ok=data=>r.fulfill({json:{code:0,data}})
    calls.push({path:a,method,supportsHidden:u.searchParams.has('supportsHidden')})
    if(a==='/api/auth/me')return ok({id:700,username:'fixture',displayName:'合成账号',roles:[role],permissions:[],mustChangePassword:false})
    if(a==='/api/notifications/feed')return ok(snapshot())
    if(a==='/api/notifications/ws-ticket')return ok({ticket:'v11-isolated-short-token',expiresIn:30})
    if(a==='/api/notifications/changes')return ok({items:changes.filter(c=>Number(c.revision)>Number(u.searchParams.get('after'))),unread:unread(),nextCursor:String(revision),hasMore:false,resetRequired:false})
    if(a==='/api/notifications/read-all') {
      entries=entries.map(i=>({...i,readAt:i.readAt||stamp})); addChanges('READ_THROUGH',null); changes.at(-1).readThroughSeq='2'; socket?.send(JSON.stringify({type:'notification.changed',revision:String(revision)}));return ok({affected:1,unread:0,cursor:String(revision)})
    }
    if(a==='/api/notifications/601/read'&&method!=='GET') {entries=entries.map(i=>i.id==='601'?{...i,readAt:stamp}:i);addChanges('READ',entries[0]); socket?.send(JSON.stringify({type:'notification.changed',revision:String(revision)}));return ok({read:true})}
    if(a==='/api/notifications'||a==='/api/admin/emergencies/notifications')return ok({items:[],unread:0})
    if(a==='/api/admin/users/imports')return ok({items:[{id:'v11imp001',status:'COMPLETE',success:2,failed:0,createdAt:'2026-12-27T08:00:00Z'}],total:1,page:1,size:15})
    if(a==='/api/emergencies/capability')return ok({mode:'PRODUCTION',available:true,canManage:role==='ADMIN',canDuty:role==='WORKER',canReport:role==='REPORTER',manualReview:true})
    if(a==='/api/worker/me/duty')return ok({configured:true,onDuty:true,version:1,maxLoad:5})
    if(a==='/api/worker/tasks'||a==='/api/tickets')return ok({result:{items:[],total:0,page:1,size:10},categories:[]})
    if(a==='/api/admin/dispatch/queue'||a==='/api/admin/users'||a==='/api/admin/categories')return ok({items:[],total:0,page:1,size:15})
    if(a==='/api/admin/dispatch/workers')return ok({items:[],total:0,categories:[],buildings:[],page:1,size:10})
    if(a==='/api/admin/dispatch/history'||a==='/api/admin/emergencies'||a==='/api/worker/me/emergencies')return ok([])
    return r.fulfill({status:404,json:{code:40401,message:'独立夹具无此接口'}})
  })
  const rec={route,role,width,pass:false,captures:[]}; const label=route.slice(1).replaceAll('/','-')+'-'+width
  const capture=async stage=>{const f=path.join(out,'v11-screens',label+'-'+stage+'.png');fs.mkdirSync(path.dirname(f),{recursive:true});await page.screenshot({path:f,fullPage:true,animations:'disabled'});rec.captures.push({stage,path:path.relative(root,f).replaceAll('\\','/'),sha256:sha(f)})}
  try{
    await page.goto(origin+route)
    const trigger=page.getByRole('button',{name:/^通知[，,]?/});await expect(trigger).toHaveCount(1);await expect(trigger).toHaveAccessibleName('通知，1 条未读')
    const d=page.getByRole('dialog',{name:'通知'});
    if(route!=='/user/messages')await trigger.click();else await expect(page).toHaveURL(/\/user\/home\?notifications=open$/)
    await expect(d).toBeVisible();await expect(d.locator('[data-notice-id="601"]')).toBeVisible();await expect(d.locator('[data-notice-id="602"] .notice-read')).toBeVisible();await expect(d.getByRole('button',{name:'全部已读'})).toBeEnabled()
    const absent=async()=>{await expect(page.getByRole('button',{name:'删除已读通知'})).toHaveCount(0);await expect(page.getByRole('button',{name:'清除全部已读'})).toHaveCount(0);await expect(page.getByRole('dialog',{name:'清除已读'})).toHaveCount(0)}
    await absent();if(role==='ADMIN')await expect(d.locator('[data-import-id="v11imp001"]')).toBeVisible();else await expect(d.locator('[data-import-id]')).toHaveCount(0)
    await expect.poll(()=>auth).toBe(true)
    rec.geometry=await d.evaluate(e=>{const b=e.getBoundingClientRect();const list=e.querySelector('.notice-list');return {x:b.x,right:b.right,viewport:document.documentElement.clientWidth,inner:innerWidth,overflow:document.documentElement.scrollWidth,listScroll:list.scrollWidth,listWidth:list.clientWidth}})
    expect(rec.geometry.x).toBeGreaterThanOrEqual(0);expect(rec.geometry.right).toBeLessThanOrEqual(rec.geometry.inner+1);expect(rec.geometry.overflow).toBeLessThanOrEqual(rec.geometry.inner);expect(rec.geometry.listScroll).toBeLessThanOrEqual(rec.geometry.listWidth+1)
    await capture('open');if(width===768){await d.getByRole('button',{name:'全部已读'}).click();await expect(d.locator('.unified-notice-count')).toHaveText('0 条未读')}else{await d.locator('[data-notice-id="601"]').getByRole('button',{name:'标记已读'}).click();await expect(d.locator('[data-notice-id="601"] .notice-read')).toBeVisible();await expect(d.locator('.unified-notice-count')).toHaveText('0 条未读')}
    await absent();await expect(d.locator('[data-notice-id="601"]')).toBeVisible();await expect(d.locator('[data-notice-id="602"]')).toBeVisible();await capture('read');await page.keyboard.press('Escape');await expect(d).not.toBeVisible();await expect(trigger).toHaveAccessibleName('通知');
    expect(calls.some(c=>c.path==='/api/notifications/feed')).toBe(true);expect(calls.some(c=>c.method==='DELETE'||c.path.endsWith('/clear-read')||c.supportsHidden)).toBe(false)
    rec.pass=true;rec.auth=auth;rec.api=calls;rec.blockedExternalRequests=failed.length;
  }catch(e){fails++;rec.error=String(e);rec.api=calls;await capture('failure').catch(()=>{})}
  finally{results.push(rec);write();await ctx.close()}
 }
}finally{await browser.close()}
console.log(`V11 compatibility: ${results.length-fails}/${results.length}`); if(fails)process.exitCode=1

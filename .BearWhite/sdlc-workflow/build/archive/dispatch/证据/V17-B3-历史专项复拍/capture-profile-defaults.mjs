import fs from 'node:fs/promises'
import path from 'node:path'
import { createRequire } from 'node:module'
import { createHash } from 'node:crypto'
const root=process.env.REPAIR_PROJECT_ROOT||process.cwd()
const {chromium}=createRequire(path.join(root,'repair-web/package.json'))('playwright')
const origin=process.env.PROFILE_ORIGIN
const output=process.env.PROFILE_SHOTS
if (!origin || new URL(origin).origin!=='http://127.0.0.1:5187' || !output) throw Error('isolated synthetic origin and output required')
const routes=[
 ['REPORTER','/user/me','user-me','name'],['REPORTER','/user/me/profile','user-profile','name'],['REPORTER','/user/me/security','user-security','security'],['REPORTER','/user/me/history','user-history','history'],
 ['WORKER','/worker/me','worker-me','name'],['WORKER','/worker/me/profile','worker-profile','name'],['WORKER','/worker/me/security','worker-security','security'],['WORKER','/worker/me/history','worker-history','history'],
 ['REPORTER','/user/orders','user-active','active'],['WORKER','/worker/tasks','worker-active','active'],['ADMIN','/admin/me/profile','admin-profile','name'],['ADMIN','/admin/me/security','admin-security','security'],
]
const browser=await chromium.launch({channel:'msedge',headless:true})
const shots=[], errors=[]
const mobileRetry=process.env.PROFILE_MOBILE_RETRY==='1'
const rows=Array.from({length:3},(_,i)=>({id:String(i+1),title:'合成历史工单 '+(i+1),categoryId:'1',categoryName:'设施故障',ticketNo:'SYN-HISTORY-'+(i+1),building:'合成教学楼',room:'101',status:['COMPLETED','CANCELLED','REJECTED'][i],priority:'NORMAL',createdAt:'2026-12-20T09:00:00Z',description:'合成历史描述',photographs:[]}))
const activeRows=rows.map((row,i)=>({...row,id:String(11+i),title:'合成在办工单 '+(i+1),ticketNo:'SYN-ACTIVE-'+(i+1),status:['PROCESSING','ASSIGNED','PENDING_CONFIRM'][i]}))
await fs.mkdir(output,{recursive:true})
for(const [role,route,slug,expected] of routes) for(const width of [1440,768,390]) {
 if(mobileRetry&&!((slug==='user-me'&&(width===768||width===390))||(slug==='worker-me'&&width===390)))continue
 const context=await browser.newContext({viewport:{width,height:width>=768?960:844},colorScheme:'light'})
 const page=await context.newPage(); page.setDefaultTimeout(5500); const other=[]
 try {
  await page.addInitScript(()=>{localStorage.setItem('bx_token','synthetic-profile-only');localStorage.setItem('bx_theme','light')})
  await page.routeWebSocket('**/*',socket=>socket.close())
  await page.route('**/*',route=>{
   const url=new URL(route.request().url()); if(url.origin!==origin)return route.abort(); if(!url.pathname.startsWith('/api/'))return route.continue()
   const ok=data=>route.fulfill({json:{code:0,message:'ok',data}})
   const fail=(status,message)=>route.fulfill({status,json:{code:status*100+1,message}})
   const name='合成'+({REPORTER:'报修人',WORKER:'维修工',ADMIN:'管理员'}[role]);
   const p=url.pathname; if(route.request().method()!=='GET'){other.push('WRITE:'+p);return fail(405,'合成仅允许读取')}
   if(p==='/api/auth/me')return ok({id:901,displayName:name,roles:[role],permissions:[],mustChangePassword:false,profileEnabled:true})
   if(p==='/api/profile/me')return ok({displayName:name,roles:[role],employeeNo:'2026000000001',personType:role==='REPORTER'?'STUDENT':'STAFF',department:role==='REPORTER'?'合成学院':'合成保障组',phone:null,email:'profile@example.invalid',hasAvatar:false})
   if(p==='/api/notifications')return ok({items:[],unread:0})
   if(p==='/api/notifications/feed'||p.endsWith('/capability')&&p!=='/api/emergencies/capability')return fail(404,'兼容未启用功能')
   if(p==='/api/emergencies/capability')return ok(null)
   if(p==='/api/worker/me/duty')return ok({onDuty:true,configured:true,version:0,maxLoad:4})
   if(p==='/api/tickets'||p==='/api/worker/tasks'){const list=url.searchParams.get('bucket')==='active'?activeRows:rows;return ok({result:{items:list,total:list.length,page:1,size:10},categories:[{id:'1',name:'设施故障'}]})}
   if(/^\/api\/(tickets|worker\/tasks)\/\d+(\/timeline)?$/.test(p))return ok(p.endsWith('/timeline')?[]:rows.find(r=>p.split('/')[3]===r.id)||rows[0])
   other.push(p);return fail(404,'未知合成端点')
  })
  await page.goto(origin+route)
  if(expected==='security')await page.getByRole('heading',{name:'账号安全',exact:true}).waitFor({state:'visible'})
  else if(expected==='history'){await page.getByRole('heading',{name:'历史工单',exact:true}).first().waitFor({state:'visible'});await page.getByText('合成历史工单 1',{exact:true}).first().waitFor({state:'visible'})}
  else if(expected==='active')await page.getByText('合成在办工单 1',{exact:true}).filter({visible:true}).first().waitFor({state:'visible'})
  else if((slug==='user-me'&&width<821)||(slug==='worker-me'&&width<768)){const profile=page.getByRole('region',{name:'账号概览'});await profile.getByText(role==='REPORTER'?'合成学院':'合成保障组',{exact:true}).waitFor({state:'visible'});await profile.getByText(/合成报修人|合成维修工/).first().waitFor({state:'visible'})}
  else await page.getByText('合成'+({REPORTER:'报修人',WORKER:'维修工',ADMIN:'管理员'}[role]),{exact:true}).filter({visible:true}).first().waitFor({state:'visible'})
  await page.waitForFunction(()=>document.documentElement.scrollWidth<=window.innerWidth)
  await page.waitForFunction(()=>[...document.querySelectorAll('.el-tag')].every(e=>getComputedStyle(e).display==='none'||Number(getComputedStyle(e).opacity)>=0.99))
  if(new URL(page.url()).pathname!==route)throw Error('unexpected route '+new URL(page.url()).pathname)
  if(other.length)throw Error('unhandled '+JSON.stringify(other))
  const png=path.join(output,`${slug}-${width}.png`); await page.screenshot({path:png,fullPage:true,animations:'disabled'})
  shots.push({route,state:'default',width,filename:path.basename(png),sha256:createHash('sha256').update(await fs.readFile(png)).digest('hex')})
  console.log('PASS',slug,width)
 }catch(error){errors.push({route,width,message:String(error)});console.log('FAIL',slug,width,String(error))}finally{await context.close()}
}
await browser.close()
await fs.writeFile(path.join(output,mobileRetry?'profile-recapture-mobile-retry.json':'profile-recapture.json'),JSON.stringify({origin,method:'actual isolated synthetic Vite/Edge, all unknown APIs blocked, no real user information',shots,errors},null,2)+'\n')
if(errors.length)process.exitCode=1

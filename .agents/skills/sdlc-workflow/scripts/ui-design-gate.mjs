import fs from 'node:fs'
import path from 'node:path'
import { createHash } from 'node:crypto'
import { pathToFileURL } from 'node:url'
import { messageReference } from './ui-manual.mjs'

const home = '.BearWhite/sdlc-workflow/design'
const id = /^[a-z0-9][a-z0-9-]*$/
const imageExt = /\.(?:svg|png|jpe?g|webp|gif|avif|bmp|apng)$/i
const hash = b => createHash('sha256').update(b).digest('hex')
const validHash = s => typeof s === 'string' && /^[a-f0-9]{64}$/.test(s)
const require = (ok, message) => { if (!ok) throw new Error(message) }
const rel = s => typeof s === 'string' && s.length > 0 && !/[\\:\0]/.test(s) &&
  !path.posix.isAbsolute(s) && s.split('/').every(x=>x && x!=='.' && x!=='..')
const text = s => typeof s === 'string' && !!s.trim() && s === s.trim()
const time = s => typeof s === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d+)?(?:Z|[+-]\d\d:\d\d)$/.test(s) && Number.isFinite(Date.parse(s))
const now = () => new Date().toISOString()
const featureDir = feature => home+'/'+feature
const gatePath = (feature,task) => featureDir(feature)+'/ui-design-gates/'+task+'.json'
const designPath = feature => featureDir(feature)+'/UI设计.md'
function inside(root,relative) {
  require(rel(relative),'必须使用项目相对路径：'+relative)
  const p=path.join(root,relative)
  // Reject every symlink / junction, including parent dirs of files not yet created.
  let current=root
  for(const part of relative.split('/')){
    current=path.join(current,part)
    try { require(!fs.lstatSync(current).isSymbolicLink(),'禁止链接路径：'+relative) }
    catch(error){ if(error.code!=='ENOENT') throw error }
  }
  return p
}
function digest(root,relative,optional=false){
  const p=inside(root,relative)
  if(optional&&!fs.existsSync(p))return null
  require(fs.statSync(p).isFile(),'不是文件：'+relative)
  return hash(fs.readFileSync(p))
}
function listImages(root,feature){
  const dir=featureDir(feature)+'/mockups'
  const absolute=inside(root,dir)
  if(!fs.existsSync(absolute))return {}
  const files={}
  function visit(prefix){
    for(const ent of fs.readdirSync(inside(root,prefix),{withFileTypes:true})){
      const item=prefix+'/'+ent.name
      inside(root,item)
      if(ent.isDirectory())visit(item)
      else if(ent.isFile()&&imageExt.test(item))files[item]=digest(root,item)
    }
  }
  visit(dir)
  return files
}
function get(root,f,t){
  const p=inside(root,gatePath(f,t))
  require(fs.existsSync(p),'本轮没有设计门禁；先执行 begin')
  const data=JSON.parse(fs.readFileSync(p,'utf8'))
  validate(data,f,t)
  return data
}
function put(root,data){
  const p=inside(root,gatePath(data.feature,data.task))
  fs.mkdirSync(path.dirname(p),{recursive:true})
  fs.writeFileSync(p,JSON.stringify(data,null,2)+'\n')
}
function validate(g,f,t){
  require(g?.version===1&&g.feature===f&&g.task===t&&id.test(f)&&id.test(t),'无效门禁身份')
  require(text(g.scope)&&time(g.startedAt),'缺少本轮方案范围或开始时间')
  require(g.sources&&Object.keys(g.sources).length>0&&Object.entries(g.sources).every(([p,v])=>rel(p)&&!p.startsWith('.BearWhite/')&&(v===null||validHash(v))),'缺少合法受影响实现文件基线')
  require(g.previousImages&&Object.entries(g.previousImages).every(([p,v])=>p.startsWith(featureDir(f)+'/mockups/')&&rel(p)&&validHash(v)),'无效旧图基线')
  require(['pending','proposed','approved','implemented'].includes(g.status),'无效门禁状态')
  if(g.status!=='pending'){
    require(time(g.proposedAt)&&Date.parse(g.proposedAt)>=Date.parse(g.startedAt)&&validHash(g.designHash),'缺少本轮设计快照')
    require(Array.isArray(g.images)&&g.images.length>0&&g.images.every(i=>rel(i.path)&&i.path.startsWith(featureDir(f)+'/mockups/')&&imageExt.test(i.path)&&validHash(i.sha256)),'缺少本轮目标效果图')
    require(new Set(g.images.map(i=>i.path)).size===g.images.length&&g.images.some(i=>!Object.values(g.previousImages).includes(i.sha256)),'未生成本轮新效果图（旧图改名也不算）')
  }
  if(['approved','implemented'].includes(g.status)){
    const a=g.approval
    require(time(a?.at)&&Date.parse(a.at)>=Date.parse(g.proposedAt)-1000&&Date.parse(a.at)<=Date.now()+300000&&messageReference(a.reference,a.at)&&designApproval(a.quote),'缺少用户对本轮效果图的明确设计确认')
  }
  if(g.status==='implemented')require(time(g.implementedAt)&&Date.parse(g.implementedAt)>=Date.parse(g.approval.at),'实现时间不能早于设计确认')
}
function designApproval(s){
  if(!text(s)||/不(?:同意|满意|确认|接受|要|可以)|(?:先别|暂不|别|不要)(?:开发|修改|实施|写)|(?:还要|还需|需要|继续)(?:调整|改图|改设计)|先(?:生成|出图|看图|看设计)|未确认|未通过/i.test(s))return false
  return /^(?:ok(?:ok)?|okay|yes|好(?:的|了)?|可以|行|对(?:的)?|确认|同意|满意|就这样)[\s。.!！~～👍✅]*$/iu.test(s)||
    /(?:确认|同意|认可|批准|接受)(?:本轮|这版|这个|当前|参考图|效果图|页面|界面|设计|方案|布局|并|后|开始|直接|按|开发|实施)|(?:设计|方案|参考图|效果图|布局|这版)(?:已|我)?(?:确认|通过|可以|认可|满意|没问题)|(?:开始|直接|可以|允许)(?:开发|实施|编码|实现)|approve (?:the )?design|start coding/iu.test(s)
}
function sourceChanged(root,g){
  return Object.entries(g.sources).filter(([p,sha])=>digest(root,p,true)!==sha).map(([p])=>p)
}
function unchanged(root,g){
  const changed=sourceChanged(root,g)
  require(!changed.length,'设计尚未确认却已修改实现文件：'+changed.join('、'))
}
function designAndImages(root,g,checkDesign=true){
  if(checkDesign)require(digest(root,designPath(g.feature))===g.designHash,'UI设计已变更，须更新方案并重新确认')
  for(const i of g.images)require(digest(root,i.path)===i.sha256,'效果图已变更或失效：'+i.path)
}
export function designGate(root,op,{feature,task,scope,sources=[],images=[],reference,quote,at}={}){
  root=fs.realpathSync(root)
  require(id.test(feature??'')&&id.test(task??''),'--feature 与 --task 必须是小写字母数字连字符 ID')
  const file=inside(root,gatePath(feature,task))
  if(op==='begin'){
    require(!fs.existsSync(file),'任务编号已存在；新方案用新编号，不能覆盖旧确认')
    require(text(scope)&&sources.length,'需要 --scope 和至少一个 --source（全部受影响的实现文件）')
    const baseline={}
    for(const source of sources){
      require(rel(source)&&!source.startsWith('.BearWhite/')&&!source.startsWith('.agents/'),'--source 必须是实现文件')
      baseline[source]=digest(root,source,true)
    }
    const g={version:1,feature,task,scope,startedAt:now(),status:'pending',sources:baseline,previousImages:listImages(root,feature)}
    validate(g,feature,task);put(root,g);return {status:g.status,gate:gatePath(feature,task)}
  }
  const g=get(root,feature,task)
  if(op==='propose'){
    require(['pending','proposed','approved'].includes(g.status),'已完成的方案需要新任务编号')
    unchanged(root,g)
    const ui=fs.readFileSync(inside(root,designPath(feature)),'utf8')
    require(images.length>0,'必须提供本轮至少一张 --image mockups/...')
    const selected=images.map(p=>{
      require(rel(p)&&p.startsWith('mockups/')&&imageExt.test(p),'图片必须在本功能 mockups/ 下')
      require(ui.includes(']('+p+')'),'UI设计须在对应章节嵌入图片：'+p)
      const target=featureDir(feature)+'/'+p
      const abs=inside(root,target)
      require(fs.existsSync(abs)&&fs.statSync(abs).size>0,'效果图不存在或为空：'+p)
      return {path:target,sha256:digest(root,target)}
    })
    const next={...g,status:'proposed',proposedAt:now(),designHash:digest(root,designPath(feature)),images:selected}
    delete next.approval
    validate(next,feature,task);put(root,next)
    return {status:'proposed',gate:gatePath(feature,task),images:selected,action:'向用户展示本轮效果图，等待其明确确认；不得编辑实现代码'}
  }
  if(op==='approve'){
    require(g.status==='proposed','尚无当前待确认方案；先 propose')
    unchanged(root,g);designAndImages(root,g)
    const next={...g,status:'approved',approval:{at,reference,quote}}
    validate(next,feature,task);put(root,next);return {status:'approved',gate:gatePath(feature,task)}
  }
  if(op==='check'){
    require(g.status==='approved','本轮设计尚未确认，禁止开始实现')
    designAndImages(root,g)
    return {status:'ready',gate:gatePath(feature,task),scope:g.scope}
  }
  if(op==='finish'){
    require(g.status==='approved','本轮设计未经确认，不能结束实现')
    designAndImages(root,g,false)
    const next={...g,status:'implemented',implementedAt:now()}
    validate(next,feature,task);put(root,next)
    return {status:'implemented',gate:gatePath(feature,task)}
  }
  throw new Error('无效命令：'+op)
}
// CI checks declared gates, including unapproved source edits. Historical projects without
// a gate are grandfathered; the entry workflow mandates begin for each new major redesign.
// A file/hash can prove the proposal artifact, not the authenticity of a human message.
export function designGateIssues(root){
  root=fs.realpathSync(root)
  const found=[]
  const dir=inside(root,home)
  if(!fs.existsSync(dir))return found
  for(const f of fs.readdirSync(dir,{withFileTypes:true})){
    if(!f.isDirectory()||!id.test(f.name))continue
    const fdir=inside(root,featureDir(f.name)+'/ui-design-gates')
    if(!fs.existsSync(fdir))continue
    for(const ent of fs.readdirSync(fdir,{withFileTypes:true})){
      if(!ent.name.endsWith('.json'))continue
      const t=ent.name.slice(0,-5)
      try {
        require(id.test(t)&&ent.isFile(),'无效门禁记录文件')
        const g=get(root,f.name,t)
        if(['pending','proposed'].includes(g.status))unchanged(root,g)
        else if(g.status==='approved')designAndImages(root,g,false)
      }catch(e){found.push(gatePath(f.name,t)+': '+e.message)}
    }
  }
  return found
}
function cli(argv){
  const op=argv.shift()
  let root=process.cwd()
  const args={sources:[],images:[]}
  const names={'--feature':'feature','--task':'task','--scope':'scope','--source':'sources','--image':'images','--reference':'reference','--quote':'quote','--at':'at'}
  while(argv.length){
    const key=argv.shift(),value=argv.shift()
    require(value&&!value.startsWith('--'),'参数缺少值：'+key)
    if(key==='--root')root=value
    else{
      const name=names[key];require(name,'未知参数：'+key)
      if(['sources','images'].includes(name))args[name].push(value)
      else{require(!(name in args),'重复参数：'+key);args[name]=value}
    }
  }
  return designGate(root,op,args)
}
if(process.argv[1]&&pathToFileURL(path.resolve(process.argv[1])).href===import.meta.url){
  try{console.log(JSON.stringify(cli(process.argv.slice(2)),null,2))}
  catch(e){console.error('UI设计门禁: '+e.message);process.exitCode=1}
}

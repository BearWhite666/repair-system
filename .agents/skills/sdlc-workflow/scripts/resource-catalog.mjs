#!/usr/bin/env node
import {ResourceError,pageOverviews,pageGroups,componentGroups,componentOverviews} from './ui-resource-data.mjs'
import {tokenGroups,tokenDirectory,specOverviews} from './ui-token-resources.mjs'
import {isMain,parseCLI,searchContext,pageResults,uiMode,warningFields,outputRun,admit} from './resource-cli.mjs'

const flags={
  '--root':'value','--domain':'value','--kind':'value','--role':'value','--feature':'value',
  '--group':'value','--subgroup':'value','--query':'value','--limit':'value','--offset':'value',
  '--groups':'flag','--list':'flag','--help':'flag','--status':'value',
}
const commands=[
  'resource-catalog.mjs --root . --domain business --list',
  'resource-catalog.mjs --root . --domain business --feature <feature-id>',
  'business-resource-search.mjs --root . --resource <global-resource> [--feature <feature-id>] [--section <heading>] [--id <tracking-id>]',
  'resource-catalog.mjs --root . --domain ui --kind page [--groups | --group <category>] [--role <role>] [--feature <feature-id>]',
  'resource-catalog.mjs --root . --domain ui --kind component [--status formal|candidate] [--groups | --group <category> [--query <text>] | --query <name-fragment>]',
  'resource-catalog.mjs --root . --domain ui --kind token [--status formal|candidate] [--groups | --group <category> [--subgroup <subcategory>] [--query <text>]]',
  'resource-catalog.mjs --root . --domain ui --kind spec',
]
const allowedKinds=['page','component','token','spec']
const compare=(a,b)=>a<b?-1:a>b?1:0
const ordered=(obj)=>Object.entries(obj||{}).sort(([a],[b])=>compare(a,b))
const short=(s,max=150)=>typeof s==='string'?s.trim().replace(/\s+/g,' ').slice(0,max):null

function businessCatalog(ctx,args) {
  admit(args,['--domain','--list','--feature'])
  if (args['--list'] && args['--feature']) throw new ResourceError('invalid-args','请选择 --list 或 --feature')
  const features=[...(ctx.index.features||[])].sort((a,b)=>compare(a.id,b.id))
  const globals=ordered(ctx.index.businessResources).map(([type,path])=>({type,path}))
  const common={status:'ok',domain:'business',indexFormat:ctx.index.format,index:ctx.index.indexFile||null,globalResources:globals}
  const id=args['--feature']
  if(!id) return {...common,...pageResults(features.map(f=>({
    id:f.id,title:f.title,summary:short(f.summary),
    keywords:Array.isArray(f.keywords)?f.keywords.slice(0,8).map(k=>short(k,45)):[],
    designStatus:f.status||null,
  })),args.limit,args.offset)}
  if (args.offset) throw new ResourceError('invalid-args','按功能定位不支持 --offset')
  const found=features.find(f=>f.id===id)
  if(!found) throw new ResourceError('not-found','未定位到功能编号：'+id,{suggestion:'--domain business --list'})
  const deps=Array.isArray(found.dependsOn)?found.dependsOn:[]
  const references=[]
  if(found.path) references.push({type:'detail',path:found.path})
  for(const p of Array.isArray(found.history)?found.history:found.history?[found.history]:[]) {
    if(typeof p==='string')references.push({type:'history',path:p})
    else if(typeof p?.path==='string')references.push({type:'history',path:p.path})
  }
  const hasUI=uiMode(ctx,{pages:!!found.uiDesignPath})
  return {...common,feature:{id:found.id,title:found.title,summary:short(found.summary),designStatus:found.status||null},
    resources:references.slice(0,args.limit),omittedResources:Math.max(0,references.length-args.limit),
    dependsOn:deps.slice(0,args.limit),omittedDependencies:Math.max(0,deps.length-args.limit),
    ui:{mode:hasUI,design:ctx.ui.design||null,assets:ctx.ui.assets||null,
      ...(ctx.index.format==='v2' && found.uiDesignPath?{uiDesignPath:found.uiDesignPath}:{}),
      pageCatalog:hasUI==='none'||hasUI==='unknown'?null:['--domain','ui','--kind','page','--feature',found.id]},
    ...warningFields(ctx)}
}

function uiCatalog(ctx,args) {
  const kind=args['--kind']
  if(!allowedKinds.includes(kind)) throw new ResourceError('invalid-args','请选择 --kind page、component、token 或 spec')
  const role=args['--role'],group=args['--group'],subgroup=args['--subgroup'],query=args['--query'],feature=args['--feature']
  const fields={page:['--role','--feature','--groups','--group'],component:['--groups','--group','--query','--status'],token:['--groups','--group','--subgroup','--query','--status'],spec:[]}
  admit(args,['--domain','--kind',...fields[kind]])
  if(args['--groups']&&(group||query) || subgroup&&!group || query&&!group&&kind==='token')
    throw new ResourceError('invalid-args','分类展开需要 --group；不能同时使用 --groups')
  if(feature && !ctx.index.features?.some(f=>f.id===feature)) throw new ResourceError('not-found','未定位到功能编号：'+feature)
  const status=args['--status']||'formal'
  if(!['formal','candidate'].includes(status))throw new ResourceError('invalid-args','--status 必须为 formal 或 candidate')
  const lifecycle=['component','token'].includes(kind)
  const registry=kind==='component'?(status==='candidate'?ctx.ui.componentCandidates:ctx.ui.assets):(status==='candidate'?ctx.ui.tokenCandidates:ctx.ui.tokenAssets)
  const mode=uiMode(ctx,{pages:kind==='page'})
  const common={domain:'ui',kind,mode,indexFormat:ctx.index.format,index:ctx.index.indexFile||null,...(lifecycle?{resourceStatus:status,registryStatus:registry?'configured':status==='candidate'?'not-configured':'legacy'}:{})}
  if(mode==='none' || mode==='unknown') return {...common,status:mode==='none'?'no-ui':'ui-undetermined',level:null,...pageResults([],args.limit,args.offset),...warningFields(ctx)}
  let list,level='entries'
  if(kind==='page') {
    if(args['--groups']) {level='groups';list=pageGroups(ctx,{role,feature})}
    else list=pageOverviews(ctx,{role,feature,group})
  }
  if(kind==='spec') list=specOverviews(ctx)
  if(kind==='component') {
    if(!group&&!query) {level='groups';list=componentGroups(ctx,{status})}
    else list=componentOverviews(ctx,group,{query,status})
  }
  if (kind==='token') {
    if(!group) {level='groups';list=tokenGroups(ctx,{status})}
    else ({level,items:list}=tokenDirectory(ctx,{group,subgroup,query,status}))
  }
  return {...common,status:'ok',level,...(group?{group}:{}),...(subgroup?{subgroup}:{}),...pageResults(list,args.limit,args.offset),...warningFields(ctx)}
}

export function runCatalog(argv) {
  const args=parseCLI(argv,flags,{allowOffset:true})
  if(args['--help'])return {status:'ok',commands,limits:'目录每次默认 12 条；支持 --limit 1–50 与 --offset；只输出 JSON'}
  const domain=args['--domain']
  if(!['business','ui'].includes(domain))throw new ResourceError('invalid-args','请选择 --domain business 或 ui')
  const ctx=searchContext(args['--root'])
  return domain==='business'?businessCatalog(ctx,args):uiCatalog(ctx,args)
}
if(isMain(import.meta.url))outputRun(()=>runCatalog(process.argv.slice(2)))

#!/usr/bin/env node
import {ResourceError,pageDetails,componentDetails} from './ui-resource-data.mjs'
import {ruleDetails} from './ui-rule-check.mjs'
import {tokenDetails,specDetails} from './ui-token-resources.mjs'
import {isMain,parseCLI,searchContext,uiMode,warningFields,outputRun} from './resource-cli.mjs'

const flags={'--root':'value','--kind':'value','--id':'value','--limit':'value','--help':'flag','--status':'value'}
const find=Object.freeze({page:pageDetails,component:componentDetails,token:tokenDetails,spec:specDetails,rule:ruleDetails})
export function runUIResourceSearch(argv) {
  const args=parseCLI(argv,flags)
  if(args['--help'])return {
    status:'ok',commands:['ui-resource-search.mjs --root . --kind page|component|token|spec|rule --id <exact-id> [--limit 1–50]（component/token 可加 --status formal|candidate）'],
    source:'规则 ID 见页面详情中的 rules 或全局规范；其他资源 ID 可用 resource-catalog.mjs --domain ui 查找',
  }
  const kind=args['--kind'],id=args['--id']
  if(!Object.hasOwn(find,kind)||!id)throw new ResourceError('invalid-args','需要 --kind page、component、token、spec 或 rule 以及精确 --id')
  const lifecycle=['component','token'].includes(kind),status=args['--status']||'formal'
  if(args['--status']&&!lifecycle || !['formal','candidate'].includes(status))throw new ResourceError('invalid-args','--status formal|candidate 仅适用于 component 或 token')
  const ctx=searchContext(args['--root']),mode=uiMode(ctx,{pages:kind==='page'})
  const registry=kind==='component'?(status==='candidate'?ctx.ui.componentCandidates:ctx.ui.assets):(status==='candidate'?ctx.ui.tokenCandidates:ctx.ui.tokenAssets)
  const common={domain:'ui',kind,mode,indexFormat:ctx.index.format,index:ctx.index.indexFile||null,...(lifecycle?{resourceStatus:status,registryStatus:registry?'configured':status==='candidate'?'not-configured':'legacy'}:{})}
  if (mode==='none'||mode==='unknown')return {...common,status:mode==='none'?'no-ui':'ui-undetermined',item:null,...warningFields(ctx)}
  let item
  try {item=find[kind](ctx,id,{limit:args.limit,status})}catch(err) {
    if (err instanceof ResourceError) err.details={...err.details,...(lifecycle?{resourceStatus:status,registryStatus:common.registryStatus}:{}),...warningFields(ctx)}
    throw err
  }
  return {...common,status:'ok',item,...warningFields(ctx)}
}
if(isMain(import.meta.url))outputRun(()=>runUIResourceSearch(process.argv.slice(2)))

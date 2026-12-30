#!/usr/bin/env node
import {ResourceError,pageDetails,componentDetails} from './ui-resource-data.mjs'
import {tokenDetails,specDetails} from './ui-token-resources.mjs'
import {isMain,parseCLI,searchContext,uiMode,warningFields,outputRun} from './resource-cli.mjs'

const flags={'--root':'value','--kind':'value','--id':'value','--limit':'value','--help':'flag'}
const find=Object.freeze({page:pageDetails,component:componentDetails,token:tokenDetails,spec:specDetails})
export function runUIResourceSearch(argv) {
  const args=parseCLI(argv,flags)
  if(args['--help'])return {
    status:'ok',commands:['ui-resource-search.mjs --root . --kind page|component|token|spec --id <exact-id> [--limit 1–50]'],
    source:'请先用 resource-catalog.mjs --domain ui 获取该类型的 ID',
  }
  const kind=args['--kind'],id=args['--id']
  if(!Object.hasOwn(find,kind)||!id)throw new ResourceError('invalid-args','需要 --kind page、component、token 或 spec 以及精确 --id')
  const ctx=searchContext(args['--root']),mode=uiMode(ctx)
  const common={domain:'ui',kind,mode,indexFormat:ctx.index.format,index:ctx.index.indexFile||null}
  if (mode==='none'||mode==='unknown')return {...common,status:mode==='none'?'no-ui':'ui-undetermined',item:null,...warningFields(ctx)}
  let item
  try {item=find[kind](ctx,id,{limit:args.limit})}catch(err) {
    if (err instanceof ResourceError) err.details={...err.details,...warningFields(ctx)}
    throw err
  }
  return {...common,status:'ok',item,...warningFields(ctx)}
}
if(isMain(import.meta.url))outputRun(()=>runUIResourceSearch(process.argv.slice(2)))

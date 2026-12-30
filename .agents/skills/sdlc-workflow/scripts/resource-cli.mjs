import fs from 'node:fs'
import path from 'node:path'
import {pathToFileURL} from 'node:url'
import {ResourceError,resourceContext} from './ui-resource-data.mjs'

export const isMain = url => !!process.argv[1] && pathToFileURL(path.resolve(process.argv[1])).href===url
const integer=(value,key,fallback,min,max)=>{
  if(value===undefined)return fallback
  if (!/^\d+$/.test(value) || Number(value)<min || Number(value)>max)
    throw new ResourceError('invalid-args',key+' 应为 '+min+'–'+max+' 的整数')
  return Number(value)
}
export function parseCLI(argv,fields,{allowOffset=false}={}) {
  const result=Object.create(null)
  for (let i=0;i<argv.length;i++) {
    const flag=argv[i]
    if (!Object.hasOwn(fields,flag) || Object.hasOwn(result,flag))
      throw new ResourceError('invalid-args','不支持或重复的参数：'+flag)
    if(fields[flag]==='flag') {result[flag]=true;continue}
    const value=argv[++i]
    // ID values may start with "--" (CSS variables), including names matching our flags.
    if (!value || value.length>1000 || /[\u0000-\u001f]/.test(value) || (flag!=='--id' && value.startsWith('--')))
      throw new ResourceError('invalid-args','需要有效的参数值：'+flag)
    result[flag]=value
  }
  result.limit=integer(result['--limit'],'--limit',12,1,50)
  result.offset=allowOffset ? integer(result['--offset'],'--offset',0,0,1000000) : 0
  return result
}
export function searchContext(root) {
  const abs=path.resolve(root||'.')
  try {if (!fs.statSync(abs).isDirectory()) throw Error()} catch {
    throw new ResourceError('invalid-root','--root 不是可访问的项目目录')
  }
  return resourceContext(abs)
}
export const pageResults=(items,limit,offset)=>({
  items:items.slice(offset,offset+limit),
  pagination:{offset,limit,total:items.length,nextOffset:offset+limit<items.length?offset+limit:null},
})
export function uiMode(ctx,{pages=false}={}) {
  const hasPageDesign=pages && ctx.index.format==='v2' && ctx.index.features?.some(f=>f.uiDesignPath)
  const ui=ctx.ui
  return ui.mode||((hasPageDesign||ui.design||ui.assets||ui.componentCandidates||ui.tokenAssets||ui.tokenCandidates||
    ui.sourceRoots?.length||ui.tokenSources?.length||ui.routeSources?.length)?'undesignated':'unknown')
}
export const warningFields=ctx=>({warnings:ctx.warnings, omittedWarnings:ctx.omittedWarnings})
export function outputRun(fn) {
  try {
    const data=fn()
    console.log(JSON.stringify(data,null,2))
  } catch(err) {
    if (err instanceof ResourceError) {
      console.log(JSON.stringify({status:err.code,message:err.message,...(err.details?{details:err.details}:{})},null,2))
      process.exitCode=['not-found','unknown-group','unknown-subgroup','ambiguous-id'].includes(err.code)?2:1
    } else {
      console.log(JSON.stringify({status:'unavailable',message:'无法读取资源，请检查项目路径、文件和本机依赖',error:err.code||err.name},null,2))
      process.exitCode=1
    }
  }
}
export function admit(args,keys) {
  for(const key of Object.keys(args)) if(key.startsWith('--')&&!keys.includes(key)&&!['--root','--limit','--offset'].includes(key))
    throw new ResourceError('invalid-args','该检索模式不支持 '+key)
}

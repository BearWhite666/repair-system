#!/usr/bin/env node
// CI 兜底：只检查可由资源索引、文件及静态路由证明的一致性，不判断业务分类。
import fs from 'node:fs'
import path from 'node:path'
import {readResourceIndex, resourceHome} from './design-index.mjs'
import {resourceContext, pageSourceConflicts} from './ui-resource-data.mjs'
import {isMain, parseCLI, outputRun} from './resource-cli.mjs'

const hasEntry = file => {
  try { fs.lstatSync(file); return true }
  catch (error) { if (error.code === 'ENOENT') return false; throw error }
}

export function checkResourceConsistency(root = process.cwd()) {
  root = path.resolve(root)
  if (!fs.statSync(root).isDirectory()) throw new Error('--root 必须是项目目录')
  const index = readResourceIndex(root)
  const issues = index.issues.map(message => ({code:'invalid-index',path:index.indexFile,message}))
  const result = {status:'ok',index:index.indexFile,issues,checked:{uiDesigns:0,routeSources:0},warnings:[]}
  if (issues.length) return {...result,status:'gap'}
  if (index.format !== 'v2') return {...result,skipped:'legacy-index'}

  for (const feature of index.features) {
    const expected = resourceHome + '/design/' + feature.id + '/UI设计.md'
    if (hasEntry(path.join(root, expected)) && !feature.uiDesignPath) {
      issues.push({code:'unregistered-ui-design',path:expected,feature:feature.id,
        message:'UI 设计文档存在但未在功能索引登记 uiDesignPath；请同步登记该文档。'})
    }
    if (feature.uiDesignPath) {
      result.checked.uiDesigns++
      if (index.ui.mode === 'none') {
        issues.push({code:'ui-mode-conflict',path:index.indexFile,feature:feature.id,
          uiDesignPath:feature.uiDesignPath,message:'项目声明无 UI 却登记了 UI 设计文档；请核对项目实际界面范围。'})
      }
    }
  }

  // 未声明路由、尚未实现的页面或不受静态解析器支持的框架不是已证明的冲突。
  if (index.ui.mode !== 'none' && index.ui.routeSources?.length) {
    const ctx = resourceContext(root, () => index)
    result.checked.routeSources = index.ui.routeSources.length
    for (const conflict of pageSourceConflicts(ctx)) {
      issues.push({...conflict,message:'页面设计声明的源码路径与实际路由不一致；请核对并同步页面声明或路由。'})
    }
    result.warnings = ctx.warnings
    result.omittedWarnings = ctx.omittedWarnings
  }
  return {...result,status:issues.length?'gap':'ok'}
}

export function runConsistencyCheck(argv) {
  const args = parseCLI(argv,{'--root':'value','--help':'flag'})
  if (args['--help']) return {status:'ok',usage:'node resource-consistency-check.mjs [--root <项目根>]'}
  return checkResourceConsistency(args['--root'])
}

if (isMain(import.meta.url)) outputRun(() => {
  const result = runConsistencyCheck(process.argv.slice(2))
  if (result.status !== 'ok') process.exitCode = 1
  return result
})

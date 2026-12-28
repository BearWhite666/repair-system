import fs from 'node:fs'
import path from 'node:path'
import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { selectUi } from './resolve-ui-impact.mjs'

const root = fileURLToPath(new URL('../', import.meta.url))
const cwd = path.join(root, 'repair-web')
const result = selectUi(root, process.argv.slice(2))
const out = path.join(cwd, 'test-results', 'ui-selection')
fs.mkdirSync(out, { recursive: true })
fs.writeFileSync(path.join(out, 'scope.json'), JSON.stringify(result, null, 2))
console.log(JSON.stringify(result))
if (!result.files.length) {
  if (process.argv.slice(2).join(' ') !== '--affected' || result.reason !== '未检测到产品界面改动')
    throw Error('没有可执行的 UI 用例，请核对变更和选择条件')
  console.log('UI 验收不适用：未检测到产品界面改动。实际执行 0 条，未计为通过。')
  process.exit(0)
}
const env = { ...process.env, CATEGORY_EVIDENCE_DIR: out, E2E_EVIDENCE_DIR: out }
for (const group of ['TASK', 'NOTIFICATION', 'PROGRESS', 'REPORT', 'DISPATCH', 'EMERGENCY']) {
  env[group + '_SHOTS'] = path.join(out, group)
  fs.mkdirSync(env[group + '_SHOTS'], { recursive: true })
}
const list = path.join(out, 'tests.txt')
fs.writeFileSync(list, result.list.join('\n') + '\n')
const run = spawnSync(process.execPath, ['node_modules/@playwright/test/cli.js', 'test', '-c', 'playwright.ui.config.ts',
  '--test-list', list], { cwd, env, stdio: 'inherit' })
if (run.status !== 0) process.exit(run.status ?? 1)
const report = JSON.parse(fs.readFileSync(path.join(cwd, 'test-results/ui.json')))
const stats = report.stats
if (!stats.expected || stats.skipped || stats.flaky || stats.unexpected || stats.expected !== result.count)
  throw Error('验收数量不符或存在跳过、失败、重试不稳定')

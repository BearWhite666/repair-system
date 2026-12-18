import { test } from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'
import { spawnSync } from 'node:child_process'

function run(t, step, baseline, report, archived = false) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'repair-phase-'))
  t.after(() => fs.rmSync(root, { recursive: true, force: true }))
  const base = path.join(root, '.BearWhite/sdlc-workflow')
  const put = (name, text) => { const file = path.join(base, name); fs.mkdirSync(path.dirname(file), { recursive: true }); fs.writeFileSync(file, text) }
  put('state.md', '- profile: full\n- 当前阶段: build\n- 当前功能: demo\n- 当前子阶段: ' + step + '\n- 跳过阶段: 无\n- 下一步命令: sdlc:build\n')
  put('traceability.md', '# trace')
  if (!archived) put('build/demo/功能设计.md', 'REQ-demo-01\n## 测试增量\nTC-demo-U-01')
  if (baseline || archived) put('build/archive/demo/功能设计.md', 'REQ-demo-01')
  if (report) put('build/demo/测试报告.md', '# report')
  const result = spawnSync(process.execPath, [path.resolve('.agents/skills/sdlc-workflow/scripts/sdlc-check.mjs'), '--root', root, '--json'], { encoding: 'utf8' })
  assert.notEqual(result.status, 2, result.stderr)
  return JSON.parse(result.stdout).gaps
}

test('B1 draft can exist before a baseline or report', t => {
  const gaps = run(t, 'B1', false, false)
  assert(!gaps.some(x => /实施基线|测试报告|功能归档/.test(x)))
})
test('B2 requires a baseline', t => assert(run(t, 'B2', false, false).some(x => /实施基线/.test(x))))
test('B3 baseline is not a completed archive', t => {
  const gaps = run(t, 'B3', true, false)
  assert(!gaps.some(x => /功能归档|测试报告/.test(x)))
})
test('B5 requires a test report', t => assert(run(t, 'B5', true, false).some(x => /测试报告/.test(x))))
test('B6 requires completed archive', t => assert(run(t, 'B6', true, true).some(x => /功能归档/.test(x))))
test('a completed archive cannot omit its final report', t => assert(run(t, 'B6', true, false, true).some(x => /归档 demo 缺少功能归档/.test(x))))

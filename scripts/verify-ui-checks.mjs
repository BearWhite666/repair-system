import fs from 'node:fs'
import path from 'node:path'
import { spawnSync } from 'node:child_process'

const out = process.env.UI_LOG_DIR
if (out) fs.mkdirSync(out, { recursive: true })
const checks = []
for (const task of ['lint', 'format:check', 'stylelint', 'test:unit', 'build']) {
  const startedAt = new Date().toISOString()
  const result = spawnSync(process.platform === 'win32' ? 'npm.cmd' : 'npm', ['run', task], {
    cwd: 'repair-web', encoding: 'utf8', shell: process.platform === 'win32', timeout: 180000,
  })
  checks.push({ command: 'npm run ' + task, cwd: 'repair-web', startedAt, exitCode: result.status, stdout: result.stdout, stderr: result.stderr, error: result.error?.message })
  console.log(task, result.status)
  if (out) fs.writeFileSync(path.join(out, 'ui-verification-checks.json'), JSON.stringify(checks, null, 2) + '\n')
}
if (checks.some(check => check.exitCode !== 0)) process.exitCode = 1

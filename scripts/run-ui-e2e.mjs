import fs from 'node:fs'
import path from 'node:path'
import { spawnSync } from 'node:child_process'
const out = process.env.UI_LOG_DIR
if (out) fs.mkdirSync(out, { recursive: true })
const result = spawnSync(process.platform === 'win32' ? 'npx.cmd' : 'npx', ['--no-install', 'playwright', 'test', '-c', 'playwright.visual.config.ts', '--reporter=json'], {
  cwd: 'repair-web', encoding: 'utf8', shell: process.platform === 'win32', timeout: 180000,
})
if (out) fs.writeFileSync(path.join(out, 'ui-e2e-results.json'), result.stdout || '{}')
else if (result.stdout) console.log(result.stdout)
if (result.stderr) {
  if (out) fs.writeFileSync(path.join(out, 'ui-e2e-stderr.txt'), result.stderr)
  else console.error(result.stderr)
}
console.log('Playwright exit', result.status)
process.exitCode = result.status ?? 1

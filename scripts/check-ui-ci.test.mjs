import test from 'node:test'
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
import fs from 'node:fs'
import { checkNpmScripts, checkUiCi, parseWorkflow, verifyProject } from './check-ui-ci.mjs'

const root = fileURLToPath(new URL('../', import.meta.url))
const fresh = () => parseWorkflow(root)
const step = (workflow, job, name) => workflow.jobs[job].steps.find(item => item.name === name)
const fails = (mutate, message) => {
  const workflow = fresh()
  mutate(workflow)
  assert.match(checkUiCi(workflow).join('\n'), message)
}

test('actual parsed CI contract passes from current repository', () => {
  assert.deepEqual(verifyProject(root), [])
  const result = spawnSync(process.execPath, [path.join(root, 'scripts/check-ui-ci.mjs')], {
    cwd: root, encoding: 'utf8',
  })
  assert.equal(result.status, 0, result.stderr)
})

test('unrelated Python job addition does not alter UI CI contract', () => {
  const workflow = fresh()
  workflow.jobs['python-extra'] = { 'runs-on': 'ubuntu-latest', steps: [{ run: 'python --version' }] }
  assert.deepEqual(checkUiCi(workflow), [])
})

for (const [job, name] of [
  ['frontend-build','Verify UI CI contract'],
  ['frontend-build','Type check and build'],
  ['frontend-lint','ESLint'],
  ['frontend-lint','Prettier check'],
  ['frontend-lint','Enforce design tokens in CSS with Stylelint'],
  ['frontend-lint','Enforce design tokens in Vue with Stylelint'],
  ['frontend-lint','SDLC checker regression tests'],
  ['frontend-lint','Verify shared UI rendering relationships'],
  ['frontend-lint','Strict SDLC and UI evidence gate'],
  ['frontend-unit','Unit tests'],
  ['frontend-e2e','Run E2E'],
]) {
  test('removed required step fails: ' + job + ' / ' + name, () => {
    fails(workflow => { workflow.jobs[job].steps = workflow.jobs[job].steps.filter(s => s.name !== name) }, /expected exactly one step/)
  })
}

for (const [name, mutation, expected] of [
  ['echo instead of running', (w) => { step(w,'frontend-lint','ESLint').run = 'echo npm run lint' }, /required run changed/],
  ['ignore command failure', (w) => { step(w,'frontend-lint','ESLint').run = 'npm run lint || true' }, /required run changed/],
  ['wrong working directory', (w) => { step(w,'frontend-lint','ESLint')['working-directory'] = '.' }, /working-directory changed/],
  ['step continue-on-error', (w) => { step(w,'frontend-lint','Strict SDLC and UI evidence gate')['continue-on-error'] = true }, /step execution override continue-on-error/],
  ['step always skipped', (w) => { step(w,'frontend-lint','Strict SDLC and UI evidence gate').if = false }, /step execution override if/],
  ['step shell masks failure', (w) => { step(w,'frontend-build','Verify UI CI contract').shell = 'bash {0} || true' }, /step execution override shell/],
  ['job always skipped', (w) => { w.jobs['frontend-build'].if = false }, /job condition changed/],
  ['job continue-on-error', (w) => { w.jobs['frontend-unit']['continue-on-error'] = true }, /job execution override continue-on-error/],
  ['job shell masks failure', (w) => { w.jobs['frontend-lint'].defaults = {run:{shell:'bash {0} || true'}} }, /job execution override defaults/],
  ['workflow shell masks failure', (w) => { w.defaults = {run:{shell:'bash {0} || true'}} }, /workflow must not override execution via defaults/],
  ['required PR E2E condition weakened', (w) => { w.jobs['frontend-e2e'].if = false }, /job condition changed/],
  ['trigger hides UI changes', (w) => { w.on.pull_request['paths-ignore'] = ['repair-web/**'] }, /workflow triggers/],
  ['prerequisite installation skipped', (w) => { step(w,'frontend-build','Install dependencies').if = false }, /step execution override if/],
  ['existing test step no longer includes checker tests', (w) => { step(w,'frontend-lint','SDLC checker regression tests').run = 'node --test .agents/skills/sdlc-workflow/scripts/*.test.mjs' }, /required run changed/],
  ['E2E API environment modified', (w) => { step(w,'frontend-e2e','Run E2E').env.E2E_BASE_URL = 'http://example.invalid' }, /required environment changed/],
]) {
  test(name + ' is rejected', () => fails(mutation, expected))
}


const manifest = () => JSON.parse(fs.readFileSync(path.join(root, 'repair-web/package.json'), 'utf8'))

test('actual npm script implementations used by CI pass', () => {
  assert.deepEqual(checkNpmScripts(manifest()), [])
})

test('npm lint command replaced by echo is rejected independently of YAML', () => {
  const pkg = manifest()
  pkg.scripts.lint = 'echo pass'
  assert.match(checkNpmScripts(pkg).join('\n'), /scripts\.lint/)
})

test('npm unit-test command replaced by exit 0 is rejected independently of YAML', () => {
  const pkg = manifest()
  pkg.scripts['test:unit'] = 'exit 0'
  assert.match(checkNpmScripts(pkg).join('\n'), /scripts\.test:unit/)
})

test('missing npm stylesheet check is rejected', () => {
  const pkg = manifest()
  delete pkg.scripts.stylelint
  assert.match(checkNpmScripts(pkg).join('\n'), /scripts\.stylelint/)
})

test('CI development server npm script is also protected', () => {
  const pkg = manifest()
  pkg.scripts.dev = 'echo not-started'
  assert.match(checkNpmScripts(pkg).join('\n'), /scripts\.dev/)
})

test('unused npm test:e2e script is not part of the direct npx Playwright contract', () => {
  const pkg = manifest()
  delete pkg.scripts['test:e2e']
  assert.deepEqual(checkNpmScripts(pkg), [])
})

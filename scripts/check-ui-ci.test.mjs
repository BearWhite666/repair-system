import test from 'node:test'
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
import fs from 'node:fs'
import { checkNpmScripts, checkUiCi, checkNoVisualGate, checkProjectUiScope, parseWorkflow, verifyProject } from './check-ui-ci.mjs'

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

test('historical baseline must be fetched before checking test inventory, regressions and shared UI rendering', () => {
  fails(workflow => {
    const steps = workflow.jobs['frontend-lint'].steps
    const fetch = steps.findIndex(item => item.name === 'Fetch historical UI evidence baseline')
    const reuse = steps.findIndex(item => item.name === 'Verify shared UI rendering relationships')
    ;[steps[fetch], steps[reuse]] = [steps[reuse], steps[fetch]]
  }, /Verify shared UI rendering relationships: gate order changed/)
})

test('shallow frontend check must retain actual history and prove the asset receipt anchor', () => {
  for (const condition of [/--unshallow /, /^git merge-base[^\n]*\n/m]) {
    fails(workflow => {
      const fetch = step(workflow, 'frontend-lint', 'Fetch historical UI evidence baseline')
      fetch.run = fetch.run.replace(condition, '')
    }, /Fetch historical UI evidence baseline/)
  }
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

test('system aliases may not restore the mixed suite', () => {
  const pkg = manifest()
  pkg.scripts['test:e2e'] = 'playwright test'
  assert.match(checkNpmScripts(pkg).join('\n'), /test:e2e/)
})
test('reject duplicate feature branch pushes', () => fails(w=>{w.on.push.branches=['**']}, /workflow triggers/))
test('reject old mixed command', () => fails(w=>{step(w,'frontend-e2e','Run E2E').run='npx playwright test'}, /required run changed/))
test('reject missing RabbitMQ', () => fails(w=>{delete w.jobs['frontend-e2e'].services.rabbitmq}, /missing isolated rabbitmq/))
test('reject reduced integration selection', () => fails(w=>{step(w,'backend-integration','Run database and messaging contracts').run='mvn test -Dtest=AuthMySqlIntegrationTest'}, /mandatory command/))
test('reject ignored result verification', () => fails(w=>{step(w,'backend-tests','Verify backend results').if=false}, /mandatory command/))

test('reject ignored base synchronization failure or shallow PR checkout',()=>{
  fails(w=>{step(w,'branch-up-to-date','Verify branch contains latest base branch').run='true'},/actual base fetch and ancestor check/)
  fails(w=>{step(w,'branch-up-to-date','Verify branch contains latest base branch')['continue-on-error']=true},/unexpected execution override/)
  fails(w=>{step(w,'branch-up-to-date','Checkout PR head').with['fetch-depth']=1},/actual base fetch and ancestor check/)
})
test('reject ignored backend/Python failures and skipped prerequisites',()=>{
  fails(w=>{step(w,'backend-static','ArchUnit').run+=' || true'},/mandatory command/)
  fails(w=>{step(w,'backend-tests','Set up JDK 17').if=false},/unexpected prerequisite override/)
  fails(w=>{w.jobs['python-tests'].defaults={run:{shell:'bash {0} || true'}}},/unexpected mandatory job execution override/)
  fails(w=>{step(w,'python-tests','Install locked Python dependencies').run='echo pass'},/mandatory command/)
  fails(w=>{step(w,'python-static','Ruff, Mypy, and import contracts')['continue-on-error']=true},/mandatory command/)
})

test('UI is accepted by the user, not by screenshot jobs; the system journeys stay required',()=>{
  assert.deepEqual(checkNoVisualGate(fresh()),[])
  for (const run of ['npm run test:ui:all','node scripts/run-ui-e2e.mjs --all','npx playwright test --update-snapshots']) {
    const w=fresh(); w.jobs['frontend-lint'].steps.push({run})
    assert.match(checkNoVisualGate(w).join(' '),/visual automation/)
  }
  const w=fresh(); delete w.jobs['frontend-e2e']
  assert.match(checkUiCi(w).join(' '),/missing job/)
})

test('project frontend roots cannot be disabled or selectively hidden',()=>{
  const ui={mode:'present',sourceRoots:['repair-web/src','repair-web/public']}
  for(const [schemaVersion,key] of [[1,'uiProject'],[2,'ui']]) {
    assert.deepEqual(checkProjectUiScope({schemaVersion,[key]:ui}),[])
    for(const scope of [null,{mode:'none',reason:'not UI'},{mode:'present',sourceRoots:['repair-web/public']},{mode:'present',sourceRoots:['repair-web/src']}]) {
      assert.match(checkProjectUiScope({schemaVersion,[key]:scope}).join(' '),/real frontend source roots/)
    }
  }
})

test('historical baseline must precede the Git-backed test inventory regression', () => {
  fails(workflow => {
    const steps = workflow.jobs['frontend-lint'].steps
    const fetch = steps.findIndex(item => item.name === 'Fetch historical UI evidence baseline')
    const regression = steps.findIndex(item => item.name === 'SDLC checker regression tests')
    ;[steps[fetch], steps[regression]] = [steps[regression], steps[fetch]]
  }, /order/)
})

test('system journeys require real offline Agent runtime and locked dependencies',()=>{
  fails(w=>{w.jobs['frontend-e2e'].steps=w.jobs['frontend-e2e'].steps.filter(s=>s.name!=='Set up Python 3.12 for offline Agent')},/offline Agent Python prerequisite/)
  fails(w=>{step(w,'frontend-e2e','Install locked offline Agent dependencies').run='echo pass'},/required run changed/)
  fails(w=>{step(w,'frontend-e2e','Set up Python 3.12 for offline Agent').if=false},/unexpected prerequisite override/)
})

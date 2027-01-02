// The UI fingerprint protocol is independent of workflow configuration.
// This project adapter checks the actual parsed workflow, not textual mentions of commands.
import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
import { pathToFileURL } from 'node:url'
import { readProjectIndex } from './project-resource-index.mjs'

const workflowPath = '.github/workflows/ci.yml'
const nodeTest = 'node --test .agents/skills/sdlc-workflow/scripts/*.test.mjs scripts/*.test.mjs'
const guard = 'node scripts/check-ui-ci.mjs'
const originalUiAssetReceiptCheckout = 'b9e71c04c9e709edaa92025178407ce184e80036'
const historicalUiFetch = [
  'if test "$(git rev-parse --is-shallow-repository)" = true; then',
  '  git fetch --no-tags --filter=blob:none --unshallow origin "$(git rev-parse HEAD)"',
  'fi',
  'git cat-file -e ec18a540e2160213d4316e65d6d3ab051f1478f6^{commit}',
  'git cat-file -e 30ea1e64a62ee2f96bbd8d7f018a7e2b2a5ddeed^{commit}',
  'git merge-base --is-ancestor ' + originalUiAssetReceiptCheckout + ' HEAD',
].join('\n')
const rule = (name, run, cwd) => ({ name, run, cwd })
const install = rule('Install dependencies', 'npm ci --prefer-offline --no-audit', 'repair-web')
const commands = {
  'frontend-build': [
    install,
    rule('Verify UI CI contract', guard),
    rule('Type check and build', 'npm run build', 'repair-web'),
    rule('Type check system tests', 'npm run typecheck:system', 'repair-web'),
  ],
  'frontend-lint': [
    install,
    rule('ESLint', 'npm run lint', 'repair-web'),
    rule('Prettier check', 'npm run format:check', 'repair-web'),
    rule('Enforce design tokens in CSS with Stylelint', 'npm run stylelint -- --ignore-disables', 'repair-web'),
    rule('Enforce design tokens in Vue with Stylelint', 'node scripts/check-ui-token-styles.mjs'),
    rule('Fetch historical UI evidence baseline', historicalUiFetch),
    rule('SDLC checker regression tests', nodeTest),
    rule('Verify test inventory', 'node scripts/check-test-inventory.mjs'),
    rule('Verify shared UI rendering relationships', 'node scripts/check-ui-reuse.mjs'),
    rule('Strict SDLC and UI evidence gate', 'node .agents/skills/sdlc-workflow/scripts/sdlc-check.mjs --root . --strict-ui'),
  ],
  'frontend-unit': [
    install,
    rule('Unit tests', 'npm run test:unit', 'repair-web'),
  ],
  'frontend-e2e': [
    install,
    rule('Install locked offline Agent dependencies', 'python -m pip install -r requirements-linux-py312.lock\npython -m pip check', 'repair-ai'),
    rule('Build backend', 'mvn -B -DskipTests package', 'repair-server'),
    rule('Install Playwright browser', 'npx playwright install --with-deps chromium', 'repair-web'),
    rule('Prepare isolated services', 'bash scripts/ci-isolation.sh system'),
    rule('Start isolated application and seed', 'bash scripts/ci-browser.sh system'),
    rule('Run E2E', 'npm run test:system', 'repair-web'),
    rule('Verify system journeys', 'node scripts/check-test-results.mjs system'),
  ],
}

function own(object, key) {
  return Object.hasOwn(object ?? {}, key)
}

function equal(a, b) {
  if (a === b) return true
  if (!a || !b || typeof a !== 'object' || typeof b !== 'object') return false
  if (Array.isArray(a) !== Array.isArray(b)) return false
  const keys = Object.keys(a)
  return keys.length === Object.keys(b).length && keys.every(key => own(b, key) && equal(a[key], b[key]))
}

export function parseWorkflow(root = process.cwd(), file=workflowPath) {
  // js-yaml and its dependencies are already fixed by repair-web/package-lock.json.
  // The actual CI invokes this only after npm ci, not via an external tool or network.
  const require = createRequire(path.join(path.resolve(root), 'repair-web/package.json'))
  const yaml = require('js-yaml')
  return yaml.load(fs.readFileSync(path.join(root, file), 'utf8'))
}

const serviceIds = { MYSQL_ID: '${{ job.services.mysql.id }}', REDIS_ID: '${{ job.services.redis.id }}', RABBIT_ID: '${{ job.services.rabbitmq.id }}' }
const integration = 'AuthMySqlIntegrationTest,AdminBootstrapMySqlIntegrationTest,CategoryMySqlIntegrationTest,ReportMySqlIntegrationTest,UserAdminMySqlIntegrationTest,TaskMySqlContractTest,TaskMySqlCapacityTest,TaskV17MigrationTest,NoticeRabbitIntegrationTest'

export function checkUiCi(workflow) {
  const failures = []
  const require = (ok, label) => { if (!ok) failures.push(label) }
  require(equal(workflow?.on, {
    push: { branches: ['main', 'master'] },
    pull_request: { branches: ['main', 'master'] },
    workflow_dispatch: null,
  }), 'workflow triggers must preserve push, pull_request and workflow_dispatch without path skipping or duplicate feature pushes')
  for (const key of ['defaults', 'env']) require(!own(workflow, key), 'workflow must not override execution via ' + key)

  for (const [name, expected] of Object.entries(commands)) {
    const job = workflow?.jobs?.[name]
    if (!job || typeof job !== 'object' || !Array.isArray(job.steps)) {
      failures.push(name + ': missing job or steps')
      continue
    }
    require(job.name === name, name + ': required job name changed')
    require(job['runs-on'] === 'ubuntu-latest', name + ': required runner changed')
    require(!own(job, 'if'), name + ': job condition changed')
    for (const key of ['continue-on-error', 'defaults', 'env', 'needs', 'strategy', 'timeout-minutes', 'container']) {
      require(!own(job, key), name + ': unexpected job execution override ' + key)
    }

    // Every existing gate step must exist once, in its original relative order. A command
    // merely appearing in a comment, echo, replacement step, or ignored shell is insufficient.
    let previous = -1
    for (const entry of expected) {
      const matches = job.steps.map((step, index) => ({ step, index }))
        .filter(({ step }) => step?.name === entry.name)
      if (matches.length !== 1) {
        failures.push(name + ': expected exactly one step ' + entry.name)
        continue
      }
      const { step, index } = matches[0]
      const label = name + ' / ' + entry.name
      require(index > previous, label + ': gate order changed')
      previous = index
      require(typeof step.run === 'string' && step.run.trimEnd() === entry.run, label + ': required run changed')
      require(entry.cwd === undefined ? !own(step, 'working-directory') : step['working-directory'] === entry.cwd,
        label + ': working-directory changed')
      for (const key of ['if', 'continue-on-error', 'shell', 'timeout-minutes', 'uses', 'with']) {
        require(!own(step, key), label + ': unexpected step execution override ' + key)
      }
      const expectedEnvs = {
        'Prepare isolated services': serviceIds,
        'Start isolated application and seed': { MYSQL_ID: serviceIds.MYSQL_ID },
        'Run E2E': { E2E_BASE_URL: 'http://127.0.0.1:5174', E2E_EVIDENCE_DIR: 'test-results/evidence' },
      }
      require(own(expectedEnvs, entry.name) ? equal(step.env, expectedEnvs[entry.name]) : !own(step, 'env'),
        label + ': required environment changed')
    }

    const beforeInstall = job.steps.findIndex(step => step?.name === 'Install dependencies')
    const checkout = job.steps.filter(step => step?.name === 'Checkout')
    const setup = job.steps.filter(step => step?.name === 'Set up Node.js 22')
    require(checkout.length === 1 && checkout[0].uses === 'actions/checkout@v4'
      && !own(checkout[0], 'with') && job.steps.indexOf(checkout[0]) < beforeInstall,
    name + ': checkout prerequisite changed')
    require(setup.length === 1 && setup[0].uses === 'actions/setup-node@v4' &&
      equal(setup[0].with, {'node-version':'22',cache:'npm','cache-dependency-path':'repair-web/package-lock.json'})
      && job.steps.indexOf(setup[0]) < beforeInstall, name + ': Node/npm prerequisite changed')
    if (name === 'frontend-e2e') {
      const py = job.steps.filter(step => step?.name === 'Set up Python 3.12 for offline Agent')
      const dependencies = job.steps.findIndex(step => step?.name === 'Install locked offline Agent dependencies')
      require(py.length === 1 && py[0].uses === 'actions/setup-python@v5' &&
        equal(py[0].with, {'python-version':'3.12',cache:'pip','cache-dependency-path':'repair-ai/requirements-linux-py312.lock'}) &&
        job.steps.indexOf(py[0]) < dependencies, name + ': offline Agent Python prerequisite changed')
      for (const step of py) for (const key of ['if','continue-on-error','shell','env','timeout-minutes','run','working-directory'])
        require(!own(step,key), name + ' / ' + step.name + ': unexpected prerequisite override ' + key)
    }
    for (const step of [...checkout, ...setup]) {
      for (const key of ['if','continue-on-error','shell','env','timeout-minutes','run','working-directory']) {
        require(!own(step, key), name + ' / ' + step.name + ': unexpected prerequisite override ' + key)
      }
    }
  }
  for (const name of ['backend-tests','backend-integration','backend-static','python-static','python-tests','branch-up-to-date']) {
    const job = workflow?.jobs?.[name]
    require(job?.name === name && job['runs-on']==='ubuntu-latest' &&
      (name === 'branch-up-to-date' ? job.if === "github.event_name == 'pull_request'" : !own(job,'if')), name + ': mandatory job missing or skipped')
    for (const key of ['continue-on-error','defaults','env','needs','strategy','timeout-minutes','container'])
      require(!own(job,key),name+': unexpected mandatory job execution override '+key)
  }
  const branch=workflow?.jobs?.['branch-up-to-date']
  const branchRun="git fetch --no-tags origin \"+refs/heads/${BASE_REF}:refs/remotes/origin/${BASE_REF}\"\nif git merge-base --is-ancestor \"origin/${BASE_REF}\" HEAD; then\n  echo \"\u5206\u652f\u5df2\u5305\u542b\u6700\u65b0\u7684 ${BASE_REF}\"\nelse\n  echo \"\u5206\u652f\u672a\u5305\u542b\u6700\u65b0\u7684 ${BASE_REF}\uff0c\u8bf7\u5148\u540c\u6b65\u4e3b\u5206\u652f\u518d\u63a8\u9001 PR\" >&2\n  exit 1\nfi"
  const branchCheckout=branch?.steps?.[0], branchGate=branch?.steps?.[1]
  require(branchCheckout?.uses==='actions/checkout@v4' &&
    equal(branchCheckout.with,{ref:'${{ github.event.pull_request.head.sha }}','fetch-depth':0}) &&
    branchGate?.run?.trimEnd()===branchRun &&
    equal(branchGate.env,{BASE_REF:'${{ github.event.pull_request.base.ref }}'}) &&
    branch?.steps?.length===2, 'branch-up-to-date: actual base fetch and ancestor check required')
  for (const step of [branchCheckout,branchGate])
    for (const key of ['if','continue-on-error','shell','timeout-minutes','working-directory'])
      require(!own(step,key),'branch-up-to-date: unexpected execution override '+key)
  require(!own(branchCheckout,'run')&&!own(branchCheckout,'env')&&!own(branchGate,'uses')&&!own(branchGate,'with'),
    'branch-up-to-date: unexpected prerequisite or command override')

  for (const name of ['frontend-e2e','backend-integration']) {
    const job = workflow?.jobs?.[name]
    for (const [kind, image, port] of [['mysql','mysql:8.0','13328:3306'],['redis','redis:7','16407:6379'],['rabbitmq','rabbitmq:4.2','15682:5672']]) {
      const service = job?.services?.[kind]
      require(service?.image === image && equal(service.ports,[port]), name + ': missing isolated ' + kind)
    }
  }
  const checks = {
    'backend-integration': [['bash scripts/ci-isolation.sh integration',undefined,serviceIds],
      ['mvn -B test -Dtest=' + integration,'repair-server'],['node scripts/check-test-results.mjs integration']],
    'backend-tests': [['mvn -B test','repair-server'],['node scripts/check-test-results.mjs backend']],
    'backend-static': [['mvn -B checkstyle:check','repair-server'],['mvn -B test -Dtest=ArchitectureTest','repair-server'],['node scripts/check-test-results.mjs architecture']],
    'python-static': [['python -m pip install -r requirements-linux-py312.lock\npython -m pip check','repair-ai'],['python -B scripts/check.py static','repair-ai']],
    'python-tests': [['python -m pip install -r requirements-linux-py312.lock\npython -m pip check','repair-ai'],['python -B scripts/check.py tests','repair-ai']],
  }
  for (const [name, rules] of Object.entries(checks)) {
    const job = workflow?.jobs?.[name]
    const checkout=job?.steps?.[0], setup=job?.steps?.[1]
    const python=name.startsWith('python-')
    require(checkout?.uses==='actions/checkout@v4' && !own(checkout,'with') &&
      setup?.uses===(python?'actions/setup-python@v5':'actions/setup-java@v4') &&
      equal(setup?.with,python?{'python-version':'3.12',cache:'pip','cache-dependency-path':'repair-ai/requirements-linux-py312.lock'}
        :{distribution:'temurin','java-version':'17',cache:'maven'}),name+': mandatory checkout/runtime prerequisite changed')
    for (const step of [checkout,setup])
      for (const key of ['if','continue-on-error','shell','timeout-minutes','working-directory','env','run'])
        require(!own(step,key),name+': unexpected prerequisite override '+key)
    let last = 1
    for (const [command, dir, env] of rules) {
      const hits=job?.steps?.map((s,i)=>({s,i})).filter(({s})=>s.run?.trimEnd()===command)??[]
      const {s,i:index}=hits[0]??{}
      require(hits.length===1 && index > last && s?.['working-directory'] === dir && equal(s?.env,env) &&
        !['if','shell','continue-on-error','timeout-minutes','uses','with'].some(k=>own(s,k)), name + ': mandatory command changed or skipped: ' + command)
      last = index
    }
  }
  return failures
}

// npm run delegates to package.json. Check the commands actually used by the protected
// jobs.
const npmScripts = {
  dev: 'vite',
  build: 'vue-tsc -b && vite build',
  lint: 'eslint src',
  'format:check': 'prettier --check .',
  stylelint: 'stylelint "src/**/*.css"',
  'test:unit': 'vitest run',
  'test:system': 'playwright test -c playwright.system.config.ts',
  'test:e2e': 'npm run test:system',
  'typecheck:system': 'tsc -p tsconfig.system.json',
  'test:ui': 'node ../scripts/run-ui-e2e.mjs',
  'test:ui:all': 'npm run test:ui -- --all',
  'test:ui:affected': 'npm run test:ui -- --affected',
}

export function checkNpmScripts(manifest) {
  const failures = []
  for (const [name, command] of Object.entries(npmScripts)) {
    if (manifest?.scripts?.[name] !== command) {
      failures.push('repair-web/package.json / scripts.' + name + ': required npm command changed or missing')
    }
  }
  return failures
}

// The local UI harness is available for debugging. It is not a protected visual gate.
export function checkNoVisualGate(workflow) {
  const gaps=[]
  for(const [id,job] of Object.entries(workflow?.jobs??{})){
    const contents=[id,job.uses??'',...(job.steps??[]).map(step=>(step.run??'')+' '+(step.uses??''))].join('\n')
    if(/ui-acceptance|test:ui(?:[:\s]|$)|(?:collect-ui-evidence|run-ui-e2e)\.mjs|--update-snapshots|playwright\.visual/i.test(contents))gaps.push(id+': visual automation is not a protected CI requirement')
  }
  return gaps
}

// Application-specific UI roots are fixed here, not hardcoded in the reusable SDLC checker.
export function checkProjectUiScope(index) {
  const gaps=[]
  const ui=index?.schemaVersion===2 ? index.ui : index?.uiProject
  const roots=ui?.sourceRoots
  if(ui?.mode!=='present' || !Array.isArray(roots) ||
    !['repair-web/src','repair-web/public'].every(root=>roots.includes(root)))
    gaps.push('repair-system requires its real frontend source roots repair-web/src and repair-web/public')
  return gaps
}

export function verifyProject(root = process.cwd()) {
  const manifest = JSON.parse(fs.readFileSync(path.join(root, 'repair-web/package.json'), 'utf8'))
  const failures = [...checkUiCi(parseWorkflow(root)), ...checkNpmScripts(manifest)]
  const index = readProjectIndex(root)
  failures.push(...checkProjectUiScope(index))
  if(index?.legacyUiBaseline!=='30ea1e64a62ee2f96bbd8d7f018a7e2b2a5ddeed') failures.push('migration baseline must match the pinned original checkout')
  if (index?.schemaVersion === 2 && index.ui?.legacyAssetRegistryBaseline !== originalUiAssetReceiptCheckout) {
    failures.push('legacy UI asset approval migration must match the pinned original receipt checkout')
  }
  for(const f of fs.readdirSync(path.join(root,'.github/workflows')).filter(f=>/\.ya?ml$/.test(f))){
    const w=parseWorkflow(root,'.github/workflows/'+f)
    if (Object.hasOwn(w.on ?? {},'pull_request') || Object.hasOwn(w.on ?? {},'push')) failures.push(...checkNoVisualGate(w))
  }
  if (!fs.existsSync(path.join(root, 'scripts/check-ui-ci.test.mjs'))) failures.push('missing CI contract regression tests')
  return failures
}

if (process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href) {
  try {
    const failures = verifyProject()
    if (failures.length) {
      for (const failure of failures) console.error('[GAP]', failure)
      process.exitCode = 1
    } else console.log('UI CI contract PASS: frontend-build, frontend-lint, frontend-unit, frontend-e2e')
  } catch (error) {
    console.error('[GAP] Unable to validate UI CI contract:', error.message)
    process.exitCode = 1
  }
}

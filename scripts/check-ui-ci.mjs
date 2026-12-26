// The UI fingerprint protocol is independent of workflow configuration.
// This project adapter checks the actual parsed workflow, not textual mentions of commands.
import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
import { pathToFileURL } from 'node:url'

const workflowPath = '.github/workflows/ci.yml'
const nodeTest = 'node --test .agents/skills/sdlc-workflow/scripts/*.test.mjs scripts/*.test.mjs'
const guard = 'node scripts/check-ui-ci.mjs'
const rule = (name, run, cwd) => ({ name, run, cwd })
const install = rule('Install dependencies', 'npm ci --prefer-offline --no-audit', 'repair-web')
const commands = {
  'frontend-build': [
    install,
    rule('Verify UI CI contract', guard),
    rule('Type check and build', 'npm run build', 'repair-web'),
  ],
  'frontend-lint': [
    install,
    rule('ESLint', 'npm run lint', 'repair-web'),
    rule('Prettier check', 'npm run format:check', 'repair-web'),
    rule('Enforce design tokens in CSS with Stylelint', 'npm run stylelint -- --ignore-disables', 'repair-web'),
    rule('Enforce design tokens in Vue with Stylelint', 'node scripts/check-ui-token-styles.mjs'),
    rule('SDLC checker regression tests', nodeTest),
    rule('Verify shared UI rendering relationships', 'node scripts/check-ui-reuse.mjs'),
    rule('Strict SDLC and UI evidence gate', 'node .agents/skills/sdlc-workflow/scripts/sdlc-check.mjs --root . --strict-ui'),
  ],
  'frontend-unit': [
    install,
    rule('Unit tests', 'npm run test:unit', 'repair-web'),
  ],
  'frontend-e2e': [
    rule('Build backend', 'mvn -B -DskipTests package', 'repair-server'),
    rule('Start backend', [
      'nohup java -jar target/repair-server-0.1.0-SNAPSHOT.jar --server.port=18080 > backend.log 2>&1 &',
      'for i in $(seq 1 90); do',
      '  if curl -fsS http://127.0.0.1:18080/actuator/health > /dev/null; then',
      '    exit 0',
      '  fi',
      '  sleep 2',
      'done',
      'cat backend.log',
      'exit 1',
    ].join('\n'), 'repair-server'),
    rule('Seed E2E accounts', [
      'docker run --rm --network host -i mysql:8.0 \\',
      '  mysql --default-character-set=utf8mb4 -h127.0.0.1 -P3306 -uroot -proot repair_e2e \\',
      '  < src/test/resources/db/seed/e2e-seed.sql',
    ].join('\n'), 'repair-server'),
    install,
    rule('Install Playwright browser', 'npx playwright install --with-deps chromium', 'repair-web'),
    rule('Start frontend', [
      'nohup npm run dev -- --port 5174 --host 127.0.0.1 > frontend.log 2>&1 &',
      'for i in $(seq 1 60); do',
      '  if curl -fsS http://127.0.0.1:5174 > /dev/null; then',
      '    exit 0',
      '  fi',
      '  sleep 1',
      'done',
      'cat frontend.log',
      'exit 1',
    ].join('\n'), 'repair-web'),
    rule('Run E2E', 'npx playwright test', 'repair-web'),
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

export function parseWorkflow(root = process.cwd()) {
  // js-yaml and its dependencies are already fixed by repair-web/package-lock.json.
  // The actual CI invokes this only after npm ci, not via an external tool or network.
  const require = createRequire(path.join(path.resolve(root), 'repair-web/package.json'))
  const yaml = require('js-yaml')
  return yaml.load(fs.readFileSync(path.join(root, workflowPath), 'utf8'))
}

export function checkUiCi(workflow) {
  const failures = []
  const require = (ok, label) => { if (!ok) failures.push(label) }
  require(equal(workflow?.on, {
    push: { branches: ['**'] },
    pull_request: { branches: ['main', 'master'] },
    workflow_dispatch: null,
  }), 'workflow triggers must preserve push, pull_request and workflow_dispatch without path/branch skipping')
  for (const key of ['defaults', 'env']) require(!own(workflow, key), 'workflow must not override execution via ' + key)

  for (const [name, expected] of Object.entries(commands)) {
    const job = workflow?.jobs?.[name]
    if (!job || typeof job !== 'object' || !Array.isArray(job.steps)) {
      failures.push(name + ': missing job or steps')
      continue
    }
    require(job.name === name, name + ': required job name changed')
    require(job['runs-on'] === 'ubuntu-latest', name + ': required runner changed')
    require(name === 'frontend-e2e'
      ? job.if === "github.event_name == 'pull_request'"
      : !own(job, 'if'), name + ': job condition changed')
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
        'Start backend': {
          SPRING_PROFILES_ACTIVE: 'test',
          SPRING_FLYWAY_ENABLED: 'true',
          SPRING_SQL_INIT_MODE: 'never',
          DB_URL: 'jdbc:mysql://127.0.0.1:3306/repair_e2e?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false',
          DB_USERNAME: 'root', DB_PASSWORD: 'root', REDIS_HOST: '127.0.0.1', REDIS_PORT: '6379',
        },
        'Start frontend': { VITE_API_TARGET: 'http://127.0.0.1:18080' },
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
    for (const step of [...checkout, ...setup]) {
      for (const key of ['if','continue-on-error','shell','env','timeout-minutes','run','working-directory']) {
        require(!own(step, key), name + ' / ' + step.name + ': unexpected prerequisite override ' + key)
      }
    }
  }
  return failures
}

// npm run delegates to package.json. Check the commands actually used by the protected
// jobs (Playwright is invoked directly with npx, so test:e2e is not part of this contract).
const npmScripts = {
  dev: 'vite',
  build: 'vue-tsc -b && vite build',
  lint: 'eslint src',
  'format:check': 'prettier --check .',
  stylelint: 'stylelint "src/**/*.css"',
  'test:unit': 'vitest run',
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

export function verifyProject(root = process.cwd()) {
  const manifest = JSON.parse(fs.readFileSync(path.join(root, 'repair-web/package.json'), 'utf8'))
  const failures = [...checkUiCi(parseWorkflow(root)), ...checkNpmScripts(manifest)]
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

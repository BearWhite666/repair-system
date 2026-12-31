import fs from 'node:fs'
import path from 'node:path'
import { pathToFileURL } from 'node:url'

// The identities are the mandatory risk-contract floor, including each parameterized
// method instance. Generated from the verified Surefire execution; new unique methods
// in an existing class can pass but never replace a required method.
const groups = JSON.parse(fs.readFileSync(new URL('./java-test-contract.json',import.meta.url),'utf8'))
const integration = groups.integration

// Strict, small reader for the Surefire XML schema used here. Keep the report gate
// dependency-free in Java jobs (no npm install). Comments, CDATA and log text are NOT
// testcase nodes. No DTD, external entities, nested suites or nested testcase counts.
function readSuite(xml) {
  const token = /<!--[\s\S]*?-->|<!\[CDATA\[[\s\S]*?\]\]>|<\?[\s\S]*?\?>|<\/?[A-Za-z_][\w:.-]*(?:\s+[\w:.-]+\s*=\s*(?:"[^"]*"|'[^']*'))*\s*\/?>|[^<]+/gy
  const stack=[]
  let offset=0, suite, finished=false
  const methods=new Set()
  const fail = () => { throw Error('Invalid, duplicate, skipped or failed Surefire XML') }
  const entities = new Map([['amp','&'],['lt','<'],['gt','>'],['quot','"'],['apos',"'"]])
  function unescape(value) {
    if (/&(?!amp;|lt;|gt;|quot;|apos;|#\d+;|#x[0-9a-fA-F]+;)/.test(value)) fail()
    return value.replace(/&(#x[0-9a-fA-F]+|#\d+|amp|lt|gt|quot|apos);/g,(_,entity)=>
      entity.startsWith('#') ? String.fromCodePoint(entity[1]==='x'?parseInt(entity.slice(2),16):Number(entity.slice(1))) : entities.get(entity))
  }
  while (offset<xml.length) {
    const match=token.exec(xml)
    if (!match || match.index!==offset) fail()
    offset=token.lastIndex
    const raw=match[0]
    if (raw.startsWith('<!--') || raw.startsWith('<?')) continue
    if (!raw.startsWith('<') || raw.startsWith('<![CDATA[')) {
      if (!stack.length && raw.trim()) fail()
      continue
    }
    const name=raw.match(/^<\/?([\w:.-]+)/)?.[1]
    if (!name) fail()
    if (raw.startsWith('</')) {
      if (stack.pop()!==name || !/^<\/[\w:.-]+\s*>$/.test(raw)) fail()
      if (!stack.length) finished=true
      continue
    }
    const attrs=Object.create(null)
    for (const [,key,v1,v2] of raw.matchAll(/\s+([\w:.-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/g)) {
      if (Object.hasOwn(attrs,key)) fail()
      if ((v1??v2).includes('<')) fail()
      attrs[key]=unescape(v1??v2)
    }
    const parent=stack.at(-1)
    if (!parent) {
      if (finished || suite || name!=='testsuite' || !attrs.name || !/^\d+$/.test(attrs.tests??'') ||
          ['skipped','errors','failures'].some(k=>attrs[k]!=='0')) fail()
      suite=attrs
    } else if (name==='testcase') {
      if (parent!=='testsuite' || (attrs.classname!==suite.name && !(suite.name==='edu.campus.repair.ArchitectureTest' && attrs.classname==='ArchitectureTest')) || !attrs.name || methods.has(attrs.name)) fail()
      methods.add(attrs.name)
    } else if (/^(?:skipped|failure|error|flakyFailure|flakyError|rerunFailure|rerunError|testsuite|testsuites)$/.test(name)) fail()
    else if (!(parent==='testsuite' && ['properties','system-out','system-err'].includes(name)) &&
             !(parent==='properties' && name==='property') &&
             !(parent==='testcase' && ['system-out','system-err'].includes(name))) fail()
    if (!raw.endsWith('/>')) stack.push(name)
    else if (!parent) finished=true
  }
  if (!finished || stack.length || !suite || methods.size===0 || methods.size!==Number(suite.tests)) fail()
  return {name:suite.name,methods}
}

export function verifyJava(group, xmlFiles) {
  if (!Object.hasOwn(groups,group)) throw Error('Unknown Java group')
  const expected = groups[group]
  const found = new Map()
  const shortNames = new Set()
  for (const xml of xmlFiles) {
    const {name,methods}=readSuite(xml)
    const short=name.split('.').at(-1)
    if (found.has(name) || shortNames.has(short)) throw Error('Duplicate Java report '+name)
    if (!Object.hasOwn(expected,name) && (group!=='backend' ||
        Object.hasOwn(integration,name) || Object.hasOwn(groups.architecture,name) ||
        short==='EmergencyBrowserTest' || Object.keys(integration).some(n=>n.endsWith('.'+short)) ||
        short==='ArchitectureTest')) throw Error('Unexpected Java group '+name)
    shortNames.add(short)
    found.set(name,methods)
  }
  for (const [name,required] of Object.entries(expected)) {
    const methods=found.get(name)
    if (!methods) throw Error('Missing required class '+name)
    for (const method of required) if (!methods.has(method)) throw Error('Missing required method '+name+'#'+method)
  }
  return Object.fromEntries([...found].map(([name,methods])=>[name.split('.').at(-1),methods.size]))
}

export function verifySystem(report) {
  const ids = new Set()
  function visit(suite) {
    for (const spec of suite.specs ?? []) {
      const id = spec.title.match(/^SYS-(\d{2})\s/)?.[1]
      const test = spec.tests[0]
      if (!id || ids.has(id) || !/^system[/\\]/.test(spec.file) || spec.tests.length !== 1 ||
          test.expectedStatus !== 'passed' || test.status !== 'expected' ||
          test.results.length !== 1 || test.results[0].status !== 'passed') throw Error('系统旅程重复、失败或重试 ' + spec.title)
      ids.add(id)
    }
    suite.suites?.forEach(visit)
  }
  visit(report)
  for (let i = 1; i <= 16; i++) if (!ids.has(String(i).padStart(2, '0'))) throw Error('漏跑系统旅程 ' + i)
  if (report.errors?.length || report.stats.expected !== ids.size || report.stats.skipped || report.stats.flaky || report.stats.unexpected)
    throw Error('系统旅程结果不完整')
  return [...ids]
}

if (process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href) {
  const [group, dir = 'repair-server/target/surefire-reports'] = process.argv.slice(2)
  const result = group === 'system' ? verifySystem(JSON.parse(fs.readFileSync('repair-web/test-results/system.json')))
    : verifyJava(group, fs.readdirSync(dir).filter(f => /^TEST-.*\.xml$/.test(f)).map(f => fs.readFileSync(path.join(dir,f),'utf8')))
  console.log(group, JSON.stringify(result))
}

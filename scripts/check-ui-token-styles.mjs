import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'
import { fileURLToPath } from 'node:url'

const project = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const web = path.join(project, 'repair-web')
const require = createRequire(path.join(web, 'package.json'))
const { parse } = require('@vue/compiler-sfc')
const stylelint = require('stylelint')
const configFile = path.join(web, '.stylelintrc.json')

async function lintCss(code, filename, startLine) {
  const result = await stylelint.lint({ code, codeFilename: filename + '.css', configFile, ignoreDisables: true })
  return result.results.flatMap(row => row.warnings.map(warning => ({
    line: startLine + warning.line - 1, rule: warning.rule, text: warning.text,
  })))
}

export async function checkVueStyles(source, filename) {
  const { descriptor, errors } = parse(source, { filename })
  if (errors.length) throw Error(filename + ' Vue parse error: ' + errors.join('; '))
  const results = []
  for (const block of descriptor.styles) {
    if (block.src) continue // External .css is covered by npm run stylelint.
    if (block.lang && block.lang !== 'css') throw Error(filename + ' needs a Stylelint parser for ' + block.lang)
    results.push(...await lintCss(block.content, filename, block.loc.start.line))
  }
  function* elements(node) {
    if (node?.type === 1) yield node // Vue compiler ELEMENT
    for (const child of node?.children ?? []) yield* elements(child)
  }
  for (const el of elements(descriptor.template?.ast)) {
    for (const prop of el.props) {
      if (prop.type === 6 && prop.name === 'style' && prop.value) {
        results.push(...await lintCss('.inline-style { ' + prop.value.content + ' }', filename, prop.value.loc.start.line))
      } else if (prop.type === 7 && prop.name === 'bind' && prop.arg?.isStatic && prop.arg.content === 'style') {
        results.push({ line: prop.loc.start.line, rule: 'ui-token-dynamic-style', text: 'Use a CSS class with design tokens instead of :style.' })
      }
    }
  }
  return results
}

function vueFiles(directory) {
  return fs.readdirSync(directory, { withFileTypes: true }).flatMap(entry => {
    const file = path.join(directory, entry.name)
    return entry.isDirectory() ? vueFiles(file) : entry.isFile() && file.endsWith('.vue') ? [file] : []
  })
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  let issues = 0
  const files = vueFiles(path.join(web, 'src'))
  for (const file of files) {
    const findings = await checkVueStyles(fs.readFileSync(file, 'utf8'), file)
    for (const issue of findings) console.error(path.relative(project, file) + ':' + issue.line + ' ' + issue.text)
    issues += findings.length
  }
  if (issues) process.exitCode = 1
  else console.log('Vue style token check passed (' + files.length + ' files)')
}

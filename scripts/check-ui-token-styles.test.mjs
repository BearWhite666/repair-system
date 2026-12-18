import { test } from 'node:test'
import assert from 'node:assert/strict'
import path from 'node:path'
import { checkVueStyles } from './check-ui-token-styles.mjs'

const file = path.resolve('repair-web/src/views/Sample.vue')
test('Vue Stylelint accepts semantic color tokens', async () => {
  assert.deepEqual(await checkVueStyles('<template><div /></template><style>.x { color: var(--bx-text-primary); background: transparent; }</style>', file), [])
})
test('Vue Stylelint rejects hard-coded hex and color functions', async () => {
  const r = await checkVueStyles('<template><div /></template><style>.x { color: #334455; background: rgb(20 30 40); }</style>', file)
  assert.ok(r.some(x => x.rule === 'color-no-hex'))
  assert.ok(r.some(x => x.rule === 'function-disallowed-list'))
})

test('Stylelint rejects hard-coded spacing, radius, typography and shadow', async () => {
  const r = await checkVueStyles('<template><div /></template><style>.x { padding: 0 12px; gap: 4px; border-radius: 12px; font-weight: 500; font-size: 12px; line-height: 1.5; box-shadow: 0 1px 2px currentColor; }</style>', file)
  assert.equal(r.filter(x => x.rule === 'declaration-property-value-allowed-list').length, 7)
})
test('Stylelint accepts matching tokens and CSS layout keywords', async () => {
  const r = await checkVueStyles('<template><div /></template><style>.x { margin: 0 auto; padding: 0 var(--bx-space-3); gap: var(--bx-inline-gap); border-radius: var(--bx-radius-lg); font-weight: var(--bx-font-medium); font-size: var(--bx-text-12); line-height: var(--bx-leading-normal); box-shadow: var(--bx-shadow-sm), var(--bx-shadow-focus); }</style>', file)
  assert.deepEqual(r, [])
})
test('Stylelint rejects wrong families, unknown token names, and local overrides', async () => {
  const r = await checkVueStyles('<template><div /></template><style>.x { --bx-space-3: 13px; padding: var(--bx-radius-md); gap: var(--bx-space-typo); color: var(--bx-blue-600); }</style>', file)
  assert.ok(r.some(x => x.rule === 'property-disallowed-list'))
  assert.equal(r.filter(x => x.rule === 'declaration-property-value-allowed-list').length, 2)
  assert.ok(r.some(x => x.rule === 'no-unknown-custom-properties'))
})
test('Vue inline declarations cannot bypass token lint', async () => {
  const r = await checkVueStyles('<template>\n<div style="padding: 12px" /><div :style="obj" />\n</template>', file)
  assert.deepEqual(r.map(x => x.rule), ['declaration-property-value-allowed-list', 'ui-token-dynamic-style'])
  assert.ok(r.every(x => x.line === 2))
})
test('Stylelint comments cannot suppress the token errors in CI', async () => {
  const r = await checkVueStyles('<template><div /></template><style>/* stylelint-disable */ .x { padding: 12px; }</style>', file)
  assert.ok(r.some(x => x.rule === 'declaration-property-value-allowed-list'))
})

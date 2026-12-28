import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import test from 'node:test';
import { validateHistoricToolSource, npmRuntimeProjection } from './ui-source-scope.mjs';

const reportPath = '.BearWhite/sdlc-workflow/build/archive/auth/证据/UI验收.json';
const npm = 'repair-web/package.json';
const bl = Buffer.from('{"name":"fixture","scripts":{"dev":"vite","test:e2e":"playwright test"},"dependencies":{"vue":"^3"}}');
const value = Buffer.from('{"name":"fixture","scripts":{"dev":"vite","test:e2e":"npm run test:system","test:system":"playwright test -c s.ts"},"dependencies":{"vue":"^3"}}');
const sha256 = data => createHash('sha256').update(data).digest('hex');

function fixture(file = npm, kind = 'npm-test-entry') {
  const source = { path: file, sha256: sha256(bl) };
  const report = Buffer.from(JSON.stringify({ sources: [source], status: 'ACCEPTED' }));
  return {
    manifest: { version: 1, baseline: 'f'.repeat(40), sources: {
      [file]: { kind, sha256: source.sha256, reports: [reportPath] },
    }, reports: { [reportPath]: sha256(report) } },
    archived: true, reportPath, report, source, current: value,
    historical: name => name === file ? bl : report,
  };
}

test('经 Git 证明的旧报告仅忽略白名单中的 npm 测试入口', () => {
  assert.equal(npmRuntimeProjection(bl), npmRuntimeProjection(value));
  assert.equal(validateHistoricToolSource(fixture()), true);
  for (const changed of [value.toString().replace('^3','^4'), value.toString().replace('"dev":"vite"','"dev":"vite preview"')]) {
    assert.equal(validateHistoricToolSource({ ...fixture(), current: Buffer.from(changed) }), false);
  }
});

test('不能以源分类报告跳过产品源码、活动报告、原意见改写或 Git 来源不一致', () => {
  assert.equal(validateHistoricToolSource(fixture('repair-web/src/App.vue', 'test-harness')), false);
  const f = fixture('repair-web/playwright.config.ts', 'test-harness');
  assert.equal(validateHistoricToolSource(f), true);
  assert.equal(validateHistoricToolSource({ ...f, archived: false }), false);
  assert.equal(validateHistoricToolSource({ ...f, report: Buffer.from('{}') }), false);
  assert.equal(validateHistoricToolSource({ ...f, historical: () => Buffer.from('{}') }), false);
  assert.equal(validateHistoricToolSource({ ...f, reportPath: reportPath.replace('/auth/', '/users/') }), false);
});

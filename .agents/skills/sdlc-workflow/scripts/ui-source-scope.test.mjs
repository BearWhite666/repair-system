import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import fs from 'node:fs';
import { execFileSync } from 'node:child_process';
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

test('冻结旧报告可识别已登记的静态组件关系检查器，但不得放过体验源码', () => {
  const checker = 'scripts/check-ui-reuse.mjs';
  const f = fixture(checker, 'static-checker');
  // 旧报告和工具可以追溯到同一个固定 Git 基线，当前静态检查器允许迭代。
  assert.equal(validateHistoricToolSource(f), true);
  // 仅这一明确白名单工具；无权追加其他脚本或应用代码。
  assert.equal(validateHistoricToolSource(fixture('scripts/other-ui-tool.mjs', 'static-checker')), false);
  assert.equal(validateHistoricToolSource(fixture('repair-web/src/views/Example.vue', 'static-checker')), false);
  assert.equal(validateHistoricToolSource(fixture(checker, 'test-harness')), false);
  assert.equal(validateHistoricToolSource(fixture('scripts/check-ui-reuse.test.mjs', 'test-harness')), true);
  assert.equal(validateHistoricToolSource(fixture('scripts/check-ui-reuse.test.mjs', 'static-checker')), false);
  assert.equal(validateHistoricToolSource(fixture('scripts/other-ui-tool.test.mjs', 'test-harness')), false);
  assert.equal(validateHistoricToolSource({ ...f, archived: false }), false);
  assert.equal(validateHistoricToolSource({ ...f, reportPath: reportPath.replace('/archive/', '/') }), false);
  // 不可追加未登记历史报告、修改旧收据或伪造旧工具源字节。
  assert.equal(validateHistoricToolSource({ ...f, reportPath: reportPath.replace('/auth/', '/category/') }), false);
  const forged = Buffer.from('{"status":"ACCEPTED"}');
  assert.equal(validateHistoricToolSource({ ...f, report: forged,
    manifest: { ...f.manifest, reports: { [reportPath]: sha256(forged) } },
  }), false);
  assert.equal(validateHistoricToolSource({ ...f, historical: name => name === checker ? Buffer.from('changed') : f.report }), false);
});

const design = '.BearWhite/sdlc-workflow/ui/design.md';
const designArchiveNames = ["auth","category","dispatch","notification","progress","report","task","users"];
const designArchivePath = name => '.BearWhite/sdlc-workflow/build/archive/' + name + '/证据/UI验收.json';
const readRepo = name => fs.readFileSync(new URL('../../../../' + name, import.meta.url));
function designFixture(feature = 'auth') {
  // 旧例外仅测试已冻结的原批准版本，现行规范允许经真实用户验收而变化，不能用它冒充旧例外输入。
  const manifest = JSON.parse(readRepo('.BearWhite/sdlc-workflow/ui/历史证据来源分类.json').toString('utf8'));
  const reportPath = designArchivePath(feature), report = readRepo(reportPath);
  const current = execFileSync('git', ['show', 'd5b96ffce5fb9211c9ec03ea9d51a39463df262e:' + design], {cwd: new URL('../../../../', import.meta.url)});
  const before = current.subarray(0, 20752), source = JSON.parse(report.toString('utf8')).sources.find(s => s.path === design);
  return { manifest, archived: true, reportPath, report, source, current, before,
    historical: (ref, revision) => ref !== design ? report : revision ? current.subarray(0, 85507) : before };
}

test('冻结的原文、Token 附录和精确的规则元数据只适用于原八份报告', () => {
  for (const feature of designArchiveNames) assert.equal(validateHistoricToolSource(designFixture(feature)), true, feature);
});

test('no change to original design or exact appendix, and no missing appendix pin, is covered by historic approval', () => {
  const f = designFixture();
  const beforeEdit = Buffer.from(f.current); beforeEdit[0] ^= 1;
  const suffixEdit = Buffer.from(f.current); suffixEdit[f.before.length + 45] ^= 1;
  for (const current of [beforeEdit, suffixEdit, f.current.subarray(0, -1), Buffer.concat([f.current, Buffer.from('\n')])]) {
    assert.equal(validateHistoricToolSource({ ...f, current }), false);
  }
  const changedRule = Buffer.from(f.current); changedRule[85550] ^= 1;
  assert.equal(validateHistoricToolSource({ ...f, current: changedRule }), false);
  assert.equal(validateHistoricToolSource({ ...f, historical: (ref, revision) =>
    revision ? Buffer.from('wrong Git prefix') : f.historical(ref) }), false);
  const decl = f.manifest.sources[design];
  const altered = changes => ({ ...f.manifest, sources: { ...f.manifest.sources, [design]: { ...decl, ...changes } } });
  for (const key of ['ruleBaseline','ruleAppendixSha256','ruleAppendixBytes','appendixSha256']) {
    assert.equal(validateHistoricToolSource({ ...f, manifest: altered({[key]: undefined}) }), false);
  }
  assert.equal(validateHistoricToolSource({ ...f, manifest: altered({appendixSha256: '0'.repeat(64)}) }), false);
  assert.equal(validateHistoricToolSource({ ...f, manifest: altered({appendixBytes: decl.appendixBytes - 1}) }), false);
  assert.equal(validateHistoricToolSource({ ...f, manifest: { ...f.manifest, baseline: 'f'.repeat(40) } }), false);
});

test('the appendix exception rejects active, unlisted or modified reports, foreign paths and changed historic blobs', () => {
  const f = designFixture();
  assert.equal(validateHistoricToolSource({ ...f, archived: false }), false);
  assert.equal(validateHistoricToolSource({ ...f, reportPath: f.reportPath.replace('/archive/','/') }), false);
  const unknownReport = designArchivePath('faq');
  const forgedManifest = { ...f.manifest, reports: { ...f.manifest.reports, [unknownReport]: sha256(f.report) },
    sources: { ...f.manifest.sources, [design]: { ...f.manifest.sources[design], reports: [unknownReport] } } };
  assert.equal(validateHistoricToolSource({ ...f, reportPath: unknownReport, manifest: forgedManifest }), false);
  const alienFile = 'repair-web/src/App.vue';
  const foreignManifest = { ...f.manifest, sources: { ...f.manifest.sources, [alienFile]: f.manifest.sources[design] } };
  assert.equal(validateHistoricToolSource({ ...f, source: { ...f.source, path: alienFile }, manifest: foreignManifest }), false);
  const forgedReport = Buffer.concat([f.report, Buffer.from('\n')]);
  assert.equal(validateHistoricToolSource({ ...f, report: forgedReport, manifest: { ...f.manifest,
    reports: { ...f.manifest.reports, [f.reportPath]: sha256(forgedReport) } } }), false);
  assert.equal(validateHistoricToolSource({ ...f, historical: ref => ref === design ? Buffer.from('altered original') : f.report }), false);
});

test('历史浏览器用例只接受来源和当前测试版本准确登记的三份文件', () => {
  for (const file of ['repair-web/e2e/production-emergency.spec.ts', 'repair-web/e2e/notification.spec.ts', 'repair-web/e2e/report.spec.ts']) {
    const f = fixture(file, 'test-harness');
    assert.equal(validateHistoricToolSource(f), false);
    f.manifest.sources[file].currentSha256 = sha256(f.current);
    assert.equal(validateHistoricToolSource(f), true);
    assert.equal(validateHistoricToolSource({ ...f, current: Buffer.from('changed test source') }), false);
    assert.equal(validateHistoricToolSource({ ...f, archived: false }), false);
    assert.equal(validateHistoricToolSource({ ...f, report: Buffer.from('{}') }), false);
    assert.equal(validateHistoricToolSource({ ...f, historical: () => Buffer.from('changed origin') }), false);
  }
  const other = fixture('repair-web/e2e/unrelated.spec.ts', 'test-harness');
  other.manifest.sources[other.source.path].currentSha256 = sha256(other.current);
  assert.equal(validateHistoricToolSource(other), false);
});

// 调度验收测试脚本的三份冻结报告仍须原 Git 源、报告和本轮精确测试指纹同时匹配。
test('dispatch harness is pinned to the exact revalidated bytes and three frozen reports', () => {
  const file = 'repair-web/e2e/dispatch.spec.ts';
  const manifest = JSON.parse(readRepo('.BearWhite/sdlc-workflow/ui/历史证据来源分类.json').toString('utf8'));
  const declaration = manifest.sources[file];
  assert.deepEqual(declaration.reports.map(p => p.split('/')[4]).sort(), ['category','dispatch','users']);
  const current = readRepo(file);
  const historical = p => execFileSync('git', ['show', manifest.baseline + ':' + p], {cwd:new URL('../../../../', import.meta.url)});
  for (const reportPath of declaration.reports) {
    const report = readRepo(reportPath);
    const source = JSON.parse(report).sources.find(s=>s.path===file);
    const input = {manifest, archived:true, reportPath, report, source, current, historical};
    assert.equal(validateHistoricToolSource(input),true);
    assert.equal(validateHistoricToolSource({...input,current:Buffer.concat([current,Buffer.from('\n')])}),false);
  }
});

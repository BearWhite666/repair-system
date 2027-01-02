import fs from 'node:fs';
import path from 'node:path';
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';

const scopeFile = '.BearWhite/sdlc-workflow/ui/历史证据来源分类.json';
const npm = 'repair-web/package.json';
const toolFiles = new Set(['repair-web/playwright.config.ts', 'repair-web/e2e/emergency-browser.mjs', 'scripts/check-ui-reuse.test.mjs']);
// 已逐例登记并验证的历史浏览器用例调整。只允许与本轮确认的现行测试字节匹配，
// 不把测试结果替代用户 UI 体验，也不对其他测试或产品源码开放一般例外。
const revalidatedTestFiles = new Set(['repair-web/e2e/production-emergency.spec.ts', 'repair-web/e2e/notification.spec.ts', 'repair-web/e2e/report.spec.ts', 'repair-web/e2e/dispatch.spec.ts']);

// 此工具是静态组件登记关系校验，不是浏览器体验源码；现行工程检查仍独立运行。
const staticCheckerFiles = new Set(['scripts/check-ui-reuse.mjs']);
const npmTestScripts = new Set(['test:unit', 'test:e2e', 'test:system', 'test:ui', 'test:ui:affected', 'test:ui:all', 'typecheck:system']);
const digest = data => createHash('sha256').update(data).digest('hex');
const hashPattern = /^[a-f0-9]{64}$/;

// 仅接受旧正文、已核准的 Token 附录和本轮规则元数据的逐字节组合。
const ruleBaseline = '9958a29a4572ed820031ec0c875670654ba2ec6e';
const ruleAppendixHash = '4b2fda61b692400d58660beda9e294d96f974d6f410cf88ff855895421f3c55d';
const ruleAppendixBytes = 320;
const designMetadataPath = '.BearWhite/sdlc-workflow/ui/design.md';
const designMetadataKind = 'design-token-metadata-append';
const designMetadataBaseline = 'ec18a540e2160213d4316e65d6d3ab051f1478f6';
const designOriginalHash = '97635dfbb81b1a03d1302535db3b57348f5aa5f21be9317a95ed711f9ab9e7f0';
const designOriginalBytes = 20752;
const designAppendixHash = '02891dec5a101e5f447adb3c4d84a08a04aea256b449de566df7831d206562ff';
const designAppendixBytes = 64755;
const designMetadataReports = new Set(["auth","category","dispatch","notification","progress","report","task","users"].map(feature =>
  '.BearWhite/sdlc-workflow/build/archive/' + feature + '/证据/UI验收.json'));

function approvedDesignAppend({manifest, declaration, reportPath, before, current, source, report, historical}) {
  if (manifest.baseline !== designMetadataBaseline || !designMetadataReports.has(reportPath) ||
      source.sha256 !== designOriginalHash || declaration.appendixSha256 !== designAppendixHash ||
      declaration.appendixBytes !== designAppendixBytes || !Buffer.isBuffer(before) || !Buffer.isBuffer(current) ||
      before.length !== designOriginalBytes || digest(before) !== designOriginalHash ||
      declaration.ruleBaseline !== ruleBaseline || declaration.ruleAppendixSha256 !== ruleAppendixHash ||
      declaration.ruleAppendixBytes !== ruleAppendixBytes ||
      current.length !== designOriginalBytes + designAppendixBytes + ruleAppendixBytes ||
      !current.subarray(0, designOriginalBytes).equals(before)) return false;
  const previous = current.subarray(0, designOriginalBytes + designAppendixBytes);
  if (!previous.equals(historical(designMetadataPath, ruleBaseline)) ||
      digest(current.subarray(previous.length)) !== ruleAppendixHash) return false;
  const appendix = previous.subarray(designOriginalBytes);
  if (digest(appendix) !== designAppendixHash) return false;
  const text = appendix.toString('utf8');
  if (!text.startsWith('\n## 附录 C · 正式 Token 检索元数据\n') ||
      !text.includes('\n| ID | 分类 | 子分类 | 语义 | 规范引用 | 定义文件 | 实际使用位置 |\n')) return false;
  const entry = JSON.parse(report.toString('utf8')).sources;
  return Array.isArray(entry) && entry.filter(s => s.path === designMetadataPath && s.sha256 === designOriginalHash).length === 1;
}


/** Only approved test-entry script fields may differ in the archived npm runtime snapshot. */
export function npmRuntimeProjection(bytes) {
  const json = JSON.parse(bytes.toString('utf8'));
  for (const script of npmTestScripts) delete json.scripts?.[script];
  return JSON.stringify(json);
}

/** Verify historic report/source bytes from an immutable Git tree instead of rewriting the old hashes. */
export function validateHistoricToolSource({
  manifest, archived, reportPath, report, source, current, historical,
}) {
  if (!manifest || !archived || manifest.version !== 1 ||
      !/^[a-f0-9]{40}$/.test(manifest.baseline) ||
      !/^\.BearWhite\/sdlc-workflow\/build\/archive\/[a-z][a-z0-9-]*\/证据\/UI验收\.json$/.test(reportPath)) return false;
  const declaration = manifest.sources?.[source.path];
  const reportHash = manifest.reports?.[reportPath];
  if (!declaration?.reports?.includes(reportPath) || !hashPattern.test(reportHash ?? '') ||
      digest(report) !== reportHash || declaration.sha256 !== source.sha256 ||
      !hashPattern.test(source.sha256)) return false;
  const kind = source.path === npm ? 'npm-test-entry' : (toolFiles.has(source.path) || revalidatedTestFiles.has(source.path)) ? 'test-harness' :
    staticCheckerFiles.has(source.path) ? 'static-checker' :
    source.path === designMetadataPath ? designMetadataKind : undefined;
  if (!kind || declaration.kind !== kind) return false;
  const before = historical(source.path);
  if (digest(historical(reportPath)) !== reportHash || digest(before) !== source.sha256) return false;
  if (kind === designMetadataKind) return approvedDesignAppend({manifest, declaration, reportPath, before, current, source, report, historical});
  if (revalidatedTestFiles.has(source.path)) return kind === 'test-harness' && hashPattern.test(declaration.currentSha256 ?? '') && digest(current) === declaration.currentSha256;
  return kind === 'test-harness' || kind === 'static-checker' ||
    npmRuntimeProjection(before) === npmRuntimeProjection(current);
}

/** Lazily read Git only for the enumerated archived source migrations. */
export function historicToolSourceValidator(root) {
  const file = path.join(root, scopeFile);
  if (!fs.existsSync(file)) return () => false;
  const manifest = JSON.parse(fs.readFileSync(file, 'utf8'));
  const cache = new Map();
  const historical = (relative, revision = manifest.baseline) => {
    const key = revision + ':' + relative;
    if (!cache.has(key)) {
      cache.set(key, execFileSync('git', ['show', key], {
        cwd: root, stdio: ['ignore', 'pipe', 'pipe'], maxBuffer: 5 * 1024 * 1024,
      }));
    }
    return cache.get(key);
  };
  return details => validateHistoricToolSource({ manifest, historical, ...details });
}

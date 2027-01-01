/** UI evidence validation shared by the CLI and regression tests. Node >= 18. */
import fs from 'node:fs';
import path from 'node:path';
import { createHash } from 'node:crypto';
import { manualUiContext, originalReport, acceptedSuccessor, historicalUiText } from './ui-manual.mjs';
import { historicToolSourceValidator } from './ui-source-scope.mjs';

export const hash = (file) => createHash('sha256').update(fs.readFileSync(file)).digest('hex');

/** Validate the component evidence for every verdict, including incomplete visual reviews. */
function checkComponents({ report, markdown, assets, libraries, sources, evidence, read }) {
  const { reuse, pages } = report;
  const section = markdown.split(/^## 组件验收[ \t]*\r?$/m)[1]?.split(/^## /m)[0];
  if (!section?.includes('待收录') || !section.includes('回归')) throw Error('组件验收缺少待收录说明或回归结果');
  if (!Array.isArray(reuse?.components) || !reuse.libraryUsage || typeof reuse.libraryUsage !== 'object'
    || Array.isArray(reuse.libraryUsage)) throw Error('缺少组件验收明细 components 或 libraryUsage');
  evidence(reuse.evidence);
  const routes = new Set((pages ?? []).map(page => page.route));
  const consumers = new Set((pages ?? []).map(page => page.source));
  const components = new Map();
  for (const c of reuse.components) {
    if (!c.name?.trim() || components.has(c.name) || !['直接复用','扩展复用','抽离复用','新增组件','页面专属'].includes(c.action)
      || !c.reason?.trim() || !section.includes(c.name) || !section.includes(c.action)) throw Error('组件处理方式、名称或理由无效 ' + c.name);
    if (!sources.has(c.path)) throw Error('组件源码未记录快照 ' + c.path);
    if (!Array.isArray(c.consumers) || !c.consumers.length || new Set(c.consumers).size !== c.consumers.length
      || c.consumers.some(target => !routes.has(target) && !sources.has(target))) throw Error(c.name + ' 使用位置缺失或未核验');
    evidence(c.evidence);
    components.set(c.name, c);
    const asset = assets.get(c.name);
    if (c.action === '页面专属') {
      if (asset?.status === '已抽离' || c.spec !== '页面专属') throw Error(c.name + ' 页面专属声明与登记不一致');
      continue;
    }
    if (!asset || asset.location !== c.path || asset.status === '已废弃'
      || (c.action !== '新增组件' && asset.status !== '已抽离')) throw Error(c.name + ' 与资产登记不一致');
    const candidate = 'docs/pending-specs/' + c.name + '.md';
    const spec = asset.review.includes(candidate) ? candidate : asset.review.match(/design\.md §8(?:\.\d+)+/)?.[0];
    if (!spec || spec !== c.spec || !section.includes(spec)) throw Error(c.name + ' 缺少候选规范或已收录小节');
    if (spec === candidate) {
      const doc = read(candidate);
      for (const heading of ['尺寸规格', '状态颜色', '交互反馈']) {
        const part = doc.split('## ' + heading)[1]?.split(/^## /m)[0];
        const rows = part?.trim().split(/\r?\n/).filter(line => line.trim().startsWith('|')) ?? [];
        if (!rows.slice(2).some(row => row.replace(/[|\s-]/g, ''))) throw Error(candidate + ' 缺少' + heading + '明细');
      }
    } else {
      const headings = read('.BearWhite/sdlc-workflow/ui/design.md').split(/\r?\n/);
      if (!headings.some(line => line.replace(/^#+\s+§?/, '').split(/\s/)[0] === spec.split('§')[1])) throw Error('规范小节不存在 ' + spec);
    }
  }

  // Resolve shared layouts and nested consumers from the registry without loading application code.
  const expected = new Map();
  for (const file of consumers) {
    for (const [name, asset] of assets) {
      if (asset.status !== '已抽离') continue;
      for (const declaration of asset.usage) {
        const matches = declaration === 'template:' + file ? [file] : [];
        if (declaration.startsWith('router-tree:')) {
          const parent = declaration.slice('router-tree:'.length);
          matches.push(...[...routes].filter(route => route.startsWith(parent + '/')));
        }
        if (!matches.length) continue;
        consumers.add(asset.location);
        if (!expected.has(name)) expected.set(name, new Set());
        for (const target of matches) expected.get(name).add(target);
      }
    }
  }
  for (const [name, targets] of expected) {
    const component = components.get(name);
    if (!component || [...targets].some(target => !component.consumers.includes(target))) throw Error('漏记组件或使用位置 ' + name);
  }
  for (const c of components.values()) consumers.add(c.path);
  for (const [file, controls] of Object.entries(reuse.libraryUsage)) {
    if (!consumers.has(file) || !sources.has(file) || !Array.isArray(controls) || !controls.length
      || new Set(controls).size !== controls.length || !section.includes(path.posix.basename(file))) throw Error('组件库使用位置无效 ' + file);
    for (const control of controls) {
      if (!libraries.get(file)?.has(control) || !section.includes(control.split(':').pop())) throw Error('库控件与登记不一致 ' + control);
    }
  }
  for (const file of consumers) {
    for (const control of libraries.get(file) ?? []) {
      if (!reuse.libraryUsage[file]?.includes(control)) throw Error('漏记库控件 ' + control + ' ' + file);
    }
  }
  if (!components.size && !section.includes('无项目组件')) throw Error('需说明无项目组件的原因');
  if (!Object.keys(reuse.libraryUsage).length && !section.includes('无库控件')) throw Error('需说明无库控件的原因');
  if (reuse.passed !== true) throw Error('组件复用检查未通过');
}

/** Validate records without executing project code or interpreting visual quality. */
export function checkUi(root, { strict = true } = {}) {
  const manual = manualUiContext(root);
  const results = [...manual.results];
  const emit = (level, msg) => results.push({ level, msg });
  const gap = (msg) => emit('GAP', msg);
  const text = (file) => fs.existsSync(file) ? fs.readFileSync(file, 'utf8') : '';
  const file = (relative) => {
    if (typeof relative !== 'string' || !relative.trim() || path.isAbsolute(relative)) throw Error('证据路径必须相对项目根');
    const resolved = path.resolve(root, relative);
    const inside = path.relative(fs.realpathSync(root), fs.realpathSync(resolved));
    if (inside === '..' || inside.startsWith('..' + path.sep) || path.isAbsolute(inside) || !fs.statSync(resolved).isFile()) throw Error('证据必须是项目内文件');
    return resolved;
  };
  const evidence = (items) => {
    if (!Array.isArray(items) || !items.length) throw Error('缺少证据路径');
    items.forEach(file);
  };
  const assets = new Map();
  const libraries = new Map();
  let inLibraries = false;
  const manifestFile='docs/ui-assets.md';
  let manifest='';
  try {
    manifest=manual.modern && manual.baseline && manual.changes.has(manifestFile)
      ? historicalUiText(root,manual,manifestFile) : text(path.join(root,manifestFile));
  } catch(error) {gap('UI assets: '+error.message);}

  for (const line of manifest.split(/\r?\n/)) {
    const cells = line.split('|').slice(1, -1).map(s => s.trim().replaceAll('`', ''));
    if (cells.join('|') === '库|组件|实际用处') { inLibraries = true; continue; }
    if (!cells.length) inLibraries = false;
    if (inLibraries && cells.length === 3 && !cells.every(c => /^:?-+:?$/.test(c))) {
      const [library, name, list] = cells;
      for (const consumer of list.split(';').map(item => item.trim())) {
        if (!libraries.has(consumer)) libraries.set(consumer, new Set());
        libraries.get(consumer).add(library + ':' + name);
      }
      continue;
    }
    if (cells.length < 4 || cells[0] === '名称' || cells.every(c => /^:?-+:?$/.test(c))) continue;
    const [name, location, , status, review = '', declarations = ''] = cells;
    if (!['未抽离', '已抽离', '已废弃'].includes(status)) { gap(`组件资产 ${name} 状态无效 ${status}`); continue; }
    if (assets.has(name)) gap(`组件资产名称重复 ${name}`);
    assets.set(name, { location, status, review, usage: declarations.split(';').map(item => item.trim()) });
    if (status !== '已废弃') {
      try { if (manual.modern && manual.baseline && manual.changes.has(location)) historicalUiText(root,manual,location); else file(location); } catch (error) { gap(`组件资产 ${name} 路径无效 ${location} (${error.message})`); }
    }
  }
  const build = path.join(root, '.BearWhite/sdlc-workflow/build');
  if (!fs.existsSync(build)) return results;
  const dirs = (folder) => fs.existsSync(folder) ? fs.readdirSync(folder, { withFileTypes: true }).filter(d => d.isDirectory()).map(d => d.name) : [];
  const active = dirs(build).filter(s => s !== 'archive');
  const locations = [...active.map(slug => [slug, path.join(build, slug), false]), ...dirs(path.join(build, 'archive')).filter(s => manual.modern || !active.includes(s)).map(slug => [slug, path.join(build, 'archive', slug), true])];
  let migrateSource;
  for (const [slug, folder, archived] of locations) {
    if (manual.modern && !archived) {
      if (fs.existsSync(path.join(folder,'证据/UI验收.json'))) gap(slug + ' 新功能不能使用旧版 UI 验收');
      continue;
    }
    const relativeV2=path.relative(root,path.join(folder,'证据/UI验收.json')).split(path.sep).join('/');
    if (manual.modern && archived && fs.existsSync(path.join(root,relativeV2)) && !manual.historicalReports.has(relativeV2)) {
      gap(slug + ' 新归档不能通过旧版协议验收'); continue;
    }
    const design = text(path.join(folder, '功能设计.md'));
    if (!/\.(vue|tsx|jsx|svelte|astro)\b|###\s*3\.1\s*前端 UI 增量/.test(design)) continue;
    const report = path.join(folder, '证据/UI验收.json');
    const step = text(path.join(root, '.BearWhite/sdlc-workflow/state.md')).match(/当前子阶段[:：]\s*(B[1-6])/)?.[1];
    if (!archived && ['B1', 'B2'].includes(step) && !fs.existsSync(report)) { emit('OK', `${slug} ${step} 尚未进入 B3，不要求视觉结论`); continue; }
    if (!fs.existsSync(report)) {
      emit('GAP', `${slug} 缺少结构化 UI 验收证据`);
      continue;
    }
    try {
      const relativeReport=path.relative(root,report).split(path.sep).join('/');
      if (manual.modern && !originalReport(root,manual,relativeReport,fs.readFileSync(report))) throw Error('v2 仅接受迁移前的原始归档，不得新增或改写');
      const r = JSON.parse(text(report));
      if (r.version !== 2 || r.feature !== slug || !['PASS', 'FAIL', 'ACCEPTED'].includes(r.status)) throw Error('当前 UI 证据必须为 v2，且功能及结论有效');
      if (!/组件复用表/.test(design) || !/参考页面/.test(design)) throw Error('功能设计缺少组件复用表或参考页面');
      const markdown = text(file(path.relative(root, path.join(folder, '证据/UI验收.md'))));
      if (!Array.isArray(r.sources) || !r.sources.length) throw Error('缺少审查源码快照');
      const sources = new Set();
      for (const s of r.sources) {
        // Workflow configuration and this checker implementation are independent validation infrastructure, not UI sources.
        const normalized = typeof s.path === 'string' ? path.posix.normalize(s.path.replaceAll('\\', '/')) : '';
        if (/^\.github\/workflows(?:\/|$)/i.test(normalized)) throw Error('CI 工作流不得纳入 UI 源码快照，按独立 CI 完整性检查核验 ' + s.path);
        if (normalized.toLowerCase() === '.agents/skills/sdlc-workflow/scripts/ui-check.mjs') throw Error('UI 验收检查器实现不得纳入页面源码快照，按独立检查器回归测试核验 ' + s.path);
        if (manual.modern && manual.accepted.has(s.path) && acceptedSuccessor(root,manual,s)) {
          sources.add(s.path); continue;
        }
        const current = file(s.path);
        if (hash(current) !== s.sha256) {
          migrateSource ??= historicToolSourceValidator(root);
          if (!migrateSource({
            archived, reportPath: path.relative(root, report).replaceAll('\\', '/'),
            report: fs.readFileSync(report), source: s, current: fs.readFileSync(current),
          })) throw Error(`审查后源文件已变更 ${s.path}`);
        }
        sources.add(s.path);
      }
      const designRelative = path.relative(root, path.join(folder, '功能设计.md')).replaceAll('\\', '/');
      if (!sources.has(designRelative)) throw Error('源码快照必须包含当前功能设计');
      checkComponents({ report: r, markdown, assets, libraries, sources, evidence, read: relative => manual.modern ? historicalUiText(root,manual,relative) : text(file(relative)) });
      // A FAIL report records incomplete work. It must remain blocking without misrepresenting its result.
      const awaitingAcceptance = r.status === 'FAIL' && r.pendingAcceptance?.technicalReady === true;
      if (r.status === 'FAIL' && !awaitingAcceptance) {
        if (!Array.isArray(r.issues) || !r.issues.length) throw Error('FAIL 必须记录阻塞原因');
        for (const issue of r.issues) {
          if (!issue.id || !['P0', 'P1', 'P2'].includes(issue.level) || !['open', 'fixed', 'accepted'].includes(issue.status)) throw Error('问题记录无效');
          evidence(issue.evidence);
        }
        throw Error('UI 验收结论 FAIL，' + r.issues.filter(i => i.status === 'open').map(i => i.id + ' ' + (i.reason || '')).join('；'));
      }
      const review = r.design;
      if (!review || !['baseline', 'design-change'].includes(review.mode)) throw Error('缺少设计对照类型');
      // Only a verified retirement from the unchanged v2 report is no longer required.
      evidence(manual.modern && archived && Array.isArray(review.baseline)
        ? review.baseline.filter(p=>!manual.retiredDrafts.has(p)) : review.baseline);
      evidence(review.evidence);
      if (review.mode === 'design-change') evidence(review.approval);
      const expected = ['style', 'unit', 'browser'];
      if (!Array.isArray(r.automation) || r.automation.length !== expected.length) throw Error('缺少自动化检查证据');
      for (const kind of expected) {
        const entries = r.automation.filter(item => item.kind === kind);
        if (entries.length !== 1 || entries[0].passed !== true || typeof entries[0].command !== 'string' || !entries[0].command.trim()) throw Error('自动化检查未通过或未执行: ' + kind);
        evidence(entries[0].evidence);
      }
      if (!Array.isArray(r.pages) || !r.pages.length) throw Error('缺少页面审查矩阵');
      const routes = new Set();
      for (const p of r.pages) {
        if (!p.route?.startsWith('/') || routes.has(p.route) || !sources.has(p.source)) throw Error('页面路由重复、无效或未快照页面源码');
        routes.add(p.route);
        if (!p.reference?.reason?.trim()) throw Error('缺少参考页面或首次类型说明');
        evidence(p.reference.evidence);
        if (p.consistency?.passed !== true) throw Error(`跨页面一致性未通过 ${p.route}`);
        evidence(p.consistency.evidence);
        if (!Array.isArray(p.states) || !p.states.includes('default') || new Set(p.states).size !== p.states.length) throw Error('页面必须列出 default 和合同要求的状态');
        if (!Array.isArray(p.shots)) throw Error('缺少截图');
        const standard = [1440, 768, 390];
        const widths = p.viewports;
        if (!Array.isArray(widths) || !widths.length || new Set(widths).size !== widths.length || widths.some(w => !standard.includes(w))) throw Error('视口声明无效 ' + p.route);
        if (widths.length !== standard.length && (r.design.mode !== 'baseline' || !p.viewportReason?.trim())) throw Error('关键设计需要三档；沿用样板的改动缩小视口范围须说明理由 ' + p.route);
        if (!p.stateEvidence || typeof p.stateEvidence !== 'object') throw Error('缺少适用状态的测试或截图证据 ' + p.route);
        for (const state of p.states.filter(s => s !== 'default')) evidence(p.stateEvidence[state]);
        for (const width of widths) {
          if (p.shots.filter(s => s.state === 'default' && s.width === width).length !== 1) throw Error('截图缺失或重复 ' + p.route + ' default ' + width);
        }
        const shotKeys = new Set();
        for (const shot of p.shots) {
          const key = shot.state + '/' + shot.width;
          if (shotKeys.has(key) || !p.states.includes(shot.state) || !standard.includes(shot.width)) throw Error('状态截图重复或无效 ' + p.route);
          shotKeys.add(key);
          const image = file(shot.path);
          const b = fs.readFileSync(image);
          if (b.length < 33 || b.subarray(0,8).toString('hex') !== '89504e470d0a1a0a' || b.toString('ascii',12,16) !== 'IHDR' || b.readUInt32BE(16) !== shot.width || hash(image) !== shot.sha256) throw Error(`PNG 尺寸、格式或快照不匹配 ${shot.path}`);
        }
      }
      // Routes in the page-contract table must not disappear from the review package.
      const uiSection = design.match(/###\s*3\.1[\s\S]*?(?=###\s*3\.2|##\s*4\.|$)/)?.[0] || '';
      for (const line of uiSection.split(/\r?\n/).filter(l => l.trim().startsWith('|'))) {
        for (const route of line.matchAll(/`(\/[^`\s]+)`/g)) {
          if (!routes.has(route[1])) throw Error(`页面合同路由未审查 ${route[1]}`);
          const reviewed = r.pages.find(p => p.route === route[1]);
          for (const state of ['loading', 'error', 'empty', 'disabled', 'forbidden']) {
            // An explicit per-state N/A does not waive any other required state on that row.
            const mentions = line.matchAll(new RegExp(`\\b${state}\\b(?:\\s*(?:态)?\\s*[（(]\\s*(N\\s*/\\s*A)\\s*[）)])?`, 'gi'));
            if ([...mentions].some(match => !match[1]) && !reviewed.states.includes(state)) throw Error(`页面合同状态未审查 ${route[1]} ${state}`);
          }
        }
      }
      if (!Array.isArray(r.issues)) throw Error('缺少问题清单');
      for (const issue of r.issues) {
        if (!issue.id || !['P0','P1','P2'].includes(issue.level) || !['open','fixed','accepted'].includes(issue.status)) throw Error('问题记录无效');
        evidence(issue.evidence);
        if (issue.status === 'fixed') evidence(issue.fixEvidence);
        if (issue.level === 'P0' && issue.status !== 'fixed') throw Error('存在未解决 P0');
        if (issue.level === 'P1' && issue.status === 'open') throw Error('存在未处理 P1');
        if (issue.status === 'accepted') { evidence(issue.acceptance); if (issue.level === 'P1' && r.status !== 'ACCEPTED') throw Error('接受 P1 必须标记 ACCEPTED'); }
      }
      if (awaitingAcceptance) throw Error('技术证据已核验，等待用户明确接受；当前结论仍为 FAIL');
      if (r.status === 'FAIL') throw Error('UI 验收结论 FAIL');
      if (r.status === 'ACCEPTED') evidence(r.acceptance);
      emit('OK', `${slug} UI 证据校验通过 (${r.status})`);
    } catch (error) { gap(`${slug} UI 门禁 ${error.message}`); }
  }
  return results;
}

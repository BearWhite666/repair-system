/** UI evidence validation shared by the CLI and regression tests. Node >= 18. */
import fs from 'node:fs';
import path from 'node:path';
import { createHash } from 'node:crypto';

export const RUBRIC = ['信息架构', '视觉层级', '排版', '色彩与对比', '间距与对齐', '组件与图标', '状态完整性', '响应式', '可访问性', '内容真实感'];
export const hash = (file) => createHash('sha256').update(fs.readFileSync(file)).digest('hex');

/** Validate records without executing project code or interpreting visual quality. */
export function checkUi(root, { strict = true } = {}) {
  const results = [];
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
  const manifest = text(path.join(root, 'docs/ui-assets.md'));
  for (const line of manifest.split(/\r?\n/)) {
    const cells = line.split('|').slice(1, -1).map(s => s.trim().replaceAll('`', ''));
    if (cells.length < 4 || cells[0] === '名称' || cells.every(c => /^:?-+:?$/.test(c))) continue;
    const [name, location, , status] = cells;
    if (!['未抽离', '已抽离', '已废弃'].includes(status)) { gap(`组件资产 ${name} 状态无效 ${status}`); continue; }
    if (assets.has(name)) gap(`组件资产名称重复 ${name}`);
    assets.set(name, { location, status });
    if (status !== '已废弃') {
      try { file(location); } catch (error) { gap(`组件资产 ${name} 路径无效 ${location} (${error.message})`); }
    }
  }
  const build = path.join(root, '.BearWhite/sdlc-workflow/build');
  if (!fs.existsSync(build)) return results;
  const dirs = (folder) => fs.existsSync(folder) ? fs.readdirSync(folder, { withFileTypes: true }).filter(d => d.isDirectory()).map(d => d.name) : [];
  const active = dirs(build).filter(s => s !== 'archive');
  const locations = [...active.map(slug => [slug, path.join(build, slug), false]), ...dirs(path.join(build, 'archive')).filter(s => !active.includes(s)).map(slug => [slug, path.join(build, 'archive', slug), true])];
  for (const [slug, folder, archived] of locations) {
    const design = text(path.join(folder, '功能设计.md'));
    if (!/\.(vue|tsx|jsx|svelte|astro)\b|###\s*3\.1\s*前端 UI 增量/.test(design)) continue;
    const report = path.join(folder, '证据/视觉审查.json');
    const step = text(path.join(root, '.BearWhite/sdlc-workflow/state.md')).match(/当前子阶段[:：]\s*(B[1-6])/)?.[1];
    if (!archived && ['B1', 'B2'].includes(step) && !fs.existsSync(report)) { emit('OK', `${slug} ${step} 尚未进入 B3，不要求视觉结论`); continue; }
    if (!fs.existsSync(report)) {
      const required = true;
      emit(required ? 'GAP' : 'WARN', `${slug} 缺少结构化视觉审查证据`);
      continue;
    }
    try {
      const r = JSON.parse(text(report));
      if (![1, 2].includes(r.version) || r.feature !== slug || !['PASS', 'FAIL', 'ACCEPTED'].includes(r.status)) throw Error('版本、功能或结论无效');
      const legacy = r.version === 1;
      const policy = text(path.join(root, '.BearWhite/sdlc-workflow/state.md'));
      if (legacy && /^- UI 证据协议:[ \t]*2[ \t]*$/m.test(policy)) {
        const allowed = policy.match(/^- UI v1 历史快照:[ \t]*([^\r\n]+)/m)?.[1].trim().split(/\s+/) || [];
        if (!allowed.includes(slug + ':' + hash(report))) throw Error('新版 UI 证据须使用 v2；仅保留已登记的历史快照');
      }
      if (legacy && (![1, 2].includes(r.round) || typeof r.reviewer !== 'string' || !r.reviewer.trim())) throw Error('需要独立审查员和 1/2 轮次');
      if (!/组件复用表/.test(design) || !/参考页面/.test(design)) throw Error('功能设计缺少组件复用表或参考页面');
      file(path.relative(root, path.join(folder, '证据/视觉审查.md')));
      if (!Array.isArray(r.sources) || !r.sources.length) throw Error('缺少审查源码快照');
      const sources = new Set();
      for (const s of r.sources) {
        if (hash(file(s.path)) !== s.sha256) throw Error(`审查后源文件已变更 ${s.path}`);
        sources.add(s.path);
      }
      const designRelative = path.relative(root, path.join(folder, '功能设计.md')).replaceAll('\\', '/');
      if (!sources.has(designRelative)) throw Error('源码快照必须包含当前功能设计');
      // A FAIL report records incomplete work. It must remain blocking without inventing passing scores.
      const awaitingAcceptance = r.status === 'FAIL' && r.pendingAcceptance?.technicalReady === true;
      if (r.status === 'FAIL' && !awaitingAcceptance) {
        if (!Array.isArray(r.issues) || !r.issues.length) throw Error('FAIL 必须记录阻塞原因');
        for (const issue of r.issues) {
          if (!issue.id || !['P0', 'P1', 'P2'].includes(issue.level) || !['open', 'fixed', 'accepted'].includes(issue.status)) throw Error('问题记录无效');
          evidence(issue.evidence);
        }
        throw Error('视觉审查结论 FAIL，' + r.issues.filter(i => i.status === 'open').map(i => i.id + ' ' + (i.reason || '')).join('；'));
      }
      if (!legacy) {
        const review = r.design;
        if (!review || !['baseline', 'design-change'].includes(review.mode)) throw Error('缺少设计对照类型');
        evidence(review.baseline);
        evidence(review.evidence);
        if (review.mode === 'design-change') evidence(review.approval);
        const expected = ['style', 'unit', 'browser'];
        if (!Array.isArray(r.automation) || r.automation.length !== expected.length) throw Error('缺少自动化检查证据');
        for (const kind of expected) {
          const entries = r.automation.filter(item => item.kind === kind);
          if (entries.length !== 1 || entries[0].passed !== true || typeof entries[0].command !== 'string' || !entries[0].command.trim()) throw Error('自动化检查未通过或未执行: ' + kind);
          evidence(entries[0].evidence);
        }
      }
      if (r.reuse?.passed !== true || !Array.isArray(r.reuse.components)) throw Error('组件复用检查未通过');
      evidence(r.reuse.evidence);
      for (const c of r.reuse.components) {
        if (!c.name?.trim() || !['直接复用', '扩展复用', '抽离复用', '新增组件', '页面专属'].includes(c.action) || !c.reason?.trim()) throw Error('组件处理方式或理由缺失');
        file(c.path);
        if (!sources.has(c.path)) throw Error(`组件源码未记录快照 ${c.path}`);
        const asset = assets.get(c.name);
        if (['直接复用', '扩展复用', '抽离复用'].includes(c.action) && (!asset || asset.status !== '已抽离' || asset.location !== c.path)) throw Error(`组件 ${c.name} 与资产登记不一致`);
        if (c.action === '新增组件' && asset && asset.status !== '已废弃' && asset.location !== c.path) throw Error(`组件 ${c.name} 已存在，不应重复新增`);
        evidence(c.evidence);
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
        if (legacy) {
          if (!Array.isArray(p.slop) || p.slop.length !== 6 || p.slop.some(n => !Number.isInteger(n) || n < 0 || n > 2) || p.slop.reduce((a,b) => a+b,0) > 3) throw Error(`Slop 超过 3 或评分无效 ${p.route}`);
          if (!Array.isArray(p.rubric) || p.rubric.length !== 10 || new Set(p.rubric.map(x => x.name)).size !== 10 || p.rubric.some(x => !RUBRIC.includes(x.name) || typeof x.passed !== 'boolean') || p.rubric.filter(x => x.passed).length < 9) throw Error(`Rubric 不足 9/10 或维度无效 ${p.route}`);
          p.rubric.forEach(x => evidence(x.evidence));
        }
        if (!Array.isArray(p.states) || !p.states.includes('default') || new Set(p.states).size !== p.states.length) throw Error('页面必须列出 default 和合同要求的状态');
        if (!Array.isArray(p.shots)) throw Error('缺少截图');
        const standard = [1440, 768, 390];
        const widths = legacy ? standard : p.viewports;
        if (!Array.isArray(widths) || !widths.length || new Set(widths).size !== widths.length || widths.some(w => !standard.includes(w))) throw Error('视口声明无效 ' + p.route);
        if (!legacy && widths.length !== standard.length && (r.design.mode !== 'baseline' || !p.viewportReason?.trim())) throw Error('关键设计需要三档；沿用样板的改动缩小视口范围须说明理由 ' + p.route);
        if (!legacy) {
          if (!p.stateEvidence || typeof p.stateEvidence !== 'object') throw Error('缺少适用状态的测试或截图证据 ' + p.route);
          for (const state of p.states.filter(s => s !== 'default')) evidence(p.stateEvidence[state]);
        }
        for (const state of (legacy ? p.states : ['default'])) for (const width of widths) {
          if (p.shots.filter(s => s.state === state && s.width === width).length !== 1) throw Error('截图缺失或重复 ' + p.route + ' ' + state + ' ' + width);
        }
        const shotKeys = new Set();
        const checkedShots = legacy ? p.shots.filter(shot => p.states.includes(shot.state) && standard.includes(shot.width)) : p.shots;
        for (const shot of checkedShots) {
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
      if (legacy) for (const p of r.pages) for (const item of p.rubric.filter(x => !x.passed)) {
        if (!r.issues.some(i => i.route === p.route && i.dimension === item.name && i.status === 'accepted')) throw Error(`未通过维度缺少接受记录 ${p.route} ${item.name}`);
      }
      if (awaitingAcceptance) throw Error('技术证据已核验，等待用户明确接受；当前结论仍为 FAIL');
      if (r.status === 'FAIL') throw Error('视觉审查结论 FAIL');
      if (r.status === 'ACCEPTED') evidence(r.acceptance);
      emit('OK', `${slug} UI 证据校验通过 (${r.status})`);
    } catch (error) { gap(`${slug} UI 门禁 ${error.message}`); }
  }
  return results;
}

#!/usr/bin/env node
/**
 * sdlc-check.mjs — sdlc-workflow 机械检查器
 *
 * 零依赖，Node.js >= 18。
 * 用法:
 *   node sdlc-check.mjs --root <项目根>
 *   node sdlc-check.mjs --root <项目根> --json
 *
 * 只检查结构、引用与覆盖，不判断业务语义。
 */

import fs from 'node:fs';
import path from 'node:path';
import { checkUi } from './ui-check.mjs';
import { defaultBusinessResources, readDesignIndex, under } from './design-index.mjs';
import { tableCells, validateUiDesignMockups } from './ui-resource-data.mjs';
import { taskTypes, designGaps, deliveryGaps } from './delivery-check.mjs';
import { checkUIRules } from './ui-rule-check.mjs';
import { checkResourceConsistency } from './resource-consistency-check.mjs';
import { designGateIssues } from './ui-design-gate.mjs';

const STAGE_ORDER = ['init', 'research', 'requirements', 'architecture', 'standards', 'ui', 'test', 'ci', 'build'];
const LEGACY_STAGES = new Set(['init', 'research', 'requirements', 'architecture', 'ui', 'build']);
const STAGE_FILES = {
  research: ['research'],
  requirements: ['requirements'],
  architecture: ['technology', 'architecture', 'api', 'data', 'implementationIndex'],
  standards: ['standards'],
  ui: ['ui'],
  test: ['tests'],
  ci: ['ci'],
};

// ALG- 是 2026-12 前旧调研模型的历史前缀：保留解析，不参与新覆盖检查。
const ID_RE = /\b(?:INS|CMP|OSS|ARC|ALG|REQ|AC|NFR|FLW|PKG|CLS|API|MOD|TBL|TC)-[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*\b/g;

function parseArgs(argv) {
  const args = { root: process.cwd(), json: false, help: false, uiOnly: false, strictUi: false };
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === '--ui-only') args.uiOnly = true;
    else if (arg === '--strict-ui') args.strictUi = true;
    else if (arg === '--help' || arg === '-h') args.help = true;
    else if (arg === '--json') args.json = true;
    else if (arg === '--summary') args.summary = true;
    else if (arg === '--root') {
      if (!argv[i + 1] || argv[i + 1].startsWith('--')) throw new Error('--root 缺少路径');
      args.root = argv[i + 1];
      i += 1;
    } else if (arg.startsWith('--root=')) {
      args.root = arg.slice('--root='.length);
    } else {
      throw new Error(`未知参数: ${arg}`);
    }
  }
  return args;
}

function printHelp() {
  console.log(`sdlc-check.mjs — sdlc-workflow 机械检查器

用法:
  node sdlc-check.mjs --root <项目根>
  node sdlc-check.mjs --root <项目根> --json
  node sdlc-check.mjs --root <项目根> --summary   # 运行全部检查，输出每条 GAP/WARN 与计数
  node sdlc-check.mjs --ui-only --strict-ui --root <项目根>
  node sdlc-check.mjs --help

检查:
  - state.md / traceability.md
  - 完整工程按阶段核对产物，单项任务不强制重做项目初始化
  - 统一业务流程图、REQ -> AC、AC/NFR -> 明确关联的 TC（不证明运行通过）
  - REQ -> 设计元素
  - UI 设计体系、全局规范与人工验收（旧版证据只读）
  - 每功能唯一详细设计、历史可追溯、功能索引无遗漏
  - 资源一致性：UI 设计登记、无 UI 声明、页面静态路由源码
  - 已声明的 UI 规则及源码范围
`);
}

function readText(file) {
  return fs.readFileSync(file, 'utf8');
}

function readIfExists(file) {
  return fs.existsSync(file) ? readText(file) : '';
}

function exists(file) {
  return fs.existsSync(file);
}

function walk(dir, exts = ['.md', '.svg']) {
  const out = [];
  if (!fs.existsSync(dir)) return out;
  const entries = fs.readdirSync(dir, { withFileTypes: true });
  for (const entry of entries) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) out.push(...walk(full, exts));
    else if (entry.isFile() && exts.includes(path.extname(entry.name).toLowerCase())) out.push(full);
  }
  return out;
}

function listDirs(dir) {
  if (!fs.existsSync(dir)) return [];
  return fs
    .readdirSync(dir, { withFileTypes: true })
    .filter((entry) => entry.isDirectory())
    .map((entry) => entry.name)
    .sort();
}

function rel(base, file) {
  return path.relative(base, file).split(path.sep).join('/');
}

function unique(items) {
  return [...new Set(items)];
}

function escapeRegExp(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function getField(text, name) {
  if (!text) return null;
  const re = new RegExp(`^-[ \\t]*${escapeRegExp(name)}[ \\t]*[:：][ \\t]*(.+)$`, 'm');
  const match = text.match(re);
  return match ? match[1].trim() : null;
}

function extractIds(text) {
  if (!text) return [];
  return [...text.matchAll(ID_RE)].map((match) => match[0]);
}

function prefixOf(id) {
  return id.split('-')[0];
}

function slugOf(id) {
  const prefix = prefixOf(id);
  if (['INS', 'CMP', 'OSS', 'ARC', 'ALG'].includes(prefix)) return null;
  const parts = id.split('-');
  if (prefix === 'FLW' || prefix === 'TC') return parts.slice(1, -2).join('-');
  return parts.slice(1, -1).join('-');
}

function isValidId(id) {
  if (/^(INS|CMP|OSS|ARC|ALG)-\d{2,3}$/.test(id)) return true;
  if (/^(REQ|AC|NFR|PKG|CLS|API|MOD|TBL)-[a-z0-9][a-z0-9-]*-\d{2,3}$/.test(id)) return true;
  if (/^FLW-[a-z0-9][a-z0-9-]*-(business|boundary|exception)-\d{2,3}$/.test(id)) return true;
  if (/^TC-[a-z0-9][a-z0-9-]*-(U|P|I|E|S|A)-\d{2,3}$/.test(id)) return true;
  return false;
}

// 只将可见正文计入追踪，模板代码块和注释里的编号不是定义。
function prose(text) {
  let fence;
  return text.replace(/<!--[\s\S]*?-->/g, '').split(/\r?\n/).filter(line => {
    const mark = /^ {0,3}(\x60{3,}|~{3,})(.*)$/.exec(line);
    if (fence) {
      if (mark && mark[1].startsWith(fence) && !mark[2].trim()) fence = null;
      return false;
    }
    if (mark) fence = mark[1];
    return !mark && !/^ {0,3}>/.test(line);
  }).join('\n');
}

function windowForId(text, id, radius = 8) {
  if (!text) return [];
  const lines = text.split(/\r?\n/);
  const out = [];
  lines.forEach((line, index) => {
    if (!extractIds(line).includes(id)) return;
    const start = Math.max(0, index - radius);
    const end = Math.min(lines.length, index + radius + 1);
    out.push(...lines.slice(start, end));
  });
  return out;
}

function linkedIds(text, from, to) {
  const result = new Set();
  for (const line of text.split('\n')) {
    const ids = extractIds(line);
    if (ids.some(id => prefixOf(id) === from)) {
      for (const id of ids) if (to.includes(prefixOf(id))) result.add(id);
    }
  }
  return result;
}

// 取用例定义的覆盖列，忽略路线图、设计中的编号引用和期望/证据列提到的其他验收点。
function caseDefinitions(text, retiredIds, allowLegacy) {
  const cases = new Map(), covered = new Set();
  let coverageColumn = -1;
  for (const line of text.split('\n')) {
    const cells = tableCells(line);
    if (!cells) coverageColumn = -1;
    const first = (cells ? cells[0] : line).trim().replace(/^[-*]\s+/, '').replace(/^[\x60*]+/, '');
    const tc = extractIds(first)[0];
    if (!tc || !first.startsWith(tc) || prefixOf(tc) !== 'TC') {
      if (cells && !/^[-:\s]+$/.test(first)) coverageColumn = cells.findIndex(cell => /^(?:覆盖(?:的)?(?:\s*AC\s*\/\s*NFR)?|关联.*(?:AC|NFR))$/.test(cell));
      continue;
    }
    if (!isValidId(tc) || retiredIds.has(tc)) continue;
    if (!allowLegacy && (!cells || coverageColumn < 0)) continue;
    const target = cells && coverageColumn >= 0 ? cells[coverageColumn] : line;
    if (!cases.has(tc)) cases.set(tc, new Set());
    for (const id of extractIds(target)) {
      if (!['AC','NFR'].includes(prefixOf(id)) || retiredIds.has(id)) continue;
      cases.get(tc).add(id);
      covered.add(id);
    }
  }
  return {cases, covered};
}

// 只核对正式交付时声称“通过”的报告。用例被收集或仅有覆盖矩阵都不是已执行证据。
function checkPassingReport(base, feature, cases, targets, gap) {
  const ref = 'design/'+feature.id+'/测试报告.md';
  if (!targets.length || !under(base,ref)) return;
  const text = prose(readText(path.join(base,ref)));
  const result = getField(text.split(/^##\s+/m,1)[0],'验证结果')?.replace(/^\x60/,'');
  if (!result?.startsWith('通过')) return;
  const passed = new Set();
  let header;
  for (const line of text.split('\n')) {
    const row = tableCells(line);
    if (!row) { header = null; continue; }
    if (row[0] === '用例') { header = row; continue; }
    if (!header || !cases.has(row[0])) continue;
    const field = name => row[header.indexOf(name)];
    if (!['本轮执行','可信复用'].includes(field('执行情况')) || field('断言结果') !== '通过') continue;
    const evidence = field('证据路径/命令输出');
    if (!evidence || /^(?:无|待补|待定|未运行|[-—]+|TODO|N\/A|<.*>)$/i.test(evidence)) continue;
    for (const id of extractIds(field('实际断言对应的 AC/NFR'))) {
      if (cases.get(row[0]).has(id)) passed.add(id);
    }
  }
  for (const id of targets) {
    if (!passed.has(id)) gap(id+' 缺少通过证据，请核对 '+ref+' 的用例、实际断言、执行情况和证据');
  }
}

const FLOW_REQUIRED = {
  business: ['flow-start', 'flow-end', 'flow-action'],
  boundary: ['flow-start', 'flow-end', 'flow-action', 'flow-decision', 'flow-guard', 'flow-terminal'],
  exception: ['flow-start', 'flow-end', 'flow-action', 'flow-exception'],
};

function viewOf(name) {
  if (name.includes('业务流程图')) return 'business';
  if (name.includes('边界流程图')) return 'boundary';
  if (name.includes('异常流程图')) return 'exception';
  return null;
}

function checkFlowIds(src, relPath, slug, view, add, sourceLabel) {
  const businessRe = new RegExp(`FLW-${slug}-business-\\d{2,3}\\b`);
  if (!businessRe.test(src)) add('GAP', `${sourceLabel} 缺少主流程业务节点 ID（FLW-${slug}-business-nn）: ${relPath}`);
  if (view === 'boundary') {
    const boundaryRe = new RegExp(`FLW-${slug}-boundary-\\d{2,3}\\b`);
    if (!boundaryRe.test(src)) add('GAP', `${sourceLabel} 缺少边界节点 ID（FLW-${slug}-boundary-nn）: ${relPath}`);
  }
  if (view === 'exception') {
    const exceptionRe = new RegExp(`FLW-${slug}-exception-\\d{2,3}\\b`);
    if (!exceptionRe.test(src)) add('GAP', `${sourceLabel} 缺少异常节点 ID（FLW-${slug}-exception-nn）: ${relPath}`);
  }
}

function checkFlowPuml(pumlPath, relPath, slug, view, add) {
  const src = readText(pumlPath);
  checkFlowIds(src, relPath, slug, view, add, 'PlantUML');
  if (view === 'business') {
    if (!/^[ \t]*start[ \t]*$/m.test(src) || !/^[ \t]*stop[ \t]*$/m.test(src)) add('GAP', `业务图缺少 start/stop: ${relPath}`);
  }
  if (view === 'boundary') {
    if (!/^[ \t]*start[ \t]*$/m.test(src) || !/^[ \t]*stop[ \t]*$/m.test(src)) add('GAP', `边界图缺少 start/stop: ${relPath}`);
    if (!/^if \(/m.test(src)) add('GAP', `边界图缺少判断 if (...): ${relPath}`);
    if (!/then \(\[是\]\)/.test(src) || !/else \(\[否\]\)/.test(src)) add('GAP', `边界图缺少 [是]/[否] 分支: ${relPath}`);
  }
  if (view === 'exception') {
    if (!/^\(\*\)/m.test(src)) add('GAP', `异常图缺少初始节点 (*): ${relPath}`);
    if (!/-\[dashed\]->/.test(src)) add('GAP', `异常图缺少虚线异常边 -[dashed]->: ${relPath}`);
  }
  add('OK', `SVG 纵向流程图: ${relPath}（PlantUML 图源）`);
}

function checkFlowMermaid(mmdPath, relPath, slug, view, add) {
  const src = readText(mmdPath);
  checkFlowIds(src, relPath, slug, view, add, 'Mermaid');
  if (!/^\s*(flowchart|graph)\b/m.test(src)) add('GAP', `Mermaid 缺少 flowchart/graph 声明: ${relPath}`);
  if (view === 'business' && !/-->/.test(src)) add('GAP', `业务图缺少 --> 连线: ${relPath}`);
  if (view === 'boundary') {
    if (!/\{/.test(src)) add('GAP', `边界图缺少判断节点 {...}: ${relPath}`);
    if (!/[\[|]是[\]|]/.test(src) || !/[\[|]否[\]|]/.test(src)) add('GAP', `边界图缺少 [是]/[否] 分支: ${relPath}`);
  }
  if (view === 'exception' && !/-\.->/.test(src)) add('GAP', `异常图缺少虚线 -.->: ${relPath}`);
  add('OK', `SVG 纵向流程图: ${relPath}（Mermaid 图源）`);
}

function checkSvg(base, relPath, slug, add, combined = false) {
  const full = path.join(base, relPath);
  if (!exists(full)) {
    add('GAP', `缺少 SVG: ${relPath}`);
    return;
  }
  const text = readText(full);
  if (!/<svg[\s>]/i.test(text) || !/viewBox\s*=/i.test(text)) {
    add('GAP', `SVG 缺少标准根或 viewBox: ${relPath}`);
    return;
  }
  const name = path.basename(full);
  const view = viewOf(name);
  if (!view) {
    add('OK', `SVG 标准: ${relPath}`);
    return;
  }
  const pumlPath = full.replace(/\.svg$/i, '.puml');
  const mmdPath = full.replace(/\.svg$/i, '.mmd');
  if (combined) {
    const src = exists(pumlPath) ? readText(pumlPath) : exists(mmdPath) ? readText(mmdPath) : text;
    const branch = extractIds(src).some(id => slugOf(id) === slug && /-(boundary|exception)-/.test(id));
    if (branch && exists(pumlPath) && !/^\s*if\s*\(.+\)\s*then\s*\(.+\)/m.test(src)) {
      add('GAP', '统一业务流程图缺少带条件的判断分支: '+relPath);
    }
    if (branch && !exists(pumlPath) && exists(mmdPath) && !/\{[^}]+\}/.test(src)) {
      add('GAP', '统一业务流程图缺少判断节点: '+relPath);
    }
  }
  if (exists(pumlPath)) {
    checkFlowPuml(pumlPath, relPath, slug, view, add);
    return;
  }
  if (exists(mmdPath)) {
    checkFlowMermaid(mmdPath, relPath, slug, view, add);
    return;
  }
  const hasClass = (token) => new RegExp(`class="[^"]*\\b${token}\\b[^"]*"`).test(text);
  const hasLegacyMarkers = FLOW_REQUIRED[view].some((token) => hasClass(token));
  if (hasLegacyMarkers) {
    for (const token of FLOW_REQUIRED[view]) {
      if (!hasClass(token)) add('GAP', `SVG 缺少流程元素 class="${token}": ${relPath}`);
    }
    if (view === 'exception' && !hasClass('flow-subprocess') && !hasClass('flow-terminal')) {
      add('GAP', `异常图缺少流程处理框（flow-subprocess 或 flow-terminal）: ${relPath}`);
    }
    if (!/id="flow-arrow"/.test(text)) add('GAP', `SVG 缺少实线箭头 marker flow-arrow: ${relPath}`);
    if (view === 'exception' && !/id="flow-arrow-red"/.test(text)) {
      add('GAP', `异常图缺少虚线箭头 marker flow-arrow-red: ${relPath}`);
    }
    checkFlowIds(text, relPath, slug, view, add, 'SVG');
    add('OK', `SVG 纵向流程图: ${relPath}（内部 SVG）`);
    return;
  }
  checkFlowIds(text, relPath, slug, view, add, 'SVG');
  add('OK', `SVG 纵向流程图: ${relPath}（SVG 源，未识别独立源格式）`);
}

// 懒迁移时同一仓库可同时存在单图和旧三图，按功能解析，不能用其他功能或正文中的 ID 补图。
function checkFeatureFlow(base, slug, declared, currentFormat, add) {
  const dir = 'requirements/flows/' + slug + '/';
  const extras = ['边界流程图.svg', '异常流程图.svg'];
  const hasExtras = extras.some(name => exists(path.join(base, dir, name)));
  const legacy = !currentFormat && hasExtras;
  if (currentFormat && hasExtras) add('GAP', dir+' 仍有独立边界或异常图，请合并并同步引用');
  checkSvg(base, dir+'业务流程图.svg', slug, add, !legacy);
  if (legacy) for (const name of extras) checkSvg(base, dir+name, slug, add);
  const ids = new Set();
  for (const file of walk(path.join(base, dir), ['.svg'])) {
    const sibling = ext => file.replace(/\.svg$/i, ext);
    const source = [sibling('.puml'), sibling('.mmd')].find(exists) || file;
    for (const id of extractIds(readText(source))) {
      if (prefixOf(id) === 'FLW' && slugOf(id) === slug) ids.add(id);
    }
  }
  for (const id of declared) {
    if (slugOf(id) === slug && !ids.has(id)) add('GAP', dir+' 缺少需求引用的流程节点 '+id);
  }
}

function run(root) {
  const base = path.join(root, '.BearWhite', 'sdlc-workflow');
  const results = [];
  const add = (level, msg) => results.push({ level, msg });
  const ok = (msg) => add('OK', msg);
  const gap = (msg) => add('GAP', msg);
  const warn = (msg) => add('WARN', msg);

  if (!exists(base)) {
    gap(`未找到运行时目录: ${base}`);
    return { base, results };
  }
  ok(`运行时目录: ${base}`);

  const statePath = path.join(base, 'state.md');
  const tracePath = path.join(base, 'traceability.md');
  const stateText = readIfExists(statePath);
  const traceText = readIfExists(tracePath);
  const retiredSection = (traceText.match(/## 已退役 ID([\s\S]*?)(?:\n## |$)/) || [])[1] || '';
  const retiredIds = new Set(prose(retiredSection).split('\n').flatMap(line => {
    const cells = tableCells(line);
    return extractIds(cells ? cells[0] : line).slice(0, 1);
  }));

  if (!stateText) gap('缺少 state.md');
  else ok('state.md 存在');
  if (!traceText) gap('缺少 traceability.md');
  else ok('traceability.md 存在');

  const registry = readDesignIndex(base);
  const modern = registry.present || registry.requiresIndex;
  for (const msg of registry.issues) gap('设计索引：'+msg);
  if (registry.present && !registry.issues.length) ok('设计索引：'+registry.features.length+' 个功能，权威位置与引用通过');
  if (registry.format === 'v2' && !registry.issues.length) {
    const consistency = checkResourceConsistency(root);
    for (const issue of consistency.issues) {
      const location = issue.path + (issue.line ? ':' + issue.line : '');
      const relation = issue.declaredPath ? '（声明：'+issue.declaredPath+'；实际：'+issue.actualPath+'；路由：'+issue.routeSource?.path+':'+issue.routeSource?.line+'）' : '';
      gap('资源一致性：'+location+' '+issue.message+relation+(issue.feature?' 功能：'+issue.feature:''));
    }
    if (!consistency.issues.length) ok('资源一致性：UI 设计登记、项目 UI 声明、可静态定位的页面源码无冲突');
  }
  for (const issue of designGateIssues(root)) gap('UI设计前置门禁：'+issue);
  const liveDesigns = registry.features.filter(f => f.status === 'design' && under(base,f.path));
  const card = stateText.split(/^##\s+/m,1)[0];
  const workflowVersion = getField(card, '工作流版本')?.trim();
  const currentFormat = modern && /^3(?:\.0(?:\.\d+)?)?$/.test(workflowVersion);
  const defaultRefs = {...defaultBusinessResources, ui:'ui/design.md', implementationIndex:'architecture/功能实现索引.md'};
  const resourcePath = key => {
    const ref = key === 'ui' ? registry.ui.design : registry.businessResources[key];
    return ref ? path.join(root, ref) : path.join(base, defaultRefs[key]);
  };
  const resourceText = key => readIfExists(resourcePath(key));
  const task = modern ? getField(card,'任务类型') : null;
  const full = task === '完整软件工程';
  const uiNone = modern && registry.uiProject?.mode === 'none' && typeof registry.uiProject.reason === 'string' && registry.uiProject.reason.trim().length >= 5 && registry.features.every(f=>!f.ui);
  const profile = !modern && stateText ? getField(stateText, 'profile') : null;
  const currentStage = stateText ? getField(modern ? card : stateText, modern ? '阶段键' : '当前阶段') : null;
  const currentFeature = stateText ? getField(modern ? card : stateText, '当前功能') : null;
  const buildStep = stateText ? getField(stateText, '当前子阶段') : null;
  const skipRaw = stateText ? getField(modern ? card : stateText, '跳过阶段') : null;
  const nextCommand = stateText ? getField(modern ? card : stateText, modern ? '下一步动作' : '下一步命令') : null;

  if (!modern && currentStage === 'build' && !/^B[1-6]$/.test(buildStep || '')) gap('build 阶段必须记录当前子阶段 B1–B6');
  if (stateText) {
    if (modern) {
      if (!workflowVersion) warn('状态卡没有工作流版本，按历史资料核对，不自动升级');
      if (!getField(card,'当前阶段') || !getField(card,'任务类型')) gap('状态卡缺少自然中文的当前阶段或任务类型');
      const delivery=getField(card,'交付状态');
      if (!['进行中','待用户验收','已交付'].includes(delivery)) gap('状态卡交付状态须明确为进行中、待用户验收或已交付');
      if(!taskTypes.includes(task)) gap('任务类型必须为五类之一：'+taskTypes.join('、'));
      if (registry.uiProject?.mode === 'none' && !uiNone) gap('UI 不适用声明缺少实际系统边界依据或与已登记界面范围冲突');
      if (delivery === '已交付') {
        const current=registry.features.find(f=>f.id===currentFeature);
        if (!['查询','小修'].includes(task)) {
          if(currentStage!=='build') gap('正式交付必须在实现与验证完成后，不能提前结束完整流程');
          if(!current || current.status!=='design') gap('新版功能交付必须指向登记的当前详细设计，不能把规划或历史归档冒充本轮验收');
          const scope=full ? registry.features : current ? [current] : [];
          if(full&&scope.some(f=>f.status==='planned')) gap('完整工程声明已交付，但仍有计划项；须完成本期已纳入的功能，不能用 planned 代替完整交付');
          for(const f of scope.filter(f=>f.status==='design')) {
            if(f.ui && (f.ui.stage!=='accepted' || !under(base,'design/'+f.id+'/验收记录.json'))) gap(f.id+' 声明已交付，但用户体验尚未确认；必须有 accepted 状态和对应人工验收记录');
            for(const msg of deliveryGaps(base,f,task)) gap(f.id+' 交付：'+msg);
          }
        } else if(current?.ui && current.ui.stage!=='accepted') {
          gap(current.id+' 已明确登记本次 UI 影响，不能把用户尚未确认的体验标为已交付');
        }
      }
      if (getField(card,'profile')) gap('当前任务不应再设置 profile；按任务类型选择范围');
    }
    else if (profile !== 'full' && profile !== 'lean') gap(`profile 必须是 full 或 lean，当前: ${profile || '缺失'}`);
    else ok(`profile: ${profile}`);
    if (!currentStage) gap('state.md 缺少「当前阶段」');
    if (!currentFeature) warn('state.md 缺少「当前功能」');
    if (!nextCommand) warn(modern ? 'state.md 缺少「下一步动作」' : 'state.md 缺少「下一步命令」');
    if (profile === 'full' && skipRaw && skipRaw !== '无') warn(`full 档不应有跳过阶段: ${skipRaw}`);
  }

  const skipped = new Set(
    (skipRaw || '')
      .split(/[,，\s]+/)
      .map((item) => item.trim())
      .filter((item) => item && item !== '无'),
  );
  for (const stage of skipped) {
    if (modern) gap('新版不能用「跳过阶段」绕过工程产物：'+stage+'；仅完整工程已证明 UI 不适用时自动省去该阶段');
    else if (!STAGE_ORDER.includes(stage)) warn(`跳过阶段无法识别: ${stage}`);
  }

  // 阶段必备产物
  if (currentStage && STAGE_ORDER.includes(currentStage) && (!modern || full)) {
    const index = STAGE_ORDER.indexOf(currentStage);
    for (let i = 1; i <= index; i += 1) {
      const stage = STAGE_ORDER[i];
      if (!currentFormat && !LEGACY_STAGES.has(stage) && stage !== currentStage) continue;
      if (modern && stage==='ui' && uiNone) { ok('UI 不适用：已登记纯非界面系统边界，源码检查仍执行');continue; }
      if (!modern && skipped.has(stage)) {
        ok(`阶段已跳过: ${stage}`);
        continue;
      }
      if (stage === 'build') {
        const buildRoot = path.join(base, 'build');
        const active = listDirs(buildRoot).filter((name) => name !== 'archive');
        const archived = listDirs(path.join(buildRoot, 'archive'));
        if ((full && liveDesigns.length===0) || (liveDesigns.length === 0 && active.length === 0 && archived.length === 0 && !(modern && ['查询','小修'].includes(task)))) gap('build 阶段缺少功能设计或归档');
        if (!currentFormat && !exists(resourcePath('tests'))) gap('build 阶段缺少 tests/测试计划.md');
        continue;
      }
      for (const key of STAGE_FILES[stage] || []) {
        if (key === 'technology' && !currentFormat) continue;
        const file = resourcePath(key);
        if (!exists(file) || !readText(file).trim()) gap('缺少阶段产物: '+rel(base, file));
        else ok('存在: '+rel(base, file));
      }
    }
  } else if (stateText && !STAGE_ORDER.includes(currentStage)) {
    gap(`当前阶段无法识别: ${currentStage || '缺失'}`);
  }

  if(modern && !full && currentStage==='build' && !['查询','小修'].includes(task) && !liveDesigns.some(f=>f.id===currentFeature)) gap('当前正式实施需先建立或迁移该功能的详细设计');
  // 收集产物
  const researchText = prose(resourceText('research')+'\n'+resourceText('technology'));
  const requirementsText = prose(resourceText('requirements'));
  const livingText = liveDesigns.map(f => readIfExists(path.join(base,f.path))).join('\n');
  const featureDesignText = walk(path.join(base, 'build'))
    .filter((file) => file.endsWith('功能设计.md'))
    .map((file) => readIfExists(file))
    .join('\n') + '\n' + livingText;
  const architectureText = prose(['architecture','api','data','implementationIndex'].map(resourceText).join('\n'));
  const detailText = featureDesignText;
  const uiText = resourceText('ui');
  const sharedTestPlan = resourceText('tests');
  const localTestPlans = currentFormat ? [] : liveDesigns.map(f => readIfExists(path.join(base,f.path)).split(/(?=^## )/m).filter(section=>/^## [^\n]*(?:测试|验证)/.test(section)).join('\n'));
  const testPlanText = prose([sharedTestPlan,...localTestPlans].filter(Boolean).join('\n'));
  const flowSvgText = walk(path.join(base, 'requirements', 'flows'))
    .filter((file) => file.toLowerCase().endsWith('.svg'))
    .map((file) => readIfExists(file))
    .join('\n');

  const allFiles = walk(base);
  const allTexts = allFiles.map((file) => ({ rel: rel(base, file), text: readIfExists(file) }));
  const allText = allTexts.map(item => item.rel.endsWith('.md') ? prose(item.text) : item.text).join('\n');
  const allIds = unique(extractIds(allText));

  for (const id of allIds) {
    if (!isValidId(id)) warn(`ID 格式不符合约定: ${id}`);
  }

  // 权威产物中的 ID
  const researchIds = extractIds(researchText).filter((id) => ['INS', 'CMP', 'OSS', 'ARC'].includes(prefixOf(id)));
  const requirementIds = extractIds(requirementsText + '\n' + flowSvgText).filter((id) =>
    ['REQ', 'AC', 'NFR', 'FLW'].includes(prefixOf(id)),
  );
  const designIds = extractIds(architectureText + '\n' + detailText).filter((id) =>
    ['PKG', 'CLS', 'API', 'MOD', 'TBL'].includes(prefixOf(id)),
  );
  const {cases, covered} = caseDefinitions(testPlanText, retiredIds, !currentFormat);
  const testIds = [...cases.keys()];

  const groups = [
    { name: '调研', prefixes: ['INS', 'CMP', 'OSS', 'ARC'], ids: researchIds, text: researchText },
    { name: '需求', prefixes: ['REQ', 'AC', 'NFR', 'FLW'], ids: requirementIds, text: requirementsText + '\n' + flowSvgText },
    { name: '设计', prefixes: ['PKG', 'CLS', 'API', 'MOD', 'TBL'], ids: designIds, text: architectureText + '\n' + detailText },
    { name: '测试', prefixes: ['TC'], ids: testIds, text: testPlanText },
  ];

  for (const id of allIds) {
    if (retiredIds.has(id)) continue;
    const prefix = prefixOf(id);
    const group = groups.find((item) => item.prefixes.includes(prefix));
    if (!group) continue;
    if (group.text && !group.ids.includes(id)) {
      gap(`ID 未在权威产物中定义: ${id}（应为 ${group.name}）`);
    }
  }

  // 流程节点按功能分组；用例覆盖只接受精确编号。
  const active = (ids, prefix) => unique(ids.filter(id => prefixOf(id) === prefix && !retiredIds.has(id)));
  const reqIds = active(requirementIds, 'REQ');
  const reqSlugs = new Set(reqIds.map(slugOf));
  const declaredNodes = active(extractIds(requirementsText), 'FLW');
  for (const slug of reqSlugs) {
    checkFeatureFlow(base, slug, declaredNodes, currentFormat, add);
  }
  const acIds = active(requirementIds, 'AC');
  const nfrIds = active(requirementIds, 'NFR');
  const designElementIds = unique(designIds.filter(id => !retiredIds.has(id)));
  const reqWithAC = linkedIds(requirementsText, 'AC', ['REQ']);
  const designSlugs = new Set(designElementIds.map(slugOf));
  const designLinks = (architectureText+'\n'+detailText).split('\n').map(extractIds)
    .filter(ids => ids.some(id => prefixOf(id) === 'REQ') && ids.some(id => designElementIds.includes(id)));
  const linkedDesign = new Set(designLinks.flat());
  const features = new Map(registry.features.map(f => [f.id, f]));
  const delivery = getField(card,'交付状态') === '已交付';
  const needsCases = id => {
    const slug = slugOf(id);
    if (!modern) return !!testPlanText;
    if (features.get(slug)?.status === 'planned') return false;
    if (full && delivery) return true;
    if (slug === currentFeature && !['小修','查询'].includes(task) && ['test','build'].includes(currentStage)) return true;
    return !!testPlanText && features.get(slug)?.status === 'design';
  };

  if (requirementsText) {
    if (!reqIds.length && currentStage && STAGE_ORDER.indexOf(currentStage) >= STAGE_ORDER.indexOf('requirements')) {
      gap('需求规格未包含 REQ 编号');
    }
    if (!acIds.length && reqIds.length) gap('需求规格未包含 AC 编号');
    for (const reqId of reqIds) {
      const slug = slugOf(reqId);
      const uniqueRequirement = reqIds.filter(id => slugOf(id) === slug).length === 1;
      if (!reqWithAC.has(reqId) && !((uniqueRequirement || !currentFormat) && acIds.some(id => slugOf(id) === slug))) {
        gap(reqId+' 缺少验收标准 AC');
      }
      if (!designSlugs.has(slug) && !linkedDesign.has(reqId) && (architectureText || detailText)
          && features.get(slug)?.status !== 'planned') {
        gap(reqId+' 缺少设计元素映射（PKG/CLS/API/MOD/TBL）');
      }
    }
    for (const id of [...acIds, ...nfrIds]) {
      if (!covered.has(id) && needsCases(id)) gap(id+' 缺少测试用例 TC 的明确关联');
    }
    for (const nfrId of nfrIds) {
      const context = windowForId(requirementsText, nfrId, 10).join('\n');
      if (!/[验证测量目标方法]/.test(context)) gap(nfrId+' 缺少指标、目标或测量方法');
    }
  }
  for (const designId of designElementIds) {
    if (!reqSlugs.has(slugOf(designId)) && !linkedDesign.has(designId)) warn(designId+' 缺少需求来源 REQ');
  }

  // 追踪链
  if (traceText && extractIds(traceText).length === 0) {
    warn('traceability.md 尚无 ID 关系');
  }

  // 功能级构建
  const buildRoot = path.join(base, 'build');
  const featureDesignPath = (dir) => {
    const design = path.join(dir, '功能设计.md');
    return exists(design) ? design : null;
  };
  const activeFeatures = listDirs(buildRoot).filter((name) => name !== 'archive');
  const activePlans = activeFeatures.filter((name) => featureDesignPath(path.join(buildRoot, name)) !== null);
  const archiveFeatures = listDirs(path.join(buildRoot, 'archive'));

  if (!modern && activePlans.length > 1) {
    gap(`同时存在多个功能设计，一次只允许一个功能: ${activePlans.join(', ')}`);
  }
  if (!modern && currentStage === 'build' && activePlans.length === 0 && archiveFeatures.length === 0) {
    gap('build 阶段没有功能设计；先执行 sdlc:build 选择功能并生成功能设计');
  }
  if (!modern && currentFeature && currentFeature !== '无' && !activePlans.includes(currentFeature)) {
    warn(`当前功能 ${currentFeature} 没有对应的功能设计`);
  }
  if (!modern && currentFeature && currentFeature !== '无' && activePlans.length > 0 && !activePlans.includes(currentFeature)) {
    gap(`当前功能 ${currentFeature} 与功能设计不一致: ${activePlans.join(', ')}`);
  }

  if (modern && currentFeature && currentFeature !== '无' && !registry.features.some(f=>f.id===currentFeature)) gap('状态卡当前功能不在索引：'+currentFeature);
  for (const f of liveDesigns) {
    const doc = readText(path.join(base,f.path));
    const detailed=full || (f.id===currentFeature && task==='新功能或重大重构');
    for(const msg of designGaps(doc,{detailed})) gap(f.id+' 详细设计：'+msg);
    if (currentFormat && detailed && delivery) {
      const targets = [...acIds, ...nfrIds].filter(id => slugOf(id) === f.id);
      checkPassingReport(base,f,cases,targets,gap);
    }
    if (currentFormat && detailed && f.ui) {
      if (!f.uiDesignPath) gap(f.id+' 界面设计缺少 uiDesignPath');
      else if (!registry.issues.length) {
        for (const issue of validateUiDesignMockups(root, f.uiDesignPath)) {
          gap(issue.path+':'+issue.line+' '+issue.message);
        }
      }
    }
  }
  for (const slug of modern ? [] : activePlans) {
    const designPath = featureDesignPath(path.join(buildRoot, slug));
    const designText = readText(designPath);
    const designName = path.basename(designPath);
    if (!/REQ-/.test(designText)) gap(`${slug} ${designName} 缺少关联 REQ`);
    if (!/TC-/.test(designText) && !/测试方案|测试增量/.test(designText)) {
      gap(`${slug} ${designName} 缺少测试方案/测试增量`);
    }

    const hasFrontend = /\.(vue|tsx|jsx|svelte|astro)\b/.test(designText);
    if (hasFrontend && !/###\s*3\.1\s*前端 UI 增量/.test(designText)) {
      gap(`${slug} ${designName} 含前端文件但缺少 §3.1 前端 UI 增量`);
    }
    if (hasFrontend && exists(path.join(buildRoot, slug, '测试报告.md')) && !exists(path.join(buildRoot, slug, '证据', 'UI验收.md'))) {
      gap(`${slug} 已有测试报告但缺少UI 验收证据: build/${slug}/证据/UI验收.md`);
    }

    const baselinePath = featureDesignPath(path.join(buildRoot, 'archive', slug));
    if (buildStep !== 'B1' && !baselinePath) {
      gap(`${slug} 缺少实施基线归档: build/archive/${slug}/功能设计.md`);
    }
    if (['B5', 'B6'].includes(buildStep) && !exists(path.join(buildRoot, slug, '测试报告.md'))) {
      gap(`${slug} 缺少测试报告: build/${slug}/测试报告.md`);
    }

    const archivePath = path.join(buildRoot, 'archive', slug, '功能归档.md');
    if (!exists(archivePath)) {
      if (buildStep === 'B6') gap(`${slug} B6 缺少功能归档`);
      else ok(`${slug} 在途 ${buildStep}，归档目录仅为实施基线`);
    } else {
      const archiveText = readText(archivePath);
      if (!/复查/.test(archiveText) || !/结论/.test(archiveText)) {
        gap(`${slug} 功能归档缺少复查或结论`);
      }
    }
  }

  for (const slug of archiveFeatures.filter(slug => !activePlans.includes(slug))) {
    const designPath = featureDesignPath(path.join(buildRoot, 'archive', slug));
    const archivePath = path.join(buildRoot, 'archive', slug, '功能归档.md');
    if (!designPath) gap(`归档 ${slug} 缺少功能设计`);
    if (!exists(archivePath)) {
      gap(`归档 ${slug} 缺少功能归档`);
      continue;
    }
    if (!exists(path.join(buildRoot, 'archive', slug, '测试报告.md'))) gap(`归档 ${slug} 缺少测试报告`);
  }

  const indexText = readIfExists(path.join(base, 'architecture', '功能实现索引.md'));
  const indexedFeatures = [...activePlans, ...archiveFeatures];
  if (modern && (indexText || full && STAGE_ORDER.indexOf(currentStage) >= STAGE_ORDER.indexOf('architecture')) && registry.indexFile && !indexText.includes(registry.indexFile)) gap('architecture/功能实现索引.md 未链接 '+registry.indexFile);
  if (!modern && indexedFeatures.length > 0) {
    if (!indexText) {
      gap('缺少 architecture/功能实现索引.md');
    } else {
      for (const slug of indexedFeatures) {
        if (!indexText.includes(slug)) gap(`功能实现索引缺少功能行: ${slug}`);
      }
    }
  }

  // UI 设计检查（若存在）
  if (uiText) {
    if (!/design\.md|Token|组件/i.test(uiText)) warn('ui/design.md 可能缺少设计体系内容');
    if (!/全局布局|布局模式|断点/i.test(uiText)) warn('ui/design.md 可能缺少全局布局规则');
    if (/页面布局档案/.test(uiText)) gap('ui/design.md 含页面布局档案；页面级布局应迁到功能设计 §3.1');
  }
  if (!modern && currentStage && STAGE_ORDER.indexOf(currentStage) >= STAGE_ORDER.indexOf('ui') && !skipped.has('ui')) {
    if (!exists(path.join(base, 'ui', 'UI-UX-Pro-Max决策记录.md'))) {
      gap('缺少 ui/UI-UX-Pro-Max决策记录.md；UI 相关阶段必须使用 ui-ux-pro-max 并按方面记录决策');
    }
  }

  return { base, results, meta: modern ? {workflowVersion:workflowVersion === '2' ? 2 : workflowVersion || null, currentStage, phase:getField(card,'当前阶段'), currentFeature, nextAction:nextCommand} : { profile, currentStage, currentFeature, buildStep, nextCommand } };
}

function printResults(runResult, json, summary) {
  const gaps = runResult.results.filter((item) => item.level === 'GAP');
  const warnings = runResult.results.filter((item) => item.level === 'WARN');
  const oks = runResult.results.filter((item) => item.level === 'OK');

  if (json) {
    console.log(
      JSON.stringify(
        {
          ok: gaps.length === 0,
          base: runResult.base,
          meta: runResult.meta || {},
          gaps: gaps.map((item) => item.msg),
          warnings: warnings.map((item) => item.msg),
          checks: runResult.results,
        },
        null,
        2,
      ),
    );
  } else {
    console.log(`sdlc-check: ${runResult.base}`);
    for (const item of runResult.results) {
      if (summary && item.level === 'OK') continue;
      console.log(`[${item.level}] ${item.msg}`);
    }
    console.log(`\n结果: OK ${oks.length}, GAP ${gaps.length}, WARN ${warnings.length}`);
    if (gaps.length > 0) console.log('存在 GAP：修复后再进入下一阶段。');
  }

  process.exitCode = gaps.length > 0 ? 1 : 0;
}

async function main() {
  if (Number(process.versions.node.split('.')[0]) < 18) {
    console.error(`sdlc-check 需要 Node.js >= 18，当前 ${process.version}`);
    process.exitCode = 2;
    return;
  }

  try {
    const args = parseArgs(process.argv.slice(2));
    if (args.help) {
      printHelp();
      return;
    }
    const root = path.resolve(args.root || process.cwd());
    const result = args.uiOnly
      ? { base: root, results: checkUi(root, { strict: true }) }
      : run(root);
    if (!args.uiOnly) result.results.push(...checkUi(root, { strict: true }));
    else for (const issue of designGateIssues(root)) result.results.push({level:'GAP',msg:'UI设计前置门禁：'+issue});
    if (exists(path.join(root, '.BearWhite', 'sdlc-workflow'))) {
      const uiRules = await checkUIRules(root);
      for (const [level, entries] of [['GAP', uiRules.issues], ['WARN', uiRules.warnings]]) {
        for (const issue of entries) {
          const location = issue.path + (issue.line ? ':' + issue.line : '');
          const rule = issue.ruleId ? ' [' + issue.ruleId + ']' : '';
          result.results.push({ level, msg: 'UI 规则：' + location + rule + ' ' + issue.message });
        }
      }
      if (uiRules.status === 'ok' && !uiRules.skipped) {
        result.results.push({ level: 'OK', msg: 'UI 规则：定义有效，已校验 ' + uiRules.checked + ' 个页面规则范围' });
      }
    }
    printResults(result, args.json, args.summary);
  } catch (error) {
    console.error(`sdlc-check: ${error.message}`);
    process.exitCode = 2;
  }
}

main();

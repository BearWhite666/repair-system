#!/usr/bin/env node
/**
 * Discover host skills that can render UML / diagrams.
 *
 * Usage:
 *   node scripts/find-diagram-skill.mjs [--json]
 *
 * Scans project-level and user-level skill directories, parses SKILL.md
 * frontmatter, scores candidates by diagram keywords, and prints the matches.
 */
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const cwd = process.cwd();
const home = os.homedir();

const SEARCH_ROOTS = [
  path.join(cwd, '.agents', 'skills'),
  path.join(cwd, '.zcode', 'skills'),
  path.join(cwd, '.codebuddy', 'skills'),
  path.join(cwd, '.trae-cn', 'skills'),
  path.join(home, '.agents', 'skills'),
  path.join(home, '.zcode', 'skills'),
  path.join(home, '.codebuddy', 'skills'),
  path.join(home, '.trae-cn', 'skills'),
];

const KEYWORDS = [
  ['uml', 6],
  ['diagram', 5],
  ['plantuml', 7],
  ['mermaid', 7],
  ['graphviz', 6],
  ['drawio', 6],
  ['excalidraw', 6],
  ['class diagram', 5],
  ['activity diagram', 5],
  ['package diagram', 5],
  ['component diagram', 5],
  ['er diagram', 5],
  ['flowchart', 4],
  ['流程图', 4],
  ['类图', 4],
  ['架构图', 4],
  ['包图', 4],
  ['图表', 2],
  ['local', 1],
  ['offline', 1],
  ['docker', 1],
  ['svg', 1],
  ['png', 1],
];

const IGNORED = new Set(['sdlc-workflow', 'find-skills', 'skill-creator']);

function readFrontmatter(file) {
  let text;
  try {
    text = fs.readFileSync(file, 'utf8');
  } catch {
    return null;
  }
  const match = text.match(/^---\r?\n([\s\S]*?)\r?\n---/);
  if (!match) return null;
  const body = match[1];
  const name = (body.match(/^name:\s*(.+)$/m) || [])[1]?.trim().replace(/^["']|["']$/g, '');
  const description = (body.match(/^description:\s*([\s\S]*?)(?=\n\w+:|\s*$)/m) || [])[1]
    ?.replace(/\s+/g, ' ')
    .trim()
    .replace(/^["']|["']$/g, '');
  return { name, description };
}

function score(name, description) {
  const haystack = `${name} ${description}`.toLowerCase();
  let total = 0;
  const hits = [];
  for (const [word, weight] of KEYWORDS) {
    if (haystack.includes(word.toLowerCase())) {
      total += weight;
      hits.push(word);
    }
  }
  return { total, hits };
}

function findSkills() {
  const seen = new Set();
  const byName = new Map();
  for (const root of SEARCH_ROOTS) {
    if (!fs.existsSync(root)) continue;
    let entries;
    try {
      entries = fs.readdirSync(root, { withFileTypes: true });
    } catch {
      continue;
    }
    for (const entry of entries) {
      if (!entry.isDirectory()) continue;
      const skillFile = path.join(root, entry.name, 'SKILL.md');
      if (!fs.existsSync(skillFile)) continue;
      const real = path.resolve(skillFile);
      if (seen.has(real)) continue;
      seen.add(real);
      const fm = readFrontmatter(skillFile);
      if (!fm) continue;
      const name = fm.name || entry.name;
      if (IGNORED.has(name)) continue;
      const { total, hits } = score(name, fm.description || '');
      if (total <= 0) continue;
      const item = {
        name,
        path: skillFile,
        description: fm.description || '',
        score: total,
        hits,
      };
      const existing = byName.get(name);
      if (!existing || item.score > existing.score) byName.set(name, item);
    }
  }
  return [...byName.values()].sort((a, b) => b.score - a.score || a.name.localeCompare(b.name));
}

const asJson = process.argv.includes('--json');
const results = findSkills();

if (asJson) {
  process.stdout.write(JSON.stringify(results, null, 2) + '\n');
} else if (results.length === 0) {
  console.log('未找到可用的 UML/图表 skill；请使用内部 SVG 实现。');
} else {
  console.log(`找到 ${results.length} 个候选图表 skill（按匹配度排序）：`);
  for (const [index, item] of results.entries()) {
    console.log(`\n${index + 1}. ${item.name}  [score ${item.score}]`);
    console.log(`   path: ${item.path}`);
    console.log(`   hits: ${item.hits.join(', ')}`);
    console.log(`   desc: ${item.description}`);
  }
  console.log('\n选择支持目标图类型、可本地渲染且不上传私有图的 skill；否则使用内部 SVG 实现。');
}
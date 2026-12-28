#!/usr/bin/env node
// 只读：先找来源，只有来源和小段内容可用时才给结论；遇到遗漏或冲突提示扩读。
import fs from 'node:fs';
import path from 'node:path';
import {pathToFileURL} from 'node:url';
import {readDesignIndex, under} from './design-index.mjs';

const shared={requirements:'requirements/需求规格.md',architecture:'architecture/架构设计.md',api:'architecture/接口文档.md',data:'architecture/数据库表.md',tests:'tests/测试计划.md',state:'state.md'};
const sections=['overview','requirements','design','architecture','api','data','tests','state','history'];
const tracking=/\b(?:REQ|TC|NFR|AC|API|TBL|CLS|MOD|PKG|FLW)-[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*\b/g;
const esc=s=>s.replace(/[.*+?^$\x7b()|[\]\\]/g,'\\$&');
export function context(base,{feature,section='overview',id}) {
  const idx=readDesignIndex(base), f=idx.features.find(x=>x.id===feature);
  const out=[], emit=x=>out.push(x), sources=new Map();
  if(idx.issues.length) return {code:1,out:['索引冲突或不完整，不能选定唯一权威；先扩大核对 design/index.json、requirements 和历史来源：',...idx.issues]};
  if(!f) return {code:1,out:['未知功能：'+feature+'；请扩大范围，核对 '+(idx.present?'design/index.json':'requirements/需求规格.md / build/archive')+'。可选：'+idx.features.map(x=>x.id).join(', ')]};
  const tokens=s=>[...s.matchAll(tracking)].map(m=>m[0]);
  const forFeature=s=>tokens(s).some(v=>v.startsWith('REQ-'+f.id+'-')||v.startsWith('AC-'+f.id+'-')||v.startsWith('TC-'+f.id+'-')||v.startsWith('API-'+f.id+'-')||v.startsWith('TBL-'+f.id+'-'));
  const exactSlug=new RegExp('(^|[^a-z0-9-])'+esc(f.id)+'($|[^a-z0-9-])','i');
  const doc=ref=>{
    if(!ref || !under(base,ref)) return null;
    if(!sources.has(ref)) {
      const lines=fs.readFileSync(path.join(base,ref),'utf8').split(/\r?\n/), headings=[], at=[], stack=[]; let fenced=null;
      for(let n=0;n<lines.length;n++) {
        const fence=lines[n].match(/^\s*(\x60{3,}|~{3,})/);
        if(fence) { const marker=fence[1]; if(!fenced) fenced=marker; else if(marker[0]===fenced[0]&&marker.length>=fenced.length) fenced=null; }
        const h=!fenced&&!fence&&lines[n].match(/^(#{1,6})\s+(.+?)\s*$/);
        if(h) {const level=h[1].length;while(stack.length&&stack.at(-1).level>=level) stack.pop();const header={n,level,name:h[2]};headings.push(header);stack.push(header);}
        at.push(stack.map(h=>h.name).join(' › '));
      }
      sources.set(ref,{lines,headings,at});
    }
    return sources.get(ref);
  };
  emit(f.id+' · '+f.title+'；'+(idx.present?'已登记':'旧项目只读推导')+'；'+f.status+'；当前权威：'+(f.path||'尚无独立详细设计（不能据此推断未实现）'));
  let refs=section==='state'?[shared.state]:section==='history'?f.history.slice():section==='overview'?[f.path,shared.requirements,shared.architecture]:section==='design'?[f.path]:Object.hasOwn(shared,section)?[shared[section],f.path]:[f.path,...Object.values(shared)];
  refs=[...new Set(refs.filter(Boolean))];
  const matches=new Map(), linked=new Set();
  const search=(ref,wide=false)=>{
    const d=doc(ref); if(!d) return [];
    if(section==='history'&&!id&&!wide) return [0];
    if(section==='state' && ref===shared.state) {
      const end=d.headings.find(h=>h.level===2)?.n ?? d.lines.length;
      return d.lines.slice(0,end).flatMap((s,n)=>(id ? tokens(s).includes(id) : /^- (当前阶段|当前功能|任务类型|交付状态|下一步动作|下一步命令|更新日期|阻塞)[:：]/.test(s))?[n]:[]).slice(0,10);
    }
    if(id) {
      // 先给定义章节，再给该功能内的行，最后才给全局清单中的顺带提及。
      const rank=n=>/^#{1,6}\s/.test(d.lines[n])?0:tokens(d.at[n]).includes(id)?1:exactSlug.test(d.at[n])?2:3;
      return d.lines.flatMap((line,n)=>tokens(line).includes(id)?[n]:[]).sort((a,b)=>rank(a)-rank(b)||a-b);
    }
    if(!sections.includes(section)) {
      const title=s=>s.trim().replace(/^[0-9.]+\s+/, '');
      return d.headings.filter(h=>title(h.name)===title(section) && (ref===f.path || wide || exactSlug.test(d.at[h.n])||forFeature(d.at[h.n]))).map(h=>h.n);
    }

    if(!wide && ref===f.path) {
      if(section==='design'||section==='overview') return [0,...d.headings.filter(h=>h.level===2).map(h=>h.n)];
      const hm={requirements:/范围|目标|需求/,architecture:/架构|依赖|约束|组件/,api:/\bAPI\b|接口/i,data:/数据库|持久|数据|表结构/,tests:/测试|验证/};
      return d.headings.filter(h=>hm[section]?.test(h.name)).map(h=>h.n);
    }
    const rank=n=>/^#{1,6}\s/.test(d.lines[n])&&forFeature(d.lines[n])?0:(forFeature(d.at[n])||exactSlug.test(d.at[n]))?1:2;
    return d.lines.flatMap((line,n)=>(forFeature(line)||exactSlug.test(line))?[n]:[]).sort((a,b)=>rank(a)-rank(b)||a-b);
  };
  let matchCount=0, broad=false;
  const pass=(list,wide)=>{for(const ref of list){const ns=search(ref,wide);if(ns.length){matches.set(ref,ns);matchCount+=ns.length;}}};
  pass(refs,false);
  if(!matchCount && section!=='state') {
    broad=true;emit('未在指定来源找到依据，扩大核对：仅查询该功能的历史文档、全局规格和测试索引；结果不等于当前已实现。');
    refs=[...new Set([f.path,...f.history,...Object.values(shared)].filter(Boolean))];
    pass(refs,true);
  }
  let displayed=0;
  for(const [ref,ns] of matches) {
    const d=doc(ref),take=ns.slice(0,section==='history'?1:Math.min(4,Math.max(0,12-displayed)));
    if(!take.length){emit('其他命中来源 '+ref+'（'+ns.length+' 处）');continue;}
    emit('来源 '+ref+'（'+ns.length+' 处）');
    for(const n of take) {
      const line=d.lines[n].trim(),next=d.lines.slice(n+1,n+4).find(x=>x.trim()&&!/^#|\|---/.test(x.trim()))||'';
      const excerpt=(line+(line.startsWith('#')&&next?'；'+next.trim():''));
      emit('  L'+(n+1)+' '+d.at[n]+'：'+excerpt.slice(0,220)+(excerpt.length>220?'…':''));
      for(const t of tokens(excerpt)) linked.add(t);
    }
    displayed+=take.length;
  }
  if(!matchCount) emit('未定位 '+(id||section)+'。不是肯定结论；候选文件：'+refs.join('、')+'。先核对完整章节/编号，再决定是否修改。');
  if(!id&&!sections.includes(section)&&[...matches.values()].reduce((a,n)=>a+n.length,0)>1){emit('同名章节有多个来源，不能自动选定；请按行号或精确编号消歧。');return {code:1,out};}
  if(id&&matchCount&&!id.includes('-'+feature+'-')) {
    const current=doc(f.path);
    if(!current?.lines.some(l=>tokens(l).includes(id))) {emit('该编号未在本功能权威中建立关联；全局或旧记录仅供核对，请扩大到编号所属功能。');return {code:1,out};}
  }
  if(broad&&matchCount)emit('扩大读取命中：上方仅列可能依据，不替代缺失的原章节。');
  // 全局约束从实际章节定位，不把所有 NFR 硬写进每个功能。
  const pointers=[];
  for(const [ref,match] of [[shared.requirements,/^([\d.]+\s+)?(非功能需求|全局约束|跨功能约束)/],[shared.architecture,/^([\d.]+\s+)?(系统上下文|包图与依赖规则|架构约束|信任边界)/]]) {
    const d=doc(ref); if(!d)continue;
    for(const h of d.headings.filter(h=>match.test(h.name)).slice(0,3))pointers.push(ref+':L'+(h.n+1)+' '+h.name);
  }
  emit('全局约束：'+(pointers.join('；')||'未定位统一约束标题；请扩大核对 '+shared.requirements+'、'+shared.architecture));
  const deps=new Set(),todo=[...f.dependsOn], byId=new Map(idx.features.map(x=>[x.id,x]));
  while(todo.length){const k=todo.shift();if(k===f.id||deps.has(k))continue;deps.add(k);todo.push(...byId.get(k).dependsOn);}
  emit('跨功能依赖（含间接）：'+([...deps].map(k=>k+' → '+(byId.get(k).path||shared.requirements)).join('；')||'无已登记依赖；若改动触及共享契约，请扩大核对架构和反向引用'));
  if(linked.size)emit('选中片段关联编号：'+[...linked].slice(0,22).join('、'));
  return {code:matchCount&&!broad?0:1,out};
}
function cli() {
  const a=process.argv.slice(2),opts={root:process.cwd()};
  if(a.includes('--help')||a.includes('-h')){console.log('sdlc-context.mjs [--root <项目根>] --feature <id> --section <'+sections.join('|')+'|精确章节标题> [--id <追踪编号>]');return;}
  for(let i=0;i<a.length;i++){const k=a[i];if(!['--root','--feature','--section','--id'].includes(k)||!a[i+1]||a[i+1].startsWith('--'))throw Error('无法识别选项或缺少值：'+k);opts[k.slice(2)]=a[++i];}
  if(!opts.feature||!opts.section)throw Error('必须指定 --feature 和 --section；--help 查看可用章节');
  if(opts.id&&(!tokensValid(opts.id)))throw Error('请提供完整的追踪编号，例如 REQ-report-01');
  const {out,code}=context(path.join(path.resolve(opts.root),'.BearWhite','sdlc-workflow'),opts);
  console.log(out.join('\n'));process.exitCode=code;
}
function tokensValid(id){return Array.from(id.matchAll(tracking)).some(m=>m[0]===id);}
if(process.argv[1]&&import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)try{cli();}catch(e){console.error(e.message);process.exitCode=2;}

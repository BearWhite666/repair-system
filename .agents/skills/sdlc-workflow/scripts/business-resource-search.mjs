#!/usr/bin/env node
// 只读：先找来源，只有来源和小段内容可用时才给结论；遇到遗漏或冲突提示扩读。
import fs from 'node:fs';
import path from 'node:path';
import {pathToFileURL} from 'node:url';
import {defaultBusinessResources, readResourceIndex, under} from './design-index.mjs';

const sections=['overview','requirements','design','architecture','api','data','tests','state','history'];
const tracking=/\b(?:REQ|TC|NFR|AC|API|TBL|CLS|MOD|PKG|FLW)-[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*\b/g;
const esc=s=>s.replace(/[.*+?^$\x7b()|[\]\\]/g,'\\$&');
export function searchBusinessResources(root,{feature,resource,section='overview',id}={}) {
  root=path.resolve(root);
  const idx=readResourceIndex(root), f=idx.features.find(x=>x.id===feature), shared=idx.businessResources;
  const out=[], emit=x=>out.push(x), docs=new Map();
  const result={indexFile:idx.indexFile,indexFormat:idx.format,query:{feature:feature??null,resource:resource??null,section,id:id??null},
    feature:f?{id:f.id,title:f.title,status:f.status,path:f.path,history:f.history}:null, sources:[],candidateFiles:[], dependencies:[],globalConstraints:[],trackingIds:[],totalMatches:0,shown:0,omitted:0,expanded:false,notices:[]};
  const notice=x=>{result.notices.push(x);emit(x);};
  const done=(status,code=1)=>({code,out,result:{...result,status}});
  if (idx.issues.length) {
    notice('索引冲突或不完整，不能选定唯一权威；请先核对功能资源索引、需求和历史来源。');
    idx.issues.forEach(notice);
    return done('index-error');
  }
  if(!f) {
    result.candidateFeatures=idx.features.slice(0,25).map(x=>({id:x.id,title:x.title}));
    notice('未知功能：'+feature+'；请扩大范围，核对 '+(idx.indexFile||'需求规格 / build/archive')+' 或运行 resource-catalog.mjs --domain business --list。可选：'+result.candidateFeatures.map(x=>x.id).join(', '));
    return done('unknown-feature');
  }
  if((resource!==undefined&&!['design','history',...Object.keys(defaultBusinessResources)].includes(resource)) || (id!==undefined&&!tokensValid(id))) {
    notice('检索范围或追踪编号不正确；请查看 --help 并从资源目录选择实际编号。');
    return done('invalid-query',2);
  }
  const tokens=s=>[...s.matchAll(tracking)].map(m=>m[0]);
  const forFeature=s=>tokens(s).some(v=>v.startsWith('REQ-'+f.id+'-')||v.startsWith('AC-'+f.id+'-')||v.startsWith('TC-'+f.id+'-')||v.startsWith('API-'+f.id+'-')||v.startsWith('TBL-'+f.id+'-'));
  const exactSlug=new RegExp('(^|[^a-z0-9-])'+esc(f.id)+'($|[^a-z0-9-])','i');
  const doc=ref=>{
    if(!ref || !under(root,ref)) return null;
    if(!docs.has(ref)) {
      const lines=fs.readFileSync(path.join(root,ref),'utf8').split(/\r?\n/), headings=[], at=[], stack=[], prose=[]; let fenced=null;
      for(let n=0;n<lines.length;n++) {
        const fence=lines[n].match(/^\s*(\x60{3,}|~{3,})/);
        if(fence) { const marker=fence[1]; if(!fenced) fenced=marker; else if(marker[0]===fenced[0]&&marker.length>=fenced.length) fenced=null; }
        const h=!fenced&&!fence&&lines[n].match(/^(#{1,6})\s+(.+?)\s*$/);
        if(h) {const level=h[1].length;while(stack.length&&stack.at(-1).level>=level) stack.pop();const header={n,level,name:h[2]};headings.push(header);stack.push(header);}
        at.push(stack.map(h=>h.name).join(' › '));
        prose.push(!fenced&&!fence);
      }
      docs.set(ref,{lines,headings,at,prose});
    }
    return docs.get(ref);
  };
  emit(f.id+' · '+f.title+'；'+(idx.present?'已登记':'旧项目只读推导')+'；'+f.status+'；当前权威：'+(f.path||'尚无独立详细设计（不能据此推断未实现）'));
  const selected=resource||section;
  const scoped=key=>key==='history'?f.history.slice():key==='design'?[f.path]:[shared[key]];
  let refs=resource?scoped(resource):section==='state'||section==='history'||section==='design'?scoped(section)
    :section==='overview'?[f.path,shared.requirements,shared.architecture]:Object.hasOwn(defaultBusinessResources,section)?[shared[section],f.path]:[f.path,...Object.values(shared)];
  const distinct=values=>[...new Set(values.filter(Boolean))];
  refs=distinct(refs);
  const matches=new Map(), linked=new Set();
  const search=(ref,wide=false)=>{
    const d=doc(ref); if(!d) return [];
    if(selected==='history'&&!id&&!wide&&sections.includes(section)) return [0];
    if(selected==='state' && ref===shared.state && sections.includes(section)) {
      const end=d.headings.find(h=>h.level===2)?.n ?? d.lines.length;
      return d.lines.slice(0,end).flatMap((s,n)=>d.prose[n]&&(id ? tokens(s).includes(id) : /^- (当前阶段|当前功能|任务类型|交付状态|下一步动作|下一步命令|更新日期|阻塞)[:：]/.test(s))?[n]:[]).slice(0,10);
    }
    const named=!sections.includes(section);
    const title=s=>s.trim().replace(/^[0-9.]+\s+/, '');
    const chosen=head=>title(head.name)===title(section) && (resource || ref===f.path || wide || exactSlug.test(d.at[head.n])||forFeature(d.at[head.n]));
    if(id) {
      const ranges=named?d.headings.flatMap((head,i)=>chosen(head)?[[head.n,d.headings.slice(i+1).find(next=>next.level<=head.level)?.n??d.lines.length]]:[]):[];
      const scoped=n=>!named||ranges.some(([from,to])=>from<=n&&n<to);
      // 先给定义章节，再给该功能内的行，最后才给全局清单中的顺带提及。
      const rank=n=>/^#{1,6}\s/.test(d.lines[n])?0:tokens(d.at[n]).includes(id)?1:exactSlug.test(d.at[n])?2:3;
      return d.lines.flatMap((line,n)=>d.prose[n]&&scoped(n)&&tokens(line).includes(id)?[n]:[]).sort((a,b)=>rank(a)-rank(b)||a-b);
    }
    if(named)return d.headings.filter(chosen).map(h=>h.n);

    if(!wide && ref===f.path) {
      if(selected==='design'||selected==='overview') return [0,...d.headings.filter(h=>h.level===2).map(h=>h.n)];
      const hm={requirements:/范围|目标|需求/,architecture:/架构|依赖|约束|组件/,api:/\bAPI\b|接口/i,data:/数据库|持久|数据|表结构/,tests:/测试|验证/};
      return d.headings.filter(h=>hm[selected]?.test(h.name)).map(h=>h.n);
    }
    const rank=n=>/^#{1,6}\s/.test(d.lines[n])&&forFeature(d.lines[n])?0:(forFeature(d.at[n])||exactSlug.test(d.at[n]))?1:2;
    return d.lines.flatMap((line,n)=>d.prose[n]&&(forFeature(line)||exactSlug.test(line))?[n]:[]).sort((a,b)=>rank(a)-rank(b)||a-b);
  };
  const pass=(list,wide)=>{for(const ref of list){const ns=search(ref,wide);if(ns.length){matches.set(ref,ns);result.totalMatches+=ns.length;}}};
  pass(refs,false);
  if(!result.totalMatches && selected!=='state') {
    result.expanded=true;
    notice('未在指定来源找到内容，扩大核对：只查询该功能的历史文档和已登记全局业务资源，不能据此判定当前实现。');
    refs=distinct([...refs,f.path,...f.history,...Object.values(shared)]);
    pass(refs,true);
  }
  result.candidateFiles=refs;
  for(const [ref,ns] of matches) {
    const d=doc(ref),take=ns.slice(0,Math.min(selected==='history'?1:4,Math.max(0,12-result.shown)));
    if(!take.length)continue;
    emit('来源 '+ref+'（'+ns.length+' 处）');
    const source={path:ref,matchingCount:ns.length,shownCount:take.length,fragments:[]};
    for(const n of take) {
      const line=d.lines[n].trim(),next=d.lines.slice(n+1,n+4).find((x,i)=>d.prose[n+i+1]&&x.trim()&&!/^#|\|---/.test(x.trim()))||'';
      const excerpt=line+(line.startsWith('#')&&next?'；'+next.trim():'');
      const chars=Array.from(excerpt), truncated=chars.length>220;
      const text=chars.slice(0,truncated?219:220).join('')+(truncated?'…':'');
      const trackingIds=tokens(text);
      source.fragments.push({line:n+1,section:d.at[n],text,trackingIds,truncated});
      emit('  L'+(n+1)+' '+d.at[n]+'：'+text);
      for(const t of trackingIds)linked.add(t);
    }
    result.shown+=take.length;
    result.sources.push(source);
  }
  result.omitted=result.totalMatches-result.shown;
  if(result.omitted) emit('另有 '+result.omitted+' 处未展示；可按实际章节或编号精确展开。');
  if(!result.totalMatches) notice('未定位 '+(id||section)+'；不是否定结论。候选文件：'+refs.join('、')+'；先核对原始章节/编号。');

  let status=result.totalMatches ? (result.expanded?'expanded':'ok') : 'no-match';
  if(!id&&!sections.includes(section)&&result.totalMatches>1) {
    notice('同名章节有多个来源，不会自动选择；请按行号或确认范围消歧。');
    status='ambiguous';
  }
  if(id&&result.totalMatches&&!id.includes('-'+feature+'-')) {
    const current=doc(f.path);
    if(!current?.lines.some((line,n)=>current.prose[n]&&tokens(line).includes(id))) {
      notice('该编号未在本功能权威文件中建立关联，请核对全局或跨功能范围。');
      status='unrelated-id';
    }
  }
  if(result.expanded&&result.totalMatches)notice('扩大读取进行中：上方仅列候选片段，尚需回到原章节核对。');
  // 全局约束从实际章节定位，不把所有 NFR 硬写进每个功能。
  const pointers=result.globalConstraints;
  for(const [ref,match] of [[shared.requirements,/^([\d.]+\s+)?(非功能需求|全局约束|跨功能约束)/],[shared.architecture,/^([\d.]+\s+)?(系统上下文|包图与依赖规则|架构约束|信任边界)/]]) {
    const d=doc(ref); if(!d)continue;
    for(const h of d.headings.filter(h=>match.test(h.name)).slice(0,3))pointers.push({path:ref,line:h.n+1,section:h.name});
  }
  emit('全局约束：'+(pointers.map(x=>x.path+':L'+x.line+' '+x.section).join('；')||'未定位统一约束标题；请核对已登记的需求与架构来源'));
  const deps=new Set(),todo=[...f.dependsOn], byId=new Map(idx.features.map(x=>[x.id,x]));
  while(todo.length){const k=todo.shift();if(k===f.id||deps.has(k))continue;deps.add(k);todo.push(...byId.get(k).dependsOn);}
  result.dependencies=[...deps].map(id=>({id,path:byId.get(id).path||shared.requirements||null}));
  emit('跨功能依赖（只给链接）：'+(result.dependencies.map(x=>x.id+' → '+(x.path||'未登记文档')).join('；')||'未登记跨功能依赖，非跨功能限制的证明；必要时核对架构和需求'));
  result.trackingIds=[...linked].slice(0,22);
  if(linked.size)emit('选中片段关联编号：'+result.trackingIds.join('、'));
  return done(status,status==='ok'?0:1);
}

// Public compatibility API accepts the SDLC directory (as the former script did).
export function context(base,options) {
  const {code,out}=searchBusinessResources(path.resolve(base,'../..'),options);
  return {code,out};
}
export function runBusinessCli(args=process.argv.slice(2),{legacy=false}={}) {
  const opts={root:process.cwd(),format:legacy?'text':'json'};
  if(args.includes('--help')||args.includes('-h')) {
    console.log((legacy?'sdlc-context':'business-resource-search')+'.mjs [--root <项目根>] --feature <id> [--resource <'+['design','history',...Object.keys(defaultBusinessResources)].join('|')+'>] [--section <'+sections.join('|')+'|精确章节标题>] [--id <追踪编号>] [--format json|text]');
    return 0;
  }
  try {
    const seen=new Set();
    for(let i=0;i<args.length;i++) {
      const k=args[i];
      if(k==='--json') {
        if(seen.has('--format'))throw Error('不能重复指定输出格式');
        seen.add('--format'); opts.format='json';continue;
      }
      if(!['--root','--feature','--resource','--section','--id','--format'].includes(k)||seen.has(k)||!args[i+1]||args[i+1].startsWith('--'))
        throw Error('无法识别、重复选项或缺少选项值：'+k);
      seen.add(k);opts[k.slice(2)]=args[++i];
    }
    if(!opts.feature||(legacy&&!opts.section))throw Error('必须指定 --feature'+(legacy?' 和 --section':'')+'；--help 查看支持的参数');
    if(opts.id&&!tokensValid(opts.id))throw Error('请提供精确的追踪编号，例如 REQ-report-01');
    if(!['json','text'].includes(opts.format))throw Error('--format 仅支持 json 或 text');
    const {out,result,code}=searchBusinessResources(opts.root,opts);
    if(opts.format==='json')console.log(JSON.stringify(result,null,2));
    else console.log(out.join('\n'));
    return code;
  } catch(e) {console.error(e.message);return 2;}
}
function tokensValid(id){return typeof id==='string'&&Array.from(id.matchAll(tracking)).some(m=>m[0]===id);}
if(process.argv[1]&&import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)process.exitCode=runBusinessCli();

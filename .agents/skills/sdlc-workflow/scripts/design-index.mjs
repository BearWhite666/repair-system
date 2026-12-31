import fs from 'node:fs';
import path from 'node:path';

export const indexFile = 'feature-index.json';
export const legacyIndexFile = 'design/index.json';
export const resourceHome = '.BearWhite/sdlc-workflow';
export const defaultBusinessResources = Object.freeze({
  research:'research/调研报告.md', technology:'architecture/技术调研.md',
  requirements:'requirements/需求规格.md', architecture:'architecture/架构设计.md',
  api:'architecture/接口文档.md', data:'architecture/数据库表.md',
  standards:'standards/工程规范.md', ci:'ci/CI设计.md',
  tests:'tests/测试计划.md', state:'state.md',
});
export const designPath = id => 'design/' + id + '/详细设计.md';
const uiDesignPath = id => 'design/' + id + '/UI设计.md';
const idRe = /^[a-z0-9]+(?:-[a-z0-9]+)*$/;
const own = (o, k) => Object.prototype.hasOwnProperty.call(o, k);
const dirs = (p) => fs.existsSync(p) ? fs.readdirSync(p,{withFileTypes:true}).filter(x=>x.isDirectory()).map(x=>x.name) : [];
const text = (p) => fs.existsSync(p) ? fs.readFileSync(p,'utf8') : '';
const object = value => value !== null && typeof value === 'object' && !Array.isArray(value);
const isRelative = ref => typeof ref === 'string' && !!ref && !/[\\:\x00-\x1f\x7f]/.test(ref) && ref.split('/').every(x=>x && x!=='.' && x!=='..');
const repoForBase = base => path.basename(base)==='sdlc-workflow' && path.basename(path.dirname(base))==='.BearWhite'
  ? path.resolve(base,'../..') : path.resolve(base);
const prefixFor = (root,base) => path.relative(root,base).split(path.sep).join('/');
const fromBase = (prefix,ref) => typeof ref==='string' && prefix ? prefix+'/'+ref : ref;
const toBase = (prefix,ref) => typeof ref==='string' && prefix && ref.startsWith(prefix+'/') ? ref.slice(prefix.length+1) : ref;
const inside = (relative,allowRoot=false) => (allowRoot||!!relative) && !path.isAbsolute(relative) && relative!=='..' && !relative.startsWith('..'+path.sep);

function safeEntry(base,ref,directory=false) {
  if(!(isRelative(ref)||(directory&&ref==='.')))return false;
  try {
    const abs=path.resolve(base,ref), stat=fs.statSync(abs);
    return inside(path.relative(fs.realpathSync(base),fs.realpathSync(abs)),directory) && (directory?stat.isDirectory():stat.isFile());
  } catch { return false; }
}
export function under(base,ref) { return safeEntry(base,ref); }
const hasEntry = file => { try { fs.lstatSync(file); return true; } catch { return false; } };
function isFeatureUiDesign(root,ref,expected) {
  if(ref!==expected||!under(root,ref))return false;
  try {
    const abs=path.join(fs.realpathSync(root),ref);
    return path.relative(abs,fs.realpathSync(abs))==='';
  } catch { return false; }
}
function safeSourceRoot(root,ref) {
  if(ref!=='.'&&!isRelative(ref))return false;
  let current=path.resolve(root,ref);
  // A declared root can be an empty target directory absent from a fresh
  // checkout. Do not drop it from coverage, but resolve its existing parent.
  try {
    for(;;) {
      try {fs.lstatSync(current);break;} catch(e) {if(e.code!=='ENOENT')throw e;}
      const parent=path.dirname(current);
      if(parent===current)return false;
      current=parent;
    }
    return fs.statSync(current).isDirectory() &&
      inside(path.relative(fs.realpathSync(root),fs.realpathSync(current)),true);
  } catch {return false;}
}
const containedDirs=(root,ref)=>safeEntry(root,ref,true)?dirs(path.join(root,ref)):[];
const readText = (base,ref) => under(base,ref) ? text(path.join(base,ref)) : '';

export function readIndexSource(base) {
  base=path.resolve(base);
  const root=repoForBase(base), prefix=prefixFor(root,base);
  const hasV2=hasEntry(path.join(base,indexFile)), hasV1=hasEntry(path.join(base,legacyIndexFile));
  if(!hasV2&&!hasV1)return {present:false,format:'legacy',indexFile:null,json:null,issues:[]};
  if(hasV2&&hasV1)return {present:true,format:'v2',indexFile,json:null,issues:['索引冲突：'+indexFile+' 与 '+legacyIndexFile+' 同时存在；请只保留唯一权威索引']};
  const file=hasV2?indexFile:legacyIndexFile, version=hasV2?2:1, format=hasV2?'v2':'v1';
  const result={present:true,format,indexFile:file,json:null,issues:[]};
  if(!under(root,fromBase(prefix,file)))return {...result,issues:['索引越界或不是文件：'+file]};
  let json;
  try { json=JSON.parse(fs.readFileSync(path.join(base,file),'utf8')); }
  catch { return {...result,issues:['索引不可解析：'+file]}; }
  if(!object(json) || json.schemaVersion!==version || !Array.isArray(json.features))
    return {...result,issues:[file+' 需要 schemaVersion:'+version+' 和 features 数组']};
  return {...result,json};
}

export function indexRequired(base) {
  const root=repoForBase(path.resolve(base)), prefix=prefixFor(root,path.resolve(base));
  const card=readText(root,fromBase(prefix,'state.md')).split(/^##\s+/m,1)[0];
  return /^- 工作流版本[:：][ \t]*(?:[2-9]|[1-9]\d+)(?:\.\d+){0,2}[ \t]*$/m.test(card) || containedDirs(root,fromBase(prefix,'design')).length>0
    || /(?:design\/index|feature-index)\.json/.test(readText(root,fromBase(prefix,'architecture/功能实现索引.md')));
}
function requirements(root,ref) {
  const doc=ref?readText(root,ref):'';
  const names=new Map();
  for (const m of doc.matchAll(/^#{1,6}[ \t]+(?:[0-9.]+[ \t]+)?REQ-([a-z0-9-]+)-\d{2,3}\b[ \t]*(.*)$/gm)) names.set(m[1],m[2].trim()||m[1]);
  for(const m of doc.matchAll(/\bREQ-([a-z0-9-]+)-\d{2,3}\b/g)) if(!names.has(m[1])) names.set(m[1],m[1]);
  return names;
}
function readIndex(root,base,{validateRequirements=true}={}) {
  const prefix=prefixFor(root,base), source=readIndexSource(base), {format,json,present}=source;
  const issues=[...source.issues], archive=containedDirs(root,fromBase(prefix,'build/archive'));
  const active=containedDirs(root,fromBase(prefix,'build')).filter(n=>n!=='archive');
  const currentDirs=containedDirs(root,fromBase(prefix,'design'));
  const requiresIndex=present||indexRequired(base);
  const businessResources={};
  const legacyResources=Object.fromEntries(Object.entries(defaultBusinessResources).map(([k,ref])=>[k,fromBase(prefix,ref)]));
  if(format==='v2'&&json) {
    if(!object(json.businessResources))issues.push('businessResources 应为全局业务资源对象');
    else for(const [key,ref] of Object.entries(json.businessResources)) {
      if(!own(defaultBusinessResources,key)||!under(root,ref)||!ref.endsWith('.md'))issues.push('businessResources.'+key+' 不是可读取的项目内 Markdown 文件');
      else businessResources[key]=ref;
    }
  } else if(format!=='v2') {
    for(const [key,ref] of Object.entries(legacyResources))if(under(root,ref))businessResources[key]=ref;
  }

  const ui=normalizeUi(root,prefix,format,json,issues);
  const result={...source,businessResources,ui,issues,requiresIndex,uiProject:format==='v2'?json?.ui:json?.uiProject,legacyUiBaseline:json?.legacyUiBaseline};
  const planned=!present||format!=='v2'||validateRequirements?requirements(root,businessResources.requirements):new Map();
  if(!present) {
    if(requiresIndex) issues.push('索引缺少 design/index.json 或 feature-index.json；请恢复已登记索引，不得降级为旧版模式');
    const ids=new Set([...planned.keys(),...archive,...active]);
    const features=Array.from(ids,id=>{
      const paths=['build/'+id+'/功能设计.md','build/archive/'+id+'/功能设计.md'];
      const selected=paths.find(x=>under(root,fromBase(prefix,x)))||null;
      return {id,title:planned.get(id)||id,status:selected?'legacy':'planned',path:selected,history:paths.filter(x=>x!==selected&&under(root,fromBase(prefix,x))),dependsOn:[]};
    });
    return {...result,features};
  }
  if(!json)return {...result,features:[]};
  const features=[], ids=new Set(), paths=new Set(), uiDesignIds=new Set();
  const baseline = typeof json.legacyUiBaseline === 'string' && /^[0-9a-f]{40}$/.test(json.legacyUiBaseline);
  if(fs.existsSync(path.join(base,'build')) && !baseline) issues.push('新版项目不可新建 build；旧在途/归档目录只有固定迁移前 Git 基线才可保留');

  for (const raw of json.features) {
    const f=format==='v2'&&object(raw)?{...raw,path:toBase(prefix,raw.path),history:Array.isArray(raw.history)?raw.history.map(ref=>toBase(prefix,ref)):raw.history}:raw;
    if(!f || typeof f!=='object' || !idRe.test(typeof f.id==='string'?f.id:'')) {issues.push('功能 id 非法'); continue;}
    if(ids.has(f.id)) issues.push('功能重复登记：'+f.id);
    ids.add(f.id);
    const bad=msg=>issues.push(f.id+'：'+msg);
    if(typeof f.title!=='string'||!f.title.trim()) bad('缺少名称');
    if(!['legacy','design','planned'].includes(f.status)) bad('状态必须为 legacy/design/planned');
    if(!own(f,'path') || (f.status==='planned' ? f.path!==null : !(under(root,fromBase(prefix,f.path))&&(format!=='v2'||fromBase(prefix,f.path)===raw.path)))) bad('缺少、越界或非法的权威文档：'+f.path);
    if(f.path && paths.has(f.path)) bad('权威文档重复：'+f.path);
    if(f.path) paths.add(f.path);
    if(f.status==='design'&&f.path!==designPath(f.id)) bad('当前设计应为 '+designPath(f.id));
    if(f.status==='legacy'&&!(typeof f.path==='string' && (/^build\/archive\/[a-z0-9-]+\/[^/]+\.md$/.test(f.path)||(baseline&&f.path==='build/'+f.id+'/功能设计.md')))) bad('旧设计必须能定位到本功能的原始设计');
    if(format==='v2'&&own(f,'uiDesignPath')) {
      const expected=fromBase(prefix,uiDesignPath(f.id));
      if(isFeatureUiDesign(root,f.uiDesignPath,expected))uiDesignIds.add(f.id);
      else bad('uiDesignPath 应为可读取的本功能 UI 设计文档：'+expected);
    }
    if(!Array.isArray(f.history)||new Set(f.history).size!==f.history.length||f.history.some((ref,i)=>!under(root,fromBase(prefix,ref))||ref===f.path||(format==='v2'&&fromBase(prefix,ref)!==raw.history[i]))) bad('历史资料引用重复、不存在、越界或与权威文档相同');
    if(!Array.isArray(f.dependsOn)||new Set(f.dependsOn).size!==f.dependsOn.length||f.dependsOn.some(x=>typeof x!=='string'||x===f.id)) bad('依赖应为不重复的其他功能 id');
    if(format==='v2' && f.summary!==undefined && (typeof f.summary!=='string'||!f.summary.trim()||f.summary.length>240)) bad('summary 应为最多 240 字的简述');
    if(format==='v2' && f.keywords!==undefined && (!Array.isArray(f.keywords)||new Set(f.keywords).size!==f.keywords.length||f.keywords.some(k=>typeof k!=='string'||!k.trim()||k.length>80))) bad('keywords 应为不重复的短关键词数组');
    features.push({...f,history:Array.isArray(f.history)?f.history:[],dependsOn:Array.isArray(f.dependsOn)?f.dependsOn:[]});
  }
  for(const id of new Set([...planned.keys(),...archive,...active,...currentDirs])) if(!ids.has(id)) issues.push('索引未登记功能：'+id);
  for(const f of features) {
    for(const id of f.dependsOn) if(!ids.has(id)) issues.push(f.id+'：依赖未登记 '+id);
    if(archive.includes(f.id)){
      const old='build/archive/'+f.id+'/功能设计.md';
      if(f.path!==old && !f.history.includes(old)) issues.push(f.id+'：遗漏历史设计 '+old);
    }
    if(currentDirs.includes(f.id) && f.status!=='design' &&
      (!uiDesignIds.has(f.id)||hasEntry(path.join(base,designPath(f.id))))) issues.push(f.id+'：存在未登记的当前设计目录');
    if(active.includes(f.id)){
      const old='build/'+f.id+'/功能设计.md';
      if(!baseline || (f.path!==old&&!f.history.includes(old))) issues.push(f.id+'：已有新索引，不可再在 build 下创建工作副本；原在途设计迁移后只作冻结背景');
    }
  }
  return {...result,features};
}

function normalizeUi(root,prefix,format,json,issues) {
  const explicit=format==='v2', value=explicit?json?.ui:json?.uiProject;
  const arrayKeys=['sourceRoots','tokenSources','routeSources','pageSources'];
  const scalarKeys=['design','assets','packageRoot','componentCandidates','tokenAssets','tokenCandidates'];
  const ui={sourceRoots:[],tokenSources:[],routeSources:[],pageSources:[]};
  if(explicit&&json&&!own(json,'ui'))issues.push('索引缺少 ui 配置；未判断时写 null');
  if(value!=null&&!object(value)) { if(explicit)issues.push('ui 应为对象或 null'); return ui; }
  if(value) {
    for(const key of ['mode','reason','framework','legacyAssetRegistryBaseline'])if(own(value,key))ui[key]=value[key];
    if(explicit&&ui.mode==='present'&&(typeof ui.reason!=='string'||ui.reason.trim().length<5))issues.push('ui.mode 为 present 时必须说明真实项目边界');
    if(explicit&&(!['present','none'].includes(ui.mode)))issues.push('ui.mode 应为 present 或 none');
    if(explicit&&value.legacyAssetRegistryBaseline!==undefined && (typeof value.legacyAssetRegistryBaseline!=='string'||!(/^[0-9a-f]{40}$/.test(value.legacyAssetRegistryBaseline))||!value.assets))issues.push('ui.legacyAssetRegistryBaseline 应为资产表分类迁移前的 Git commit 并登记 ui.assets');
    if(explicit&&value.framework!==undefined&&(typeof value.framework!=='string'||!value.framework.trim()))issues.push('ui.framework 应为非空字符串');
    for(const key of arrayKeys) {
      if(!own(value,key))continue;
      const refs=value[key];
      if(!Array.isArray(refs)||new Set(refs).size!==refs.length){if(explicit)issues.push('ui.'+key+' 应为不重复的路径数组');continue;}
      ui[key]=refs.filter(ref=>{
        const valid=key==='sourceRoots'?safeSourceRoot(root,ref):safeEntry(root,ref);
        if(explicit&&!valid)issues.push('ui.'+key+' 含无法读取或越界的路径');
        return valid;
      });
    }
    for(const key of scalarKeys)if(own(value,key)) {
      if(safeEntry(root,value[key],key==='packageRoot'))ui[key]=value[key];
      else if(explicit)issues.push('ui.'+key+' 不是可读取的项目内路径');
    }
    if(explicit&&ui.mode==='present'&&!ui.sourceRoots.length)issues.push('ui.mode 为 present 时必须登记 sourceRoots');
    if(explicit&&ui.mode==='none') {
      if(typeof ui.reason!=='string'||ui.reason.trim().length<5)issues.push('ui.mode 为 none 时必须说明 reason');
      if(arrayKeys.some(key=>ui[key].length)||scalarKeys.some(key=>ui[key]!==undefined)||ui.framework!==undefined||ui.legacyAssetRegistryBaseline!==undefined)
        issues.push('无 UI 项目不能登记 UI 资源路径或框架');
    }
  }
  if(!explicit&&ui.mode!=='none') {
    const design=fromBase(prefix,'ui/design.md');
    if(!ui.design&&under(root,design))ui.design=design;
    if(!ui.assets&&under(root,'docs/ui-assets.md'))ui.assets='docs/ui-assets.md';
  }
  return ui;
}

// Existing checker callers use SDLC-directory relative design/history paths.
export function readDesignIndex(base) {
  base=path.resolve(base);
  const {json,...result}=readIndex(repoForBase(base),base);
  return result;
}

// All public resource locators use repository-relative paths.
export function readResourceIndex(root,options) {
  root=path.resolve(root);
  const base=path.join(root,resourceHome), {json,...result}=readIndex(root,base,options);
  return {...result,indexFile:fromBase(resourceHome,result.indexFile),features:result.features.map(f=>({
    ...f,path:fromBase(resourceHome,f.path),history:f.history.map(ref=>fromBase(resourceHome,ref)),
  }))};
}

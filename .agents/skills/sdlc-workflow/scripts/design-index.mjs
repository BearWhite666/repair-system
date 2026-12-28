import fs from 'node:fs';
import path from 'node:path';

export const indexFile = 'design/index.json';
export const designPath = id => 'design/' + id + '/详细设计.md';
const idRe = /^[a-z0-9]+(?:-[a-z0-9]+)*$/;
const own = (o, k) => Object.prototype.hasOwnProperty.call(o, k);
const dirs = (p) => fs.existsSync(p) ? fs.readdirSync(p,{withFileTypes:true}).filter(x=>x.isDirectory()).map(x=>x.name) : [];
const text = (p) => fs.existsSync(p) ? fs.readFileSync(p,'utf8') : '';
export function under(base, ref) {
  if (typeof ref !== 'string' || !ref || ref.includes('\\') || ref.includes(':') || ref.includes('\0') || ref.split('/').some(x=>!x || x==='.' || x==='..')) return false;
  const abs=path.join(base, ref);
  if (!fs.existsSync(abs)) return false;
  const r=path.relative(fs.realpathSync(base),fs.realpathSync(abs));
  return !!r && !path.isAbsolute(r) && r!=='..' && !r.startsWith('..'+path.sep) && fs.statSync(abs).isFile();
}
function requirements(base) {
  const doc=text(path.join(base,'requirements','需求规格.md'));
  const names=new Map();
  for (const m of doc.matchAll(/^#{1,6}[ \t]+(?:[0-9.]+[ \t]+)?REQ-([a-z0-9-]+)-\d{2,3}\b[ \t]*(.*)$/gm)) names.set(m[1],m[2].trim()||m[1]);
  for(const m of doc.matchAll(/\bREQ-([a-z0-9-]+)-\d{2,3}\b/g)) if(!names.has(m[1])) names.set(m[1],m[1]);
  return names;
}
export function readDesignIndex(base) {
  const issues=[], archive=dirs(path.join(base,'build','archive'));
  const active=dirs(path.join(base,'build')).filter(n=>n!=='archive');
  const planned=requirements(base);
  const currentDirs=dirs(path.join(base,'design'));
  const present=fs.existsSync(path.join(base,indexFile));
  const requiresIndex=/^- 工作流版本[:：]\s*2\s*$/m.test(text(path.join(base,'state.md'))) || currentDirs.length>0 || /design\/index\.json/.test(text(path.join(base,'architecture','功能实现索引.md')));
  if(!present) {
    if(requiresIndex) issues.push('工作流已启用新版索引但缺少 '+indexFile+'；恢复文件，不能降级到旧模式');
    const ids=new Set([...planned.keys(),...archive,...active]);
    const features=Array.from(ids,id=>{
      const paths=['build/'+id+'/功能设计.md','build/archive/'+id+'/功能设计.md'];
      const selected=paths.find(x=>under(base,x))||null;
      return {id,title:planned.get(id)||id,status:selected?'legacy':'planned',path:selected,history:paths.filter(x=>x!==selected&&under(base,x)),dependsOn:[]};
    });
    return {present:false,features,issues,requiresIndex};
  }
  let json;
  try { json=JSON.parse(fs.readFileSync(path.join(base,indexFile),'utf8')); }
  catch(e) { return {present:true,features:[],issues:['索引不可解析：'+e.message],requiresIndex:true}; }
  if (!json || json.schemaVersion!==1 || !Array.isArray(json.features)) return {present:true,features:[],issues:['索引需 schemaVersion:1 和 features 数组'],requiresIndex:true};
  const features=[], ids=new Set(), paths=new Set();
  const baseline = typeof json.legacyUiBaseline === 'string' && /^[0-9a-f]{40}$/.test(json.legacyUiBaseline);
  if(fs.existsSync(path.join(base,'build')) && !baseline) issues.push('新版项目不可新建 build；旧在途/归档目录只有固定迁移前 Git 基线才可保留');

  for (const f of json.features) {
    if(!f || typeof f!=='object' || !idRe.test(typeof f.id==='string'?f.id:'')) {issues.push('功能 id 非法'); continue;}
    if(ids.has(f.id)) issues.push('功能重复登记：'+f.id);
    ids.add(f.id);
    const bad=msg=>issues.push(f.id+'：'+msg);
    if(typeof f.title!=='string'||!f.title.trim()) bad('缺少名称');
    if(!['legacy','design','planned'].includes(f.status)) bad('状态必须为 legacy/design/planned');
    if(!own(f,'path') || (f.status==='planned' ? f.path!==null : !under(base,f.path))) bad('缺少、越界或非法的权威文档：'+f.path);
    if(f.path && paths.has(f.path)) bad('权威文档重复：'+f.path);
    if(f.path) paths.add(f.path);
    if(f.status==='design'&&f.path!==designPath(f.id)) bad('当前设计应为 '+designPath(f.id));
    if(f.status==='legacy'&&!(typeof f.path==='string' && (/^build\/archive\/[a-z0-9-]+\/[^/]+\.md$/.test(f.path)||(baseline&&f.path==='build/'+f.id+'/功能设计.md')))) bad('旧设计必须能定位到本功能的原始设计');
    if(!Array.isArray(f.history)||new Set(f.history).size!==f.history.length||f.history.some(ref=>!under(base,ref)||ref===f.path)) bad('历史资料引用重复、不存在、越界或与权威文档相同');
    if(!Array.isArray(f.dependsOn)||new Set(f.dependsOn).size!==f.dependsOn.length||f.dependsOn.some(x=>typeof x!=='string'||x===f.id)) bad('依赖应为不重复的其他功能 id');
    features.push({...f,history:Array.isArray(f.history)?f.history:[],dependsOn:Array.isArray(f.dependsOn)?f.dependsOn:[]});
  }
  for(const id of new Set([...planned.keys(),...archive,...active,...currentDirs])) if(!ids.has(id)) issues.push('索引未登记功能：'+id);
  for(const f of features) {
    for(const id of f.dependsOn) if(!ids.has(id)) issues.push(f.id+'：依赖未登记 '+id);
    if(archive.includes(f.id)){
      const old='build/archive/'+f.id+'/功能设计.md';
      if(f.path!==old && !f.history.includes(old)) issues.push(f.id+'：遗漏历史设计 '+old);
    }
    if(currentDirs.includes(f.id) && f.status!=='design') issues.push(f.id+'：存在未登记的当前设计目录');
    if(active.includes(f.id)){
      const old='build/'+f.id+'/功能设计.md';
      if(!baseline || (f.path!==old&&!f.history.includes(old))) issues.push(f.id+'：已有新索引，不可再在 build 下创建工作副本；原在途设计迁移后只作冻结背景');
    }
  }
  return {present:true,features,issues,requiresIndex:true,uiProject:json.uiProject,legacyUiBaseline:json.legacyUiBaseline};
}

/** Current UI protocol: human decisions with a scoped, reproducible experience, never a visual score. */
import fs from 'node:fs'
import path from 'node:path'
import { createHash } from 'node:crypto'
import { execFileSync } from 'node:child_process'

const home = '.BearWhite/sdlc-workflow'
const build = home + '/build/'
const archive = build + 'archive/'
const hash = bytes => createHash('sha256').update(bytes).digest('hex')
const required = (condition, reason) => { if (!condition) throw new Error(reason) }
const name = s => typeof s === 'string' && s.trim() !== '' && s === s.trim()
const safe = s => name(s) && !s.includes('\\') && !s.includes(':') && !s.includes('\0') &&
  !path.posix.isAbsolute(s) && s.split('/').every(x => x && x !== '..' && x !== '.')
const read = (root, relative) => {
  required(safe(relative), 'invalid project-relative file: ' + relative)
  const abs = fs.realpathSync(path.join(root, relative))
  const rel = path.relative(fs.realpathSync(root), abs)
  required(rel && !path.isAbsolute(rel) && rel !== '..' && !rel.startsWith('..' + path.sep) && fs.statSync(abs).isFile(), 'file outside project: ' + relative)
  return fs.readFileSync(abs)
}
const git = (root, args) => execFileSync('git', args, {cwd:root, stdio:['ignore','pipe','pipe'], maxBuffer:32*1024*1024})
const paths = b => b.toString('utf8').split('\0').filter(Boolean)
const slug = /^[a-z][a-z0-9-]*$/
const time = s => typeof s === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d+)?(?:Z|[+-]\d\d:\d\d)$/.test(s) &&
  Number.isFinite(Date.parse(s)) && Date.parse(s) <= Date.now()+300000
// A pointer to a particular external message, not a self-authored local file or a thread home page.
// Identity and meaning are checked in the original conversation, not asserted by this program.
// Public repositories may store a non-openable SHA-256 commitment to the exact private message
// coordinate. The original coordinate must remain in the authorized private conversation.
// The program checks syntax and matching time, not the speaker or the private digest preimage.
export const messageReference = (s,at) => name(s) && (
  (time(at) && /^项目负责人 ChatGPT 对话 (\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:Z|[+-]\d\d:\d\d))；原消息定位私下留存，SHA-256 [a-f0-9]{64}$/u.exec(s)?.[1] === at) ||
  /^codex:\/\/threads\/[\da-f-]{36}#(?:message-|msg-)[\w-]{6,}$/i.test(s) ||
  /^chatgpt:\/\/rooms\/[\w-]{8,}\/messages\/[\w-]{8,}$/i.test(s) ||
  /^https:\/\/github\.com\/[\w.-]+\/[\w.-]+\/(?:pull|issues)\/\d+#(?:issuecomment-|discussion_r)\d+$/.test(s) ||
  /^https:\/\/[\w-]+\.slack\.com\/archives\/[A-Z0-9]+\/p\d{15,}$/.test(s) ||
  /^https:\/\/chatgpt\.com\/c\/[\da-f-]{36}#(?:message-)?[\da-f-]{36}$/i.test(s)
)
// Structured acceptance is only a declaration; plainly contrary wording cannot make it pass.
// Short acknowledgements (ok, 可以) are allowed only when the original dialogue identifies
// the final experience; the verifier still cannot authenticate the external human speaker.
export function acceptanceQuote(s) {
  if(!name(s))return false
  if(/(?:未|尚未|并未|没有|没|不|暂不|还没|还未)(?:完成|确认|正式)?(?:验收|通过|接受|同意|满意)|验收(?:未|没|不)通过|不满意|不同意|不接受|还要(?:改|修)|仍(?:有|需|要)修改|待验收|\b(?:not (?:yet )?(?:accepted|approved|passed)|rejected?|still broken|not happy|pending acceptance|do not accept)\b/i.test(s))return false
  if(/验收(?:已|全部|结果|确认|正式|都|完毕|已经)?(?:通过|合格)|(?:实际|最终|本次)?体验(?:了|后|确认|过|一下|确实)?(?:通过|没(?:有)?问题|满意|符合要求)|符合(?:预期|要求)|(?:界面|功能|效果|操作)(?:都|已经|现在|整体)?(?:没(?:有)?问题|可以了|很好|满意|正常)|明确确认通过|\b(?:acceptance (?:passed|complete)|(?:user |final )?accepted|looks good|works (?:as intended|correctly)|all good)\b/i.test(s))return true
  if(/(?:确认|同意|批准|开始|继续|允许|可以|请|直接)(?:.{0,12})(?:设计|方案|实施|修改|升级|启动|上线|部署|提交|推送|发布|重启)|(?:设计|方案)(?:已|确认|通过)|\b(?:implement|deploy|launch|restart|push|approve (?:the )?design|start coding)\b/i.test(s))return false
  return /^(?:ok(?:ok)?|okay|yes|approved|accepted|pass(?:ed)?|好(?:的|了|好)?|可以|行了|对(?:的)?|行(?:的)?|通过|确认验收(?:并归档)?|确认|已验收|满意|没(?:有)?问题|同意|没毛病|就这样)[\s。.!！~～👍✅]*$/iu.test(s)
}
const uiSource = p => safe(p) && !/(?:^|\/)(?:node_modules|dist|coverage|test-results|tests?|__tests__|e2e|scripts|\.github|\.agents|\.BearWhite)(?:\/|$)/.test(p) &&
  !/\.(?:test|spec)\.[^.]+$/.test(p) && /\.(?:vue|jsx|tsx|svelte|astro|css|scss|sass|less|html?|ts|js|mjs|json|svg|png|webp|jpe?g|woff2?|dart|swift|kt|kts|qml|ui|xml|xaml|py|java|cs)$/i.test(p)
// A UI experience can additionally depend on its documented components or server contract.
// These cannot stand alone in place of an actual page, shared component, style or runtime asset.
const related = p => uiSource(p) || (safe(p) && (
  /^docs\/(?:ui-assets\.md|pending-specs\/.+\.md)$/.test(p) ||
  /^\.BearWhite\/sdlc-workflow\/ui\/(?:design|token-gate)\.md$/.test(p) ||
  (!/(?:^|\/)(?:tests?|scripts|e2e|\.github|\.agents|\.BearWhite)(?:\/|$)/.test(p) &&
    /(?:^|\/)(?:src|server|backend)\//.test(p) && /\.(?:java|sql|ya?ml|py|go|rb|cs)$/.test(p))
))
const qualifies = p => uiSource(p) && !p.startsWith('docs/') && (
  /\.(?:vue|jsx|tsx|svelte|astro|css|scss|sass|less|html?|dart|qml|xaml|ui)$/i.test(p) ||
  (/\.(?:m?js|ts|json|svg|png|webp|jpe?g|woff2?)$/i.test(p) &&
    /(?:^|\/)(?:frontend|web|client)\/(?:src|app|public)\//i.test(p)) ||
  (/\.(?:m?js|ts)$/i.test(p) && /(?:^|\/)(?:pages|components|views|styles|theme|layouts)\//i.test(p))
)
function receiptMetadata(entry,record){
  required(record?.version === 3 && record.feature === entry.id, 'expected v3 for feature ' + entry.id)
  required(Array.isArray(record.scope) && record.scope.length && record.scope.every(s=>[s?.page,s?.role,s?.action].every(name)), 'missing page / role / action')
  const scope = new Set(record.scope.map(scopeKey))
  required(scope.size===record.scope.length, 'duplicate page / role / action')
  const experience = record.experience
  required(name(experience?.version) && Array.isArray(experience.sources) && experience.sources.length, 'missing experienced version or fingerprints')
  const declared = new Set(entry.ui.sources), seen = new Set()
  for (const s of experience.sources) {
    required(related(s?.path) && declared.has(s.path) && !seen.has(s.path), 'foreign/duplicate scope: ' + s?.path)
    seen.add(s.path)
    required(s.sha256===null ? s.removed===true : /^[0-9a-f]{64}$/.test(s.sha256) && s.removed!==true,'invalid fingerprint: '+s.path)
  }
  required(seen.size===declared.size,'experience omits an indexed source')
  required(Array.isArray(record.unresolved) && !record.unresolved.length,'unresolved user feedback')
  const c=record.confirmation
  required(c?.decision==='accepted' && messageReference(c.messageRef,c.at) && time(c.at) && acceptanceQuote(c.quote),'missing explicit owner decision, original message reference, time or quote')
  required(entry.ui.stage==='accepted','workflow still awaiting user acceptance')
  required(record.supersedes===undefined || Array.isArray(record.supersedes),'invalid successor list')
  return {scope,seen}
}
const scopeKey=s=>JSON.stringify([s.page,s.role,s.action])
function sourceMatches(root,s){
  if(s.sha256===null) return !fs.existsSync(path.join(root,s.path)) && s.removed===true
  try{return hash(read(root,s.path))===s.sha256}catch{return false}
}
export function validateManualRecord(root,entry,record){
  const {seen}=receiptMetadata(entry,record)
  for(const s of record.experience.sources){
    required(sourceMatches(root,s),s.sha256===null?'removed source still present or unspecified: '+s.path:'experience fingerprint no longer matches: '+s.path)
  }
  return seen
}
// A later, actual user acceptance may renew a shared source in an old current-feature receipt.
// The old receipt stays byte-identical. Renewal never expands the new user's scope implicitly.
function latestCoverage(root, records, emit){
  const candidates=new Map(), invalid=new Set()
  const fail=(id,error)=>{
    invalid.add(id)
    emit('GAP',id+' UI: '+error.message)
  }
  for(const [id,current] of records){
    try{
      const referenced=new Set()
      for(const link of current.record.supersedes??[]){
        const old=records.get(link?.feature)
        required(old && id!==link.feature && !referenced.has(link.feature) && link.receiptSha256===old.digest,'invalid or changed predecessor receipt: '+link?.feature)
        referenced.add(link.feature)
        required(Date.parse(current.record.confirmation.at)>Date.parse(old.record.confirmation.at) &&
          current.record.confirmation.messageRef!==old.record.confirmation.messageRef,'successor needs a later distinct actual user confirmation')
        required([...old.scope].every(s=>current.scope.has(s)),'successor does not cover predecessor page / role / action: '+link.feature)
        required(Array.isArray(link.sources) && link.sources.length && new Set(link.sources).size===link.sources.length,'missing or duplicate superseded sources')
        for(const p of link.sources){
          required(old.seen.has(p) && current.seen.has(p),'successor source is not shared with predecessor: '+p)
          const source=current.record.experience.sources.find(s=>s.path===p)
          if(sourceMatches(root,source)){
            const key=JSON.stringify([link.feature,p])
            if(!candidates.has(key))candidates.set(key,[])
            candidates.get(key).push(id)
          }
        }
      }
    }catch(e){fail(id,e)}
  }
  const finished=new Set(), accepted=new Set()
  // Strictly later confirmation precedes each predecessor in this evaluation. A partially
  // invalid receipt cannot renew another, and a chain never inherits undeclared old scopes.
  const newestFirst=[...records].sort((a,b)=>Date.parse(b[1].record.confirmation.at)-Date.parse(a[1].record.confirmation.at))
  for(const [id,current] of newestFirst){
    if(invalid.has(id))continue
    const missing=current.record.experience.sources.filter(s=>!sourceMatches(root,s) &&
      !(candidates.get(JSON.stringify([id,s.path]))??[]).some(next=>finished.has(next)))
    if(missing.length){fail(id,Error('experience fingerprint no longer matches and has no current scoped user successor: '+missing.map(s=>s.path).join(', ')));continue}
    finished.add(id)
    for(const p of current.seen)accepted.add(p)
    emit('OK',id+' 用户体验记录或明确继任记录与当前源码一致；本人身份及原意须在原消息核对')
  }
  return accepted
}
const under=(file,base)=>base==='.' || file===base || file.startsWith(base+'/')
const fileTree=(root,relative='')=>{
  const result=[]
  const here=path.join(root,relative)
  if(!fs.existsSync(here))return result
  for(const entry of fs.readdirSync(here,{withFileTypes:true})){
    if(['.git','node_modules','dist','build','target','coverage','test-results','.venv','venv','__pycache__'].includes(entry.name))continue
    if(!relative && ['.agents','.BearWhite','.github'].includes(entry.name))continue
    const p=relative?relative+'/'+entry.name:entry.name
    if(entry.isDirectory())result.push(...fileTree(root,p))
    else if(entry.isFile() || entry.isSymbolicLink())result.push(p)
  }
  return result
}
function currentPaths(root){
  try{
    const tracked=paths(git(root,['ls-files','--cached','--others','--exclude-standard','-z']))
    let changes=[]
    // Before a first commit the index itself is the full source inventory.
    try{
      git(root,['rev-parse','--verify','HEAD'])
      changes=paths(git(root,['diff','--no-renames','--name-only','-z','HEAD']))
    }catch{}
    return new Set([...tracked,...changes])
  }catch{
    // Initialization outside Git is possible. With no trusted comparison base, inspect all
    // actual working files rather than pretend no UI changed.
    return new Set(fileTree(root))
  }
}
function projectScope(index){
  const config=index.uiProject
  if(config==null)return {mode:null,sourceRoots:[]}
  required(['none','present'].includes(config.mode) && name(config.reason),'declare uiProject with mode and actual project rationale')
  if(config.mode==='none'){
    required(config.sourceRoots===undefined || (Array.isArray(config.sourceRoots)&&!config.sourceRoots.length),'a non-UI project cannot declare UI roots')
    return {mode:'none',sourceRoots:[]}
  }
  required(Array.isArray(config.sourceRoots) && config.sourceRoots.length &&
    config.sourceRoots.every(p=>p==='.' || safe(p)) && new Set(config.sourceRoots).size===config.sourceRoots.length,'declare actual user-facing code roots in uiProject.sourceRoots')
  return config
}
const candidate=(root,p,project)=> qualifies(p) || (uiSource(p) && project.sourceRoots.some(dir=>under(p,dir))) ||
  // Native languages are also used by pure backends. Directory names such as components
  // alone do not imply a UI: explicit project roots or actual UI framework imports do.
  (uiSource(p) && /\.(?:java|cs|py|kt|swift)$/i.test(p) &&
    (()=>{try{return /^\s*(?:(?:import|from)\s+(?:javax\.swing|javafx|android\.view|androidx\.compose|tkinter|PyQt[56]|PySide[26]|SwiftUI|UIKit|AppKit)\b|using\s+(?:System\.Windows(?:\.Forms)?|Microsoft\.UI\.Xaml)\b)/m.test(read(root,p).toString('utf8'))}catch{return false}})()) ||
  // A root-level SPA, browser script, or other unlabelled JS UI has no standard directory.
  // Recognize concrete UI language imports and DOM operations, not every server JS/TS file.
  (uiSource(p) && /\.(?:m?js|ts)$/.test(p) && /(?:^|\/)(?:src|app|public)\/|^[^/]+$/.test(p) &&
    (()=>{try{return /\b(?:document\.(?:querySelector|getElementById|createElement)|window\.customElements|createApp\s*\(|ReactDOM\.|from\s*['"](?:react|vue|svelte|@angular\/core)['"])/.test(read(root,p).toString('utf8'))}catch{return false}})())
// Migrate without trusting new v2 files. Old reports and history remain byte-identical;
// new product changes must be covered by a current feature with known code fingerprints.
export function manualUiContext(root) {
  const results = [], accepted = new Set(), claimed = new Set(), historicalReports = new Set()
  const indexLocation=home+'/design/index.json'
  const emit = (level,msg)=>results.push({level,msg})
  const state={results,accepted,claimed,historicalReports,changes:new Set(),modern:false,baseline:null}
  if(!fs.existsSync(path.join(root,indexLocation))){
    // A migrated checkout must fail closed on accidental index deletion. Pre-v3 standalone
    // evidence fixtures/archives are still readable without modifying their old format.
    if(fs.existsSync(path.join(root,'.agents/skills/sdlc-workflow/scripts/ui-manual.mjs'))){
      state.modern=true; emit('GAP','UI protocol: missing design/index.json; cannot downgrade to v2')
    }
    return state
  }
  state.modern=true
  try {
    const index=JSON.parse(read(root,indexLocation))
    required(index.schemaVersion===1 && Array.isArray(index.features),'invalid design/index.json')
    const project=projectScope(index), seen=new Set(), records=new Map()
    for(const entry of index.features){
      try {
        required(slug.test(entry?.id??'') && !seen.has(entry.id),'bad or duplicate feature id')
        seen.add(entry.id)
        required(['design','planned','legacy'].includes(entry.status),'unknown feature status')
        const target=home+'/design/'+entry.id+'/验收记录.json'
        const exists=fs.existsSync(path.join(root,target))
        if(entry.status!=='design' || entry.ui===null){
          required(!exists,'record is not allowed for planned/legacy/non-UI scope: '+entry.id)
          continue
        }
        const u=entry.ui
        required(project.mode!=='none','non-UI project has a feature with a UI impact: '+entry.id)
        required(['design','implementation','user-review','accepted'].includes(u?.stage) &&
          Array.isArray(u.sources) && u.sources.length && u.sources.every(related) && u.sources.some(uiSource) && new Set(u.sources).size===u.sources.length,'declare ui scope or explicitly set ui:null')
        u.sources.forEach(p=>claimed.add(p))
        if(!exists && ['design','implementation'].includes(u.stage)){emit('INFO',entry.id+' UI 尚在设计或实现，未验收');continue}
        required(exists,'missing design/'+entry.id+'/验收记录.json；尚未取得用户确认')
        const bytes=read(root,target), record=JSON.parse(bytes)
        records.set(entry.id,{record,digest:hash(bytes),...receiptMetadata(entry,record)})
      }catch(e){emit('GAP',(entry?.id??'?')+' UI: '+e.message)}
    }
    for(const p of latestCoverage(root,records,emit))accepted.add(p)
    for(const d of fs.readdirSync(path.join(root,home,'design'),{withFileTypes:true})){
      required(!d.isDirectory() || seen.has(d.name) || !fs.existsSync(path.join(root,home,'design',d.name,'验收记录.json')), 'unindexed UI record: '+d.name)
    }
    const baseline=index.legacyUiBaseline
    if(baseline){
      required(/^[a-f0-9]{40}$/.test(baseline),'invalid pre-migration Git revision')
      state.baseline=baseline
      const files=paths(git(root,['ls-tree','-r','--name-only','-z',baseline,'--',archive]))
      for(const p of files.filter(p=>p.endsWith('/证据/UI验收.json')))historicalReports.add(p)
      required(!historicalReports.size || project.mode==='present','existing historical UI requires uiProject:present and actual source roots')
      const edits=paths(git(root,['diff','--no-renames','--diff-filter=ADMT','--name-only','-z',baseline,'--',build]))
      required(!edits.length,'frozen historical material changed: '+edits[0])
      const changed=paths(git(root,['diff','--no-renames','--name-only','-z',baseline]))
      const local=paths(git(root,['ls-files','--others','--exclude-standard','-z']))
      const addedHistory=local.find(p=>p.startsWith(build))
      required(!addedHistory,'new files cannot be added to the frozen archive: '+addedHistory)
      state.changes=new Set([...changed,...local])
    }else{
      // New projects have no legacy receipts to grandfather. Neither old active builds nor
      // archived v2 files can turn into accepted evidence by omitting the baseline field.
      const oldBuild=fileTree(root,home+'/build').filter(p=>!p.endsWith('/.gitkeep'))
      required(!oldBuild.length,'legacy build/archive material requires an immutable legacyUiBaseline')
      state.changes=currentPaths(root)
    }
    const relevant=[...state.changes].filter(p=>candidate(root,p,project))
    if(!baseline && (relevant.length || claimed.size) && project.mode===null)
      emit('GAP','new project has UI scope; explicitly declare uiProject with actual sourceRoots, or verified non-UI rationale')
    if(project.mode==='none' && relevant.length)
      emit('GAP','uiProject:none conflicts with actual UI source: '+relevant[0])
    for(const p of relevant){
      if(!claimed.has(p))emit('GAP','changed UI source has no indexed manual scope: '+p)
      else if(!accepted.has(p))emit('GAP','changed UI source not yet accepted by user: '+p)
    }
  }catch(e){emit('GAP','UI protocol: '+e.message)}
  return state
}
export function originalReport(root,ctx,relative,bytes) {
  return ctx.baseline && ctx.historicalReports.has(relative) &&
    git(root,['show',ctx.baseline+':'+relative]).equals(bytes)
}
export function acceptedSuccessor(root,ctx,source) {
  return ctx.baseline && ctx.accepted.has(source.path) &&
    hash(git(root,['show',ctx.baseline+':'+source.path]))===source.sha256
}

// Use the registry/specification that the original reviewers actually saw; the live
// registry and component use are checked independently by today's static project adapter.
export function historicalUiText(root,ctx,relative){
  required(safe(relative),'invalid historical project path')
  if(ctx.modern && ctx.baseline && ctx.changes.has(relative))
    return git(root,['show',ctx.baseline+':'+relative]).toString('utf8')
  return read(root,relative).toString('utf8')
}

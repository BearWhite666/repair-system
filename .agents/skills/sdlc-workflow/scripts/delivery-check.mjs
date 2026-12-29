import fs from 'node:fs';
import path from 'node:path';
import {under} from './design-index.mjs';
import {messageReference, acceptanceQuote} from './ui-manual.mjs';

export const taskTypes=['查询','小修','已有功能维护','新功能或重大重构','完整软件工程'];
const substantive=v=>typeof v==='string' && v.trim().length>=5 && !/^(?:无|待定|稍后|待补|占位|待验证|未确认|未验收|待验收|TODO|TBD|N\/A|[-?？、]+)$/i.test(v.trim()) && !/<[^>]+>|\{待填写\}/.test(v);
const meaningful=v=>typeof v==='string' && v.trim().length>=4 && !/<[^>]+>|\{待填写\}/.test(v) && !/^(?:TODO|TBD|待验收|未确认|待验证)$/i.test(v.trim()) && !/^\s*(?:无|未记录|待填写|待定)[。.!！]*\s*$/.test(v);
const clean=v=>v?.trim().replace(/^\x60|\x60$/g,'');
export function headingSections(text){
  const lines=text.split(/\r?\n/),sections=[];
  for(let i=0;i<lines.length;){
    const m=lines[i].match(/^##\s+(.*)$/);
    if(!m){i++;continue;}
    let j=i+1;while(j<lines.length&&!/^##\s+/.test(lines[j]))j++;
    sections.push({title:m[1],body:lines.slice(i+1,j).filter(l=>!/^\s*(?:\||#)?[-:|\s]+$/.test(l)).join('\n').trim()});
    i=j;
  }
  return sections;
}
export function designGaps(text,{detailed=false}={}){
  const gaps=[],sections=headingSections(text);
  const find=re=>sections.filter(s=>re.test(s.title)&&substantive(s.body));
  if(!/^#\s+\S/m.test(text))gaps.push('缺少主标题');
  const desired=[['目标或范围',/目标|范围|需求/],['实现方法或结构',/实现|方法|结构|组件/],['验证或测试',/测试|验证/]];
  if(detailed) desired.push(['调用/时序/业务规则',/流程|顺序|状态|规则|算法|调用|时序/],['接口、数据或影响边界',/接口|数据|依赖|边界|权限|并发/]);
  const unique=new Set();
  for(const [name,re] of desired){
    const found=find(re);if(!found.length)gaps.push('缺少有内容的'+name+'章节');
    for(const s of found)unique.add(s.title);
  }
  if(detailed&&unique.size<4)gaps.push('详细设计至少区分实际目标、实现、规则/边界与测试内容；不可只有三个通用标题');
  if(!/(?:^|\n)(?:[-*]\s*)?(?:来源|上游|关联需求|工程约束|用户确认)\s*[:：]\s*\S[^\n]*/.test(text))gaps.push('缺少明确的需求或工程任务来源');
  if(detailed){
    const implementation=find(/实现|方法|结构|组件/).map(s=>s.body).join('\n');
    if(!/\x60[^\x60\n]{2,}\x60|\b[A-Za-z_][\w.]*\([^\n()]*\)|\|[^\n]+\|[^\n]+\|/.test(implementation))gaps.push('实现章节未定位真实类、函数签名、路径或调用契约；不可只写抽象方向');
    const test=find(/测试|验证/).map(s=>s.body).join('\n');
    if(!/给定|操作|预期|当.+时|应当|应(?:返|拒绝|保留|产|显|不)|覆盖|拒绝|通过|不得|预防|保证/.test(test))gaps.push('测试章节缺少可判断的场景与预期');
  }
  return gaps;
}
function fields(doc){
  const out=new Map(),dup=new Set();
  for(const line of doc.split(/\r?\n/)){
    // 只在报告顶部短摘要读取固定字段，不从引用的历史或示例填充。
    if(/^##\s+/.test(line))break;
    const m=line.match(/^[-*]\s*([^:：]+)[:：]\s*(.*)$/);
    if(!m)continue;
    if(out.has(m[1].trim()))dup.add(m[1].trim());else out.set(m[1].trim(),clean(m[2]));
  }
  return {out,dup};
}
export function deliveryGaps(base,feature,task){
  const rel='design/'+feature.id+'/测试报告.md';
  if(!under(base,rel))return ['缺少实际测试报告 '+rel+'；不能用 UI:null 或静态实现冒充业务验收'];
  const {out,dup}=fields(fs.readFileSync(path.join(base,rel),'utf8')),gaps=[];
  const names=['验证版本','验证范围','验证结果','验证证据','未验证或遗留项','本人确认时间','本人确认引用','本人确认原话'];
  for(const name of names)if(dup.has(name)||!out.has(name)||(!(name==='未验证或遗留项'&&['无','无未验证项'].includes(out.get(name)))&&!(name==='本人确认原话'&&acceptanceQuote(out.get(name)))&&!meaningful(out.get(name))))gaps.push('测试报告需唯一且实际的 '+name);
  const version=out.get('验证版本')||'';
  if(!/\b[0-9a-f]{7,64}\b|\bv?\d+\.\d+(?:\.\d+)?\b|(?:sha256|fingerprint|指纹)[:：\s]+\S{7,}/i.test(version))gaps.push('测试报告验证版本需能定位具体提交、制品或工作树指纹');
  const result=out.get('验证结果')||'';
  const resultType=result.match(/^(通过|有条件通过|未运行)(?=$|[；;：:（(，,\s])/);
  if(!resultType || (resultType[1]==='未运行'&&task!=='已有功能维护'))gaps.push('测试报告未记录可交付的验证结果；重大重构/完整工程必须有实际验证或可信复用');
  if(resultType?.[1]==='有条件通过'&&['无','无未验证项'].includes(out.get('未验证或遗留项')))gaps.push('有条件通过必须明确剩余风险与缺口');
  if(resultType?.[1]==='未运行'&&(!meaningful(out.get('未验证或遗留项'))||!meaningful(result.replace(/^未运行[；;：:（(，,\s]*/,''))))gaps.push('未执行维护验证必须说明不执行的依据和剩余风险，不能记录虚假通过');
  const when=out.get('本人确认时间')||'';
  if(!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2})?(?:Z|[+-]\d{2}:\d{2})$/.test(when)||!Number.isFinite(Date.parse(when)))gaps.push('本人确认时间必须有明确日期、时间、时区');
  const receipt=out.get('本人确认引用')||'';
  if(!messageReference(receipt,when))gaps.push('本人确认引用必须是原始消息定位，或符合协议且时间一致的公开留档原消息定位摘要（私下保存原定位）；本地自写文件、一般网页和孤立 ID 不能作为本人确认来源');
  const words=out.get('本人确认原话')||'';
  // Only the original message and its dialogue can prove author, meaning and scope.
  const context=out.get('本人确认语境')||'';
  const shortAck=/^(?:ok(?:ok)?|okay|yes|approved|accepted|pass(?:ed)?|好(?:的|了|好)?|可以|对(?:的)?|行(?:的)?|通过|确认|满意|没(?:有)?问题|同意|没毛病|就这样)[\s。.!！~～👍✅]*$/iu.test(words);
  if(!acceptanceQuote(words)||(shortAck&&(dup.has('本人确认语境')||!meaningful(context)||!/验收|完成结果|最终结果|交付结果|final acceptance|completed result/i.test(context))))gaps.push('本人确认原话必须是对完成结果的明确验收，不是实施授权；简短回复须写本人确认语境并由负责人回原渠道核对');
  return gaps;
}

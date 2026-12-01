(function(root){
 'use strict';
 const labels={single:'单选',multiple:'多选',fill:'填空',judge:'判断与理由',order:'排序',match:'配对',short:'简答',scenario:'情境分析'};
 const fail=m=>{throw Error(m);},id=s=>typeof s==='string'&&/^[a-zA-Z][a-zA-Z0-9_-]{0,39}$/.test(s)&&!['constructor','prototype','__proto__'].includes(s),unique=a=>new Set(a).size===a.length;
 const text=(s,n=600)=>typeof s==='string'&&s.trim()&&s.length<=n?s.trim():fail('题型内容缺失或过长');
 const array=(v,min,max)=>Array.isArray(v)&&v.length>=min&&v.length<=max?v:fail('题型配置数量无效');
 const options=(v,min,max)=>{const a=array(v,min,max).map(x=>({id:id(x.id)?x.id:fail('题型编号无效'),text:text(x.text)}));if(!unique(a.map(x=>x.id))||!unique(a.map(x=>x.text)))fail('选项或编号重复');return a;};
 const ids=(v,items,min,max)=>{const a=array(v,min,max);if(!unique(a)||a.some(x=>!items.some(o=>o.id===x)))fail('答案含有重复或未知选项');return a.slice();};
 const norm=s=>s.normalize('NFKC').trim().replace(/\s+/g,' ').toLowerCase();
 function normalizeQuestion(raw){
  const type=raw.type;if(!labels[type])fail('题型无效');const q={type,options:[],correctOption:''};
  if(['single','multiple','order','match'].includes(type))q.options=options(raw.options,type==='single'?3:type==='multiple'?4:2,type==='single'?4:6);
  else if(raw.options?.length)fail('文字作答题不应带选择选项');
  if(type==='single'){q.correctOption=ids([raw.correctOption],q.options,1,1)[0];}
  else if(raw.correctOption)fail('非单选题不能带单选答案');
  if(type==='multiple')q.correctOptions=ids(raw.correctOptions,q.options,2,q.options.length-1);
  if(type==='order'){if(q.options.length<3)fail('排序题至少三步');q.correctOrder=ids(raw.correctOrder,q.options,q.options.length,q.options.length);q.options=shuffle(q.options,q.correctOrder);}
  if(type==='match'){
   q.prompts=options(raw.prompts,2,5);if(q.options.length!==q.prompts.length)fail('配对题左右数量须一致');
   q.correctPairs=array(raw.correctPairs,q.prompts.length,q.prompts.length).map(p=>({leftId:ids([p.leftId],q.prompts,1,1)[0],rightId:ids([p.rightId],q.options,1,1)[0]}));
   if(!unique(q.correctPairs.map(p=>p.leftId))||!unique(q.correctPairs.map(p=>p.rightId)))fail('配对必须一一对应');
   q.options=shuffle(q.options,q.prompts.map(p=>q.correctPairs.find(c=>c.leftId===p.id).rightId));
  }
  if(type==='fill'){q.blanks=array(raw.blanks,1,3).map(b=>({id:id(b.id)?b.id:fail('空格编号无效'),label:text(b.label,250),answers:array(b.answers,1,6).map(a=>text(a,300))}));if(!unique(q.blanks.map(b=>b.id)))fail('空格编号重复');}
  if(type==='judge'){if(typeof raw.judgment!=='boolean')fail('判断题缺少正确判断');q.judgment=raw.judgment;}
  return q;
 }
 function shuffle(options,answer){const a=options.slice();for(let i=a.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[a[i],a[j]]=[a[j],a[i]];}if(a.every((o,i)=>o.id===answer[i]))a.push(a.shift());return a;}
 function scoringCriteria(q,provided=[]){
  const c=(id,description,fullCredit,partialCredit,acceptableAlternatives='按选项含义核对',criticalError='选择或概念与原文不符')=>({id,description,points:2,fullCredit,partialCredit,acceptableAlternatives,criticalError});
  if(q.type==='single')return [c('selection','单选答案','选择：'+q.options.find(o=>o.id===q.correctOption).text,'不适用；错选或未选0分')];
  if(q.type==='multiple')return [c('selection','多选答案','选中全部正确项且没有错误项，得2分','少选但至少选一项且无错选，得1分；含错选或未选0分')];
  if(q.type==='order')return [c('sequence','步骤顺序','全部步骤顺序正确，得2分','未完成但至少选出两步，且所有已选步骤相对顺序正确，得1分；其余0分')];
  if(q.type==='match')return q.prompts.map(p=>c(p.id,p.text,'对应：'+q.options.find(o=>o.id===q.correctPairs.find(c=>c.leftId===p.id).rightId).text,'不适用；错误或未配对0分'));
  if(q.type==='fill')return q.blanks.map(b=>c(b.id,b.label,'表达与以下答案语义等价：'+b.answers.join(' / '),'表达部分正确但遗漏关键限定，得1分；核心概念错误或未答0分','接受合理同义词、缩写和语义等价表达'));
  if(q.type==='judge'){
   if(!Array.isArray(provided))fail('判断题缺少理由评分项');
   const reason=provided.find(c=>c.id==='reason');if(!reason)fail('判断题必须提供id为reason的理由评分项');
   return [c('verdict','判断',q.judgment?'判断正确':'判断错误','不适用；选择错误或未选择0分'),reason];
  }
  return provided;
 }
 function criterionIds(q){return q.type==='fill'?q.blanks.map(b=>b.id):q.type==='match'?q.prompts.map(p=>p.id):q.type==='judge'?['verdict','reason']:null;}
 function validateCriteria(q){const expected=criterionIds(q);if(expected&&(q.criteria.length!==expected.length||q.criteria.some(c=>!expected.includes(c.id))))fail('题型评分项与空格、配对或判断理由不对应');if(['single','multiple','order'].includes(q.type)&&q.criteria.length!==1)fail('该题型只需一个评分项');}
 function readAnswer(q,a){
  if(typeof a!=='string'||a.length>6000)fail('每题作答最多6000字');a=a.trim();
  if(['short','scenario','single'].includes(q.type)){if(q.type==='single'&&a&&!q.options.some(o=>o.id===a))fail('选择的答案无效');return a;}
  if(!a)return q.type==='multiple'||q.type==='order'?[]:{};
  let v;try{v=JSON.parse(a);}catch{fail('作答格式无效');}
  if(['multiple','order'].includes(q.type))return ids(v,q.options,0,q.options.length);
  if(!v||typeof v!=='object'||Array.isArray(v))fail('作答格式无效');
  const out={};if(q.type==='judge'){
   if(Object.keys(v).some(k=>!['choice','reason'].includes(k)))fail('判断作答字段无效');if(v.choice!==undefined&&v.choice!==''&&!['true','false'].includes(v.choice))fail('判断选项无效');if(v.reason!==undefined&&(typeof v.reason!=='string'||v.reason.length>5500))fail('判断理由过长');return {choice:v.choice||'',reason:(v.reason||'').trim()};
  }
  const entries=q.type==='fill'?q.blanks:q.prompts;if(Object.keys(v).some(k=>!entries.some(e=>e.id===k)))fail('作答含未知项目');
  for(const e of entries){const value=v[e.id]??'';if(typeof value!=='string'||value.length>(q.type==='fill'?1000:40))fail('作答内容过长');if(q.type==='match'&&value&&!q.options.some(o=>o.id===value))fail('配对选项无效');out[e.id]=value.trim();}
  if(q.type==='match'&&!unique(Object.values(out).filter(Boolean)))fail('配对不能重复使用同一选项');return out;
 }
 function answer(q,a=''){const v=readAnswer(q,a);return typeof v==='string'?v:JSON.stringify(v);}
 function hasAnswer(q,a=''){const v=readAnswer(q,a);return typeof v==='string'?!!v:Array.isArray(v)?v.length>0:Object.values(v).some(Boolean);}
 function complete(q,a=''){const v=readAnswer(q,a);if(['multiple','single','short','scenario'].includes(q.type))return hasAnswer(q,a);if(q.type==='order')return v.length===q.options.length;if(q.type==='judge')return !!v.choice&&!!v.reason;return Object.values(v).length===(q.blanks||q.prompts).length&&Object.values(v).every(Boolean);}
 function display(q,a=''){const v=readAnswer(q,a),option=k=>q.options.find(o=>o.id===k)?.text||'';
  if(['short','scenario'].includes(q.type))return v;
  if(q.type==='single')return option(v);
  if(q.type==='multiple')return v.map(option).join('\n');
  if(q.type==='order')return v.map((k,i)=>(i+1)+'. '+option(k)).join('\n');
  if(q.type==='judge')return '判断：'+(v.choice==='true'?'正确':v.choice==='false'?'错误':'未选择')+'\n理由：'+(v.reason||'');
  return (q.blanks||q.prompts).map(e=>e.label?e.label+'：'+(v[e.id]||''):e.text+' → '+(option(v[e.id])||'未配对')).join('\n');
 }
 function localCriteria(q,a=''){
  const v=readAnswer(q,a),shown=display(q,a),out={};const put=(cid,status,reason,quote=shown)=>out[cid]={criterionId:cid,status,reason,quote};
  if(!hasAnswer(q,a)){q.criteria.forEach(c=>put(c.id,'missing','本题未作答',''));return out;}
  const first=q.criteria[0].id;
  if(q.type==='single')put(first,v===q.correctOption?'met':'missing',v===q.correctOption?'选择正确':'所选答案与固定答案不同');
  if(q.type==='multiple'){const noWrong=v.every(k=>q.correctOptions.includes(k)),all=noWrong&&v.length===q.correctOptions.length;put(first,all?'met':noWrong?'partial':'missing',all?'全部选对':noWrong?'少选且没有错选，按事先约定给1分':'含错选，按事先约定给0分');}
  if(q.type==='order'){const positions=v.map(k=>q.correctOrder.indexOf(k)),ordered=positions.every((p,i)=>!i||p>positions[i-1]),all=ordered&&v.length===q.correctOrder.length;put(first,all?'met':ordered&&v.length>=2?'partial':'missing',all?'全部步骤顺序正确':ordered&&v.length>=2?'已选至少两步，相对顺序正确但未完成，给1分':'顺序错误或有效步骤不足，给0分');}
  if(q.type==='match')for(const p of q.prompts){const correct=v[p.id]===q.correctPairs.find(c=>c.leftId===p.id).rightId;put(p.id,correct?'met':'missing',!v[p.id]?'本项未配对':correct?'配对正确':'配对错误',v[p.id]?p.text+' → '+q.options.find(o=>o.id===v[p.id]).text:'');}
  if(q.type==='fill')for(const b of q.blanks){if(!v[b.id])put(b.id,'missing','本空未作答','');else if(b.answers.some(x=>norm(x)===norm(v[b.id])))put(b.id,'met','符合预设答案或可接受同义答案',v[b.id]);}
  if(q.type==='judge'){put('verdict',v.choice===String(q.judgment)?'met':'missing',!v.choice?'未选择判断':v.choice===String(q.judgment)?'判断正确':'判断错误',v.choice?'判断：'+(v.choice==='true'?'正确':'错误'):'');if(!v.reason)put('reason','missing','未说明理由，尚未体现推理依据','');}
  return out;
 }
 function unknownCriteria(q,a){const local=localCriteria(q,a);return q.criteria.filter(c=>!local[c.id]);}
 function rule(q){return ({single:'选对2分，错选或未选0分。',multiple:'全选对2分；少选且无错选1分；含错选或未选0分。',fill:'每空2分；接受同义表达，部分正确1分，未答0分。',judge:'判断2分、理由2分，分别评分；只选对不等于理由已掌握。',order:'全序正确2分；未完成但至少两步相对顺序正确1分；其余0分。',match:'每组配对正确2分，错误或未配对0分；右侧选项仅使用一次。',short:'按已固定的要点评分，接受同义表达和合理替代解法。',scenario:'按情境中的关键判断与依据评分，不因字数多少给分。'})[q.type];}
 const api={labels,normalizeQuestion,scoringCriteria,validateCriteria,readAnswer,answer,hasAnswer,complete,display,localCriteria,unknownCriteria,rule};if(typeof module==='object'&&module.exports)module.exports=api;else root.StudyAssessmentTypes=api;
})(typeof window!=='undefined'?window:globalThis);

(function(root){
 'use strict';const node=typeof module==='object'&&module.exports,D=node?require('./domain.js'):root.LifeDomain,F=node?require('./work-facts.js'):root.WorkFacts;
 const fields=['title','date','platform','contentType','tags','note','url','durationMinutes','occurredAt','workStart','workEnd','breaks'];
 const schema={type:'array',maxItems:10,items:{type:'object',properties:{kind:{type:'string',enum:['update_record','delete_record','start_work','create_work_note']},recordId:{type:'string',description:'已有记录的真实ID'},at:{type:'string',description:'兼容旧字段；新打卡只使用日期，不记录时刻'},patch:{type:'object',properties:{title:{type:'string'},date:{type:'string'},platform:{type:'string'},contentType:{type:'string'},tags:{type:'array',items:{type:'string'}},note:{type:'string'},url:{type:'string'},durationMinutes:{type:'number'},occurredAt:{type:'string'},workStart:{type:'string'},workEnd:{type:'string'},breaks:{type:'array',items:{type:'object',properties:{start:{type:'string'},end:{type:'string'}},required:['start','end']}}}},appendNote:{type:'string'},title:{type:'string'},note:{type:'string'},date:{type:'string'},occurredAt:{type:'string'}},required:['kind']}};
 const clone=x=>JSON.parse(JSON.stringify(x));
 // Only self-contained daily attendance statements get a deterministic fallback. Questions,
 // negation, plans and richer narratives are left to the model, never auto-written.
 function clockRequest(text,now=new Date()){
  const s=String(text||'').trim().replace(/[。！!，,\s]+$/,'');if(/[?？]|不|没|取消|查询|查看|几点|多久|什么时候|如何|怎么|明天|准备|计划|打算|如果|假如|可能|提醒|应该|将要|想要/.test(s))return null;
  if(!/^(?:(?:请|麻烦)?(?:帮我)?(?:记录|记下|登记|打卡)(?:一下)?[，,：:\s]*)?(?:我)?(?:现在|刚刚|刚才|今天|今日|昨天|昨日|前天|\d{4}-\d{2}-\d{2})?(?:已经|有)?(?:上班(?:了)?|开始上班|开始工作|上班打卡)$/.test(s))return null;
  return {kind:'start_work',date:D.questionPeriod(s,now)?.start||D.localDate(now)};
 }
 function clockActions(request,records,now=new Date()){
  if(!request)return null;if(request.kind!=='start_work')throw Error('工作已改为按日打卡，不再登记上下班或休息时间');const date=request.date||request.at?.slice(0,10)||D.localDate(now);if(records.some(r=>r.type==='work'&&r.date===date))throw Error(date+' 已有上班打卡，无需重复记录');return [{kind:'start_work',date}];
 }
 function actionTime(a,now){
  const time=a.at===undefined?D.localTime(now):a.at;
  if(typeof time!=='string'||!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$/.test(time)||!Number.isFinite(Date.parse(time))||D.localTime(new Date(time))!==time)throw Error('打卡时间无效，请使用明确的本地日期时间');
  if(Date.parse(time)>now.getTime())throw Error('不能提前记录尚未发生的打卡，请核对时间');return time;
 }
 function learningTimeRequest(text){
  const s=String(text||'').trim();if(/[?？]|不(?:是|要|用|修改)|没(?:有|学)|明天|准备|计划|如果|打算/.test(s)||!/(刚刚|刚才|刚记录|刚保存|这条|这个|那条|那个|这篇|那篇)/.test(s)||!/(学习|学了|学|时长|分钟|小时)/.test(s))return null;
  const times=[...s.matchAll(/(\d+(?:\.\d+)?)\s*(分钟|小时)|半(?:个)?小时/g)];if(times.length!==1)return null;const m=times[0],minutes=m[0].includes('半')?30:Number(m[1])*(m[2]==='小时'?60:1);if(minutes<0||minutes>10080)return null;
  const rest=s.replace(m[0],'').replace(/(?:而且|请|帮我|把|将|我|刚刚|刚才|刚记录|刚保存|的|这条|这个|那条|那个|这篇|那篇|学习记录|记录|视频|文章|学习|学了|学|了|时长|改为|改成|更新为|设为|补充为|补充|总共|一共|总时长|增加|再|又|多|[，,。！!：:\s])/g,'');if(rest)return null;return {minutes,add:/增加|再|又|多/.test(s)};
 }
 function learningTarget(messages,records,text=''){
  for(let i=messages.length-1;i>=0;i--){const m=messages[i];if(m.role!=='assistant')continue;let event=m.recordEvent;if(!event&&String(m.contextText||'').startsWith('应用实际执行回执（用户确认后成功执行）：')){try{event=JSON.parse(m.contextText.slice('应用实际执行回执（用户确认后成功执行）：'.length));}catch{}}
   if(event){if(event.kind!=='saved')return null;const r=records.find(r=>r.id===event.recordId);if(!r||r.type!=='learning'||(/视频/.test(text)&&r.contentType!=='video')||(/文章/.test(text)&&r.contentType!=='article'))return null;return r;}
   if(String(m.contextText||'').includes('待确认候选（尚未入库'))return null;
  }return null;
 }
 function diff(before,after){return Object.fromEntries(fields.filter(k=>JSON.stringify(before[k])!==JSON.stringify(after[k])).map(k=>[k,after[k]]));}
 function prepare(items,records,allowedIds,now=new Date(),options={}){
  if(!Array.isArray(items)||items.length>10)throw Error('变更操作列表无效');const seen=new Set();let starting=false;
  return items.flatMap(a=>{
   if(!a||!['update_record','delete_record','start_work','create_work_note'].includes(a.kind))throw Error('不支持的AI操作');
   if(a.kind==='create_work_note'){if(typeof a.note!=='string'||!a.note.trim())throw Error('请填写日志内容');const log=logAction(a.note,a.date||D.localDate(now),now);if(a.title)log.after.title=a.title;if(a.occurredAt!==undefined)log.after.occurredAt=a.occurredAt;D.validate(log.after);return [log];}
   if(a.kind==='start_work'){if(starting)throw Error('同一轮不能重复打卡');starting=true;const date=a.date||a.at?.slice(0,10)||D.localDate(now);if(date>D.localDate(now))throw Error('不能提前记录未来上班打卡');if(records.some(r=>r.type==='work'&&r.date===date))throw Error(date+' 已有上班打卡，无需重复记录');const after={id:D.uid(),type:'work',date,title:'上班打卡',note:'',attendance:true,workStart:'',workEnd:'',breaks:[],tags:[],durationMinutes:0,status:'completed',source:'ai'};D.validate(after);const result=[{kind:a.kind,before:null,after}];if(a.note?.trim())result.push(logAction(a.note,date,now));return result;}
   const active=records.filter(r=>r.type==='work'&&!r.workEnd),clock=['start_break','end_break','end_work'].includes(a.kind),targetId=a.recordId||(clock&&active.length===1?active[0].id:'');const r=records.find(r=>r.id===targetId);if(!r||!allowedIds.includes(r.id))throw Error('更新目标未在本轮检索中找到，请指明日期、标题或记录编号');if(seen.has(r.id))throw Error('同一条记录每轮只能准备一次变更');seen.add(r.id);
   const before=clone(r);if(a.kind==='delete_record')return {kind:a.kind,before,after:null};
   if(a.patch!==undefined&&(!a.patch||typeof a.patch!=='object'||Array.isArray(a.patch)))throw Error('AI试图更改不允许的字段');const after=clone(r),patch={...(a.patch||{})},logs=[];if(r.type==='work'&&a.kind==='update_record'){const content=[patch.note,a.appendNote].filter(v=>v!==undefined);for(const v of content){if(typeof v!=='string')throw Error('日志内容无效');if(v.trim())logs.push(logAction(v,patch.date||r.date,now));}delete patch.note;a={...a,appendNote:undefined};if(!Object.keys(patch).length&&logs.length)return logs;}if(typeof patch!=='object'||Array.isArray(patch)||Object.keys(patch).some(k=>!fields.includes(k)))throw Error('AI试图更改不允许的字段');
   if(a.kind==='update_record'){
    const timeOnly=!options.modelRouted&&r.type==='learning'&&learningTimeRequest(options.text),keepOthers=!options.modelRouted&&r.type==='learning'&&/时长/.test(options.text||'')&&/(?:笔记|其他信息).{0,8}不变|只(?:改|修改|更新|更正).{0,12}时长/.test(options.text||'');
    if(keepOthers&&!timeOnly){for(const k of Object.keys(patch))if(k!=='durationMinutes')delete patch[k];a={...a,appendNote:undefined};}
    if(timeOnly){for(const k of Object.keys(patch))if(k!=='durationMinutes')delete patch[k];patch.durationMinutes=timeOnly.add?Number(r.durationMinutes||0)+timeOnly.minutes:timeOnly.minutes;a={...a,appendNote:undefined};}
    if(r.type==='learning'&&options.text){if(!/时长|分钟|小时/.test(options.text))delete patch.durationMinutes;if(patch.title!==undefined&&D.missingLearningTitle(patch.title))delete patch.title;}
    for(const [k,v] of Object.entries(patch)){if((v===null||v===''||Array.isArray(v)&&!v.length)&&!options.modelRouted&&['note','title','url','tags','platform','contentType'].includes(k)&&(/(?:不要|别|不必|无需).{0,12}(?:清空|删除|移除)/.test(options.text||'')||!new RegExp('(?:清空|删除|移除)(?:这条|该|记录的|我的|全部|所有|的|\\s)*(?:'+({note:'笔记|内容',title:'标题',url:'链接',tags:'标签',platform:'平台',contentType:'类型'}[k])+')').test(options.text||''))){delete patch[k];continue;}after[k]=v;}
    if(a.appendNote!==undefined){if(typeof a.appendNote!=='string'||!a.appendNote.trim())throw Error('追加内容无效');after.note=[after.note||'',a.appendNote.trim()].filter(Boolean).join('\n\n');}
    if(!Object.keys(patch).length&&!a.appendNote&&!logs.length)throw Error('请说明要更正或追加什么内容');
   }else{
    if(r.type==='work'&&r.workEnd&&a.kind==='end_work')throw F.completedError(r,now);if(r.type!=='work'||r.workEnd)throw Error('计时操作需要真实的进行中工作班次');const open=after.breaks.find(b=>!b.end),time=actionTime(a,now);if(Date.parse(time)<Date.parse(r.workStart))throw Error('打卡时间不能早于上班时间');
    if(a.kind==='start_break'){if(open)throw Error('已经在休息');after.breaks.push({start:time,end:''});}
    if(a.kind==='end_break'){if(!open)throw Error('没有进行中的休息');open.end=time;}
    if(a.kind==='end_work'){after.workEnd=time;if(open)open.end=time;}
   }
   if(after.type==='work'&&after.attendance!==true){after.durationMinutes=Math.round(D.workMinutes(after,now.getTime()).net);after.status=after.workEnd?'completed':'running';if(after.workStart.slice(0,10)!==after.date)throw Error('班次日期应与上班日期一致');}
   D.validate(after,now.getTime());if(JSON.stringify(before)===JSON.stringify(after)){if(logs.length)return logs;throw Error('这次操作没有改变记录');}return [{kind:a.kind,before,after},...logs];
  });
 }
 function workDraft(text,now=new Date()){
  if(!/^(?:我[，,：:\s]*)?(?:今天|今日|昨天|昨日|前天|\d{4}-\d{2}-\d{2})(?:的)?工作[，,：:\s]/.test(text)||/[?？]|(?:怎么|如何|有哪些|查找|查询)/.test(text))return null;
  const period=D.questionPeriod(text,now),date=period?.start||D.localDate(now);return D.aiRecords([{type:'work_note',date,title:D.thoughtTitle(text.replace(/^.*?工作[，,：:\s]+/,'')),note:text,tags:[],durationMinutes:0}])[0];
 }
 function logAction(note,date,now){const after=D.aiRecords([{type:'work_note',date,title:D.thoughtTitle(note),note,durationMinutes:0}])[0];if(date===D.localDate(now))after.occurredAt=D.localTime(now);return {kind:'create_work_note',before:null,after};}
 let e;const label=a=>({create_work_note:'新增工作日志',update_record:'修改记录',delete_record:'删除记录',start_work:'记录上班',start_break:'开始休息',end_break:'返回工作',end_work:'记录下班'}[a.kind]);
 const clockLabels={start_work:'上班',start_break:'开始休息',end_break:'结束休息',end_work:'下班'};
 function isClock(a){return !!clockLabels[a.kind];}
 function changeReply(actions){return actions.length===1&&isClock(actions[0])?'请确认上班打卡。':'已准备'+actions.length+'项变更，请核对后确认。';}
 function clockCard(a,i){const esc=e.esc;return `<div class="candidate change-candidate"><h3>上班打卡</h3><p>${esc(a.after.date)}</p><div class="actions"><button class="primary" data-confirm-change="${i}" title="确认打卡" data-glyph="attendance"><span class="action-caption">确认打卡</span></button><button class="secondary" data-drop-change="${i}" title="取消" data-glyph="close"><span class="action-caption">取消</span></button></div></div>`;}
 function card(a,i){if(isClock(a))return clockCard(a,i);const esc=e.esc;const changed=fields.filter(k=>JSON.stringify(a.before?.[k])!==JSON.stringify(a.after?.[k])),labels={title:'标题',date:'日期',platform:'平台',contentType:'类型',tags:'标签',note:'内容',url:'链接',durationMinutes:'时长',occurredAt:'发生时间',workStart:'上班',workEnd:'下班',breaks:'休息'};const clockAt=a.kind==='start_work'?a.after.workStart:a.kind==='start_break'?a.after.breaks[a.after.breaks.length-1].start:a.kind==='end_break'?a.after.breaks[a.after.breaks.length-1].end:a.kind==='end_work'?a.after.workEnd:'';return `<div class="candidate change-candidate"><h3>${label(a)}：${esc((a.after||a.before).title)}</h3><p>${esc((a.after||a.before).date)} · ${a.kind==='delete_record'?'删除需再次确认':'尚未写入，确认后才更新'}</p>${clockAt?`<p class="clock-preview"><strong>${esc(clockAt.replace('T',' '))}</strong> · ${esc(label(a))}</p>`:''}${changed.map(k=>`<details><summary>${labels[k]}：查看修改前后</summary><p>原：${esc(typeof a.before?.[k]==='object'?JSON.stringify(a.before[k]):a.before?.[k]??'无')}</p><p>新：${esc(typeof a.after?.[k]==='object'?JSON.stringify(a.after[k]):a.after?.[k]??'无')}</p></details>`).join('')}<div class="actions"><button class="primary" data-confirm-change="${i}">确认${a.kind==='delete_record'?'删除':'更新'}</button><button class="secondary" data-drop-change="${i}" title="忽略" data-glyph="close"><span class="action-caption">忽略</span></button></div></div>`;}
 function bind(){document.querySelectorAll('[data-confirm-change]').forEach(b=>b.onclick=()=>e.safe(()=>apply(Number(b.dataset.confirmChange))));document.querySelectorAll('[data-drop-change]').forEach(b=>b.onclick=()=>{e.state.changes.splice(Number(b.dataset.dropChange),1);e.render();});}
 async function apply(i){const a=e.state.changes[i];if(!a||e.state.busy)return;if(a.kind==='delete_record'&&!await e.confirm('确认删除「'+a.before.title+'」？','只删除这条记录；已整理的相关Wiki会失效，随后自动更新。','删除'))return;
  let saved;
  if(['start_work','create_work_note'].includes(a.kind))await e.save({...a.after,_sourceMessageId:a.sourceMessageId});else{
   saved=await e.api('applyRecordAction',{kind:a.kind==='delete_record'?'delete':'update',recordId:a.before.id,sourceMessageId:a.sourceMessageId,expectedVersion:a.before.updatedAt||0,patch:a.after?diff(a.before,a.after):undefined,clearFields:a.after?fields.filter(k=>a.before[k]&&((a.after[k]===''||a.after[k]===null)||(Array.isArray(a.after[k])&&!a.after[k].length))):[]});e.state.records=e.state.records.filter(r=>r.id!==a.before.id);if(a.after)e.state.records.unshift(saved);
  }if(!['start_work','create_work_note'].includes(a.kind)&&e.outcome)await e.outcome(a.kind==='delete_record'?'deleted':'saved',a.after?saved:a.before,a.sourceMessageId);e.state.changes.splice(i,1);e.render();e.toast('操作已应用到本地记录');e.kickWiki();
 }
 const api={schema,fields,prepare,diff,learningTimeRequest,learningTarget,workDraft,clockRequest,clockActions,isClock,changeReply,init:env=>{e=env;},card,bind};if(node)module.exports=api;else root.LifeAgent=api;
})(typeof window!=='undefined'?window:globalThis);

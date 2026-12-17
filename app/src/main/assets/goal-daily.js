(function(root){
 'use strict';
 const date=value=>{const d=new Date(value);return [d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-');};
 const fields=['dailyEffective','routineIndependent','routineDate','routineSeenDay','routinePeriods','routineStoppedOn','routineTargets','routineCompletions'];
 // Keep the task's own preference intact when its parent changes.
 function effective(item,items=[]){
  const byId=items instanceof Map?items:new Map(items.map(t=>[t.id,t]));
  const seen=new Set();
  while(item&&!seen.has(item.id)){
   if(item.repeatDaily===true)return true;
   seen.add(item.id);item=byId.get(item.parentId);
  }
  return false;
 }
 function prepare(items,now=Date.now()){
  const today=date(now),byId=new Map(items.map(t=>[t.id,t]));
  for(const t of items){const active=effective(t,byId),was=t.dailyEffective===true;let changed=false;
   if(!active&&!was&&!t.routinePeriods?.length)continue;
   const legacyInherited=!t.routineIndependent&&was&&!active&&!!t.parentId;
   if(active&&was&&raiseTarget(t,items,today))changed=true;
   if(!t.routineIndependent){t.routineIndependent=true;changed=true;}
   if(active&&!was){const first=!t.routinePeriods?.length;let start=first?(t.entries||[]).reduce((d,v)=>date(v.at)<d?date(v.at):d,today):today;if(first&&t.manualCompleted&&t.completedAt&&date(t.completedAt)<start)start=date(t.completedAt);t.routinePeriods=t.routinePeriods||[];const last=t.routinePeriods.at(-1);if(last?.end===today)last.end='';else t.routinePeriods.push({start,end:''});
    if(t.manualCompleted&&t.completedAt){t.routineCompletions=[...new Set([...(t.routineCompletions||[]),date(t.completedAt)])];}
    delete t.routineStoppedOn;changed=true;
   }else if(!active&&was){const last=t.routinePeriods?.at(-1);if(last&&!last.end)last.end=today;t.routineStoppedOn=today;t.manualCompleted=(t.routineCompletions||[]).includes(today);changed=true;}
   if(legacyInherited){delete t.routineStoppedOn;t.manualCompleted=!!t.routineCompletions?.length;if(t.manualCompleted&&!t.completedAt)t.completedAt=new Date(t.routineCompletions.at(-1)+'T12:00:00').getTime();}
   if(t.dailyEffective!==active){t.dailyEffective=active;changed=true;}
   if(active){delete t.manualCompleted;if(t.routineSeenDay!==today){t.routineSeenDay=today;changed=true;}t.routineDate=today;
    const target={date:!t.routineTargets?.length?t.routinePeriods[0].start:today,targetAmount:Number(t.targetAmount)||0,targetUnit:t.targetUnit||'',title:t.title};const last=t.routineTargets?.at(-1);
    if(!last||last.targetAmount!==target.targetAmount||last.targetUnit!==target.targetUnit||last.title!==target.title){t.routineTargets=t.routineTargets||[];if(last?.date===target.date)t.routineTargets[t.routineTargets.length-1]=target;else t.routineTargets.push(target);changed=true;}
   }else delete t.routineDate;
   if(changed)t.updatedAt=Math.max(now,(t.updatedAt||0)+1);
  }
 }
 function raiseTarget(t,items,today){
  const seen=t.routineSeenDay;let target=Number(t.targetAmount)||0,changed=false;
  if(!seen||seen>=today||target<=0)return false;
  const amounts=new Map(),unit=s=>String(s||'').trim().replace(/^项成果$/,'项');
  function collect(r,path=new Set()){
   if(path.has(r.id))return;path=new Set(path).add(r.id);
   for(const e of r.entries||[]){const d=date(e.at);if(d>=seen&&d<today)amounts.set(d,(amounts.get(d)||0)+Number(e.amount||0));}
   for(const c of items)if(c.parentId===r.id&&Number(r.targetAmount)>0&&Number(c.targetAmount)>0&&unit(c.targetUnit)===unit(r.targetUnit))collect(c,path);
  }
  collect(t);
  for(const [day,actual] of [...amounts].sort((a,b)=>a[0].localeCompare(b[0]))){
   if(!Number.isFinite(actual)||actual>1e9||actual<=target+1e-9)continue;
   t.routineTargets=t.routineTargets||[];if(!t.routineTargets.length)t.routineTargets.push({date:seen,targetAmount:target,targetUnit:t.targetUnit||'',title:t.title});
   const next=new Date(day+'T12:00:00');next.setDate(next.getDate()+1);const effective=date(next),last=t.routineTargets.at(-1);
   if(last.date>effective)continue;
   const snapshot={date:effective,targetAmount:actual,targetUnit:t.targetUnit||'',title:t.title};
   if(last.date===effective)t.routineTargets[t.routineTargets.length-1]=snapshot;else t.routineTargets.push(snapshot);
   target=actual;t.targetAmount=target;changed=true;
  }
  return changed;
 }
 function ownAmount(t,now=Date.now()){
  const today=date(now);if(t.dailyEffective)return amountOn(t,today);
  if(t.routineStoppedOn)return (t.entries||[]).filter(v=>date(v.at)>=t.routineStoppedOn).reduce((n,v)=>n+Number(v.amount||0),0);
  return t.ownLifetimeAmount??t.ownAmount??t.actualAmount??0;
 }
 function scopedAmount(t,items,scope=null,seen=new Set()){
  if(seen.has(t.id))return 0;seen=new Set(seen).add(t.id);
  const own=scope?(t.entries||[]).filter(v=>scope.day?date(v.at)===scope.day:date(v.at)>=scope.since).reduce((n,v)=>n+Number(v.amount||0),0):(t.ownLifetimeAmount??t.ownAmount??t.actualAmount??0);
  return own+items.filter(c=>c.parentId===t.id&&Number(t.targetAmount)>0&&Number(c.targetAmount)>0&&String(c.targetUnit).replace(/^项成果$/,'项')===String(t.targetUnit).replace(/^项成果$/,'项')).reduce((n,c)=>n+scopedAmount(c,items,scope,seen),0);
 }
 function complete(t,now=Date.now()){return t.dailyEffective?(t.routineCompletions||[]).includes(date(now)):!!t.manualCompleted;}
 function amountOn(t,day){return (t.entries||[]).filter(v=>date(v.at)===day).reduce((n,v)=>n+Number(v.amount||0),0);}
 function targetOn(t,day){return [...t.routineTargets||[]].reverse().find(v=>v.date<=day)||{targetAmount:t.targetAmount,targetUnit:t.targetUnit,title:t.title};}
 function onDay(t,items,day,seen=new Set()){
  if(seen.has(t.id))return {amount:0,completed:false};seen=new Set(seen).add(t.id);const config=targetOn(t,day),children=items.filter(v=>v.parentId===t.id).map(v=>({...onDay(v,items,day,seen),config:targetOn(v,day)}));
  const amount=amountOn(t,day)+children.filter(v=>Number(config.targetAmount)>0&&Number(v.config.targetAmount)>0&&v.config.targetUnit===config.targetUnit).reduce((n,v)=>n+v.amount,0);
  const completed=Number(config.targetAmount)>0?amount+1e-9>=config.targetAmount:children.length?children.every(v=>v.completed):(t.routineCompletions||[]).includes(day)||(!t.dailyEffective&&t.manualCompleted&&date(t.completedAt)===day);
  return {date:day,amount,targetAmount:Number(config.targetAmount)||0,targetUnit:config.targetUnit||'',title:config.title||t.title,completed};
 }
 function days(t,items,limit=14,now=Date.now()){
  const today=date(now),out=[],seen=new Set();for(const period of [...t.routinePeriods||[]].reverse()){const end=period.end&&period.end<today?period.end:today,d=new Date(end+'T12:00:00');while(date(d)>=period.start&&out.length<limit){const day=date(d);if(!seen.has(day)){out.push(onDay(t,items,day));seen.add(day);}d.setDate(d.getDate()-1);}if(out.length>=limit)break;}return out;
 }
 function validate(t){
  const validDate=s=>typeof s==='string'&&/^\d{4}-\d{2}-\d{2}$/.test(s)&&date(s+'T12:00:00')===s;
  if(t.repeatDaily!==undefined&&typeof t.repeatDaily!=='boolean')throw Error('每日重复设置无效');
  if(t.routineIndependent!==undefined&&typeof t.routineIndependent!=='boolean')throw Error('每日重复设置无效');
  for(const k of ['routineDate','routineSeenDay','routineStoppedOn'])if(t[k]!==undefined&&t[k]!==''&&!validDate(t[k]))throw Error('常规任务日期无效');
  for(const k of ['routinePeriods','routineTargets','routineCompletions'])if(t[k]!==undefined&&(!Array.isArray(t[k])||t[k].length>50000))throw Error('常规任务历史无效');
  let previous='';for(const p of t.routinePeriods||[]){if(!validDate(p.start)||p.end!==''&&!validDate(p.end)||p.end&&p.end<p.start||previous&&p.start<previous)throw Error('每日重复期间无效');previous=p.end||'9999-12-31';}
  for(const v of t.routineTargets||[])if(!validDate(v.date)||!Number.isFinite(v.targetAmount)||v.targetAmount<0||v.targetAmount>1e9||typeof v.targetUnit!=='string'||typeof v.title!=='string')throw Error('每日目标历史无效');
  for(const d of t.routineCompletions||[])if(!validDate(d))throw Error('每日完成日期无效');
 }
 const api={date,fields,effective,prepare,ownAmount,scopedAmount,complete,amountOn,targetOn,onDay,days,validate};root.GoalDaily=api;if(typeof module==='object'&&module.exports)module.exports=api;
})(typeof window==='undefined'?globalThis:window);

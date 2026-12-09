(function(root){
 'use strict';
 const empty=()=>({schemaVersion:1,defaultId:'',items:[]});
 const text=(value,max,label)=>{if(typeof value!=='string'||!value.trim()||value.trim().length>max)throw Error(label+'格式无效');return value.trim();};
 const identifier=value=>{if(typeof value!=='string'||!/^[A-Za-z0-9_-]{1,100}$/.test(value))throw Error('方案或节点编号无效');return value;};
 function validate(chain){
  if(!chain||typeof chain!=='object'||Array.isArray(chain))throw Error('作息方案格式无效');
  const id=identifier(chain.id),name=text(chain.name,40,'方案名称');
  if(!Array.isArray(chain.events)||chain.events.length<1||chain.events.length>96)throw Error('每个方案需要 1 至 96 个时间节点');
  const ids=new Set(),times=new Set(),events=chain.events.map(event=>{
   if(!event||typeof event!=='object')throw Error('时间节点格式无效');
   const id=identifier(event.id),title=text(event.title,120,'节点内容'),time=event.time;
   if(typeof time!=='string'||!/^([01]\d|2[0-3]):[0-5]\d$/.test(time))throw Error('时间必须为 HH:mm');
   if(ids.has(id))throw Error('节点编号重复');if(times.has(time))throw Error('同一时间只能设置一个节点');ids.add(id);times.add(time);return {id,time,title};
  }).sort((a,b)=>a.time.localeCompare(b.time));
  const updatedAt=chain.updatedAt===undefined?0:chain.updatedAt;if(!Number.isSafeInteger(updatedAt)||updatedAt<0)throw Error('方案版本无效');
  return {id,name,events,updatedAt};
 }
 function read(value){
  if(value==null)return empty();
  if(typeof value!=='object'||value.schemaVersion!==1||!Array.isArray(value.items)||value.items.length>32||typeof value.defaultId!=='string')throw Error('作息方案数据无效');
  const items=value.items.map(c=>{if(!c||c.updatedAt===undefined)throw Error('方案版本无效');return validate(c);}),ids=new Set(items.map(c=>c.id));
  const defaultId=value.defaultId;if(ids.size!==items.length)throw Error('方案编号重复');if(defaultId&&!ids.has(defaultId))throw Error('默认方案不存在');
  return {schemaVersion:1,defaultId,items};
 }
 function status(chain,now=new Date()){
  if(!chain||Array.isArray(chain.events)&&!chain.events.length)return null;
  const events=validate(chain).events,date=new Date(now);if(!Number.isFinite(date.getTime()))throw Error('当前时间无效');
  const occurrences=[];
  // Construct every occurrence in local civil time: a day can be 23 or 25 hours.
  for(let day=-2;day<=2;day++)for(const event of events){const [h,m]=event.time.split(':').map(Number);occurrences.push({event,at:new Date(date.getFullYear(),date.getMonth(),date.getDate()+day,h,m,0,0).getTime()});}
  occurrences.sort((a,b)=>a.at-b.at||a.event.time.localeCompare(b.event.time));
  let current,next;for(const item of occurrences){if(item.at<=date.getTime())current=item;else{next=item;break;}}
  if(!current||!next)throw Error('无法计算当前作息');
  const dayKey=d=>[d.getFullYear(),d.getMonth(),d.getDate()].join('/'),today=dayKey(date),elapsed=date.getTime()-current.at,duration=next.at-current.at;
  return {current:{...current.event},next:{...next.event},startAt:current.at,endAt:next.at,remainingMinutes:Math.ceil((next.at-date.getTime())/60000),progress:Math.max(0,Math.min(1,elapsed/duration)),nextDay:dayKey(new Date(next.at))!==today,currentPreviousDay:dayKey(new Date(current.at))!==today};
 }
 function execute(data,payload={}){
  if(!data||typeof data!=='object')throw Error('本地数据无效');const state=read(data.routineChains),command=payload.command===undefined?'list':text(payload.command,20,'操作');
  if(command==='list')return state;
  if(command==='save'){
   const chain=validate(payload.chain),index=state.items.findIndex(c=>c.id===chain.id);
   if(index>=0){if(payload.chain.updatedAt!==state.items[index].updatedAt)throw Error('方案已更新，请重新打开后保存');}
   else if(chain.updatedAt>0)throw Error('方案已删除，请重新打开');
   else if(state.items.length>=32)throw Error('最多保存 32 个作息方案');
   chain.updatedAt=Math.max(Date.now(),index>=0?state.items[index].updatedAt+1:1);
   if(index>=0)state.items[index]=chain;else{state.items.push(chain);if(state.items.length===1)state.defaultId=chain.id;}
  }else if(command==='delete'){
   const id=identifier(payload.id),index=state.items.findIndex(c=>c.id===id);if(index<0)throw Error('方案不存在');
   if(payload.expectedVersion!==undefined&&payload.expectedVersion!==state.items[index].updatedAt)throw Error('方案已更新，请重新打开后删除');
   state.items.splice(index,1);if(state.defaultId===id)state.defaultId='';
  }else if(command==='default'){
   if(typeof payload.id!=='string')throw Error('默认方案不存在');const id=payload.id;if(id&&!state.items.some(c=>c.id===id))throw Error('默认方案不存在');state.defaultId=id;
  }else throw Error('未知的作息操作');
  data.routineChains=read(state);return read(state);
 }
 function restore(data,backup){
  if(!data||typeof data!=='object')throw Error('本地数据无效');const current=read(data.routineChains);
  const raw=backup&&Object.prototype.hasOwnProperty.call(backup,'routineChains')?backup.routineChains:backup,incoming=read(raw),ids=new Set(current.items.map(c=>c.id)),wasEmpty=!current.items.length;
  const items=[...current.items,...incoming.items.filter(c=>!ids.has(c.id))];if(items.length>32)throw Error('合并后作息方案超过 32 个');
  const result=read({schemaVersion:1,defaultId:wasEmpty?incoming.defaultId:current.defaultId,items});data.routineChains=result;return read(result);
 }
 const make=(id,name,rows)=>({id,name,events:rows.map(([time,title],i)=>({id:id+'-'+i,time,title})),updatedAt:0});
 const templates=[
  make('weekday','工作日',[['09:00','起床'],['09:30','工作'],['12:30','午餐与午休'],['14:00','工作'],['19:00','下班'],['20:00','洗澡'],['22:00','睡觉']]),
  make('weekend','周末',[['09:00','起床'],['10:00','阅读'],['12:00','午餐'],['14:00','自由安排'],['17:00','运动'],['19:00','晚餐'],['23:00','睡觉']]),
  make('travel','出差',[['07:00','起床'],['08:00','出发'],['09:00','工作安排'],['12:00','午餐'],['14:00','会议与工作'],['19:00','晚餐'],['22:00','休息']])
 ];
 for(const chain of templates){chain.events.forEach(Object.freeze);Object.freeze(chain.events);Object.freeze(chain);}Object.freeze(templates);
 const api={validate,status,execute,restore,templates};if(typeof module==='object'&&module.exports)module.exports=api;else root.RoutineChainDomain=api;
})(typeof window!=='undefined'?window:globalThis);

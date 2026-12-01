(function(root){
 'use strict';
 const localDay=value=>{const d=new Date(value);return [d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-');};
 // Ability nodes organize task evidence; they never introduce a proficiency score.
 function descendants(nodes,id){const found=new Set(id?[id]:nodes.map(n=>n.id));if(!id)return found;let changed=true;while(changed){changed=false;for(const n of nodes)if(found.has(n.parentId)&&!found.has(n.id)){found.add(n.id);changed=true;}}return found;}
 function path(nodes,id){const byId=new Map(nodes.map(n=>[n.id,n])),seen=new Set(),out=[];let node=byId.get(id);while(node&&!seen.has(node.id)){seen.add(node.id);out.unshift(node);node=byId.get(node.parentId);}return out;}
 function choices(nodes,exclude=''){const excluded=exclude?descendants(nodes,exclude):new Set();return nodes.filter(n=>!excluded.has(n.id)).map(n=>({...n,path:path(nodes,n.id).map(p=>p.title).join(' / ')})).sort((a,b)=>a.path.localeCompare(b.path,'zh-CN'));}
 function startOf(period,now){const d=new Date(now);d.setHours(0,0,0,0);if(period==='week')d.setDate(d.getDate()-((d.getDay()+6)%7));else if(period==='month')d.setDate(1);else return -Infinity;return d.getTime();}
 function summary(snapshot,tasks,id='',period='all',now=Date.now()){
  const abilityIds=descendants(snapshot.nodes||[],id),taskIds=new Set((snapshot.links||[]).filter(l=>abilityIds.has(l.abilityId)).map(l=>l.taskId));
  const linked=tasks.filter(t=>taskIds.has(t.id)),evidenceIds=new Set();for(const t of linked)for(const tid of descendants(tasks,t.id))evidenceIds.add(tid);
  const since=startOf(period,now),events=[],seen=new Set();
  for(const t of tasks){if(!evidenceIds.has(t.id))continue;for(const entry of t.entries||[]){const key=t.id+':'+entry.id,at=Number(entry.at||entry.createdAt);if(seen.has(key)||!Number.isFinite(at)||at<since||at>now)continue;seen.add(key);events.push({key,kind:'progress',taskId:t.id,title:t.title,at,amount:Number(entry.amount)||0,minutes:Number(entry.minutes)||0,unit:t.targetUnit||'',note:entry.note||''});}
   if(!(Number(t.targetAmount)>0)&&!tasks.some(child=>child.parentId===t.id))for(const day of t.routineCompletions||[]){const at=Date.parse(day+'T12:00:00');if(at>=since&&day<=localDay(now))events.push({key:t.id+':daily:'+day,kind:'completed',taskId:t.id,title:t.title,at:Math.min(at,now),amount:0,minutes:0,unit:'',note:''});}
   // Parent completion is derived from children; recording it again would duplicate evidence.
   if(!t.dailyEffective&&!(t.routineCompletions||[]).includes(localDay(t.completedAt))&&t.status==='completed'&&!(Number(t.targetAmount)>0)&&!tasks.some(child=>child.parentId===t.id)){const at=Number(t.completedAt);if(Number.isFinite(at)&&at>=since&&at<=now)events.push({key:t.id+':completed',kind:'completed',taskId:t.id,title:t.title,at,amount:0,minutes:0,unit:'',note:''});}
  }
  events.sort((a,b)=>b.at-a.at||a.key.localeCompare(b.key));
  return {tasks:linked,total:linked.length,active:linked.filter(t=>t.status!=='completed').length,completed:linked.filter(t=>t.status==='completed').length,events,evidenceTaskCount:new Set(events.map(v=>v.taskId)).size};
 }
 const clone=value=>JSON.parse(JSON.stringify(value)),titleKey=value=>value.normalize('NFKC').toLowerCase().replace(/\s+/g,' ').trim();
 function scopeIndex(snapshot,tasks){const byTask=new Map(tasks.map(t=>[t.id,t])),links=new Map();for(const l of snapshot.links||[]){if(!links.has(l.taskId))links.set(l.taskId,new Set());links.get(l.taskId).add(l.abilityId);}return {byTask,links};}
 function allowedAncestors(index,parentId){let allowed=null;const seen=new Set();while(parentId){if(seen.has(parentId))throw Error('子任务不能循环关联');seen.add(parentId);const parent=index.byTask.get(parentId);if(!parent)throw Error('上级任务已不存在，请刷新后重试');const own=index.links.get(parentId);if(own?.size)allowed=allowed===null?new Set(own):new Set([...allowed].filter(id=>own.has(id)));parentId=parent.parentId;}return allowed;}
 function parentChoices(snapshot,tasks,parentId){const result=allowedAncestors(scopeIndex(snapshot,tasks),parentId);return result===null?null:[...result].sort();}
 function validateTaskScopes(snapshot,tasks,roots=null){const index=scopeIndex(snapshot,tasks),affected=roots?new Set(roots.flatMap(id=>[...descendants(tasks,id)])):null;for(const task of tasks){if(affected&&!affected.has(task.id))continue;const own=index.links.get(task.id);if(!own?.size)continue;const allowed=allowedAncestors(index,task.parentId);if(allowed&&[...own].some(id=>!allowed.has(id)))throw Error('子任务「'+(task.title||task.id)+'」的关联能力超出父任务范围，请先调整子任务');}}
 function execute(data,p={},now=Date.now(),options={}){
  const stored=clone(data.abilityGrowth||{nodes:[],links:[],revision:0}),all=stored.nodes,taskIds=new Set((data.goalTasks||[]).map(t=>t.id)),command=p.command||'list';
  stored.links=stored.links.filter(l=>taskIds.has(l.taskId)&&all.some(n=>n.id===l.abilityId));
  stored.taskDefaults=(stored.taskDefaults||[]).filter(d=>taskIds.has(d.taskId)&&!(data.goalTasks||[]).find(t=>t.id===d.taskId)?.parentId&&d.inheritAbilities===true);
  const fail=message=>{throw Error(message);},validId=value=>typeof value==='string'&&/^[A-Za-z0-9_-]{3,100}$/.test(value),integer=value=>Number.isSafeInteger(value)&&value>=0;
  const leaf=id=>!all.some(n=>n.parentId===id),bump=()=>stored.revision=Math.max(now,stored.revision+1),version=prior=>{if(!Object.hasOwn(p,'expectedVersion')||(prior?p.expectedVersion!==prior.updatedAt:p.expectedVersion!==null))fail('能力已更新，请刷新后重试');};
  if(command==='save'){
   const input=p.node;if(!input||!validId(input.id))fail('能力或任务编号无效');
   const prior=all.find(n=>n.id===input.id);version(prior);
   const parentId=input.parentId??'',title=input.title,description=input.description??'';
   if(typeof parentId!=='string'||parentId!==''&&!validId(parentId))fail('上级能力编号无效');
   if(typeof title!=='string'||!titleKey(title)||title.trim().length>120)fail('请填写120字以内的能力名称');
   if(typeof description!=='string'||description.trim().length>5000)fail('能力说明不能超过5000字');
   const node={id:input.id,parentId,title:title.trim(),description:description.trim()},index=all.findIndex(n=>n.id===node.id);if(index<0)all.push(node);else all[index]=node;
   if(all.length>10000)fail('能力节点数量超过上限');const siblings=new Set(),byId=new Map(all.map(n=>[n.id,n]));
   for(const n of all){const key=n.parentId+'\n'+titleKey(n.title);if(siblings.has(key))fail('同一层级已有同名能力');siblings.add(key);const seen=new Set();let cursor=n;while(cursor){if(seen.has(cursor.id))fail('能力不能循环关联');seen.add(cursor.id);if(seen.size>32)fail('能力层级最多支持32层');if(!cursor.parentId)break;cursor=byId.get(cursor.parentId);if(!cursor)fail('上级能力已不存在，请重新选择');}}
   if(stored.links.some(l=>!leaf(l.abilityId)))fail('任务只能关联末级能力，请先调整任务关联');
   node.updatedAt=bump();node.createdAt=prior?.createdAt||node.updatedAt;
  }else if(command==='delete'){
   if(!validId(p.id))fail('能力或任务编号无效');const prior=all.find(n=>n.id===p.id);if(!prior)fail('能力已不存在，请刷新后重试');version(prior);
   if(!leaf(p.id))fail('请先移动或删除下级能力');if(stored.links.some(l=>l.abilityId===p.id)&&p.detachLinks!==true)fail('请确认解除任务关联后删除能力；原任务会保留');stored.nodes=all.filter(n=>n.id!==p.id);stored.links=stored.links.filter(l=>l.abilityId!==p.id);bump();
  }else if(command==='defaults'){
   if(!validId(p.taskId)||!taskIds.has(p.taskId))fail('关联任务已不存在，请刷新后重试');if(!integer(p.expectedVersion)||p.expectedVersion!==stored.revision)fail('能力关联已更新，请刷新后重试');if(typeof p.inheritAbilities!=='boolean')fail('默认继承设置格式无效');
   if((data.goalTasks||[]).find(t=>t.id===p.taskId)?.parentId)fail('只有主任务可以设置子任务默认继承');
   const prior=stored.taskDefaults.some(d=>d.taskId===p.taskId);if(prior!==p.inheritAbilities){stored.taskDefaults=stored.taskDefaults.filter(d=>d.taskId!==p.taskId);if(p.inheritAbilities)stored.taskDefaults.push({taskId:p.taskId,inheritAbilities:true});bump();}
  }else if(command==='link'){
   if(!validId(p.taskId)||!taskIds.has(p.taskId))fail('关联任务已不存在，请刷新后重试');if(!integer(p.expectedVersion)||p.expectedVersion!==stored.revision)fail('能力关联已更新，请刷新后重试');
   if(!Array.isArray(p.abilityIds)||p.abilityIds.length>10000)fail('能力关联格式或数量无效');const wanted=new Set(p.abilityIds);for(const id of wanted){if(!validId(id)||!all.some(n=>n.id===id))fail('关联能力已不存在，请刷新后重试');if(!leaf(id))fail('任务只能关联末级能力');}
   const previous=new Set(stored.links.filter(l=>l.taskId===p.taskId).map(l=>l.abilityId));if(wanted.size!==previous.size||[...wanted].some(id=>!previous.has(id))){stored.links=stored.links.filter(l=>l.taskId!==p.taskId).concat([...wanted].map(abilityId=>({taskId:p.taskId,abilityId})));if(stored.links.length>50000)fail('能力关联数量超过上限');bump();}
  }else if(command!=='list')fail('未知能力操作');
  if(command==='link'&&!options.deferScopeValidation)validateTaskScopes(stored,data.goalTasks||[],[p.taskId]);
  stored.links.sort((a,b)=>a.taskId.localeCompare(b.taskId)||a.abilityId.localeCompare(b.abilityId));stored.taskDefaults.sort((a,b)=>a.taskId.localeCompare(b.taskId));if(command!=='list')data.abilityGrowth=stored;return clone(stored);
 }
 function afterGoalBatch(data,payload,beforeTasks=[],now=Date.now()){
  const commands=payload.command==='batch'?payload.commands:[payload],draft={goalTasks:data.goalTasks||[],abilityGrowth:execute(data,{})},initialRevision=draft.abilityGrowth.revision,previous=new Map(beforeTasks.map(t=>[t.id,t]));let moved=false;
  for(const command of commands){if(command.command!=='save')continue;const id=command.item?.id,task=draft.goalTasks.find(t=>t.id===id);if(!task)throw Error('关联任务已不存在，请刷新后重试');const prior=previous.get(id);if(prior&&(prior.parentId||'')!==(command.item.parentId||''))moved=true;
   let abilityIds;if(Object.hasOwn(command,'abilityIds')){if(command.abilityRevision!==initialRevision)throw Error('能力关联已更新，请刷新后重试');if(!Array.isArray(command.abilityIds))throw Error('能力关联格式或数量无效');abilityIds=command.abilityIds;}
   else if(!prior&&command.item.parentId&&draft.abilityGrowth.taskDefaults.some(d=>d.taskId===command.item.parentId&&d.inheritAbilities))abilityIds=draft.abilityGrowth.links.filter(l=>l.taskId===command.item.parentId).map(l=>l.abilityId);
   if(abilityIds!==undefined)execute(draft,{command:'link',taskId:id,abilityIds,expectedVersion:draft.abilityGrowth.revision},now,{deferScopeValidation:true});previous.set(id,command.item);
  }
  validateTaskScopes(draft.abilityGrowth,draft.goalTasks,commands.filter(c=>c.command==='save').map(c=>c.item.id));if(moved)draft.abilityGrowth.revision=Math.max(now,draft.abilityGrowth.revision+1);data.abilityGrowth=draft.abilityGrowth;return clone(draft.abilityGrowth);
 }
 function afterGoalSave(data,payload,wasNew,priorTask=null,now=Date.now()){
  const current=(data.goalTasks||[]).find(t=>t.id===payload.item?.id),before=(data.goalTasks||[]).filter(t=>t.id!==payload.item?.id);if(!wasNew)before.push(priorTask||current);return afterGoalBatch(data,payload,before.filter(Boolean),now);
 }
 function restore(data,backup,now=Date.now()){
  if(backup==null)return 0;
  if(backup.schemaVersion!==1||!Array.isArray(backup.nodes)||!Array.isArray(backup.links))throw Error('能力备份版本或格式不受支持');
  if(backup.nodes.length>10000||backup.links.length>50000)throw Error('能力备份过大');if(backup.taskDefaults!==undefined&&!Array.isArray(backup.taskDefaults))throw Error('能力默认继承备份格式无效');
  const result=execute(data,{}),all=new Map(result.nodes.map(n=>[n.id,n])),seen=new Set(),additions=[],validId=id=>typeof id==='string'&&/^[A-Za-z0-9_-]{3,100}$/.test(id);
  for(const source of backup.nodes){
   if(!source||!validId(source.id)||seen.has(source.id))throw Error('能力备份存在无效或重复编号');seen.add(source.id);
   if(typeof source.title!=='string'||!titleKey(source.title)||source.title.trim().length>120||typeof (source.parentId??'')!=='string'||source.parentId&&!validId(source.parentId)||typeof (source.description??'')!=='string'||(source.description||'').trim().length>5000)throw Error('能力备份节点格式无效');
   if(!Number.isSafeInteger(source.createdAt)||source.createdAt<=0||!Number.isSafeInteger(source.updatedAt)||source.updatedAt<source.createdAt)throw Error('能力备份时间无效');
   if(!all.has(source.id)){const node={id:source.id,parentId:source.parentId||'',title:source.title.trim(),description:(source.description||'').trim(),createdAt:source.createdAt,updatedAt:source.updatedAt};all.set(node.id,node);additions.push(node);}
  }
  const linkKeys=new Set(),existing=new Set(result.links.map(l=>l.taskId+'\n'+l.abilityId)),taskIds=new Set((data.goalTasks||[]).map(t=>t.id));let newLinks=0;
  for(const link of backup.links){if(!link||!validId(link.taskId)||!validId(link.abilityId))throw Error('能力备份关联格式无效');const key=link.taskId+'\n'+link.abilityId;if(linkKeys.has(key))throw Error('能力备份存在重复关联');linkKeys.add(key);if(!taskIds.has(link.taskId)||!all.has(link.abilityId))throw Error('能力备份关联的任务或能力不存在');if(!existing.has(key)){result.links.push({taskId:link.taskId,abilityId:link.abilityId});existing.add(key);newLinks++;}}
  const defaultTasks=new Set(result.taskDefaults.map(d=>d.taskId)),seenDefaults=new Set();let newDefaults=0;
  for(const item of backup.taskDefaults||[]){if(!item||!validId(item.taskId)||typeof item.inheritAbilities!=='boolean'||!taskIds.has(item.taskId)||seenDefaults.has(item.taskId))throw Error('能力默认继承备份存在无效或重复任务');seenDefaults.add(item.taskId);if(item.inheritAbilities&&!(data.goalTasks||[]).find(t=>t.id===item.taskId)?.parentId&&!defaultTasks.has(item.taskId)){result.taskDefaults.push({taskId:item.taskId,inheritAbilities:true});defaultTasks.add(item.taskId);newDefaults++;}}
  result.nodes=[...all.values()];if(result.links.length>50000)throw Error('能力关联数量超过上限');
  // Run the same full-graph validation as editing, on a throwaway copy.
  if(result.nodes.length){const probe={goalTasks:data.goalTasks||[],abilityGrowth:clone(result)},node=result.nodes[0];execute(probe,{command:'save',node,expectedVersion:node.updatedAt},now);}
  validateTaskScopes(result,data.goalTasks||[]);if(additions.length||newLinks||newDefaults){result.revision=Math.max(now,result.revision+1,...additions.map(n=>n.createdAt));for(const node of additions)node.updatedAt=result.revision;}
  data.abilityGrowth=result;return additions.length;
 }
 root.AbilityGrowthDomain={descendants,path,choices,startOf,summary,execute,restore,parentChoices,afterGoalSave,afterGoalBatch};
})(typeof window==='undefined'?globalThis:window);

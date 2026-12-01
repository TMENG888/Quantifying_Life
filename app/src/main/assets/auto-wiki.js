(function(root){
 'use strict';const node=typeof module==='object'&&module.exports,D=node?require('./domain.js'):root.LifeDomain,W=node?require('./wiki.js'):root.LifeWiki;
 const clean=topics=>[...new Set((topics||[]).filter(t=>typeof t==='string').map(t=>t.trim()).filter(t=>t.length>=2&&t.length<=60))].slice(0,3);
 function coversJobs(page,sources,ids){return Boolean(page)&&sources.filter(r=>ids.includes(r.id)).every(r=>page.sourceIds.includes(r.id));}
 function validateTopics(raw,records){const p=W.parseJSON(raw);if(!Array.isArray(p.items)||p.items.length>10)throw Error('自动Wiki归类格式无效');const ids=new Set(records.map(r=>r.id));if(p.items.some(i=>!ids.has(i.recordId)||!Array.isArray(i.topics)||i.topics.length>3||i.topics.some(t=>typeof t!=='string'||t.length>60)))throw Error('自动归类引用了不存在的来源');return records.map(r=>{const topics=clean(p.items.find(i=>i.recordId===r.id)?.topics);return {id:r.id,version:r.updatedAt||0,topics:topics.length?topics:[['work','work_note'].includes(r.type)?'工作项目':['idea','experience'].includes(r.type)?'随笔':'学习积累']};});}
 const topicSchema={type:'object',properties:{items:{type:'array',items:{type:'object',properties:{recordId:{type:'string'},topics:{type:'array',maxItems:3,items:{type:'string'}}},required:['recordId','topics']}}},required:['items']};
 let e,timer,running=false,count=0,status='等待自动整理',retryAfter=0,failures=0,nativePipeline=false,lastActivitySent=0,idleTimer;
 const config=()=>({...e.state.settings.wikiAutomation,enabled:true,dailyCallLimit:0,dailyUsed:e.state.settings.wikiAutomation?.dailyUsed||0});
 function notify(text){status=text;document.querySelectorAll('[data-wiki-auto-status]').forEach(el=>el.textContent=status+(count?' · 待整理'+count+'条':''));}
 function strip(){return `<div class="wiki-strip"><span data-wiki-auto-status>${e.esc(status+(count?' · 待整理'+count+'条':''))}</span><small>自动整理 · 无每日次数限制 · 请求可能计费</small></div>`;}
 function tools(){return root.WikiJobUI&&root.LifeNative?root.WikiJobUI.entry():`<p class="hint" data-wiki-auto-status>${e.esc(status)}</p>`;}
 function bind(){root.WikiJobUI?.bind();}
 function kick(delay=1500){clearTimeout(timer);timer=setTimeout(()=>pump().catch(err=>{root.WikiJobUI?.readError(err.message);failures++;const delay=Math.min(15*60000,30000*Math.pow(2,failures-1));retryAfter=Date.now()+delay;notify('整理暂未完成，将自动重试：'+err.message);kick(delay);}),delay);}
 async function ask(payload){if(document.hidden||e.state.busy||!config().enabled)throw Error('自动整理已暂停，待App前台空闲后继续');return e.api('ask',{...payload,automaticWiki:true});}
 async function discover(){notify('已整理当前记录，历史分析仅供查阅');return false;}
 // Native work is independent of the UI. Report interaction only; never scan
 // bodies, compute fingerprints, or select discovery candidates in the WebView.
 function activity(){
  if(document.hidden)return;
  const now=Date.now();if(now-lastActivitySent>=500){lastActivitySent=now;e.api('wikiActivity',{busy:true}).catch(()=>{});}
  clearTimeout(idleTimer);idleTimer=setTimeout(()=>e.api('wikiActivity',{busy:Boolean(e.state.busy)}).catch(()=>{}),5000);
 }
 async function pump(){
  if(running){kick(5000);return;}if(document.hidden)return;if(!nativePipeline&&Date.now()<retryAfter){kick(10000);return;}running=true;
  try{
   const q=await e.api('getWikiQueue');count=q.count;e.state.settings.wikiAutomation=q.settings;
   if(q.nativePipeline){nativePipeline=true;failures=0;retryAfter=0;status=q.pipeline?.message||'正在读取后台状态';await root.WikiJobUI?.accept(q.pipeline);await root.WikiJobUI?.refreshHome();kick(5000);return;}
   if(e.state.busy){kick(10000);return;}if(q.nativeClassification){e.state.records=await e.api('getRecords');if(e.state.page==='records'&&e.state.topicView&&!document.getElementById('editor')?.open)e.render();}const s=config();
   if(!s.enabled){notify('自动整理未开启');return;}if(!e.modelConfigured()){notify('待配置模型Key后自动整理');return;}if(!count){const more=await discover();failures=0;retryAfter=0;if(more)kick(5000);return;}
   const jobs=q.jobs.slice(0,3),ids=jobs.map(j=>j.id);if(e.state.records.some(r=>ids.includes(r.id)&&r._summary))await root.RecordData.hydrate(ids);const records=jobs.map(j=>e.state.records.find(r=>r.id===j.id&&Number(r.updatedAt||0)===Number(j.version))).filter(Boolean),knowledge=records.filter(r=>!['creation','xinyi'].includes(r.type)&&(r.type!=='work'||r.note?.trim())),needs=knowledge.filter(r=>r.wikiTopicVersion!==r.updatedAt||!r.wikiTopics?.length||r.wikiClassificationVersion<3||!r.wikiDomains?.length||Number(r.wikiDomainVersion)!==Number(r.updatedAt||0)),assigned=[];
   notify('正在自动归类与整理…');const infer=q.nativeClassification?[]:needs;
   let pending=false;for(const r of infer){const classification=await WikiCompiler.classify(r,{api:e.api,ask,budget:2,includeDomains:true});if(classification===null){pending=true;break;}assigned.push({id:r.id,version:r.updatedAt||0,topics:classification.topics.length?classification.topics:[r.type==='work_note'?'工作项目':['idea','experience'].includes(r.type)?'随笔':'学习积累'],domains:classification.domains});}
   if(assigned.length){const updated=await e.api('saveWikiTopics',{items:assigned});for(const r of updated)e.state.records=e.state.records.map(x=>x.id===r.id?r:x);if(e.state.page==='records'&&e.state.topicView&&!document.getElementById('editor')?.open)e.render();}
   if(pending){notify('正在分块归类长笔记，稍后继续');kick(5000);return;}
   if(q.nativeClassification&&needs.length===knowledge.length&&knowledge.length){notify(q.classification?.status||'正在后台自动分类');kick(10000);return;}
   const affected=[...new Set([...ids.flatMap(id=>e.state.records.find(r=>r.id===id)?.wikiTopics||[]),...e.state.wikiPages.filter(p=>(p.indexSourceIds||p.sourceIds).some(id=>ids.includes(id))).map(p=>p.topic)])];
   let compiled=0;for(const topic of affected){const sources=W.topicRecords(e.state.records,topic,[],e.state.wikiPages),page=e.state.wikiPages.find(p=>D.normalizeText(p.topic)===D.normalizeText(topic)),covered=coversJobs(page,sources,ids);if(!sources.length){if(page){await e.api('deleteWiki',{id:page.id});e.state.wikiPages=e.state.wikiPages.filter(p=>p.id!==page.id);}continue;}if(page&&!W.isStale(page,e.state.records)&&covered)continue;if(compiled>=2)break;await e.compileWiki(topic,[],!covered,{automatic:true,priorityIds:ids});compiled++;}
   const done=jobs.filter(j=>{const r=e.state.records.find(r=>r.id===j.id);if(j.operation==='delete')return !e.state.wikiPages.some(p=>(p.indexSourceIds||p.sourceIds).includes(j.id));if(!r||Number(r.updatedAt||0)!==Number(j.version))return false;if(r.type==='work'&&!r.note.trim())return true;return r.wikiClassificationVersion>=3&&r.wikiDomains?.length&&Number(r.wikiDomainVersion)===Number(r.updatedAt||0)&&r.wikiTopics?.length&&r.wikiTopics.every(topic=>{const p=e.state.wikiPages.find(p=>D.normalizeText(p.topic)===D.normalizeText(topic));return p&&!W.isStale(p,e.state.records)&&p.sourceIds.includes(r.id);})&&!e.state.wikiPages.some(p=>(p.indexSourceIds||p.sourceIds).includes(r.id)&&W.isStale(p,e.state.records));});
   if(done.length)await e.api('ackWikiQueue',{jobs:done});const after=await e.api('getWikiQueue');count=after.count;e.state.settings.wikiAutomation=after.settings;notify(count?(done.length?'本轮完成 '+done.length+' 条，剩余继续整理':'本轮尚未完成记录，正在等待或继续处理'):'已整理最新记录');failures=0;kick(5000);
  }finally{running=false;}
 }
 const api={clean,coversJobs,validateTopics,topicSchema,init:env=>{e=env;for(const name of ['pointerdown','pointermove','keydown','input','scroll'])document.addEventListener(name,activity,{capture:true,passive:true});document.addEventListener('visibilitychange',()=>{clearTimeout(idleTimer);if(document.hidden){e.api('wikiActivity',{busy:false}).catch(()=>{});}else kick();});},kick,resume:()=>{retryAfter=0;failures=0;kick();},tools,strip,bind,ask};if(node)module.exports=api;else root.AutoWiki=api;
})(typeof window!=='undefined'?window:globalThis);

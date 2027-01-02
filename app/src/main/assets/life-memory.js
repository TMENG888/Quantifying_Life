(function(root){
 'use strict';
 let e=null,active=null;
 const esc=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const STATUS={not_queued:'尚未提取',pending:'等待提取',retry:'等待重试',failed:'提取失败',completed:'提取完成',cancelled:'已取消'};
 const MODALITY={user_explicit:'你明确写到',user_observation:'你的观察',ai_inference:'AI 推断 · 待确认'};
 const CONFIRM={source_explicit:'来源明确',observed:'用户观察',ai_candidate:'待确认',user_confirmed:'已确认'};
 const PRECISION={instant:'精确时刻',day:'日',week:'周',month:'月',season:'季节',year:'年',unknown:'时间未知'};
 const EVENT_STATUS={planned:'计划中',ongoing:'进行中',cancelled:'已取消'};
 function timeText(item){
  const local=item.localDate||item.localFrom||'';
  if(!local)return item.rawTimeText?esc(item.rawTimeText)+' · 时间未知':'时间未知';
  const end=item.localEndDate||item.localTo||'';
  return esc(local)+(end&&end!==local?' 至 '+esc(end):'')+' · '+esc(PRECISION[item.timePrecision]||item.timePrecision||'时间未知');
 }
 function evidenceHTML(list){
  if(!Array.isArray(list)||!list.length)return '<p class="memory-muted">暂无可查看的原文证据</p>';
  return '<div class="memory-evidence">'+list.map(ev=>{
   const value=esc(JSON.stringify({recordId:ev.recordId,messageId:ev.messageId||'',sourceVersion:Number(ev.sourceVersion||0),start:Number(ev.start||0),end:Number(ev.end||0),text:ev.text||'',sourceType:ev.sourceKind||'record',field:ev.field||''}));
   return `<span class="memory-source"><button type="button" class="memory-evidence-button" data-memory-evidence="${value}">查看原文</button></span>`;
  }).join('')+'</div>';
 }
 function reviewButton(type,item){
  return '';
 }
 function card(type,item,title,body,extra=''){
  return `<article class="memory-card" data-memory-type="${esc(type)}"><header><strong>${esc(title)}</strong><small>${esc(MODALITY[item.modality]||MODALITY.user_explicit)}</small></header><p>${esc(body)}</p><div class="memory-meta">${extra}</div>${reviewButton(type,item)}${evidenceHTML(item.evidence)}</article>`;
 }
 function renderRecordDetails(data){
  const status=data.status||{},label=STATUS[status.status]||status.status||'尚未提取';
  const entities=data.entities||[],events=data.events||[],facts=data.facts||[],observations=data.observations||[],relations=data.relations||[];
  const capture=data.capture;
  const files=(capture?.files||[]).filter(file=>/^[a-f0-9]{32}$/.test(file.id||'')).map(file=>
   `<button type="button" class="memory-record-row" data-capture-file="${esc(file.id)}" data-capture-record="${esc(data.recordId)}"><strong>${esc(file.name||'附件')}</strong><small>保存原附件</small></button>`);
  const related=(capture?.related||[]).map(item=>
   `<button type="button" class="memory-record-row" data-memory-record="${esc(item.id)}" data-memory-citation="${esc(JSON.stringify({recordId:item.id}))}"><strong>${esc(item.title||'随笔')}</strong></button>`);
  const loggedAt=Number(capture?.at)>0?new Date(Number(capture.at)).toLocaleString('zh-CN',{hour12:false}):'';
  const section=(name,items,empty)=>`<section class="memory-section"><h3>${name}</h3>${items.length?items.join(''):`<p class="memory-muted">${empty}</p>`}</section>`;
  const people=entities.filter(x=>!x.kind||x.kind==='person').map(x=>`<button type="button" class="memory-person-chip" data-memory-person="${esc(x.id)}">${esc(x.name||'未命名人物')}</button>`);
  const eventCards=events.map(x=>{
   const participants=(x.participants||[]).map(p=>p.name||p.entityId).filter(Boolean).join('、');
   return card('event',x,x.title||x.kind||'事件',x.description||x.title||'',`<span>${timeText(x)}</span>${participants?'<span>参与者：'+esc(participants)+'</span>':''}<span>${esc({completed:'已发生',planned:'计划中',ongoing:'进行中',cancelled:'已取消',unknown:'状态未知'}[x.status]||x.status||'状态未知')}</span>`);
  });
  const factCards=facts.map(x=>card('fact',x,x.objectText||x.predicate||'事实',[x.subjectName||'我',x.predicate,x.objectText].filter(Boolean).join(' · '),`<span>${timeText(x)}</span><span>${esc(CONFIRM[x.confirmation]||x.confirmation||'')}</span>`));
  const observationCards=observations.map(x=>card('observation',x,x.label||'观察',x.label||'',`<span>${timeText(x)}</span><span>${esc(x.category||'状态')}</span>`));
  const relationCards=relations.map(x=>card('relation',x,(x.fromName||'人物')+' → '+(x.toName||'人物'),x.predicate||'',`<span>${timeText(x)}</span><span>${esc(CONFIRM[x.confirmation]||x.confirmation||'')}</span>`));
  return `<div class="memory-status memory-status-${esc(status.status||'none')}" role="status"><span>${esc(label)}</span>${status.status==='failed'&&status.error?`<small>${esc(status.error)}</small>`:''}</div>`
   +(data.recordId&&['completed','failed','not_queued'].includes(status.status)?
    `<button type="button" class="secondary" data-memory-retry="${esc(data.recordId)}">重新提取人物与事件</button>`:'')
   +(loggedAt?`<p class="memory-meta">记录于 ${esc(loggedAt)}${capture.located?' · 已记录本机位置':''}</p>`:'')
   +(files.length?section('原附件',files,''):'')+(related.length?section('可能相关的生活记录',related,''):'')
   +section('关联人物',people,'这条记录没有提取到人物')
   +section('事件',eventCards,'没有识别到具体事件')
   +section('提取事实',factCards,'没有稳定事实')
   +section('观察',observationCards,'没有情绪或状态观察')
   +section('关联关系',relationCards,'暂无可确认的人物关系')
   +`<section class="memory-section memory-evidence-section"><h3>原始证据</h3>${evidenceHTML(data.evidence||[])}${(data.sourceMessages||[]).length?'<p class="memory-muted">已保留 '+data.sourceMessages.length+' 条原始对话消息来源。</p>':''}</section>`;
 }
 function eventTiming(event){
  const start=event.localDate||'',end=event.localEndDate||'';
  const raw=event.rawTimeText||event.time?.raw||'';
  if(!/^\d{4}-\d{2}-\d{2}$/.test(start)||event.timePrecision==='unknown')return {key:'',label:raw};
  const precision=event.timePrecision;
  const clock=(value,date)=>{
   const match=/^(\d{4}-\d{2}-\d{2})[T ]([01]\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?$/.exec(value||'');
   return precision==='instant'&&match?.[1]===date?`${match[2]}:${match[3]}`:'';
  };
  const stamp=(date,time)=>{
   const [year,month,day]=date.split('-');
   if(precision==='year')return {value:year,label:`${year}年`};
   if(precision==='month')return {value:date.slice(0,7),label:`${year}年${Number(month)}月`};
   return {value:date+(time?'T'+time:''),label:`${year}年${Number(month)}月${Number(day)}日${time?' '+time:''}`};
  };
  const startClock=clock(event.time?.start,start),endClock=clock(event.time?.end,end);
  const first=stamp(start,startClock);
  const last=end&&end>=start&&/^\d{4}-\d{2}-\d{2}$/.test(end)
   ?stamp(end,endClock||(end===start?startClock:'')):first;
  const timeTag=part=>`<time datetime="${part.value}">${part.label}</time>`;
  return {key:first.value,label:timeTag(first)+(last.value!==first.value?' 至 '+timeTag(last):'')};
 }
 function renderTimeline(events){
  const items=events.map(event=>({event,...eventTiming(event)})).sort((a,b)=>b.key.localeCompare(a.key));
  const row=({event,key,label})=>{
   const title=event.title||event.kind||'事件';
   const pending=event.confirmation==='ai_candidate';
   const description=(event.description||'').trim();
   const labels=[pending?'待确认':'',EVENT_STATUS[event.status]].filter(Boolean);
   return `<li class="memory-timeline-item"><article class="memory-timeline-event">${label?`<div class="memory-timeline-date">${key?label:esc(label)}</div>`:''}`
    +`<h4>${esc(title)}</h4>${labels.length?`<p class="memory-timeline-status">${esc(labels.join(' · '))}</p>`:''}`
    +(description&&description!==title.trim()?`<p class="memory-timeline-description">${esc(description)}</p>`:'')
    +(event.evidence?.length?evidenceHTML(event.evidence):'')+'</article></li>';
  };
  const dated=items.filter(item=>item.key),undated=items.filter(item=>!item.key);
  return '<section class="memory-section memory-timeline-section"><h3>经历时间轴</h3>'
   +(dated.length?`<ol class="memory-timeline" role="list">${dated.map(row).join('')}</ol>`:'')
   +(undated.length?`<h4 class="memory-timeline-undated-heading">时间未确定</h4><ul class="memory-timeline memory-timeline-undated" role="list">${undated.map(row).join('')}</ul>`:'')+'</section>';
 }
 function renderPerson(profile){
  const name=profile.name||'未命名人物';
  const aliases=[...new Set((profile.aliases||[]).filter(x=>x&&x!==name))].slice(0,6);
  const pending=x=>x.confirmation==='ai_candidate'?'<i class="memory-pending-dot" title="AI 推断，待确认"></i>':'';
  const relations=(profile.relations||[]).map(x=>{
   const other=x.fromEntityId===profile.id?{id:x.toEntityId,name:x.toName}:{id:x.fromEntityId,name:x.fromName};
   return `<button type="button" class="memory-compact-row" data-memory-person="${esc(other.id||'')}"><span class="memory-row-main"><strong>${esc(other.name||'人物')}${pending(x)}</strong><em>${esc(x.predicate||'')}</em></span><small>${esc(compactDate(x))}</small></button>`;
  });
  const facts=(profile.facts||[]).map(x=>`<div class="memory-compact-row"><span class="memory-row-main"><strong>${esc(x.objectText||x.predicate||'事实')}${pending(x)}</strong>${x.predicate&&x.objectText&&x.predicate!==x.objectText?'<em>'+esc(x.predicate)+'</em>':''}</span><small>${esc(compactDate(x))}</small></div>`);
  const observations=(profile.observations||[]).map(x=>`<div class="memory-compact-row"><span class="memory-row-main"><strong>${esc(x.label||'观察')}${pending(x)}</strong></span><small>${esc(compactDate(x))}</small></div>`);
  const records=(profile.records||[]).map(x=>`<button type="button" class="memory-record-row" data-memory-record="${esc(x.recordId)}" data-memory-citation="${esc(JSON.stringify({recordId:x.recordId,sourceVersion:Number(x.sourceVersion||0),start:Number(x.start||0),end:Number(x.end||0),text:x.text||'',blockId:''}))}"><strong>${esc(x.recordTitle||x.recordId)}</strong><small>${esc((x.text||'').slice(0,72))}</small></button>`);
  const sections=[];
  if(profile.events?.length)sections.push(renderTimeline(profile.events));
  if(relations.length)sections.push(`<section class="memory-section"><h3>关系</h3><div class="memory-compact-list">${relations.join('')}</div></section>`);
  if(facts.length)sections.push(`<section class="memory-section"><h3>了解的事实</h3><div class="memory-compact-list">${facts.join('')}</div></section>`);
  if(observations.length)sections.push(`<section class="memory-section"><h3>近期状态</h3><div class="memory-compact-list">${observations.join('')}</div></section>`);
  if(records.length)sections.push(`<section class="memory-section"><h3>相关记录</h3>${records.join('')}</section>`);
  return (aliases.length?`<div class="memory-alias-chips">${aliases.map(a=>'<span>'+esc(a)+'</span>').join('')}</div>`:'')
   +(sections.length?sections.join(''):'<div class="memory-profile-empty">暂无可展示的记忆</div>');
 }
 function renderGraph(graph){
  const nodes=graph.nodes||[],edges=graph.edges||[];
  if(!nodes.length)return '<div class="memory-empty"><strong>还没有人物与关系</strong><p>保存生活记录后，AI 会提取其中明确出现的人物和关系。没有关系信息时不会生成关系。</p></div>';
  const width=360,height=300,maxNodes=12;
  const byId=new Map(nodes.map(node=>[node.id,node]));
  const pairs=new Map(),relations=[],events=[];
  const validEdges=edges.filter(x=>x.confirmation!=='ai_candidate'&&x.lifecycle!=='candidate'
   &&x.fromEntityId!==x.toEntityId&&byId.has(x.fromEntityId)&&byId.has(x.toEntityId));
  const priority=x=>x.kind==='event'?1:0;
  for(const edge of [...validEdges].sort((a,b)=>priority(a)-priority(b))){
   const ids=[edge.fromEntityId,edge.toEntityId].sort(),key=JSON.stringify(ids);
   if(!pairs.has(key))pairs.set(key,{ids,edges:[]});
   pairs.get(key).edges.push(edge);
   (edge.kind==='event'?events:relations).push(edge);
  }
  const shownIds=new Set();
  for(const {ids} of pairs.values()){
   const missing=ids.filter(id=>!shownIds.has(id));
   if(shownIds.size+missing.length<=maxNodes)missing.forEach(id=>shownIds.add(id));
  }
  for(const node of [...nodes].sort((a,b)=>Number(b.evidenceCount||0)-Number(a.evidenceCount||0))){
   if(shownIds.size===maxNodes)break;
   shownIds.add(node.id);
  }
  const shown=[...shownIds].map(id=>byId.get(id));
  const positions=new Map(shown.map((node,i)=>{
   const angle=shown.length===2?Math.PI*i:-Math.PI/2+2*Math.PI*i/shown.length;
   return [node.id,{x:width/2+(shown.length>1?125:0)*Math.cos(angle),y:height/2+(shown.length>1?108:0)*Math.sin(angle)}];
  }));
  const visiblePairs=[...pairs.values()].filter(({ids})=>ids.every(id=>positions.has(id)));
  const lines=[],labels=[],labelBounds=[];
  const edgeType=x=>x.kind==='event'?'event':'relation';
  const edgeLabel=x=>x.predicate||x.label||(x.kind==='event'?'共同事件':'关系');
  for(const {ids,edges:pairEdges} of visiblePairs){
   const [a,b]=ids.map(id=>positions.get(id)),edge=pairEdges[0],type=edgeType(edge);
   const relationLabels=[...new Set(pairEdges.filter(x=>x.kind!=='event').map(edgeLabel))];
   const chars=Array.from(edgeLabel(edge));
   const label=chars.length>9?chars.slice(0,8).join('')+'…':chars.join('');
   const extra=relationLabels.length>1?` +${relationLabels.length-1}`:'';
   lines.push(`<line x1="${a.x}" y1="${a.y}" x2="${b.x}" y2="${b.y}" class="memory-network-${type}"/>`);
   const halfWidth=Array.from(label).length*6+extra.length*3+3;
   for(const fraction of [.5,.35,.65]){
    const x=a.x+(b.x-a.x)*fraction,y=a.y+(b.y-a.y)*fraction-6;
    const overlapsNode=[...positions.values()].some(p=>Math.abs(x-p.x)<halfWidth+22&&y>p.y-22&&y<p.y+34);
    const overlapsLabel=labelBounds.some(p=>Math.abs(x-p.x)<halfWidth+p.halfWidth&&Math.abs(y-p.y)<17);
    if(overlapsNode||overlapsLabel||x<halfWidth||x>width-halfWidth)continue;
    labelBounds.push({x,y,halfWidth});
    labels.push(`<text x="${x}" y="${y}" class="memory-network-label memory-network-label-${type}">${esc(label+extra)}</text>`);
    break;
   }
  }
  const nodeButtons=shown.map(node=>{
   const p=positions.get(node.id),type=node.kind==='organization'?'组织':node.kind==='place'?'地点':'人物';
   return `<button type="button" class="memory-network-node memory-node-${esc(node.kind||'other')}" data-memory-person="${esc(node.id)}" style="left:${p.x/width*100}%;top:${p.y/height*100}%" aria-label="${esc(node.name+'，'+type)}"><span>${esc((node.name||'?').slice(0,1))}</span><strong>${esc(node.name||'未命名')}</strong></button>`;
  }).join('');
  const row=edge=>{
   const from=byId.get(edge.fromEntityId),to=byId.get(edge.toEntityId);
   const person=node=>`<button type="button" data-memory-person="${esc(node.id)}">${esc(node.name||'未命名')}</button>`;
   return `<li>${person(from)}<span class="memory-network-row-label">${esc(edgeLabel(edge))}</span>${person(to)}</li>`;
  };
  const legend=[['relation','人物关系'],['event','共同事件']]
   .filter(([type])=>visiblePairs.some(pair=>edgeType(pair.edges[0])===type))
   .map(([type,label])=>`<span><i class="memory-network-key-${type}" aria-hidden="true"></i>${label}</span>`).join('');
  return `<div class="memory-network-card"><div class="memory-network-canvas"><svg viewBox="0 0 ${width} ${height}" aria-hidden="true">${lines.join('')}${labels.join('')}</svg>${nodeButtons}</div>`
   +`<div class="memory-network-caption">${legend||'<span>暂无连线</span>'}${nodes.length>shown.length?`<small>显示 ${shown.length} / ${nodes.length} 个节点</small>`:''}</div>`
   +(relations.length?`<section class="memory-section"><h3>人物关系</h3><ul class="memory-network-list">${relations.map(row).join('')}</ul></section>`:'<p class="memory-network-empty">暂无已提取的人物关系</p>')
   +(events.length?`<details class="memory-section memory-network-events"><summary>共同事件</summary><ul class="memory-network-list">${events.map(row).join('')}</ul></details>`:'')+'</div>';
 }
 function compactDate(item){
  const value=item.localDate||item.localEndDate||item.localFrom||item.localTo||'';
  return value?String(value).slice(0,10):'';
 }
 function citationOf(button){
  try{return JSON.parse(button.dataset.memoryCitation||'{}');}catch{return null;}
 }
 function bind(container,refresh,returnTo){
  container.querySelectorAll('[data-memory-retry]').forEach(button=>button.onclick=()=>e.safe(async()=>{
   button.disabled=true;
   try{await e.api('retryMemoryRecord',{recordId:button.dataset.memoryRetry});await refresh?.();}
   finally{if(button.isConnected)button.disabled=false;}
  }));
  container.querySelectorAll('[data-capture-file]').forEach(button=>button.onclick=()=>e.safe(()=>e.api('exportLifeCaptureFile',{
   fileId:button.dataset.captureFile,recordId:button.dataset.captureRecord
  })));
  container.querySelectorAll('[data-memory-person]').forEach(button=>button.onclick=()=>e.safe(()=>openPerson(button.dataset.memoryPerson,returnTo?.(button))));
  container.querySelectorAll('[data-memory-evidence]').forEach(button=>button.onclick=()=>e.safe(async()=>{
   const evidence=JSON.parse(button.dataset.memoryEvidence);await openEvidence(evidence,returnTo?.(button));
  }));
  container.querySelectorAll('[data-memory-record]').forEach(button=>button.onclick=()=>e.safe(async()=>{
   const citation=citationOf(button);await e.closeEditor(true);if(citation&&citation.sourceVersion>0&&citation.end>citation.start)await e.showRecord(citation.recordId,citation);else if(citation)await e.showRecord(citation.recordId);
  }));
 }
 function memoryFrame(title,html,parent){
  e.editorFrame(title,html,parent?{back:parent.restore,backLabel:parent.label}:undefined);
  const content=document.querySelector('#editor-content');
  const body=content.firstElementChild,dialog=content.closest('dialog');
  let navigation=0;
  dialog.scrollTop=0;
  if(parent)body.querySelector('#close-editor').focus({preventScroll:true});
  bind(body,undefined,button=>{
   const selection=++navigation;
   const scroll=dialog.scrollTop;
   return {label:`返回${title}`,isCurrent:()=>selection===navigation&&body.isConnected&&dialog.open&&!dialog.hasAttribute('data-ui-dismissing'),restore:()=>{
    content.replaceChildren(body);
    dialog.scrollTop=scroll;
    button.focus({preventScroll:true});
   }};
  });
 }
 async function openEvidence(evidence,parent){
  if(parent){
   const citation=evidence.sourceType==='message'?{recordId:evidence.recordId}:evidence;
   const recordButton=evidence.recordId?`<button type="button" class="memory-record-row" data-memory-record="${esc(evidence.recordId)}" data-memory-citation="${esc(JSON.stringify(citation))}"><strong>打开原始记录</strong></button>`:'';
   memoryFrame('原文证据',`<div class="memory-detail-text">${esc(evidence.text||'暂无可显示的原文片段')}</div>${recordButton}`,parent);
   return;
  }
  if(evidence.recordId&&evidence.field!=='capture_reply_text'){
   await e.closeEditor(true);
   await e.showRecord(evidence.recordId,{recordId:evidence.recordId,sourceVersion:Number(evidence.sourceVersion||0),start:Number(evidence.start||0),end:Number(evidence.end||0),text:evidence.text||'',blockId:''});
  }else if(evidence.messageId||evidence.text){
   e.editorFrame('对话原文证据',`<p class="memory-hint">来自你发送的对话消息</p><div class="memory-detail-text">${esc(evidence.text||'原文内容当前无法读取')}</div>`);
  }else e.toast('这条证据的来源当前无法读取');
 }
 async function openPerson(id,parent){
  const profile=await e.api('memoryPersonProfile',{entityId:id});
  if(!parent||parent.isCurrent())memoryFrame(profile.name||'人物',renderPerson(profile),parent);
 }
 async function openGraph(){
  const graph=await e.api('memoryRelationGraph');
  memoryFrame('人物与关系',renderGraph(graph));
 }
 async function openCitation(citation){
  if(!citation?.sourceType||citation.sourceType==='record')return false;
  const item=await e.api('readLifeSource',{sourceType:citation.sourceType,sourceId:citation.sourceId||citation.recordId});
  if(citation.sourceType==='memory_entity'){await openPerson(item.id||item.sourceId);return true;}
  if(citation.sourceType.startsWith('knowledge_')){
   const meta=item.metadata||{},sources=Array.isArray(meta.sources)?meta.sources:[];
   const sourceButtons=sources.filter(s=>s.kind==='record').map(s=>`<button type="button" class="memory-record-row" data-memory-record="${esc(s.recordId)}" data-memory-citation="${esc(JSON.stringify({recordId:s.recordId,blockId:'',start:0,end:1,text:'',sourceVersion:Number(s.sourceVersion||s.updatedAt||0)}))}"><strong>${esc(s.title||s.recordId)}</strong><small>打开关联原始记录</small></button>`).join('');
   const html=`<h2>${esc(item.title||'知识来源')}</h2><p class="memory-hint">${esc(item.kind==='card'?'知识卡':item.kind==='mindmap_branch'?'思维导图分支':item.kind==='graph_edge'?'知识关系':item.kind==='sop_step'?'SOP 步骤':'个人知识')}</p><div class="memory-detail-text">${esc(item.text||'')}</div>${sourceButtons?'<section class="memory-section"><h3>关联原始记录</h3>'+sourceButtons+'</section>':''}`;
   e.editorFrame(item.title||'知识来源',html);bind(document.querySelector('#editor-content'));return true;
  }
  const evidence=item.evidence||[];
  const html=`<h2>${esc(item.title||'生活记忆')}</h2><p class="memory-hint">${esc(MODALITY[item.modality]||'')} · ${esc(CONFIRM[item.confirmation]||'')}</p><div class="memory-detail-text">${esc(item.text||item.description||item.label||item.objectText||item.predicate||'')}</div><section class="memory-section"><h3>来源证据</h3>${evidenceHTML(evidence)}</section>${reviewButton(item.targetType||'',item)}`;
  e.editorFrame(item.title||'生活记忆',html);bind(document.querySelector('#editor-content'));return true;
 }
 function attach(recordId,visible){
  if(active?.timer)clearTimeout(active.timer);
  const old=document.querySelector('#doc-memory-section');if(!visible||!recordId){old?.remove();active=null;return;}
  const shell=document.querySelector('#editor-content .document-shell');if(!shell)return;
  old?.remove();
  const details=document.createElement('details');details.id='doc-memory-section';details.className='doc-memory-section';
  details.innerHTML='<summary>人物与事件</summary><div id="doc-memory-body" class="doc-memory-body"><p class="memory-muted">正在读取记忆提取结果…</p></div>';
  const status=document.querySelector('#doc-status');shell.insertBefore(details,status||null);
  active={recordId,timer:null,container:details.querySelector('#doc-memory-body'),details};
  const load=async(open)=>{
   if(!active||active.recordId!==recordId)return;
   if(active.timer)clearTimeout(active.timer);
   const data=await e.api('memoryRecordDetails',{recordId});
   if(!active||active.recordId!==recordId)return;
   const statusLabel=data.status?.status==='completed'&&!(data.relations||[]).length
    ?'提取完成，暂无可确认关系':STATUS[data.status?.status]||data.status?.status||'尚未提取';
   details.querySelector('summary').textContent=(data.capture?'人物、事件与附件':'人物与事件')+' · '+statusLabel;
   active.container.innerHTML=renderRecordDetails(data);bind(active.container,()=>load(true));
   if(['pending','retry'].includes(data.status?.status))active.timer=setTimeout(()=>load(details.open),3000);
  };
  details.addEventListener('toggle',()=>{if(details.open)load(true);});
  load(false).catch(error=>{details.querySelector('#doc-memory-body').innerHTML='<p class="memory-muted">'+esc(error.message||'记忆读取失败')+'</p>';});
 }
 function init(env){e=env;}
 function detach(){if(active?.timer)clearTimeout(active.timer);document.querySelector('#doc-memory-section')?.remove();active=null;}
 const api={init,attach,detach,openPerson,openGraph,openCitation,renderRecordDetails,renderPerson,renderGraph,timeText};if(typeof module==='object'&&module.exports)module.exports=api;else root.LifeMemoryUI=api;
})(typeof window!=='undefined'?window:globalThis);

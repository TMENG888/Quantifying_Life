(function(root){
 'use strict';
 let e=null,active=null,currentPerson=null;
 const esc=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const STATUS={not_queued:'尚未提取',pending:'等待提取',retry:'等待重试',failed:'提取失败',completed:'提取完成',cancelled:'已取消'};
 const MODALITY={user_explicit:'你明确写到',user_observation:'你的观察',ai_inference:'AI 推断 · 待确认'};
 const CONFIRM={source_explicit:'来源明确',observed:'用户观察',ai_candidate:'待确认',user_confirmed:'已确认'};
 const PRECISION={instant:'精确时刻',day:'日',week:'周',month:'月',season:'季节',year:'年',unknown:'时间未知'};
 function timeText(item){
  const local=item.localDate||item.localFrom||'';
  if(!local)return item.rawTimeText?esc(item.rawTimeText)+' · 时间未知':'时间未知';
  const end=item.localEndDate||item.localTo||'';
  return esc(local)+(end&&end!==local?' 至 '+esc(end):'')+' · '+esc(PRECISION[item.timePrecision]||item.timePrecision||'时间未知');
 }
 function evidenceHTML(list){
  if(!Array.isArray(list)||!list.length)return '<p class="memory-muted">暂无可查看的原文证据</p>';
  return '<div class="memory-evidence">'+list.map(ev=>{
   const value=esc(JSON.stringify({recordId:ev.recordId,messageId:ev.messageId||'',sourceVersion:Number(ev.sourceVersion||0),start:Number(ev.start||0),end:Number(ev.end||0),text:ev.text||'',sourceType:ev.sourceKind||'record'}));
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
  const section=(name,items,empty)=>`<section class="memory-section"><h3>${name}</h3>${items.length?items.join(''):`<p class="memory-muted">${empty}</p>`}</section>`;
  const people=entities.map(x=>`<button type="button" class="memory-person-chip" data-memory-person="${esc(x.id)}">${esc(x.name||'未命名人物')}</button>`);
  const eventCards=events.map(x=>{
   const participants=(x.participants||[]).map(p=>p.name||p.entityId).filter(Boolean).join('、');
   return card('event',x,x.title||x.kind||'事件',x.description||x.title||'',`<span>${timeText(x)}</span>${participants?'<span>参与者：'+esc(participants)+'</span>':''}<span>${esc({completed:'已发生',planned:'计划中',ongoing:'进行中',cancelled:'已取消',unknown:'状态未知'}[x.status]||x.status||'状态未知')}</span>`);
  });
  const factCards=facts.map(x=>card('fact',x,x.objectText||x.predicate||'事实',[x.subjectName||'我',x.predicate,x.objectText].filter(Boolean).join(' · '),`<span>${timeText(x)}</span><span>${esc(CONFIRM[x.confirmation]||x.confirmation||'')}</span>`));
  const observationCards=observations.map(x=>card('observation',x,x.label||'观察',x.label||'',`<span>${timeText(x)}</span><span>${esc(x.category||'状态')}</span>`));
  const relationCards=relations.map(x=>card('relation',x,(x.fromName||'人物')+' → '+(x.toName||'人物'),x.predicate||'',`<span>${timeText(x)}</span><span>${esc(CONFIRM[x.confirmation]||x.confirmation||'')}</span>`));
  return `<div class="memory-status memory-status-${esc(status.status||'none')}" role="status"><span>${esc(label)}</span>${status.status==='failed'&&status.error?`<small>${esc(status.error)}</small>`:''}</div>`
   +section('关联人物',people,'这条记录没有提取到人物')
   +section('事件',eventCards,'没有识别到具体事件')
   +section('提取事实',factCards,'没有稳定事实')
   +section('观察',observationCards,'没有情绪或状态观察')
   +section('关联关系',relationCards,'记录没有涉及人际关系信息，未生成关系')
   +`<section class="memory-section memory-evidence-section"><h3>原始证据</h3>${evidenceHTML(data.evidence||[])}${(data.sourceMessages||[]).length?'<p class="memory-muted">已保留 '+data.sourceMessages.length+' 条原始对话消息来源。</p>':''}</section>`;
 }
 function renderPerson(profile){
  const name=profile.name||'未命名人物';
  const aliases=[...new Set((profile.aliases||[]).filter(x=>x&&x!==name))].slice(0,6);
  const pending=x=>x.confirmation==='ai_candidate'?'<i class="memory-pending-dot" title="AI 推断，待确认"></i>':'';
  const relations=(profile.relations||[]).map(x=>{
   const other=x.fromEntityId===profile.id?{id:x.toEntityId,name:x.toName}:{id:x.fromEntityId,name:x.fromName};
   return `<button type="button" class="memory-compact-row" data-memory-person="${esc(other.id||'')}"><span class="memory-row-main"><strong>${esc(other.name||'人物')}${pending(x)}</strong><em>${esc(x.predicate||'')}</em></span><small>${esc(compactDate(x))}</small></button>`;
  });
  const events=(profile.events||[]).slice().sort((a,b)=>String(b.localDate||b.localFrom||'').localeCompare(String(a.localDate||a.localFrom||''))).map(x=>
   `<div class="memory-compact-row"><span class="memory-row-main"><strong>${esc(x.title||x.kind||'事件')}${pending(x)}</strong>${x.description?'<em>'+esc(x.description)+'</em>':''}</span><small>${esc(compactDate(x))}</small></div>`);
  const facts=(profile.facts||[]).map(x=>`<div class="memory-compact-row"><span class="memory-row-main"><strong>${esc(x.objectText||x.predicate||'事实')}${pending(x)}</strong>${x.predicate&&x.objectText&&x.predicate!==x.objectText?'<em>'+esc(x.predicate)+'</em>':''}</span><small>${esc(compactDate(x))}</small></div>`);
  const observations=(profile.observations||[]).map(x=>`<div class="memory-compact-row"><span class="memory-row-main"><strong>${esc(x.label||'观察')}${pending(x)}</strong></span><small>${esc(compactDate(x))}</small></div>`);
  const records=(profile.records||[]).map(x=>`<button type="button" class="memory-record-row" data-memory-record="${esc(x.recordId)}" data-memory-citation="${esc(JSON.stringify({recordId:x.recordId,sourceVersion:Number(x.sourceVersion||0),start:Number(x.start||0),end:Number(x.end||0),text:x.text||'',blockId:''}))}"><strong>${esc(x.recordTitle||x.recordId)}</strong><small>${esc((x.text||'').slice(0,72))}</small></button>`);
  const sections=[];
  if(relations.length)sections.push(`<section class="memory-section"><h3>关系</h3><div class="memory-compact-list">${relations.join('')}</div></section>`);
  if(events.length)sections.push(`<section class="memory-section"><h3>事件</h3><div class="memory-compact-list">${events.join('')}</div></section>`);
  if(facts.length)sections.push(`<section class="memory-section"><h3>了解的事实</h3><div class="memory-compact-list">${facts.join('')}</div></section>`);
  if(observations.length)sections.push(`<section class="memory-section"><h3>近期状态</h3><div class="memory-compact-list">${observations.join('')}</div></section>`);
  if(records.length)sections.push(`<section class="memory-section"><h3>相关记录</h3>${records.join('')}</section>`);
  return (aliases.length?`<div class="memory-alias-chips">${aliases.map(a=>'<span>'+esc(a)+'</span>').join('')}</div>`:'')
   +(sections.length?sections.join(''):'<div class="memory-profile-empty">暂无可展示的记忆</div>');
 }
 function renderGraph(graph){
  const nodes=graph.nodes||[],edges=graph.edges||[];
  if(!nodes.length)return '<div class="memory-empty"><strong>还没有人物与关系</strong><p>保存生活记录后，AI 会提取其中明确出现的人物和关系。没有关系信息时不会生成关系。</p></div>';
  const width=360,height=300,cx=180,cy=150;
  const connected=new Set(edges.flatMap(x=>[x.fromEntityId,x.toEntityId]));
  const shown=[...nodes].sort((a,b)=>Number(connected.has(b.id))-Number(connected.has(a.id))||Number(b.evidenceCount||0)-Number(a.evidenceCount||0)).slice(0,12);
  const ids=new Set(shown.map(x=>x.id)),positions=new Map();
  shown.forEach((node,i)=>{
   const angle=shown.length===1?-Math.PI/2:-Math.PI/2+(Math.PI*2*i)/shown.length;
   const radius=shown.length===1?0:Math.min(112,42+shown.length*8);
   positions.set(node.id,{x:cx+Math.cos(angle)*radius,y:cy+Math.sin(angle)*radius});
  });
  const visibleEdges=edges.filter(x=>ids.has(x.fromEntityId)&&ids.has(x.toEntityId));
  const svgLines=visibleEdges.map((x,i)=>{
   const a=positions.get(x.fromEntityId),b=positions.get(x.toEntityId);
   const event=x.kind==='event',label=(x.predicate||x.label||'').slice(0,8),mx=(a.x+b.x)/2,my=(a.y+b.y)/2-5;
   return `<line x1="${a.x}" y1="${a.y}" x2="${b.x}" y2="${b.y}" class="${event?'memory-network-event':x.confirmation==='ai_candidate'?'memory-network-relation memory-network-candidate':'memory-network-relation'}"/>`
    +(label&&i<10?`<text x="${mx}" y="${my}" class="memory-network-label">${esc(label)}</text>`:'');
  }).join('');
  const nodeButtons=shown.map(node=>{
   const p=positions.get(node.id),type=node.kind==='organization'?'组织':node.kind==='place'?'地点':'人物';
   return `<button type="button" class="memory-network-node memory-node-${esc(node.kind||'other')}" data-memory-person="${esc(node.id)}" style="left:${p.x/width*100}%;top:${p.y/height*100}%" aria-label="${esc(node.name+'，'+type)}"><span>${esc((node.name||'?').slice(0,1))}</span><strong>${esc(node.name||'未命名')}</strong></button>`;
  }).join('');
  return `<div class="memory-network-card"><div class="memory-network-canvas"><svg viewBox="0 0 ${width} ${height}" aria-hidden="true">${svgLines}</svg>${nodeButtons}</div>${nodes.length>shown.length?`<p class="memory-network-more">显示 ${shown.length} / ${nodes.length} 个实体</p>`:''}</div>`;
 }
 function compactDate(item){
  const value=item.localDate||item.localEndDate||item.localFrom||item.localTo||'';
  return value?String(value).slice(0,10):'';
 }
 function citationOf(button){
  try{return JSON.parse(button.dataset.memoryCitation||'{}');}catch{return null;}
 }
 function bind(container,refresh){
  container.querySelectorAll('[data-memory-person]').forEach(button=>button.onclick=()=>e.safe(()=>openPerson(button.dataset.memoryPerson)));
  container.querySelectorAll('[data-memory-evidence]').forEach(button=>button.onclick=()=>e.safe(async()=>{
   const evidence=JSON.parse(button.dataset.memoryEvidence);await openEvidence(evidence);
  }));
  container.querySelectorAll('[data-memory-record]').forEach(button=>button.onclick=()=>e.safe(async()=>{
   const citation=citationOf(button);await e.closeEditor(true);if(citation&&citation.sourceVersion>0&&citation.end>citation.start)await e.showRecord(citation.recordId,citation);else if(citation)await e.showRecord(citation.recordId);
  }));
 }
 async function openEvidence(evidence){
  if(evidence.recordId){
   await e.closeEditor(true);
   await e.showRecord(evidence.recordId,{recordId:evidence.recordId,sourceVersion:Number(evidence.sourceVersion||0),start:Number(evidence.start||0),end:Number(evidence.end||0),text:evidence.text||'',blockId:''});
  }else if(evidence.messageId||evidence.text){
   e.editorFrame('对话原文证据',`<p class="memory-hint">来自你发送的对话消息</p><div class="memory-detail-text">${esc(evidence.text||'原文内容当前无法读取')}</div>`);
  }else e.toast('这条证据的来源当前无法读取');
 }
 async function openPerson(id){
  currentPerson=id;
  const profile=await e.api('memoryPersonProfile',{entityId:id});
  e.editorFrame(profile.name||'人物',renderPerson(profile));
  bind(document.querySelector('#editor-content'),()=>openPerson(id));
 }
 async function openGraph(){
  const graph=await e.api('memoryRelationGraph');
  e.editorFrame('人物与关系',renderGraph(graph));
  bind(document.querySelector('#editor-content'),openGraph);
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
   const data=await e.api('memoryRecordDetails',{recordId});
   if(!active||active.recordId!==recordId)return;
   const statusLabel=STATUS[data.status?.status]||data.status?.status||'尚未提取';
   details.querySelector('summary').textContent='人物与事件 · '+statusLabel;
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

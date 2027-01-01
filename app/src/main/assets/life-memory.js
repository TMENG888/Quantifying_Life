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
   return `<span class="memory-source"><button type="button" class="memory-evidence-button" data-memory-evidence="${value}">查看原文</button>${ev.linkId?`<button type="button" class="memory-revoke" data-memory-revoke="${esc(ev.linkId)}" data-target-type="${esc(ev.targetType||'')}" data-target-id="${esc(ev.targetId||'')}">撤销关联</button>`:''}</span>`;
  }).join('')+'</div>';
 }
 function reviewButton(type,item){
  const candidate=(type==='fact'||type==='relation'||type==='observation'||type==='event')&&item.confirmation==='ai_candidate';
  const current=type==='fact'?item.objectText:type==='relation'?item.predicate:type==='observation'?item.label:type==='event'?item.title:'';
  return (candidate?`<button type="button" class="memory-confirm" data-memory-confirm="${esc(type)}" data-target-id="${esc(item.id)}">确认这条信息</button>`:'')
   +(current?`<button type="button" class="memory-confirm" data-memory-correct="${esc(type)}" data-target-id="${esc(item.id)}" data-memory-current="${esc(current)}">纠正</button>`:'');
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
  const facts=(profile.facts||[]).map(x=>card('fact',x,x.objectText||x.predicate,x.objectText||'',timeText(x)));
  const events=(profile.events||[]).map(x=>card('event',x,x.title||x.kind,x.description||'',timeText(x)));
  const relations=(profile.relations||[]).map(x=>card('relation',x,(x.fromName||'人物')+' → '+(x.toName||'人物'),x.predicate||'',timeText(x)));
  const observations=(profile.observations||[]).map(x=>card('observation',x,x.label||'观察',x.label||'',timeText(x)));
  const records=(profile.records||[]).map(x=>`<button type="button" class="memory-record-row" data-memory-record="${esc(x.recordId)}" data-memory-citation="${esc(JSON.stringify({recordId:x.recordId,sourceVersion:Number(x.sourceVersion||0),start:Number(x.start||0),end:Number(x.end||0),text:x.text||'',blockId:''}))}"><strong>${esc(x.recordTitle||x.recordId)}</strong><small>${esc((x.text||'').slice(0,90))}</small></button>`).join('');
  return `<p class="memory-hint">人物档案</p><h2>${esc(profile.name||'未命名人物')}</h2><p class="memory-hint">别名：${esc((profile.aliases||[]).join('、')||'无')}</p>`
   +`<section class="memory-section"><h3>相关记录</h3>${records||'<p class="memory-muted">暂无关联记录</p>'}</section>`
   +`<section class="memory-section"><h3>稳定事实</h3>${facts.join('')||'<p class="memory-muted">暂无事实</p>'}</section>`
   +`<section class="memory-section"><h3>共同事件</h3>${events.join('')||'<p class="memory-muted">暂无事件</p>'}</section>`
   +`<section class="memory-section"><h3>人物关系</h3>${relations.join('')||'<p class="memory-muted">暂无关系</p>'}</section>`
   +`<section class="memory-section"><h3>观察</h3>${observations.join('')||'<p class="memory-muted">暂无观察</p>'}</section>`;
 }
 function renderGraph(graph){
  const nodes=graph.nodes||[],edges=graph.edges||[];
  if(!nodes.length)return '<div class="memory-empty"><strong>还没有人物与关系</strong><p>保存生活记录后，AI 会提取其中明确出现的人物和关系。没有关系信息时不会生成关系。</p></div>';
  return '<div class="memory-graph-list">'+nodes.map(node=>`<button type="button" class="memory-person-card" data-memory-person="${esc(node.id)}"><strong>${esc(node.name)}</strong><small>${esc(node.kind==='person'?'人物':node.kind==='organization'?'组织':node.kind||'实体')} · ${Number(node.evidenceCount||0)} 条证据</small></button>`).join('')+'</div>'
   +(edges.length?'<section class="memory-section"><h3>已有关联</h3>'+edges.map(edge=>card('relation',edge,(edge.fromName||edge.fromEntityId)+' → '+(edge.toName||edge.toEntityId),edge.predicate||'',timeText(edge))).join('')+'</section>':'<p class="memory-muted">暂无已记录的人物关系</p>');
 }
 function citationOf(button){
  try{return JSON.parse(button.dataset.memoryCitation||'{}');}catch{return null;}
 }
 function bind(container,refresh){
  container.querySelectorAll('[data-memory-person]').forEach(button=>button.onclick=()=>e.safe(()=>openPerson(button.dataset.memoryPerson)));
  container.querySelectorAll('[data-memory-confirm]').forEach(button=>button.onclick=()=>e.safe(async()=>{
   await e.api('reviewLifeMemory',{action:'confirm',targetType:button.dataset.memoryConfirm,targetId:button.dataset.targetId});e.toast('已确认');if(refresh)await refresh();
  }));
  container.querySelectorAll('[data-memory-correct]').forEach(button=>button.onclick=()=>e.safe(async()=>{
   const value=root.prompt('修改为',button.dataset.memoryCurrent||'');
   if(value==null||!value.trim())return;
   await e.api('reviewLifeMemory',{action:'correct',targetType:button.dataset.memoryCorrect,targetId:button.dataset.targetId,value:value.trim()});
   e.toast('已纠正');if(refresh)await refresh();
  }));
  container.querySelectorAll('[data-memory-revoke]').forEach(button=>button.onclick=()=>e.safe(async()=>{
   await e.api('reviewLifeMemory',{action:'revoke',targetType:button.dataset.targetType,targetId:button.dataset.targetId,linkId:button.dataset.memoryRevoke});e.toast('已撤销这条证据关联');if(refresh)await refresh();
  }));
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
  e.editorFrame('人物档案 · '+(profile.name||''),renderPerson(profile));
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

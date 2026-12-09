(function(root){
 'use strict';
 const $=id=>document.getElementById(id),D=()=>root.RoutineChainDomain;
 const esc=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const clone=value=>JSON.parse(JSON.stringify(value));
 const icon=(name)=>`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${name==='back'?'<path d="m14 6-6 6 6 6"/>':name==='add'?'<path d="M12 5v14M5 12h14"/>':name==='close'?'<path d="m7 7 10 10M17 7 7 17"/>':'<path d="m9 5 7 7-7 7"/>'}</svg>`;
 let e,viewId='',draft=null,baseline='',stage='nodes',templateId='',fault='',busy=false,timer=0,revision=0,pendingRead=null,initialized=false;
 const snapshot=()=>e.state.routines||{schemaVersion:1,defaultId:'',items:[]};
 const items=()=>snapshot().items||[];
 const selected=()=>items().find(c=>c.id===viewId)||items().find(c=>c.id===snapshot().defaultId)||items()[0]||null;
 const uid=()=>root.LifeDomain?.uid?.()||'routine-'+Date.now().toString(36)+'-'+Math.random().toString(36).slice(2,9);
 const duration=minutes=>{minutes=Math.max(0,Math.ceil(minutes));const hours=Math.floor(minutes/60),rest=minutes%60;return hours?(hours+'小时'+(rest?rest+'分':'')):minutes+'分钟';};
 const status=chain=>chain?D().status(chain,new Date()):null;
 const savedDraft=()=>JSON.stringify({chain:draft,templateId,stage});
 const dirty=()=>!!draft&&savedDraft()!==baseline;
 const active=()=>!!e&&!document.hidden&&(e.state.page==='today'||e.state.page==='routines')&&!draft;
 function progress(s){const value=Math.round(Math.max(0,Math.min(1,Number(s.progress)||0))*100);return `<span class="routine-progress" role="progressbar" aria-label="当前作息进度" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${value}"><span style="transform:scaleX(${value/100})"></span></span>`;}
 function homeContent(){
  const chain=items().find(c=>c.id===snapshot().defaultId),s=status(chain);
  if(!chain||!s)return `<span class="routine-home-top"><strong>作息时间链</strong>${icon('next')}</span><span class="routine-home-empty">${items().length?'选择一个方案，放到今日查看':'安排每天的时间与事件'}</span><span class="routine-home-entry">${items().length?'选择方案':'创建时间链'}</span>`;
  return `<span class="routine-home-top"><span>${esc(chain.name)}</span>${icon('next')}</span><span class="routine-home-current"><strong>${esc(s.current.title)}</strong><span>还剩 ${duration(s.remainingMinutes)}</span></span>${progress(s)}<span class="routine-home-next"><span>${s.currentPreviousDay?'昨日延续 · ':''}下一项</span><span>${s.nextDay?'明日 ':''}${esc(s.next.time)} ${esc(s.next.title)}</span></span>`;
 }
 function home(){return `<section id="routine-home-slot" class="routine-home-slot" aria-label="作息时间链"><button type="button" class="routine-home" data-go="routines" data-routine-open><span id="routine-home-content">${homeContent()}</span></button></section>`;}
 function summaryContent(chain){const s=status(chain);if(!s)return '';return `<div class="routine-now-heading"><span>${s.currentPreviousDay?'昨日延续':'当前'}</span><strong>${esc(s.current.title)}</strong><span>还剩 ${duration(s.remainingMinutes)}</span></div>${progress(s)}<p>下一项 <time>${s.nextDay?'明日 ':''}${esc(s.next.time)}</time> ${esc(s.next.title)}</p>`;}
 function timelineContent(chain){
  const s=status(chain);if(!s)return '<p class="routine-empty">还没有时间节点。</p>';
  const currentIndex=chain.events.findIndex(event=>event.id===s.current.id);
  const carry=s.currentPreviousDay?`<div class="routine-carry" aria-current="step"><time>昨日 ${esc(s.current.time)}</time><div><strong>${esc(s.current.title)}</strong><span>延续至今日 ${esc(s.next.time)}</span></div></div>`:'';
  return `${carry}<ol class="routine-timeline">${chain.events.map((event,i)=>{
   const current=!s.currentPreviousDay&&event.id===s.current.id,passed=!s.currentPreviousDay&&i<currentIndex,next=!s.nextDay&&event.id===s.next.id&&!current;
   return `<li class="${current?'is-current':passed?'is-past':''}" ${current?'aria-current="step"':''}><time>${esc(event.time)}</time><div class="routine-event"><strong>${esc(event.title)}</strong>${current?`<span>进行中 · 还剩 ${duration(s.remainingMinutes)}</span>`:next?'<span>下一项</span>':''}</div></li>`;
  }).join('')}</ol>`;
 }
 function page(){
  if(draft)return editorPage();const chain=selected();
  return `<section id="routine-page" class="routine-page"><header class="routine-header"><button type="button" class="routine-back" id="routine-back">${icon('back')}<span>今日</span></button><h1>作息时间链</h1><button type="button" class="routine-add" id="routine-new" aria-label="添加方案">${icon('add')}</button></header>
   ${items().length?`<div class="routine-switch" role="group" aria-label="浏览作息方案">${items().map(c=>`<button type="button" data-routine-select="${esc(c.id)}" aria-pressed="${chain?.id===c.id}"><span>${esc(c.name)}</span>${c.id===snapshot().defaultId?'<small>默认</small>':''}</button>`).join('')}</div>`:''}
   ${fault?`<p class="routine-error" role="alert">${esc(fault)}</p>`:''}
   ${chain?`<div class="routine-plan-heading"><h2>${esc(chain.name)}</h2><button type="button" id="routine-edit">编辑方案</button></div><div class="routine-plan-actions"><button type="button" id="routine-default" ${busy?'disabled':''}>${chain.id===snapshot().defaultId?'取消默认':'设为默认'}</button><span>${chain.id===snapshot().defaultId?'显示在今日':'正在浏览此方案'}</span></div><section id="routine-now" class="routine-now" aria-label="当前与下一项">${summaryContent(chain)}</section><div id="routine-timeline">${timelineContent(chain)}</div>`:`<div class="routine-empty"><h2>把一天串成自己的节奏</h2><p>从起床、用餐到休息，按时间安排日常。</p><button type="button" id="routine-create-empty">创建时间链</button></div>`}</section>`;
 }
 function editorPage(){
  const setup=stage==='setup';
  return `<section id="routine-page" class="routine-page routine-editor"><header class="routine-header"><button type="button" class="routine-back" id="routine-back">${icon('back')}<span>取消</span></button><h1>${setup?'新建方案':'编辑时间链'}</h1>${setup?'<span></span>':`<button type="submit" form="routine-edit-form" class="routine-save" id="routine-save" ${busy?'disabled':''}>${busy?'保存中…':'保存'}</button>`}</header>
   <form id="routine-edit-form" novalidate><label class="routine-name-label" for="routine-name">方案名称</label><input id="routine-name" type="text" maxlength="40" autocomplete="off" value="${esc(draft.name)}" placeholder="例如：我的工作日" ${busy?'disabled':''}>
    ${setup?`<fieldset class="routine-templates"><legend>从一个模板开始</legend>${[...D().templates,{id:'blank',name:'空白',events:[]}].map(t=>`<button type="button" data-routine-template="${esc(t.id)}" aria-pressed="${templateId===t.id}"><strong>${esc(t.name)}</strong><span>${t.events.length?t.events.slice(0,3).map(event=>esc(event.time)+' '+esc(event.title)).join('、'):'自己添加时间与事件'}</span></button>`).join('')}</fieldset><button type="submit" class="routine-continue" id="routine-continue">开始编辑</button>`:`<div class="routine-edit-heading"><h2>时间节点</h2><span>保存后按时间排序</span></div><div class="routine-edit-events">${draft.events.map((event,i)=>`<div class="routine-edit-row" data-routine-row="${esc(event.id)}"><label><span class="routine-visually-hidden">第 ${i+1} 项时间</span><input type="time" data-routine-time="${esc(event.id)}" value="${esc(event.time)}" required ${busy?'disabled':''}></label><label><span class="routine-visually-hidden">第 ${i+1} 项事件</span><input type="text" data-routine-title="${esc(event.id)}" value="${esc(event.title)}" maxlength="120" placeholder="事件名称" required ${busy?'disabled':''}></label><button type="button" class="routine-remove" data-routine-remove="${esc(event.id)}" aria-label="删除第 ${i+1} 个时间节点" ${busy?'disabled':''}>${icon('close')}</button></div>`).join('')}</div><button type="button" class="routine-add-event" id="routine-add-event" ${busy||draft.events.length>=96?'disabled':''}>${icon('add')}添加时间节点</button><p class="routine-editor-hint">最后一项持续到次日第一项开始。</p>${items().some(c=>c.id===draft.id)?`<button type="button" id="routine-delete" class="routine-delete" ${busy?'disabled':''}>删除此方案</button>`:''}`}
    <p id="routine-edit-error" class="routine-error" role="alert" ${fault?'':'hidden'}>${esc(fault)}</p></form></section>`;
 }
 function redraw(){e.render();bind();schedule();}
 function error(message){fault=message;const node=$('routine-edit-error');if(node){node.textContent=message;node.hidden=!message;}}
 function syncInputs(){if(!draft)return;if($('routine-name'))draft.name=$('routine-name').value;document.querySelectorAll('[data-routine-time]').forEach(input=>{const event=draft.events.find(v=>v.id===input.dataset.routineTime);if(event)event.time=input.value;});document.querySelectorAll('[data-routine-title]').forEach(input=>{const event=draft.events.find(v=>v.id===input.dataset.routineTitle);if(event)event.title=input.value;});}
 function newDraft(){if(busy)return;draft={id:uid(),name:'',events:[],updatedAt:0};stage='setup';templateId='blank';fault='';baseline=savedDraft();redraw();}
 function edit(){const chain=selected();if(!chain||busy)return;draft=clone(chain);stage='nodes';templateId='';fault='';baseline=savedDraft();redraw();}
 async function canLeave(){
  if(busy){e.toast('正在保存，请稍候');return false;}syncInputs();if(!draft)return true;
  if(dirty()&&!await e.confirm('放弃未保存的修改？','此次修改尚未保存。','放弃修改'))return false;
  draft=null;baseline='';fault='';schedule();return true;
 }
 async function back(){if(!draft)return false;if(await canLeave())redraw();return true;}
 async function command(payload){
  if(busy)return false;busy=true;revision++;fault='';lock();
  try{const result=await e.api('routineChains',payload);e.state.routines=result;return true;}
  catch(err){error(err.message||'操作未完成，请重试');e.toast(err.message||'操作未完成，请重试');return false;}
  finally{busy=false;lock();}
 }
 async function submit(){
  if(busy||!draft)return;syncInputs();error('');
  if(stage==='setup'){
   if(!draft.name.trim()){error('请填写方案名称');$('routine-name')?.focus();return;}
   const template=D().templates.find(t=>t.id===templateId);draft.name=draft.name.trim();draft.events=template?clone(template.events).map(event=>({...event,id:uid()})):[{id:uid(),time:'',title:''}];stage='nodes';redraw();return;
  }
  let chain;try{chain=D().validate(draft);}catch(err){error(err.message);return;}
  const payload={command:'save',chain};
  if(await command(payload)){viewId=chain.id;draft=null;baseline='';fault='';redraw();e.toast('时间链已保存');}
 }
 function addEvent(){if(busy||!draft||draft.events.length>=96)return;syncInputs();const times=new Set(draft.events.map(v=>v.time));let minutes=0;const last=draft.events.at(-1)?.time;if(/^\d{2}:\d{2}$/.test(last))minutes=(Number(last.slice(0,2))*60+Number(last.slice(3))+60)%1440;let time='';for(let i=0;i<1440;i++){const m=(minutes+i)%1440,candidate=String(Math.floor(m/60)).padStart(2,'0')+':'+String(m%60).padStart(2,'0');if(!times.has(candidate)){time=candidate;break;}}const id=uid();draft.events.push({id,time,title:''});redraw();document.querySelector(`[data-routine-title="${id}"]`)?.focus();}
 function lock(){const page=$('routine-page');if(page)page.querySelectorAll('button,input').forEach(node=>{node.disabled=busy||(node.id==='routine-add-event'&&draft?.events.length>=96);});if($('routine-save'))$('routine-save').textContent=busy?'保存中…':'保存';}
 function bind(){
  document.querySelectorAll('[data-routine-open]').forEach(button=>button.onclick=()=>e.go('routines'));
  if(!$('routine-page')){schedule();return;}
  if($('routine-back'))$('routine-back').onclick=()=>e.safe(async()=>{if(!await back())e.go('today');});
  if($('routine-new'))$('routine-new').onclick=newDraft;if($('routine-create-empty'))$('routine-create-empty').onclick=newDraft;
  document.querySelectorAll('[data-routine-select]').forEach(button=>button.onclick=()=>{if(busy)return;viewId=button.dataset.routineSelect;fault='';redraw();});
  if($('routine-edit'))$('routine-edit').onclick=edit;
  if($('routine-default'))$('routine-default').onclick=()=>e.safe(async()=>{const chain=selected();if(chain&&await command({command:'default',id:chain.id===snapshot().defaultId?'':chain.id}))redraw();});
  if($('routine-name'))$('routine-name').oninput=event=>{draft.name=event.target.value;error('');};
  if($('routine-edit-form'))$('routine-edit-form').onsubmit=event=>{event.preventDefault();return e.safe(submit);};
  document.querySelectorAll('[data-routine-template]').forEach(button=>button.onclick=()=>{syncInputs();const previous=D().templates.find(v=>v.id===templateId);templateId=button.dataset.routineTemplate;const t=D().templates.find(v=>v.id===templateId);if(!draft.name.trim()||previous&&draft.name===previous.name)draft.name=t?.name||'';error('');redraw();});
  for(const [selector,key]of [['[data-routine-time]','time'],['[data-routine-title]','title']])document.querySelectorAll(selector).forEach(input=>input.oninput=event=>{const id=key==='time'?input.dataset.routineTime:input.dataset.routineTitle,node=draft.events.find(v=>v.id===id);if(node)node[key]=event.target.value;error('');});
  document.querySelectorAll('[data-routine-remove]').forEach(button=>button.onclick=()=>{if(busy)return;syncInputs();draft.events=draft.events.filter(v=>v.id!==button.dataset.routineRemove);redraw();});
  if($('routine-add-event'))$('routine-add-event').onclick=addEvent;
  if($('routine-delete'))$('routine-delete').onclick=()=>e.safe(async()=>{if(busy)return;if(await e.confirm('删除“'+draft.name+'”？','此方案的时间节点将一并删除。','删除方案')&&await command({command:'delete',id:draft.id,expectedVersion:draft.updatedAt})){draft=null;baseline='';viewId='';redraw();e.toast('方案已删除');}});
  lock();schedule();
 }
 function tick(){if(!active())return;const content=$('routine-home-content');if(content)content.innerHTML=homeContent();const chain=selected();if(e.state.page==='routines'&&chain){if($('routine-now'))$('routine-now').innerHTML=summaryContent(chain);if($('routine-timeline'))$('routine-timeline').innerHTML=timelineContent(chain);}}
 function schedule(){clearTimeout(timer);timer=0;if(!active())return;timer=setTimeout(()=>{tick();schedule();},60000-Date.now()%60000+20);}
 async function refresh(){
  if(busy)return snapshot();if(pendingRead)return pendingRead;const version=revision;
  const promise=(async()=>{try{const result=await e.api('routineChains',{command:'list'});if(version!==revision)return snapshot();e.state.routines=result;fault='';if(!draft&&e.state.page==='routines'&&$('routine-page'))redraw();else tick();schedule();return result;}catch(err){if(version===revision){fault=err.message||'时间链读取失败，请重试';if(!draft&&e.state.page==='routines'&&$('routine-page'))redraw();}return snapshot();}})();pendingRead=promise;try{return await promise;}finally{if(pendingRead===promise)pendingRead=null;}
 }
 function init(env){e=env;if(!e.state.routines)e.state.routines={schemaVersion:1,defaultId:'',items:[]};if(!initialized){initialized=true;document.addEventListener('visibilitychange',()=>{if(!document.hidden)tick();schedule();});root.addEventListener('pageshow',()=>{tick();schedule();});}schedule();}
 root.RoutineChains={init,home,page,bind,back,canLeave,refresh,tick};
})(window);

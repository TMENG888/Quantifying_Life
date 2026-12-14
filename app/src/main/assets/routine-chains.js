(function(root){
 'use strict';
 const $=id=>document.getElementById(id),D=()=>root.RoutineChainDomain;
 const esc=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const clone=value=>JSON.parse(JSON.stringify(value));
 const icon=(name)=>`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${name==='back'?'<path d="m14 6-6 6 6 6"/>':name==='add'?'<path d="M12 5v14M5 12h14"/>':name==='close'?'<path d="m7 7 10 10M17 7 7 17"/>':name==='edit'?'<path d="m15 5 4 4M4 20l4-1L20 7a2.8 2.8 0 0 0-4-4L4 15Z"/>':name==='delete'?'<path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v5M14 11v5"/>':'<path d="m9 5 7 7-7 7"/>'}</svg>`;
 let e,viewId='',draft=null,baseline='',fault='',busy=false,timer=0,revision=0,pendingRead=null,initialized=false;
 const months=new Map(),monthReads=new Map(),monthVersions=new Map(),monthErrors=new Map(),partialMonths=new Set();let calendarOpen=false,calendarMonth='',calendarDate='',historyFault='',lastDate='';
 const dateKey=(d=new Date())=>`${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`;
 const yesterday=()=>{const d=new Date();d.setDate(d.getDate()-1);return dateKey(d);};
 const daySnapshot=(id,date)=>months.get(date.slice(0,7))?.find(day=>day.chainId===id&&day.date===date);
 const asChain=day=>({id:day.chainId,name:day.chainName,events:day.events,updatedAt:0});
 const snapshot=()=>e.state.routines||{schemaVersion:1,defaultId:'',items:[]};
 const items=()=>snapshot().items||[];
 const selected=()=>items().find(c=>c.id===viewId)||items().find(c=>c.id===snapshot().defaultId)||items()[0]||null;
 const uid=()=>root.LifeDomain?.uid?.()||'routine-'+Date.now().toString(36)+'-'+Math.random().toString(36).slice(2,9);
 const duration=minutes=>{minutes=Math.max(0,Math.ceil(minutes));const hours=Math.floor(minutes/60),rest=minutes%60;return hours?(hours+'小时'+(rest?rest+'分':'')):minutes+'分钟';};
 function effective(chain){return chain?daySnapshot(chain.id,dateKey())?asChain(daySnapshot(chain.id,dateKey())):chain:null;}
 function occurrence(chain){
  chain=effective(chain);if(!chain)return null;const now=new Date();let s=D().status(chain,now);const previous=daySnapshot(chain.id,yesterday()),first=chain.events[0],boundary=new Date(now);boundary.setHours(Number(first.time.slice(0,2)),Number(first.time.slice(3)),0,0);
  if(previous?.events?.length&&now.getTime()<boundary.getTime()){
   const last=previous.events.at(-1),start=new Date(now);start.setDate(start.getDate()-1);start.setHours(Number(last.time.slice(0,2)),Number(last.time.slice(3)),0,0);
   const startAt=start.getTime(),endAt=boundary.getTime();s={current:{...last},next:{...first},startAt,endAt,remainingMinutes:Math.ceil((endAt-now.getTime())/60000),progress:Math.max(0,Math.min(1,(now.getTime()-startAt)/(endAt-startAt))),nextDay:false,currentPreviousDay:true};
  }
  const date=s.currentPreviousDay?yesterday():dateKey(),current=s.current;
  const checked=daySnapshot(chain.id,date)?.events.find(event=>event.id===current.id)?.checkedAt??null;
  return {...s,date,checkedAt:checked,chain};
 }
 const status=chain=>occurrence(chain);
 const savedDraft=()=>JSON.stringify(draft);
 const dirty=()=>!!draft&&savedDraft()!==baseline;
 const active=()=>!!e&&!document.hidden&&(e.state.page==='today'||e.state.page==='routines')&&!draft;
 function progress(s){const value=Math.round(Math.max(0,Math.min(1,Number(s.progress)||0))*100);return `<span class="routine-progress" role="progressbar" aria-label="当前作息进度" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${value}"><span style="transform:scaleX(${value/100})"></span></span>`;}
 function homeName(){return items().find(c=>c.id===snapshot().defaultId)?.name||'作息时间链';}
 function homeContent(){
  const chain=items().find(c=>c.id===snapshot().defaultId),s=status(chain);
  if(!chain||!s)return `<button type="button" class="routine-home-entry" data-routine-open data-glyph="${items().length?'list':'add-circle'}" aria-label="${items().length?'选择方案':'创建时间链'}" title="${items().length?'选择方案':'创建时间链'}"><span class="action-caption">${items().length?'选择方案':'创建时间链'}</span></button>`;
  return `<span class="routine-home-current"><strong>${esc(s.current.title)}</strong><span>${s.waiting?'距开始':'还剩'} ${duration(s.remainingMinutes)}</span></span><span class="routine-home-state">${s.waiting?'计划中':checkLabel(s.checkedAt,true)}</span>${progress(s)}<span class="routine-home-next"><span>${s.currentPreviousDay?'昨日延续 · ':''}下一项</span><span>${s.nextDay?'明日 ':''}${esc(s.next.time)} ${esc(s.next.title)}</span></span>`;
 }
 function exact(time){return new Date(time).toLocaleTimeString('zh-CN',{hour:'2-digit',minute:'2-digit',second:'2-digit',hour12:false});}
 function currentFault(){return historyFault||monthErrors.get(dateKey().slice(0,7))||monthErrors.get(yesterday().slice(0,7))||'';}
 function checkLabel(checked,current=false){if(!historyReady())return currentFault()?'打卡记录读取失败':'正在读取打卡记录';return checked!=null?`${current?'进行中':'已打卡'} · ${exact(checked)}`:current?'待打卡':'计划中';}
 function historyReady(){return months.has(dateKey().slice(0,7))&&months.has(yesterday().slice(0,7))&&!partialMonths.has(dateKey().slice(0,7))&&!partialMonths.has(yesterday().slice(0,7))&&!currentFault();}
 function checkButton(id,event,date,checked){
  const done=checked!=null,disabled=busy||!historyReady()?'disabled':'';
  const attrs=`data-event-id="${esc(event)}" data-event-date="${date}" ${disabled}`;
  const main=`<button type="button" class="routine-check ${done?'is-checked':''}" data-routine-check="${esc(id)}" data-chain="${esc(id)}" data-event="${esc(event)}" data-date="${date}" data-routine-action="${done?'uncheck':'check'}" ${attrs} data-checked="${done?'yes':'no'}" ${done?'data-glyph="undo" title="取消打卡" aria-label="取消打卡"':''}>${done?'':'打卡'}</button>`;
  return done?main:`<div class="routine-check-actions">${main}<button type="button" class="routine-check routine-makeup" data-routine-makeup="${esc(id)}" ${attrs}>补卡</button></div>`;
 }
 function homeAction(){const chain=items().find(c=>c.id===snapshot().defaultId),s=status(chain);return `${s&&s.canCheck!==false?checkButton(chain.id,s.current.id,s.date,s.checkedAt):''}${currentFault()?'<button type="button" data-routine-history-retry title="重新读取" data-glyph="reload"><span class="action-caption">重新读取</span></button>':''}`;}
 function homeHeading(){
  if(!snapshot().defaultId)return '<button type="button" id="routine-home-calendar" data-glyph="calendar" title="作息打卡日历"><span class="action-caption">作息打卡日历</span></button>';
  return `<strong id="routine-home-name">${esc(homeName())}</strong>${items().some(c=>c.id===snapshot().defaultId)?`<button type="button" data-go="routines" data-routine-open aria-label="查看作息时间链">${icon('next')}</button>`:''}`;}
 function home(){const hasDefault=items().some(c=>c.id===snapshot().defaultId);return `<section id="routine-home-slot" class="routine-home-slot routine-home" data-has-default="${hasDefault}" aria-label="作息时间链"><div id="routine-home-heading" class="routine-home-heading">${homeHeading()}</div><div id="routine-home-content">${homeContent()}</div><div id="routine-home-action">${homeAction()}</div></section>`;}
 function summaryContent(chain){const s=status(chain);if(!s)return '';return `<div class="routine-now-heading"><span>${s.waiting?'等待开始':s.currentPreviousDay?'昨日延续':'当前'}</span><strong>${esc(s.current.title)}</strong><span>${s.waiting?'距开始':'还剩'} ${duration(s.remainingMinutes)}</span></div>${progress(s)}<p>下一项 <time>${s.nextDay?'明日 ':''}${esc(s.next.time)}</time> ${esc(s.next.title)}</p>`;}
 function timelineContent(chain){
  const s=status(chain);if(!s)return '<p class="routine-empty">还没有时间节点。</p>';chain=s.chain;
  const currentIndex=chain.events.findIndex(event=>event.id===s.current.id),day=daySnapshot(chain.id,dateKey());
  const carry=s.currentPreviousDay?`<div class="routine-carry" aria-current="step"><time>昨日 ${esc(s.current.time)}</time><div class="routine-event"><div class="routine-event-copy"><strong>${esc(s.current.title)}</strong><span>延续至今日 ${esc(s.next.time)}</span><span>${checkLabel(s.checkedAt,true)}</span></div>${s.canCheck!==false?checkButton(chain.id,s.current.id,s.date,s.checkedAt):''}</div></div>`:'';
  return `${carry}<ol class="routine-timeline">${chain.events.map((event,i)=>{
   const current=!s.waiting&&!s.currentPreviousDay&&event.id===s.current.id,passed=!s.currentPreviousDay&&i<currentIndex,next=!s.nextDay&&event.id===s.next.id&&!current;
   const checked=day?.events.find(v=>v.id===event.id)?.checkedAt??null,reached=event.time<=String(new Date().getHours()).padStart(2,'0')+':'+String(new Date().getMinutes()).padStart(2,'0');
   const label=!historyReady()&&current?checkLabel(checked,current):checked!=null?checkLabel(checked,current):current?'当前':next?'下一项':'';
   return `<li class="${current?'is-current':passed?'is-past':''}" ${current?'aria-current="step"':''}><time>${esc(event.time)}</time><div class="routine-event"><div class="routine-event-copy"><strong>${esc(event.title)}</strong>${label?`<span>${label}</span>`:''}</div>${reached||checked!=null?checkButton(chain.id,event.id,dateKey(),checked):''}</div></li>`;
  }).join('')}</ol>`;
 }
 function calendarContent(){
  const month=calendarMonth||dateKey().slice(0,7),date=calendarDate||dateKey(),days=months.get(month)||[],loading=!months.has(month)||partialMonths.has(month),calendarFault=monthErrors.get(month)||historyFault;
  if(!calendarOpen)return '<button type="button" id="routine-calendar-toggle" class="routine-calendar-toggle" data-glyph="calendar" title="打卡日历" aria-expanded="false" aria-label="展开打卡日历"><span class="action-caption">展开打卡日历</span></button>';
  const [year,m]=month.split('-').map(Number),offset=(new Date(year,m-1,1).getDay()+6)%7,count=new Date(year,m,0).getDate(),selectedDays=days.filter(day=>day.date===date);
  return `<button type="button" id="routine-calendar-toggle" class="routine-calendar-toggle" data-glyph="calendar" title="打卡日历" aria-expanded="true" aria-label="收起打卡日历"><span class="action-caption">收起打卡日历</span></button><section class="routine-calendar"><label class="routine-month-label">查看月份<input id="routine-history-month" type="month" value="${month}"></label>${calendarFault?`<p class="routine-error" role="alert">${esc(calendarFault)}</p><button type="button" data-routine-history-retry title="重新读取" data-glyph="reload"><span class="action-caption">重新读取</span></button>`:loading?'<p class="routine-history-status" role="status">正在读取打卡记录…</p>':''}<div class="routine-calendar-week" aria-hidden="true">${['一','二','三','四','五','六','日'].map(d=>`<span>${d}</span>`).join('')}</div><div class="routine-calendar-days">${Array.from({length:offset},()=>'<span></span>').join('')}${Array.from({length:count},(_,i)=>{const key=month+'-'+String(i+1).padStart(2,'0'),records=days.filter(day=>day.date===key),checks=records.reduce((n,day)=>n+[...day.events,...(day.archivedEvents||[])].filter(event=>event.checkedAt!=null).length,0);return `<button type="button" data-routine-day="${key}" aria-pressed="${date===key}" aria-label="${key}${records.length?'，'+checks+' 项已打卡':'，无打卡记录'}"><span>${i+1}</span><small>${records.length?checks+'项':' '}</small></button>`;}).join('')}</div><h3 class="routine-history-date">${date.replaceAll('-',' / ')}</h3>${selectedDays.length?selectedDays.map(day=>historyDayContent(day)).join(''):!loading&&!calendarFault?'<p class="routine-history-status">当天没有打卡记录。</p>':''}</section>`;
 }
 function historyDayContent(day){
  const events=[...day.events,...(day.archivedEvents||[]).map(event=>({...event,archived:true}))].sort((a,b)=>a.time.localeCompare(b.time));
  const live=items().some(chain=>chain.id===day.chainId),today=day.date===dateKey(),previous=day.date===yesterday(),current=live?occurrence(items().find(chain=>chain.id===day.chainId)):null;
  const nowTime=String(new Date().getHours()).padStart(2,'0')+':'+String(new Date().getMinutes()).padStart(2,'0');
  return `<section class="routine-history-day"><h4>${esc(day.chainName)}${live?'':'<span>已删除方案</span>'}</h4><ol>${events.map(event=>{const reached=today&&event.time<=nowTime,carry=previous&&current?.currentPreviousDay&&current.current.id===event.id,allowed=live&&!event.archived&&(reached||carry||(today&&event.checkedAt!=null));return `<li><time>${esc(event.time)}</time><div class="routine-history-event"><div class="routine-history-copy"><strong>${esc(event.title)}</strong>${event.archived?'<span>已移除</span>':''}<span>${event.checkedAt!=null?'已打卡 · '+(dateKey(new Date(event.checkedAt))===day.date?'':dateKey(new Date(event.checkedAt))+' ')+exact(event.checkedAt):'—'}</span></div>${allowed?checkButton(day.chainId,event.id,day.date,event.checkedAt):''}</div></li>`;}).join('')}</ol></section>`;
 }
 async function loadMonth(month,force=false){
  if(!force&&((months.has(month)&&!partialMonths.has(month))||monthErrors.has(month)))return;if(!force&&monthReads.has(month))return monthReads.get(month);if(force)monthVersions.set(month,(monthVersions.get(month)||0)+1);const version=monthVersions.get(month)||0;
  const promise=(async()=>{try{const result=await e.api('routineChains',{command:'history',month});if(version!==(monthVersions.get(month)||0))return;months.set(month,result.days||[]);partialMonths.delete(month);monthErrors.delete(month);trimMonths();}catch(err){if(version===(monthVersions.get(month)||0))monthErrors.set(month,err.message||'打卡记录读取失败，请重试');}finally{if(monthReads.get(month)===promise)monthReads.delete(month);if(!draft&&active()){paint();}}})();monthReads.set(month,promise);return promise;
 }
 function trimMonths(){const keep=new Set([dateKey().slice(0,7),yesterday().slice(0,7),calendarMonth]);while(months.size>6){const key=[...months.keys()].find(k=>!keep.has(k));if(!key)break;months.delete(key);partialMonths.delete(key);}}
 function ensureHistory(force=false){if(!active())return Promise.resolve();const needed=new Set([dateKey().slice(0,7),yesterday().slice(0,7)]);if(calendarOpen)needed.add(calendarMonth||dateKey().slice(0,7));return Promise.all([...needed].map(month=>loadMonth(month,force)));}
 function cacheDay(day){const month=day.date.slice(0,7);if(!months.has(month))partialMonths.add(month);const list=months.get(month)||[],rest=list.filter(v=>v.chainId!==day.chainId||v.date!==day.date);months.set(month,[...rest,day]);monthErrors.delete(month);historyFault='';}
 function openMakeup(button){
  if(busy||!historyReady())return;
  const {routineMakeup:id,eventId,eventDate:date}=button.dataset,today=dateKey();
  const plan=daySnapshot(id,date)||items().find(c=>c.id===id);
  const event=plan?.events.find(item=>item.id===eventId);
  if(!event||event.checkedAt!=null)return;
  const dates=date===today?'':`<label>实际日期<select id="routine-actual-date"><option value="${date}">昨日 · ${date}</option><option value="${today}">今日 · ${today}</option></select></label>`;
  e.editorFrame('补卡',`<form id="routine-makeup-form">
   <p><strong>${esc(event.title)}</strong><span>计划 ${date} · ${event.time}</span></p>
   ${dates}<label>实际打卡时间<input type="time" id="routine-actual-time" required value="${event.time}"></label>
   <div id="routine-makeup-error" role="alert"></div>
   <button type="submit" class="primary full">确认补卡</button></form>`);
  const form=$('routine-makeup-form'),error=$('routine-makeup-error'),save=form.querySelector('button');
  form.oninput=()=>{error.textContent='';};
  form.onsubmit=async ev=>{
   ev.preventDefault();
   if(busy)return;
   const actualDate=$('routine-actual-date')?.value||date,actualTime=$('routine-actual-time').value;
   save.disabled=true;
   try{
    if(await check(button,{actualDate,actualTime})&&form.isConnected)await e.closeEditor();
   }catch(err){error.textContent=err.message||'补卡失败，请重试';}
   finally{save.disabled=false;}
  };
 }
 async function check(button,makeup){
  if(busy||!historyReady())return;
  const id=button.dataset.routineCheck||button.dataset.routineMakeup,eventId=button.dataset.eventId,date=button.dataset.eventDate,undo=button.dataset.routineAction==='uncheck';
  if(!items().some(chain=>chain.id===id))return;
  if(undo&&!await e.confirm('取消这次打卡？','将移除此节点的实际打卡时间，保留当天计划。','取消打卡'))return;
  busy=true;revision++;const month=date.slice(0,7);monthVersions.set(month,(monthVersions.get(month)||0)+1);lock();
  try{const result=await e.api('routineChains',{command:makeup?'makeup':undo?'uncheck':'check',id,eventId,date,...makeup});cacheDay(result.day);e.toast(undo?'已取消打卡':makeup?'已补卡':'已打卡');return true;}
  catch(err){if(makeup)throw err;historyFault=err.message||'打卡未完成，请重试';e.toast(historyFault);}
  finally{busy=false;paint();lock();}
 }
 function bindChecks(){
  document.querySelectorAll('[data-routine-check]').forEach(button=>button.onclick=()=>e.safe(()=>check(button)));
  document.querySelectorAll('[data-routine-makeup]').forEach(button=>button.onclick=()=>openMakeup(button));
  document.querySelectorAll('[data-routine-history-retry]').forEach(button=>button.onclick=()=>{historyFault='';ensureHistory(true);paint();});
 }
 function bindCalendar(){
  if($('routine-calendar-toggle'))$('routine-calendar-toggle').onclick=()=>{calendarOpen=!calendarOpen;if(!calendarMonth)calendarMonth=dateKey().slice(0,7);if(!calendarDate)calendarDate=dateKey();paintHistory();ensureHistory();};
  if($('routine-history-month')){$('routine-history-month').onchange=event=>{if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(event.target.value))return;calendarMonth=event.target.value;calendarDate=calendarMonth===dateKey().slice(0,7)?dateKey():calendarMonth+'-01';historyFault='';paintHistory();ensureHistory();};$('routine-history-month').onblur=()=>paintHistory();}
  document.querySelectorAll('[data-routine-day]').forEach(button=>button.onclick=()=>{calendarDate=button.dataset.routineDay;paintHistory();});
 }
 function paintHistory(){if(document.activeElement?.id==='routine-history-month')return;if($('routine-history'))$('routine-history').innerHTML=calendarContent();if($('routine-timeline'))$('routine-timeline').hidden=calendarOpen;if($('routine-now'))$('routine-now').hidden=calendarOpen;if($('routine-empty-plan'))$('routine-empty-plan').hidden=calendarOpen;bindCalendar();bindChecks();}
 function paint(){
  const slot=$('routine-home-slot'),hasDefault=String(items().some(c=>c.id===snapshot().defaultId));
  if(!draft&&slot&&slot.dataset.hasDefault!==hasDefault){slot.dataset.hasDefault=hasDefault;$('routine-home-heading').innerHTML=homeHeading();}
  if(draft)return;if($('routine-home-name'))$('routine-home-name').textContent=homeName();const content=$('routine-home-content');if(content)content.innerHTML=homeContent();if($('routine-home-action'))$('routine-home-action').innerHTML=homeAction();const chain=selected();if(e.state.page==='routines'){if(chain){if($('routine-now'))$('routine-now').innerHTML=summaryContent(chain);if($('routine-timeline'))$('routine-timeline').innerHTML=timelineContent(chain);}paintHistory();}bindOpen();bindChecks();
 }
 function page(){
  if(draft)return editorPage();const chain=selected();
  return `<section id="routine-page" class="routine-page"><header class="routine-header"><button type="button" class="routine-back" id="routine-back" data-glyph="back" aria-label="返回今日" title="返回今日"></button><h1>作息时间链</h1><button type="button" class="routine-add" id="routine-new" aria-label="添加方案">${icon('add')}</button></header>
   ${items().length>1?`<div class="routine-switch" role="group" aria-label="浏览作息方案">${items().map(c=>`<button type="button" data-routine-select="${esc(c.id)}" aria-pressed="${chain?.id===c.id}"><span>${esc(c.name)}</span>${c.id===snapshot().defaultId?'<small>默认</small>':''}</button>`).join('')}</div>`:''}
   ${fault?`<p class="routine-error" role="alert">${esc(fault)}</p>`:''}
   ${chain?`<div class="routine-plan-heading"><h2>${esc(chain.name)}</h2><div class="routine-plan-actions"><button type="button" id="routine-edit" aria-label="编辑方案">${icon('edit')}</button><button type="button" id="routine-default" aria-pressed="${chain.id===snapshot().defaultId}" aria-label="${chain.id===snapshot().defaultId?'取消默认方案':'设为默认方案'}" ${busy?'disabled':''} data-glyph="flag"><span class="action-caption">${chain.id===snapshot().defaultId?'默认':'设为默认'}</span></button><button type="button" id="routine-delete-plan" class="routine-delete" aria-label="删除方案" ${busy?'disabled':''}>${icon('delete')}</button></div></div><section id="routine-now" class="routine-now" aria-label="当前与下一项" ${calendarOpen?'hidden':''}>${summaryContent(chain)}</section><div id="routine-history">${calendarContent()}</div><div id="routine-timeline" ${calendarOpen?'hidden':''}>${timelineContent(chain)}</div>`:`<div id="routine-empty-plan" class="routine-empty" ${calendarOpen?'hidden':''}><h2>把一天串成自己的节奏</h2><p>从起床、用餐到休息，按时间安排日常。</p><button type="button" id="routine-create-empty" title="创建时间链" data-glyph="add-circle"><span class="action-caption">创建时间链</span></button></div><div id="routine-history">${calendarContent()}</div>`}</section>`;
 }
 function editorPage(){
  return `<section id="routine-page" class="routine-page routine-editor"><header class="routine-header"><button type="button" class="routine-back" id="routine-back" data-glyph="close" aria-label="取消编辑" title="取消编辑"></button><h1>${items().some(c=>c.id===draft.id)?'编辑时间链':'创建时间链'}</h1><button type="submit" form="routine-edit-form" class="routine-save" id="routine-save" data-glyph="check" aria-label="保存时间链" title="保存时间链" ${busy?'disabled':''}>${busy?'保存中…':''}</button></header>
   <form id="routine-edit-form" novalidate><label class="routine-name-label" for="routine-name">方案名称</label><input id="routine-name" type="text" maxlength="40" autocomplete="off" value="${esc(draft.name)}" placeholder="例如：我的工作日" ${busy?'disabled':''}>
    <div class="routine-edit-heading"><h2>时间节点</h2></div><div class="routine-edit-events">${draft.events.map((event,i)=>`<div class="routine-edit-row" data-routine-row="${esc(event.id)}"><label><span class="routine-visually-hidden">第 ${i+1} 项时间</span><input type="time" data-routine-time="${esc(event.id)}" value="${esc(event.time)}" required ${busy?'disabled':''}></label><label><span class="routine-visually-hidden">第 ${i+1} 项事件</span><input type="text" data-routine-title="${esc(event.id)}" value="${esc(event.title)}" maxlength="120" placeholder="事件名称" required ${busy?'disabled':''}></label><button type="button" class="routine-remove" data-routine-remove="${esc(event.id)}" aria-label="删除第 ${i+1} 个时间节点" ${busy?'disabled':''}>${icon('close')}</button></div>`).join('')}</div><button type="button" class="routine-add-event" id="routine-add-event" data-icon-hint title="添加时间节点" ${busy||draft.events.length>=96?'disabled':''}>${icon('add')}<span class="action-caption">添加时间节点</span></button>${items().some(c=>c.id===draft.id)?`<button type="button" id="routine-delete" class="routine-delete" ${busy?'disabled':''} title="删除此方案" data-glyph="trash"><span class="action-caption">删除此方案</span></button>`:''}
    <p id="routine-edit-error" class="routine-error" role="alert" ${fault?'':'hidden'}>${esc(fault)}</p></form></section>`;
 }
 function redraw(){e.render();bind();schedule();}
 function error(message){fault=message;const node=$('routine-edit-error');if(node){node.textContent=message;node.hidden=!message;}}
 function syncInputs(){if(!draft)return;if($('routine-name'))draft.name=$('routine-name').value;document.querySelectorAll('[data-routine-time]').forEach(input=>{const event=draft.events.find(v=>v.id===input.dataset.routineTime);if(event)event.time=input.value;});document.querySelectorAll('[data-routine-title]').forEach(input=>{const event=draft.events.find(v=>v.id===input.dataset.routineTitle);if(event)event.title=input.value;});}
 let draftFromHome = false;
 function newDraft(){
  if(busy)return;
  draftFromHome=e.state.page==='today';
  draft={id:uid(),name:'',events:[{id:uid(),time:'',title:''}],updatedAt:0};
  fault='';baseline=savedDraft();
  if(draftFromHome)e.go('routines');else redraw();
 }
 function edit(){const chain=selected();if(!chain||busy)return;draftFromHome=false;draft=clone(chain);fault='';baseline=savedDraft();redraw();}
 async function canLeave(){
  if(busy){e.toast('正在保存，请稍候');return false;}syncInputs();if(!draft)return true;
  if(dirty()&&!await e.confirm('放弃未保存的修改？','此次修改尚未保存。','放弃修改'))return false;
  draft=null;baseline='';fault='';schedule();return true;
 }
 async function back(){
  if(!draft)return false;
  if(await canLeave()){
   if(draftFromHome)e.go('today',true);else redraw();
  }
  return true;
 }
 async function command(payload){
  if(busy)return false;busy=true;revision++;fault='';lock();
  const save=payload.command==='save',invalidate=month=>monthVersions.set(month,(monthVersions.get(month)||0)+1);if(save)invalidate(dateKey().slice(0,7));
  try{
   const result=await e.api('routineChains',payload),{day,...state}=result;e.state.routines=result.state||state;
   if(save){const month=(day?.date||dateKey()).slice(0,7);invalidate(month);monthReads.delete(month);if(day)cacheDay(day);else if(months.has(month))months.set(month,months.get(month).filter(record=>record.chainId!==payload.chain.id||record.date!==dateKey()));}
   return true;
  }
  catch(err){error(err.message||'操作未完成，请重试');e.toast(err.message||'操作未完成，请重试');return false;}
  finally{busy=false;lock();}
 }
 async function submit(){
  if(busy||!draft)return;syncInputs();error('');
  let chain;try{chain=D().validate(draft);}catch(err){error(err.message);return;}
  const payload={command:'save',chain};
  if(await command(payload)){if(draftFromHome)calendarOpen=false;viewId=chain.id;draft=null;baseline='';fault='';redraw();e.toast('时间链已保存，立即生效');}
 }
 function sortEditor(){
  if(!draft)return;syncInputs();const valid=time=>/^([01]\d|2[0-3]):[0-5]\d$/.test(time);
  draft.events.sort((a,b)=>valid(a.time)&&valid(b.time)?a.time.localeCompare(b.time):valid(a.time)?-1:valid(b.time)?1:0);
  const container=document.querySelector('.routine-edit-events');if(!container)return;
  const active=document.activeElement,selection=active?.type==='text'?[active.selectionStart,active.selectionEnd]:null;
  for(const [index,event] of draft.events.entries()){
   const row=document.querySelector(`[data-routine-row="${event.id}"]`),at=container.children[index];if(row!==at){if(container.moveBefore)container.moveBefore(row,at||null);else container.insertBefore(row,at||null);}
   row.querySelector('[data-routine-remove]').setAttribute('aria-label',`删除第 ${index+1} 个时间节点`);
  }
  if(active?.isConnected&&document.activeElement!==active){active.focus({preventScroll:true});if(selection)active.setSelectionRange(...selection);}
 }
 function addEvent(){if(busy||!draft||draft.events.length>=96)return;syncInputs();const id=uid();draft.events.push({id,time:'',title:''});redraw();const input=document.querySelector(`[data-routine-time="${id}"]`);input?.scrollIntoView?.({block:'nearest',behavior:'auto'});input?.focus();}
 function lock(){const page=$('routine-page');if(page)page.querySelectorAll('button,input').forEach(node=>{node.disabled=busy||(node.id==='routine-add-event'&&draft?.events.length>=96);});for(const attr of ['check','makeup'])document.querySelectorAll('[data-routine-'+attr+']').forEach(node=>node.disabled=busy||!historyReady());if($('routine-save'))$('routine-save').textContent=busy?'保存中…':'';}
 function bindOpen(){
  document.querySelectorAll('[data-routine-open]').forEach(button=>button.onclick=()=>{
   if(items().length){if(!snapshot().defaultId)calendarOpen=false;e.go('routines');}else newDraft();
  });
  const calendar=$('routine-home-calendar');
  if(calendar)calendar.onclick=()=>{
   calendarOpen=true;calendarMonth=calendarMonth||dateKey().slice(0,7);calendarDate=calendarDate||dateKey();
   e.go('routines');
  };
 }
 function bind(){
  bindOpen();
  bindChecks();if(!draft)ensureHistory();
  if(!$('routine-page')){schedule();return;}
  if($('routine-back'))$('routine-back').onclick=()=>e.safe(async()=>{if(!await back())e.go('today');});
  if($('routine-new'))$('routine-new').onclick=newDraft;if($('routine-create-empty'))$('routine-create-empty').onclick=newDraft;
  document.querySelectorAll('[data-routine-select]').forEach(button=>button.onclick=()=>{if(busy)return;viewId=button.dataset.routineSelect;fault='';redraw();});
  if($('routine-edit'))$('routine-edit').onclick=edit;
  if($('routine-default'))$('routine-default').onclick=()=>e.safe(async()=>{const chain=selected();if(chain&&await command({command:'default',id:chain.id===snapshot().defaultId?'':chain.id}))redraw();});
  if($('routine-name'))$('routine-name').oninput=event=>{draft.name=event.target.value;error('');};
  if($('routine-edit-form'))$('routine-edit-form').onsubmit=event=>{event.preventDefault();return e.safe(submit);};
  for(const [selector,key]of [['[data-routine-time]','time'],['[data-routine-title]','title']])document.querySelectorAll(selector).forEach(input=>input.oninput=event=>{const id=key==='time'?input.dataset.routineTime:input.dataset.routineTitle,node=draft.events.find(v=>v.id===id);if(node)node[key]=event.target.value;error('');});
  document.querySelectorAll('[data-routine-time]').forEach(input=>input.onchange=()=>{if(!busy){sortEditor();error('');}});
  document.querySelectorAll('[data-routine-remove]').forEach(button=>button.onclick=()=>{if(busy)return;syncInputs();draft.events=draft.events.filter(v=>v.id!==button.dataset.routineRemove);redraw();});
  if($('routine-add-event'))$('routine-add-event').onclick=addEvent;
  const deletePlan=chain=>e.safe(async()=>{if(busy||!chain)return;if(await e.confirm('删除“'+chain.name+'”？','删除计划后，已有打卡历史仍保留在日历中。','删除方案')&&await command({command:'delete',id:chain.id,expectedVersion:chain.updatedAt})){draft=null;baseline='';viewId='';redraw();e.toast('方案已删除，历史已保留');}});
  if($('routine-delete'))$('routine-delete').onclick=()=>deletePlan(draft);
  if($('routine-delete-plan'))$('routine-delete-plan').onclick=()=>deletePlan(selected());
  bindCalendar();bindChecks();
  lock();schedule();
 }
 function tick(){if(!active())return;const today=dateKey();if(lastDate!==today){lastDate=today;ensureHistory();}paint();}
 function schedule(){clearTimeout(timer);timer=0;if(!active())return;timer=setTimeout(()=>{tick();schedule();},60000-Date.now()%60000+20);}
 async function refresh(){
  if(busy)return snapshot();for(const month of new Set([...months.keys(),...monthReads.keys(),...monthVersions.keys()]))monthVersions.set(month,(monthVersions.get(month)||0)+1);months.clear();partialMonths.clear();monthReads.clear();monthErrors.clear();historyFault='';const version=++revision;
  const promise=(async()=>{try{const result=await e.api('routineChains',{command:'list'});if(version!==revision)return snapshot();e.state.routines=result;fault='';await ensureHistory(true);if(version!==revision)return snapshot();if(!draft&&e.state.page==='routines'&&$('routine-page'))redraw();else tick();schedule();return result;}catch(err){if(version===revision){fault=err.message||'时间链读取失败，请重试';if(!draft&&e.state.page==='routines'&&$('routine-page'))redraw();}return snapshot();}})();pendingRead=promise;try{return await promise;}finally{if(pendingRead===promise)pendingRead=null;}
 }
 function init(env){e=env;if(!e.state.routines)e.state.routines={schemaVersion:1,defaultId:'',items:[]};if(!initialized){initialized=true;document.addEventListener('visibilitychange',()=>{if(!document.hidden)tick();schedule();});root.addEventListener('pageshow',()=>{tick();schedule();});}schedule();}
 root.RoutineChains={init,home,page,bind,back,canLeave,refresh,tick};
})(window);

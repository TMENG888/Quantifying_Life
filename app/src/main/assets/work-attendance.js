(function(root){
 'use strict';const node=typeof module==='object'&&module.exports,D=node?require('./domain.js'):root.LifeDomain;let e,busy=false;
 function draft(date=D.localDate()){const r={id:D.uid(),type:'work',attendance:true,date,title:'上班打卡',note:'',tags:[],durationMinutes:0,workStart:'',workEnd:'',breaks:[],status:'completed',source:'manual'};D.validate(r);return r;}
 function exists(records,date){return records.find(r=>r.type==='work'&&r.date===date);}
 async function checkIn(date=D.localDate()){if(date>D.localDate())throw Error('不能提前记录未来的上班打卡');const found=exists(e.state.records,date);if(found){e.toast('当天已记录上班');return found;}const r=draft(date);await e.save(r);e.state.workDay=date;e.render();e.toast('已记录当天上班');return r;}
 async function toggle(date=D.localDate()){
  // Validate the requested calendar date before starting any native operation.
  draft(date);if(date>D.localDate())throw Error('不能提前记录未来的上班打卡');
  if(busy)return;busy=true;const initialDay=e.state.workDay;
  root.document?.querySelectorAll('.home-work-toggle,[data-work-attendance]').forEach(button=>{button.disabled=true;button.setAttribute('aria-busy','true');});
  try{
   // Read the saved state first; a refresh, import or earlier failed reply may have changed it.
   const records=await e.api('getRecords'),before=records.filter(r=>r.type==='work'&&r.date===date);
   e.state.records=records;
   if(before.length){
    for(const r of before)await e.api('applyRecordAction',{kind:'delete',recordId:r.id,expectedVersion:Number(r.updatedAt||0)});
    e.state.records=await e.api('getRecords');
    for(const r of before){const row=[...(root.document?.querySelectorAll('#main [data-record]')||[])].find(n=>n.dataset.record===r.id);if(row)await root.ViewMotion?.exit(row);}
    e.kickWiki?.();e.toast(date===D.localDate()?'已取消今日打卡':'已取消 '+date+' 的打卡');
   }else{
    await e.save(draft(date));if(e.state.workDay===initialDay){e.state.workDay=date;e.state.workMonth=date.slice(0,7);}e.toast(date===D.localDate()?'已记录今天上班':'已补卡 '+date);
   }
  }catch(error){
   // Do not pretend that a failed deletion succeeded; also reconcile a reply lost after saving.
   try{e.state.records=await e.api('getRecords');}catch(ignored){}
   throw error;
  }finally{busy=false;e.render({transition:'list'});}
 }
 function toggleToday(){return toggle(D.localDate());}
 function card(r){const esc=e.esc;return `<button class="record" data-record="${esc(r.id)}"><span class="record-icon work" aria-hidden="true">✓</span><span class="record-main"><strong>上班打卡</strong><span class="record-meta">${esc(r.date)} · 已上班</span>${r.note?'<span class="record-note">'+esc(r.note)+'</span>':''}</span></button>`;}
 function candidate(r,i){return `<div class="candidate"><h3>上班打卡</h3><p>${e.esc(r.date)}</p><div class="actions"><button class="primary" data-save-candidate="${i}" title="确认打卡" data-glyph="attendance"><span class="action-caption">确认打卡</span></button><button class="secondary" data-edit-candidate="${i}" title="调整" data-glyph="edit"><span class="action-caption">调整</span></button><button class="secondary" data-remove-candidate="${i}" title="忽略" data-glyph="close"><span class="action-caption">忽略</span></button></div></div>`;}
 function detail(r){const esc=e.esc;e.editorFrame('上班打卡',`<h3>已上班</h3><p>${esc(r.date)}</p>${r.note?'<div class="note-full">'+esc(r.note)+'</div>':''}<div class="actions"><button class="primary" id="attendance-log" title="写工作日志" data-glyph="new-card"><span class="action-caption">写工作日志</span></button><button class="danger" id="attendance-delete" title="删除打卡" data-glyph="trash"><span class="action-caption">删除打卡</span></button></div>`);document.getElementById('attendance-log').onclick=()=>{e.closeEditor();e.state.workDay=r.date;root.WorkNotes.edit();};document.getElementById('attendance-delete').onclick=()=>e.safe(async()=>{if(!await e.confirm('删除这天的上班打卡？','工作日志会保留。','删除'))return;await e.api('deleteRecord',{id:r.id});e.state.records=e.state.records.filter(x=>x.id!==r.id);e.closeEditor();e.render();e.toast('打卡已删除');});}
 function edit(r=null,candidateIndex=null){if(candidateIndex===null){if(r)return detail(r);return checkIn();}const esc=e.esc;e.editorFrame('调整上班打卡',`<form id="attendance-edit"><label class="field"><span>上班日期</span><input id="attendance-date" type="date" required value="${esc(r.date)}" max="${D.localDate()}"></label><div class="actions"><button type="button" class="secondary" id="attendance-cancel" title="取消" data-glyph="close"><span class="action-caption">取消</span></button><button type="submit" class="primary" title="确认打卡" data-glyph="attendance"><span class="action-caption">确认打卡</span></button></div></form>`);document.getElementById('attendance-cancel').onclick=e.closeEditor;document.getElementById('attendance-edit').onsubmit=event=>{event.preventDefault();e.safe(async()=>{const date=document.getElementById('attendance-date').value;if(date>D.localDate())throw Error('不能提前记录未来的上班打卡');if(exists(e.state.records,date))throw Error('当天已有上班打卡');const updated={...r,date,attendance:true,workStart:'',workEnd:'',breaks:[],durationMinutes:0,status:'completed'};D.validate(updated);await e.save(updated);if(e.state.candidates[candidateIndex]?.id===r.id)e.state.candidates.splice(candidateIndex,1);e.closeEditor();e.render();e.toast('已记录当天上班');});};}

 const api={draft,exists,checkIn,toggle,toggleToday,isBusy:()=>busy,card,candidate,detail,edit,init:env=>{e=env;}};if(node)module.exports=api;else root.WorkAttendance=api;
})(typeof window!=='undefined'?window:globalThis);

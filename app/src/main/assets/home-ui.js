(function(root){
 'use strict';
 const node=typeof module==='object'&&module.exports;
 const Doc=node?require('./document-domain.js'):root.RecordDocument;
 const esc=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const paths={
  chat:'<path d="M20 11a8 8 0 0 1-8 8H4l1-5a8 8 0 1 1 15-3zM8 10h8M8 14h5"/>',
  book:'<path d="M12 5c-3-2-6-2-9-1v15c3-1 6-1 9 1 3-2 6-2 9-1V4c-3-1-6-1-9 1zm0 0v15"/>',
  work:'<rect x="3" y="6" width="18" height="14" rx="3"/><path d="M8 6V3h8v3M3 11a25 25 0 0 0 18 0M10 12h4"/>',
  tasks:'<rect x="4" y="4" width="16" height="16" rx="3"/><path d="m8 9 2 2 5-5M8 15h8"/>',
  meditation:'<path d="M12 20c-5-1-8-5-8-10 3 0 5 1 8 4 3-3 5-4 8-4 0 5-3 9-8 10zM12 14c-2-3-2-7 0-11 2 4 2 8 0 11z"/>',
  pen:'<path d="m4 16 12-12 4 4-12 12H4v-4zM13 7l4 4M12 20h8"/>',
  xinyi:'<path d="M4 5h16M4 10h6m4 0h6M4 15h16M4 20h6m4 0h6"/>',
  route:'<circle cx="5" cy="17" r="2.3"/><circle cx="19" cy="6" r="2.3"/><path d="M7 17h6a3 3 0 0 0 0-6h-2a2.5 2.5 0 0 1 0-5h5"/>',
  calendar:'<rect x="3" y="5" width="18" height="16" rx="3"/><path d="M7 3v4M17 3v4M3 11h18M8 15h2m4 0h2"/>',
  chevron:'<path d="m9 5 7 7-7 7"/>',check:'<path d="m5 12 4 4L19 6"/>'
 };
 function icon(name,classes='home-icon'){return `<span class="${classes}" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">${paths[name]||paths.pen}</svg></span>`;}
 function dateText(date,weekday=false){const d=new Date(date+'T12:00:00');if(!Number.isFinite(d.getTime()))return String(date||'');return (d.getMonth()+1)+'月'+d.getDate()+'日'+(weekday?' 周'+['日','一','二','三','四','五','六'][d.getDay()]:'');}
 const kinds={learning:['学习','book'],work:['上班打卡','work'],work_note:['工作日志','work'],idea:['随笔','pen'],experience:['随笔','pen'],thought:['随笔','pen'],creation:['创作','pen'],xinyi:['心易','xinyi']};
 function record(r){
  const [baseKind,glyph]=kinds[r.type]||['记录','pen'],kind=r.type==='learning'?(r.recordCollection==='learning'?'学习':'笔记'):baseKind;
  const clock=/T(\d{2}:\d{2})/.exec(r.occurredAt||r.workStart||'')?.[1];
  const created=new Date(r.createdAt||NaN),local=Number.isFinite(created.getTime())?created.getFullYear()+'-'+String(created.getMonth()+1).padStart(2,'0')+'-'+String(created.getDate()).padStart(2,'0'):'';
  const time=clock||(local===r.date?String(created.getHours()).padStart(2,'0')+':'+String(created.getMinutes()).padStart(2,'0'):'');
  const meta=[kind,time,r.type==='learning'?r.platform:''].filter(Boolean);
  const preview=Doc.draftExcerpt(String(r.note||'').slice(0,6000),140);
  return `<button type="button" class="home-record" data-record="${esc(r.id)}">${icon(glyph)}<span class="home-record-body"><strong>${esc(r.title||kind)}</strong><span class="home-record-meta">${meta.map(x=>`<span>${esc(x)}</span>`).join('')}</span>${preview?`<span class="home-record-excerpt">${esc(preview)}</span>`:r.images?.length?`<span class="home-record-excerpt">${r.images.length} 张图片</span>`:''}</span>${icon('chevron','home-chevron')}</button>`;
 }
 function page({date,today,records,workBusy=false,goalEntry,meditationEntry,routineEntry='',list}){
  const all=records.filter(r=>r.date===date),checked=records.some(r=>r.type==='work'&&r.date===today);
  return `<section class="today-workspace"><header class="today-heading"><h1>今日</h1><time datetime="${esc(today)}">${esc(dateText(today,true))}</time></header><div class="home-capture"><button type="button" class="home-ai-entry" data-go="chat" data-icon-hint title="和 AI 记录" aria-label="和 AI 记录">${icon('chat')}<span class="action-caption">和 AI 记录</span>${icon('chevron','home-chevron')}</button><div class="home-shortcuts"><button type="button" data-action="add-notes" aria-label="新建笔记" data-icon-hint title="新建笔记">${icon('book')}<span class="action-caption">笔记</span></button><button type="button" class="home-work-toggle" data-icon-hint data-action="start-work" aria-pressed="${checked}" aria-busy="${workBusy}" aria-label="${checked?'取消今天的上班打卡':'今天上班打卡'}" ${workBusy?'disabled':''}>${icon(checked?'check':'work')}<span class="action-caption">${checked?'今日已打卡':'上班打卡'}</span></button></div></div><div class="home-tools" aria-label="目标与禅定">${goalEntry}${meditationEntry}</div>${routineEntry}<section class="home-records" aria-label="当天记录"><div class="home-records-heading"><h2>${date===today?'当天记录':'历史记录'}<span class="home-record-count">${all.length} 条</span></h2><div class="home-date-tools">${date!==today?'<button type="button" class="home-back-today" id="home-back-today" title="回今天" data-glyph="calendar"><span class="action-caption">回今天</span></button>':''}<label class="home-date-picker">${icon('calendar')}<span aria-hidden="true">${esc(dateText(date))}</span><input type="date" id="today-date" value="${esc(date)}" aria-label="查看日期"></label></div></div><button title="当天行程" aria-label="当天行程" data-icon-hint class="home-trip" data-page="tracks" data-go="tracks">${icon('route')}<span class="action-caption">当天行程</span><span id="home-trip-time"></span>${icon('chevron','home-chevron')}</button>${list('today',date,all,record,`<div class="home-empty">${icon('book')}<strong>${date===today?'今天还没有记录':'这一天没有记录'}</strong><button type="button" data-action="add-notes" title="写一篇笔记" data-glyph="new-card"><span class="action-caption">写一篇笔记</span></button></div>`,'home-record-items')}</section></section>`;
 }
 const api={page,record,icon,dateText};if(node)module.exports=api;else root.HomeUI=api;
})(typeof window!=='undefined'?window:globalThis);

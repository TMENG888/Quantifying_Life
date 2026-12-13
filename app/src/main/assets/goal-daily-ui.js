(function(root){
 'use strict';
 const opened=new Set(),limits=new Map(),contexts=new Map();
 function body(key){const {t,items,esc}=contexts.get(key),limit=limits.get(key)||14,days=root.GoalDaily.days(t,items,limit+1),num=root.GoalDomain.number;return `<ol>${days.slice(0,limit).map(d=>`<li><time datetime="${d.date}">${d.date}</time><span class="${d.completed?'is-completed':''}">${d.targetAmount>0?`${num(d.amount)} / ${num(d.targetAmount)} ${esc(d.targetUnit)}`:d.completed?'已完成':'未完成'}</span></li>`).join('')}</ol>${days.length>limit?`<button type="button" class="text-button full" data-routine-more="${esc(key)}" title="更多日期" data-glyph="down"><span class="action-caption">更多日期</span></button>`:''}`;}
 function history(t,items,esc,scope='task'){
  if(!t.routinePeriods?.length)return '';const key=scope+':'+t.id;contexts.set(key,{t,items,esc});
  return `<details class="routine-history" data-routine-history="${esc(key)}" ${opened.has(key)?'open':''}><summary>每日完成<span aria-hidden="true">⌄</span></summary><div data-routine-body>${opened.has(key)?body(key):''}</div></details>`;
 }
 function bind(){const current=new Set();document.querySelectorAll('[data-routine-history]').forEach(d=>{const key=d.dataset.routineHistory;current.add(key);const populate=()=>{d.querySelector('[data-routine-body]').innerHTML=body(key);};d.ontoggle=()=>{if(!d.isConnected||!contexts.has(key))return;if(d.open){opened.add(key);if(!d.querySelector('[data-routine-body]').children.length)populate();}else opened.delete(key);};d.onclick=event=>{if(!event.target.closest('[data-routine-more]'))return;opened.add(key);limits.set(key,(limits.get(key)||14)+14);populate();};});for(const key of contexts.keys())if(!current.has(key))contexts.delete(key);}
 root.GoalDailyUI={history,bind};
})(window);

(function(root){
 'use strict';
 const date=s=>typeof s==='string'&&/^\d{4}-\d{2}-\d{2}$/.test(s)&&!Number.isNaN(Date.parse(s))&&new Date(s+'T00:00:00Z').toISOString().slice(0,10)===s;
 function aggregate(records,start,end){
  if(!date(start)||!date(end)||start>end)throw Error('统计日期无效');
  const dates=[...new Set(records.filter(r=>r.type==='work'&&r.date>=start&&r.date<=end).map(r=>r.date))].sort();
  return {start,end,dates,dayCount:dates.length};
 }
 function details(m,esc){const f=m.workStatistics;if(!f?.dates?.length)return '';return '<details class="work-statistics-details"><summary>查看打卡明细 · '+esc(f.dayCount)+' 天</summary><p>统计时间：'+esc(f.computedAt.replace('T',' '))+'。同一天多条记录只计一天；历史班次按开始日期归属。后续补卡或取消打卡后，重新提问可更新统计。</p><div class="work-statistics-dates">'+f.dates.map(d=>'<time datetime="'+esc(d)+'">'+esc(d)+'</time>').join('')+'</div></details>';}
 const api={aggregate,details};if(typeof module==='object'&&module.exports)module.exports=api;else root.WorkStatistics=api;
})(typeof window==='undefined'?globalThis:window);

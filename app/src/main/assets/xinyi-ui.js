(function(root){
 'use strict';
 const node=typeof module==='object'&&module.exports,M=node?require('./meihua'):root.Meihua,D=node?require('./domain'):root.LifeDomain,R=node?require('./document-domain'):root.RecordDocument;
 let e,query='',saving=false;const esc=M.esc;
 function idFor(m){return 'xinyi-'+(m.divination.sourceMessageId||m.id);}
 function result(m){if(m?.role!=='assistant'||m.divination?.status!=='complete'||!m.text?.trim())throw Error('请等待起卦与解读全部完成后再保存');return M.cast(m.divination.time,m.divination.method);}
 function prepare(m,image){
  const r=result(m),d=m.divination,stamp=r.time.solarTime.replace(' ','T'),question=d.question.replace(/^用梅花易数起卦[：:]?/,'').trim(),title=R.draftExcerpt(question,48)||r.base.name;
  const note=['## 所问之事',d.question,'## 起卦信息',M.text(r),'## 本卦 · '+r.base.name,'《周易》卦辞：'+r.base.statement,'## 互卦 · '+r.mutual.name,'《周易》卦辞：'+r.mutual.statement,'## 变卦 · '+r.changed.name,'《周易》卦辞：'+r.changed.statement,'## 卦象',image?R.imageToken(image):'本卦：'+r.base.name+'；互卦：'+r.mutual.name+'；变卦：'+r.changed.name,'## 解卦',d.followup?'本次追问：'+d.followup:'',m.text].filter(Boolean).join('\n\n');
  return D.validate({id:idFor(m),type:'xinyi',date:stamp.slice(0,10),occurredAt:stamp,title:title+' · '+r.base.name,note,tags:['梅花易数'],durationMinutes:0,source:'meihua-confirmed',createdAt:Date.now(),images:image?[image]:[],meihuaSnapshot:{version:1,question:d.question,followup:d.followup||'',time:r.time,method:r.method,result:r,interpretation:m.text,model:m.model||'',sourceMessageId:d.sourceMessageId||m.id,confirmedAt:Date.now()}});
 }
 function diagram(r){
  const canvas=document.createElement('canvas');canvas.width=1200;canvas.height=540;const c=canvas.getContext('2d');if(!c)throw Error('卦图生成失败，请重试');
  c.fillStyle='#ffffff';c.fillRect(0,0,1200,540);c.textAlign='center';
  for(const [i,key,label] of [[0,'base','本卦'],[1,'mutual','互卦'],[2,'changed','变卦']]){
   const h=r[key],x=200+i*400;c.fillStyle='#252b27';c.font='32px sans-serif';c.fillText(label,x,60);
   for(let row=0;row<6;row++){const line=6-row,y=100+row*48;c.fillStyle=key==='base'&&line===r.moving?'#b64034':'#252b27';if((h.bits>>(line-1))&1)c.fillRect(x-130,y,260,24);else{c.fillRect(x-130,y,106,24);c.fillRect(x+24,y,106,24);}}
   c.fillStyle='#252b27';c.font='bold 36px sans-serif';c.fillText(h.name,x,450,370);
  }
  c.fillStyle='#59635b';c.font='26px sans-serif';c.fillText(r.method.label+' · '+r.movingLabel+'动',600,510);return canvas.toDataURL('image/png');
 }
 function confirmation(m){
  if(m?.role!=='assistant'||m.divination?.status!=='complete')return '';
  const saved=e.state.records.find(r=>r.id===idFor(m)&&r.type==='xinyi');
  return `<section class="meihua-save-card" aria-label="保存心易记录"><div><strong>${saved?'已保存到心易':'保存到心易'}</strong><span>${saved?esc(saved.title):'问题、三卦图与解读'}</span></div><button type="button" class="${saved?'secondary':'primary'}" ${saved?'data-xinyi-open="'+esc(saved.id)+'"':'data-xinyi-save="'+esc(m.id)+'"'} ${saving||e.state.busy?'disabled':''} data-glyph="${saved?'document':'check'}" title="${saved?'查看记录':'确认保存'}"><span class="action-caption">${saved?'查看记录':'确认保存'}</span></button></section>`;
 }
 async function save(id){
  if(saving||e.state.busy)return;const m=e.state.messages.find(x=>x.id===id&&x.sessionId===e.state.chatSession.id);if(!m)return;const r=result(m);saving=true;e.render();
  try{
   // Stable per-cast ID: a retry, another answer to the same cast or a reload
   // can never overwrite a saved note or silently create another copy.
   e.state.records=await e.api('getRecords');let saved=e.state.records.find(x=>x.id===idFor(m));
   if(!saved){const image=await e.api('storeRecordImage',{data:diagram(r),name:'本卦、互卦与变卦'});saved=await e.api('saveDocument',{record:prepare(m,image),expectedVersion:null,allowDuplicate:true});e.state.records=await e.api('getRecords');}
   e.toast('已保存到心易');return saved;
  }catch(error){
   // A bridge timeout can arrive after the transaction committed. Reconcile
   // by ID before surfacing a retry, without a second write.
   try{const records=await e.api('getRecords');if(records.some(x=>x.id===idFor(m))){e.state.records=records;e.toast('已保存到心易');return records.find(x=>x.id===idFor(m));}}catch{}
   throw error;
  }finally{saving=false;e.render();}
 }
 function card(r){let cast;try{const s=r.meihuaSnapshot;if(s?.time)cast=M.cast(s.time,s.method);}catch{}const preview=R.draftExcerpt(r.meihuaSnapshot?.question||r.note,140);return `<button type="button" class="record xinyi-record" data-record="${esc(r.id)}"><span class="record-main"><strong>${esc(r.title)}</strong><span class="record-meta">${esc(String(r.occurredAt||r.date).replace('T',' ').slice(0,16))}</span><span class="record-note">${esc(preview)}</span>${cast?`<span class="xinyi-trigrams">${[cast.base,cast.mutual,cast.changed].map(h=>`<span>${M.svg(h)}<small>${esc(h.name)}</small></span>`).join('')}</span>`:''}</span></button>`;}
 function page(){const all=e.state.records.filter(r=>r.type==='xinyi'),q=query.trim().toLowerCase(),search=root.RecordData?.search(q),rows=all.filter(r=>root.RecordData?root.RecordData.matches(r,q):!q||[r.title,r.note,...r.tags||[]].join(' ').toLowerCase().includes(q)).sort((a,b)=>String(b.occurredAt||b.date).localeCompare(String(a.occurredAt||a.date))||(b.createdAt||0)-(a.createdAt||0));return `<section class="xinyi-library" aria-label="心易记录"><header class="xinyi-heading"><h1>心易</h1><span class="xinyi-count">${all.length} 篇记录</span></header><label class="xinyi-search"><span class="sr-only">搜索心易问题与解读</span><input id="xinyi-search" type="search" placeholder="搜索问题或解读" value="${esc(query)}"></label>${root.RecordList.section('xinyi',q,rows,card,'<div class="empty"><strong>暂无心易记录</strong>在 AI 助手完成起卦与解读后，确认保存到这里。</div>')}</section>`;}
 function bind(){
  document.querySelectorAll('[data-xinyi-save]').forEach(b=>b.onclick=()=>e.safe(()=>save(b.dataset.xinyiSave)));
  document.querySelectorAll('[data-xinyi-open]').forEach(b=>b.onclick=()=>e.showRecord(b.dataset.xinyiOpen));
  const search=document.querySelector('#xinyi-search');if(search)search.oninput=()=>{query=search.value;e.render();};

 }
 const api={init:env=>{e=env;},idFor,prepare,result,diagram,confirmation,save,card,page,bind};if(node)module.exports=api;else root.XinyiUI=api;
})(typeof window!=='undefined'?window:globalThis);

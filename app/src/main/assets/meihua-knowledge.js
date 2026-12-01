(function(root){
 'use strict';const node=typeof module==='object'&&module.exports;let cached;
 function related(text){return /梅花易数|(?:解|断|起|互|本|变|错|综)卦|体用|体卦|用卦|月令旺衰/.test(String(text||''));}
 function select(index,text,{purpose='knowledge',method=''}={}){
  if(purpose!=='interpretation'&&!related(text))return null;
  const scores=index.pages.map(p=>({p,score:p.keywords.reduce((n,k)=>n+(String(text).includes(k)?Math.min(6,k.length):0),0)})),ids=[];
  const add=id=>{if(!ids.includes(id)&&index.pages.some(p=>p.id===id))ids.push(id);};
  if(purpose==='interpretation'){
   ['workflow','body-use','mutual','season','conflicts','book-interpretation'].forEach(add);
   scores.filter(x=>x.p.kind==='topic'&&x.score>0).sort((a,b)=>b.score-a.score).slice(0,1).forEach(x=>add(x.p.id));
   add(method==='image'?'directions':'methods');
  }else{
   scores.filter(x=>x.score>0).sort((a,b)=>b.score-a.score).slice(0,4).forEach(x=>add(x.p.id));
   if(!ids.length)['workflow','methods','body-use'].forEach(add);
   const first=ids.slice();for(const id of first)for(const linked of index.pages.find(p=>p.id===id).links||[])if(ids.length<7)add(linked);
   if(ids.length<8)add('conflicts');
  }
  const pages=ids.slice(0,8).map(id=>{const p=index.pages.find(p=>p.id===id);return {id:p.id,title:p.title,summary:p.text,sourceId:p.sourceId,location:p.location};});return {version:index.version,title:index.title,sources:index.sources.filter(s=>pages.some(p=>p.sourceId===s.id)),pages};
 }
 async function retrieve(text,options={}){
  if(options.purpose!=='interpretation'&&!related(text))return null;
  if(!cached)cached=node?Promise.resolve(require('./external-knowledge/meihua/index.json')):fetch('external-knowledge/meihua/index.json').then(r=>{if(!r.ok)throw Error('解卦参考库读取失败，请重试');return r.json();}).catch(error=>{cached=null;throw error;});
  return select(await cached,text,options);
 }
 function sourcesHTML(k,esc){if(!k?.pages?.length)return '';return `<details class="meihua-references"><summary>参考知识库 · ${k.pages.length} 个主题</summary><p>${k.pages.map(p=>esc(p.title)).join('、')}</p>${(k.sources||[]).map(s=>`<button type="button" class="inline-link" data-meihua-reference="${esc(s.url)}">${esc(s.title)}</button>`).join('')}<p>按已核对的来源整理；原文差异与采用口径保留在检索页。</p></details>`;}
 const api={related,select,retrieve,sourcesHTML};if(node)module.exports=api;else root.MeihuaKnowledge=api;
})(typeof window!=='undefined'?window:globalThis);

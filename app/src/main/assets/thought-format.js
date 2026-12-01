(function(root){
 'use strict';
 const node=typeof module==='object'&&module.exports,L=node?require('./document-layout'):root.DocumentLayout,F=node?require('./record-mount-domain'):root.RecordMountDomain,D=node?require('./domain'):root.LifeDomain,W=node?require('./wiki'):root.LifeWiki;
 // The extraction response is untrusted too. Only user material can become
 // source text for layout; assistant replies are never an eligible source.
 function grounded(note,sources){
  if(typeof note!=='string'||!note.trim())throw Error('随笔缺少可排版的正文');
  const raw=note.replace(/\r\n/g,'\n'),texts=sources.map(s=>s.text.replace(/\r\n/g,'\n'));
  if(texts.some(s=>s.includes(raw.trim())))return raw;
  const paragraphs=raw.split(/\n\s*\n/).map(s=>s.trim()).filter(Boolean);
  if(!paragraphs.length||paragraphs.some(p=>!texts.some(s=>s.includes(p))))throw Error('随笔中有无法对应用户原文的内容，请重新整理；本次未保存');
  return raw;
 }
 async function formatNote(source,title,{api,progress=()=>{}}){
  const groups=L.batches(L.units(source)),plans=[];
  for(let i=0;i<groups.length;i++){
   progress(`正在为随笔排版 ${i+1} / ${groups.length}…`);
   plans.push(await L.propose(req=>api('ask',req),answer=>W.parseJSON(answer.text),groups[i],title,i,groups.length,()=>progress(`正在重新整理随笔 ${i+1} / ${groups.length}…`)));
  }
  return L.compile(source,plans,title);
 }
 async function formatCandidates(records,{text='',messages=[],attachment=null,sources=[],api,progress=()=>{}}){
  if(!records.some(D.isThought))return records;
  const material=F.contentSources(text+(attachment?.text?'\n附件正文：\n'+attachment.text:''),messages,sources),out=[];
  for(const r of records){
   if(!D.isThought(r)){out.push(r);continue;}
   const source=grounded(r.note,material);
   // Short notes can legitimately keep their original structure after AI
   // review. Never fall back to unformatted text when planning fails.
   out.push({...r,note:await formatNote(source,r.title,{api,progress}),thoughtLayout:{version:1}});
  }
  return out;
 }
 async function formatMounted(record,prepared,options){
  if(!D.isThought(record)||!prepared.edits.length)return prepared;
  const edits=[];let at=0,note='';
  for(const edit of prepared.edits){
   if(edit.start!==edit.end)throw Error('随笔排版不能改写原记录');
   const text=(edit.text.match(/^\s*/)?.[0]||'')+await formatNote(edit.text.trim(),prepared.title,options)+(edit.text.match(/\s*$/)?.[0]||'');
   if(text.length>50000)throw Error('排版后的段落过长，请分段补充');
   edits.push({...edit,text});note+=(record.note||'').slice(at,edit.start)+text;at=edit.end;
  }
  note+=(record.note||'').slice(at);if(note.length>240000)throw Error('排版后的随笔过长，请分篇记录');
  return {...prepared,edits,note};
 }
 const api={grounded,formatNote,formatCandidates,formatMounted};if(node)module.exports=api;else root.ThoughtFormat=api;
})(typeof window!=='undefined'?window:globalThis);

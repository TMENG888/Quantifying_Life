(function(root){
 'use strict';
 const esc=value=>String(value??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 function entries(message){
  const byNumber=new Map(),duplicates=new Set();
  for(const c of Array.isArray(message?.knowledgeCitations)?message.knowledgeCitations:[]){
   if(!c||!Number.isSafeInteger(c.number)||c.number<1||typeof c.recordId!=='string'||!c.recordId||typeof c.blockId!=='string'||!c.blockId||typeof c.text!=='string'||!Number.isSafeInteger(c.sourceVersion)||!Number.isSafeInteger(c.start)||!Number.isSafeInteger(c.end)||c.start<0||c.end<=c.start||c.end-c.start!==c.text.length)continue;
   if(byNumber.has(c.number))duplicates.add(c.number);else byNumber.set(c.number,c);
  }
  for(const number of duplicates)byNumber.delete(number);return byNumber;
 }
 // Input is only ChatMarkdown.render output, already escaped. Transform text
 // runs, never tags/attributes or interactive/code contents. This avoids
 // creating DOM nodes for the whole transcript during each cached render.
 function mapText(html,transform){
  const protectedTags=new Set(['code','pre','a','button','script','style','textarea','svg']),stack=[];
  return String(html).split(/(<!--[\s\S]*?-->|<\/?[a-zA-Z][^>]*>)/g).map(part=>{
   if(part.startsWith('<')){const tag=/^<(\/?)\s*([a-zA-Z][\w:-]*)/.exec(part);if(tag){const name=tag[2].toLowerCase();if(protectedTags.has(name)){if(tag[1]){const at=stack.lastIndexOf(name);if(at>=0)stack.splice(at,1);}else if(!/\/\s*>$/.test(part))stack.push(name);}}return part;}
   if(stack.length)return part;
   return transform(part);
  }).join('');
 }
 function decorate(html,message){
  const citations=entries(message);if(!citations.size)return html;
  return mapText(html,part=>part.replace(/\[([1-9]\d*)\]/g,(literal,value)=>{const c=citations.get(Number(value));return c?'<button type="button" class="chat-citation-number" data-knowledge-citation="'+c.number+'" aria-label="'+esc('查看引用 '+c.number+'：'+(c.title||'记录'))+'">['+c.number+']</button>':literal;}));
 }
 function numbers(text){
  const markdown=typeof module==='object'&&module.exports?require('./chat-markdown.js'):root.ChatMarkdown,numbers=new Set();
  mapText(markdown.render(text),part=>{for(const m of part.matchAll(/\[([1-9]\d*)\]/g)){const number=Number(m[1]);if(Number.isSafeInteger(number))numbers.add(number);}return part;});return [...numbers];
 }
 function bind(container,{messages,open,safe=fn=>fn()}){
  if(!container?.querySelectorAll)return;
  for(const button of container.querySelectorAll('[data-knowledge-citation]'))button.onclick=event=>{
   event.preventDefault();event.stopPropagation();
   const messageId=button.closest('[data-message-id]')?.dataset.messageId;
   const message=(typeof messages==='function'?messages():messages||[]).find(m=>m.id===messageId);
   const citation=entries(message).get(Number(button.dataset.knowledgeCitation));
   if(citation)return safe(()=>open(citation,message,button));
  };
 }
 const api={entries,decorate,numbers,bind};if(typeof module==='object'&&module.exports)module.exports=api;else root.ChatCitations=api;
})(typeof window!=='undefined'?window:globalThis);

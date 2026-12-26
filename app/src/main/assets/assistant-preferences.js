(function(root){
 'use strict';
 let env;
 const $=id=>document.getElementById(id);
 const normalize=value=>String(value||'').normalize('NFKC').toLocaleLowerCase().replace(/[\s\p{P}]/gu,'');

 function select(items,terms){
  const keys=[...new Set((terms||[]).map(normalize).filter(key=>key.length>=2))].slice(0,8);
  return items.filter(item=>item.state==='active').map(item=>{
   const topic=normalize(item.topic),text=normalize(item.value+' '+item.scope);
   return {item,score:keys.reduce((score,key)=>score+(key===topic?3:topic.includes(key)||key.includes(topic)?2:text.includes(key)?1:0),0)};
  }).filter(row=>row.score>0).sort((a,b)=>b.score-a.score).slice(0,3)
   .map(({item})=>({topic:item.topic,value:item.value,scope:item.scope}));
 }
 async function relevant(api,terms){
  if(!terms?.length)return [];
  try{return select(await api('assistantPreferences',{command:'active'}),terms);}catch{return [];}
 }

 async function open(){
  env.editorFrame('我的偏好',`<div id="assistant-preferences">
   <div class="actions"><button type="button" class="primary" id="preference-add">新增偏好</button></div>
   <label class="field"><span>搜索偏好</span><input id="preference-search" type="search" placeholder="主题、内容或适用场景"></label>
   <div id="preference-results" aria-live="polite"><p class="hint">正在读取…</p></div>
  </div>`);
  const panel=$('assistant-preferences');
  $('preference-add').onclick=()=>edit(null);
  const items=await env.api('assistantPreferences',{command:'list'});
  if(panel!==$('assistant-preferences')||!$('editor').open)return;
  const search=$('preference-search'),results=$('preference-results');
  function render(){
   const query=normalize(search.value);
   const matching=items.filter(item=>!query||[item.topic,item.value,item.scope].some(value=>normalize(value).includes(query)));
   const esc=env.esc;
   results.innerHTML=matching.map(item=>`<section class="panel">
     <strong>${esc(item.topic)}</strong> ${item.state==='candidate'?'<small>待确认</small>':''}
     <p>${esc(item.value)}</p>
     ${item.scope?'<p class="hint">适用场景 · '+esc(item.scope)+'</p>':''}
     ${item.evidence?.length?'<details><summary>查看来源</summary><ul>'+item.evidence.map(row=>'<li>'+esc(row.date)+' · '+esc(row.quote)+'</li>').join('')+'</ul></details>':''}
     <div class="actions"><button type="button" class="secondary" data-edit-preference="${esc(item.id)}">${item.state==='candidate'?'核对并确认':'编辑'}</button>
     <button type="button" class="text-button" data-delete-preference="${esc(item.id)}">删除</button></div>
    </section>`).join('')||'<p class="hint">'+(query?'未找到匹配的偏好。':'暂无偏好。可以手动新增，也可在聊天里说「记住，我短途喜欢骑行」。')+'</p>';
   for(const button of results.querySelectorAll('[data-edit-preference]')){
    button.onclick=()=>edit(items.find(item=>item.id===button.dataset.editPreference));
   }
   for(const button of results.querySelectorAll('[data-delete-preference]')){
    button.onclick=()=>env.safe(async()=>{
     const item=items.find(item=>item.id===button.dataset.deletePreference);
     if(!await env.confirm('删除这条偏好？','删除后，这条偏好不会用于新回复。','删除'))return;
     await env.api('assistantPreferences',{command:'delete',id:item.id,version:item.version});
     if(panel===$('assistant-preferences')&&$('editor').open)await open();
    });
   }
  }
  search.oninput=render;
  render();
 }

 function edit(item){
  const esc=env.esc;
  const title=!item?'新增偏好':item.state==='candidate'?'核对偏好':'编辑偏好';
  env.editorFrame(title,`<form id="preference-form">
   <label class="field"><span>主题</span><input id="preference-topic" maxlength="40" required value="${esc(item?.topic||'')}" placeholder="如出行、饮食、作息"></label>
   <label class="field"><span>偏好内容</span><input id="preference-value" maxlength="160" required value="${esc(item?.value||'')}" placeholder="如喜欢骑行"></label>
   <label class="field"><span>适用场景（可选）</span><input id="preference-scope" maxlength="120" value="${esc(item?.scope||'')}" placeholder="如短途出行"></label>
   <div class="actions"><button type="submit" class="primary">${item?.state==='candidate'?'确认并启用':'保存'}</button><button type="button" class="secondary" id="preference-back">返回列表</button></div>
  </form>`);
  const form=$('preference-form'),submit=form.querySelector('[type=submit]');
  $('preference-back').onclick=()=>env.safe(open);
  form.onsubmit=event=>{
   event.preventDefault();
   if(submit.disabled)return;
   return env.safe(async()=>{
    submit.disabled=true;
    try{
     const values={topic:$('preference-topic').value,value:$('preference-value').value,scope:$('preference-scope').value};
     await env.api('assistantPreferences',{command:'save',id:item?.id,version:item?.version,item:values});
     if(form.isConnected&&$('editor').open)await open();
    }finally{submit.disabled=false;}
   });
  };
 }

 const api={select,relevant,open,init:provided=>{env=provided;}};
 if(typeof module==='object'&&module.exports)module.exports=api;
 else root.AssistantPreferences=api;
})(typeof window!=='undefined'?window:globalThis);

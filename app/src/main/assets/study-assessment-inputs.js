(function(root){
 'use strict';const T=root.StudyAssessmentTypes;
 function render(q,answer,esc){const a=T.readAnswer(q,answer||'');
  if(['single','multiple'].includes(q.type))return `<fieldset aria-labelledby="exam-question">${q.options.map(o=>`<label class="exam-option"><input type="${q.type==='single'?'radio':'checkbox'}" name="exam-choice" value="${esc(o.id)}" ${(q.type==='single'?a===o.id:a.includes(o.id))?'checked':''}><span>${esc(o.text)}</span></label>`).join('')}</fieldset>`;
  if(q.type==='fill')return q.blanks.map((b,i)=>`<label class="exam-input-label" for="exam-blank-${i}">${esc(b.label)}</label><input class="exam-blank" id="exam-blank-${i}" data-exam-blank="${esc(b.id)}" maxlength="1000" value="${esc(a[b.id]||'')}" autocomplete="off">`).join('');
  if(q.type==='judge')return `<fieldset aria-labelledby="exam-question" class="exam-verdict">${[['true','正确'],['false','错误']].map(([value,label])=>`<label class="exam-option"><input type="radio" name="exam-verdict" value="${value}" ${a.choice===value?'checked':''}><span>${label}</span></label>`).join('')}</fieldset><label class="exam-input-label" for="exam-answer">说明理由</label><textarea id="exam-answer" rows="5" maxlength="5500" placeholder="说明你的依据，必要时指出成立条件…">${esc(a.reason||'')}</textarea>`;
  if(q.type==='match')return q.prompts.map((p,i)=>`<label class="exam-input-label" for="exam-match-${i}">${esc(p.text)}</label><select id="exam-match-${i}" data-exam-match="${esc(p.id)}"><option value="">选择对应项</option>${q.options.map(o=>`<option value="${esc(o.id)}" ${a[p.id]===o.id?'selected':''}>${esc(o.text)}</option>`).join('')}</select>`).join('');
  if(q.type==='order')return '<p class="exam-input-label">按先后顺序点选步骤，已选步骤可以上下调整。</p><div data-exam-order></div>';
  return `<label class="exam-input-label" for="exam-answer">你的回答</label><textarea id="exam-answer" rows="7" maxlength="6000" placeholder="用自己的话回答…">${esc(a)}</textarea>`;
 }
 function bind(main,q,answer,onchange,esc){let a=T.readAnswer(q,answer||'');const emit=()=>onchange(typeof a==='string'?a:JSON.stringify(a));
  if(q.type==='single')main.querySelectorAll('[name=exam-choice]').forEach(e=>e.onchange=()=>{a=e.value;emit();});
  else if(q.type==='multiple')main.querySelectorAll('[name=exam-choice]').forEach(e=>e.onchange=()=>{a=Array.from(main.querySelectorAll('[name=exam-choice]:checked')).map(e=>e.value);emit();});
  else if(q.type==='fill')main.querySelectorAll('[data-exam-blank]').forEach(e=>e.oninput=()=>{a[e.dataset.examBlank]=e.value;emit();});
  else if(q.type==='judge'){main.querySelectorAll('[name=exam-verdict]').forEach(e=>e.onchange=()=>{a.choice=e.value;emit();});main.querySelector('#exam-answer').oninput=e=>{a.reason=e.target.value;emit();};}
  else if(q.type==='match'){
   const selects=Array.from(main.querySelectorAll('[data-exam-match]'));const sync=()=>selects.forEach(e=>Array.from(e.options).forEach(o=>o.disabled=!!o.value&&o.value!==e.value&&Object.values(a).includes(o.value)));
   selects.forEach(e=>e.onchange=()=>{a[e.dataset.examMatch]=e.value;sync();emit();});sync();
  }else if(q.type==='order'){
   const box=main.querySelector('[data-exam-order]');const paint=(focusId,focusAction)=>{
    box.innerHTML=`<ol class="exam-ordered" aria-label="已排步骤">${a.map((id,i)=>`<li><span>${i+1}. ${esc(q.options.find(o=>o.id===id).text)}</span><div><button type="button" data-order-id="${esc(id)}" data-order-action="up" aria-label="第${i+1}步上移" ${i===0?'disabled':''} title="第${i+1}步上移" data-glyph="up"><span class="action-caption">↑</span></button><button type="button" data-order-id="${esc(id)}" data-order-action="down" aria-label="第${i+1}步下移" ${i===a.length-1?'disabled':''} title="第${i+1}步下移" data-glyph="down"><span class="action-caption">↓</span></button><button type="button" data-order-id="${esc(id)}" data-order-action="remove" aria-label="移除第${i+1}步" title="移除第${i+1}步" data-glyph="close"><span class="action-caption">×</span></button></div></li>`).join('')}</ol><div class="exam-order-available" aria-label="待选步骤">${q.options.filter(o=>!a.includes(o.id)).map(o=>`<button type="button" data-order-id="${esc(o.id)}" data-order-action="add">${esc(o.text)}</button>`).join('')}</div>`;
    box.querySelectorAll('[data-order-action]').forEach(e=>e.onclick=()=>{const id=e.dataset.orderId,action=e.dataset.orderAction,i=a.indexOf(id);if(action==='add')a.push(id);else if(action==='remove')a.splice(i,1);else{const j=i+(action==='up'?-1:1);if(j>=0&&j<a.length)[a[i],a[j]]=[a[j],a[i]];}emit();paint(id,action);});
    if(focusId){const target=Array.from(box.querySelectorAll('button:not(:disabled)')).find(b=>b.dataset.orderId===focusId&&b.dataset.orderAction===focusAction)||box.querySelector('button:not(:disabled)');target?.focus({preventScroll:true});}
   };paint();
  }else main.querySelector('#exam-answer').oninput=e=>{a=e.target.value;emit();};
 }
 root.StudyAssessmentInputs={render,bind};
})(window);

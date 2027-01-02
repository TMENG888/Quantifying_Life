(function(root){
  'use strict';
  const $=id=>document.getElementById(id);
  let env,editing=null,menuMessage=null,pressTimer=0,modalityBound=false;
  function dateLabel(value){
    const timestamp=Number(value),date=new Date(timestamp);if(!Number.isFinite(timestamp)||timestamp<=0||!Number.isFinite(date.getTime()))return null;
    return {iso:date.toISOString(),text:new Intl.DateTimeFormat('zh-CN',{timeZone:'Asia/Shanghai',year:'numeric',month:'long',day:'numeric',weekday:'long',hour:'2-digit',minute:'2-digit',hourCycle:'h23'}).format(date)};
  }
  function text(message){
    if(typeof message.promptText==='string')return message.promptText;
    const value=String(message.text||'');
    return /附件文本（对话资料|\[附件：/.test(message.contextText||'')?value.replace(/\n\[附件：[^\n]*\]$/,''):value;
  }
  function close(){const dialog=$('chat-message-menu');if(!dialog?.open)return false;if(dialog.classList.contains('selecting'))root.getSelection?.().removeAllRanges();dialog.close();return true;}
  function cancel(){
    if(!editing)return false;
    if(env.state.busy||env.state.editSubmitting)return false;
    editing=null;
    paint();return true;
  }
  function paint(){
    const previous=$('chat-inline-edit');
    const row=editing&&[...document.querySelectorAll('#chat-messages [data-message-id]')].find(n=>n.dataset.messageId===editing.id);
    if(previous?.parentElement!==row){
      if(previous){const bubble=previous.parentElement.querySelector('.message-content');if(bubble)bubble.hidden=false;previous.remove();}
      if(!row){env?.resize();return;}
      const bubble=row.querySelector('.message-content');
      const form=document.createElement('form');form.id='chat-inline-edit';form.className='chat-inline-edit';
      form.innerHTML='<textarea aria-label="修改这条消息" rows="3"></textarea><div class="chat-inline-edit-actions"><button type="button" class="secondary">取消</button><button type="submit" class="primary">发送</button></div>';
      const input=form.querySelector('textarea');input.value=editing.text;
      input.oninput=()=>{if(editing)editing.text=input.value;};
      input.onkeydown=event=>{if(event.key==='Escape'){event.preventDefault();cancel();}else if(event.key==='Enter'&&!event.isComposing&&(event.ctrlKey||event.metaKey)){event.preventDefault();form.requestSubmit();}};
      form.querySelector('button').onclick=cancel;
      form.onsubmit=event=>{event.preventDefault();if(editing&&!env.state.busy&&!env.state.editSubmitting)env.safe(()=>env.send(null,{...editing,text:input.value}));};
      if(bubble){bubble.hidden=true;bubble.after(form);}else row.append(form);
    }
    const form=$('chat-inline-edit');
    form?.querySelectorAll('button, textarea').forEach(control=>control.disabled=!!(env.state.busy||env.state.editSubmitting));
    env.resize();
  }
  function edit(message){
    close();if(!message||message.role!=='user'||message.delivery||env.state.busy||env.state.editSubmitting||env.state.attachmentsLoading)return;
    if(editing&&editing.id!==message.id&&editing.text!==editing.original){env.toast('请先发送或取消当前修改');return;}
    if(editing?.id!==message.id)editing={id:message.id,session:env.state.chatSession?.id,version:message.editVersion||0,
      original:text(message),text:text(message)};
    env.remember();paint();
    const input=$('chat-inline-edit')?.querySelector('textarea');
    if(input){input.focus({preventScroll:true});input.setSelectionRange(input.value.length,input.value.length);}
  }
  async function copy(message){
    const value=text(message);
    if(typeof root.LifeNative!=='undefined')await env.api('copyText',{text:value});
    else if(navigator.clipboard?.writeText)await navigator.clipboard.writeText(value);
    else throw Error('无法访问剪贴板，请选择文本后复制');
    env.toast('已复制');
  }
  function select(message){
    const dialog=$('chat-message-menu');dialog.classList.add('selecting');dialog.style.removeProperty('top');dialog.style.removeProperty('left');
    dialog.setAttribute('aria-label','选择文本');
    dialog.innerHTML='<header><strong>选择文本</strong><button type="button" class="chat-menu-close" aria-label="关闭选择文本"><svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="m6 6 12 12M18 6 6 18"></path></svg></button></header><div class="chat-select-scroll"><div id="chat-select-text" aria-label="已发送的消息，可长按选择文字"></div></div>';
    // Android supplies selection handles and Copy; never interpret messages as HTML.
    $('chat-select-text').textContent=text(message);
    dialog.querySelector('.chat-menu-close').onclick=close;
    dialog.querySelector('.chat-menu-close').focus({preventScroll:true});
  }
  function showMenu(message,anchor){
    clearTimeout(pressTimer);if(!message||!['user','assistant'].includes(message.role))return;
    close();menuMessage=message;
    const dialog=$('chat-message-menu');dialog.classList.remove('selecting');
    dialog.setAttribute('aria-label','消息操作');
    const icons={copy:'M9 9h11v12H9zM5 15H3V3h11v2',select:'M7 4H4v16h3M17 4h3v16h-3M10 7h4M12 7v10',edit:'m4 16 11-11 4 4L8 20H4zM13 7l4 4'};
    dialog.innerHTML=[['copy','复制'],['select','选择文本'],...(message.role==='user'&&!message.delivery?[['edit','修改']]:[])].map(([action,label])=>`<button data-message-action="${action}"><svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="${icons[action]}"></path></svg><span>${label}</span></button>`).join('');
    const date=dateLabel(message.createdAt);if(date){const header=document.createElement('header'),time=document.createElement('time');header.className='chat-menu-date';time.dateTime=date.iso;time.textContent=date.text;header.appendChild(time);dialog.prepend(header);}
    dialog.showModal();
    const r=anchor.getBoundingClientRect(),w=dialog.offsetWidth,h=dialog.offsetHeight;
    dialog.style.left=Math.max(12,Math.min(innerWidth-w-12,r.right-w))+'px';dialog.style.top=Math.max(12,Math.min(innerHeight-h-12,r.bottom+8))+'px';
    dialog.querySelectorAll('[data-message-action]').forEach(b=>b.onclick=()=>env.safe(async()=>{const action=b.dataset.messageAction,m=menuMessage;if(action==='select'){select(m);return;}close();if(action==='edit')edit(m);if(action==='copy')await copy(m);}));
  }
  function bind(value){
    env=value;clearTimeout(pressTimer);
    if(!modalityBound){
      modalityBound=true;
      document.addEventListener('keydown',event=>{if(event.key==='Tab')document.documentElement.classList.add('chat-keyboard-navigation');},true);
      document.addEventListener('pointerdown',()=>document.documentElement.classList.remove('chat-keyboard-navigation'),true);
    }
    if(editing&&(editing.session!==env.state.chatSession?.id||!env.state.messages.some(m=>m.id===editing.id&&m.role==='user')))editing=null;
    const shell=document.querySelector('.chat-shell');if(!shell)return;
    if(!$('chat-message-menu')){const dialog=document.createElement('dialog');dialog.id='chat-message-menu';dialog.className='chat-message-menu';dialog.setAttribute('aria-label','消息操作');shell.appendChild(dialog);dialog.addEventListener('click',event=>{if(event.target===dialog){const r=dialog.getBoundingClientRect();if(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom)close();}});dialog.addEventListener('cancel',event=>{event.preventDefault();close();});}
    const messagesById=new Map([...env.state.messages,...(env.state.chatTail||[])].map(m=>[m.id,m]));
    const standard=document.querySelectorAll('.chat-message .message-content');
    const attachmentOnly=[...document.querySelectorAll('.chat-message.user')].filter(row=>!row.querySelector('.message-content'))
      .map(row=>row.querySelector('.chat-user-files, .chat-user-media')).filter(Boolean);
    [...standard,...attachmentOnly].forEach(bubble=>{
      const message=messagesById.get(bubble.closest('[data-message-id]').dataset.messageId);if(!message||!['user','assistant'].includes(message.role))return;
      if(bubble.__chatActionMessage===message)return;bubble.__chatActionMessage=message;
      bubble.tabIndex=0;if(message.role==='user')bubble.setAttribute('role','button');bubble.setAttribute('aria-label',message.role==='user'?'修改已发送消息；长按显示日期与更多操作':'AI回复；长按显示日期与更多操作');bubble.setAttribute('aria-haspopup','dialog');
      let start=null,suppress=false;
      const stop=()=>{clearTimeout(pressTimer);pressTimer=0;};
      const interactive=event=>event.target!==bubble&&event.target.closest('button,a,input,textarea,select,summary,form,[contenteditable=true]');
      bubble.onpointerdown=event=>{stop();suppress=false;if(event.button!==0||interactive(event))return;if(start){start=null;suppress=true;return;}start={x:event.clientX,y:event.clientY};pressTimer=setTimeout(()=>{if(start){suppress=true;showMenu(message,bubble);}},480);};
      bubble.onpointermove=event=>{if(start&&Math.hypot(event.clientX-start.x,event.clientY-start.y)>8){stop();suppress=true;start=null;}};
      bubble.onpointerup=()=>{stop();start=null;};bubble.onpointercancel=()=>{stop();start=null;suppress=true;};bubble.onlostpointercapture=stop;
      bubble.oncontextmenu=event=>{if(interactive(event))return;event.preventDefault();stop();suppress=true;showMenu(message,bubble);};
      bubble.onclick=event=>{if(suppress){event.preventDefault();suppress=false;return;}if(interactive(event)||root.getSelection?.().toString())return;if(message.role==='user')edit(message);};
      bubble.onkeydown=event=>{if(interactive(event))return;if(event.key==='Enter'||event.key===' '){event.preventDefault();if(message.role==='user')edit(message);else showMenu(message,bubble);}if(event.key==='ContextMenu'||event.shiftKey&&event.key==='F10'){event.preventDefault();showMenu(message,bubble);}};
    });paint();
  }
  root.ChatMessageActions={bind,close,cancel,text,dateLabel,active:()=>!!editing,paint,sent:()=>{editing=null;paint();}};
})(window);

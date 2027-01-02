(function(root){
 'use strict';
 // Cache only ordinary list/detail views. Maps, chat, timers and model forms
 // retain their own lifecycle, input connection and permission handling.
 const cache=new Map(),LIMIT=5,keys=['data-record','data-goal-row','data-goal-open','data-goal-progress-entry','data-record-list','data-record-entry','data-evidence-day','data-calendar-bar'];
 let current='',currentCacheable=false,animation=null,outgoing=null,outgoingAnimation=null,outgoingEntry=null,outgoingIds=[],outgoingTimer=null,pressed=null,origin=null;
 const counters={created:0,patched:0,skipped:0,restored:0};
 function key(n){if(n.nodeType!==1)return '';if(n.id)return 'id:'+n.id;for(const a of keys)if(n.hasAttribute(a))return n.tagName+':'+a+':'+n.getAttribute(a);return '';}
 function same(a,b){return a.nodeType===b.nodeType&&(a.nodeType!==1||a.tagName===b.tagName&&key(a)===key(b));}
 function patch(old,next){
  if(old.isEqualNode(next))return;
  if(old.nodeType!==1){if(old.nodeValue!==next.nodeValue)old.nodeValue=next.nodeValue;return;}
  const focused=old===document.activeElement,field=/^(INPUT|TEXTAREA|SELECT)$/.test(old.tagName),open=old.tagName==='DETAILS'&&old.open&&!old.id;
  for(const a of [...old.attributes])if(!next.hasAttribute(a.name)&&!['data-ui-pressed','data-ui-exiting'].includes(a.name)&&!(a.name==='aria-busy'&&old.hasAttribute('data-ui-exiting'))&&!(a.name==='open'&&open))old.removeAttribute(a.name);
  for(const a of [...next.attributes])if(!(focused&&field&&a.name==='value')&&old.getAttribute(a.name)!==a.value)old.setAttribute(a.name,a.value);
  // Focused text is owned by the user/IME until a deliberate input handler
  // changes it. Never replace the input node or write its value during polling.
  if(old.tagName!=='TEXTAREA'&&old.tagName!=='INPUT')children(old,next);
  if(field&&!focused){if(old.value!==next.value)old.value=next.value;if(old.tagName==='INPUT')old.checked=next.checked;}
 }
 function children(parent,next){
  const keyed=new Map([...parent.childNodes].map(n=>[key(n),n]).filter(([k])=>k));
  let cursor=parent.firstChild;
  for(const desired of [...next.childNodes]){
   let actual=key(desired)?keyed.get(key(desired)):null;
   if(actual&&!same(actual,desired))actual=null;
   if(!actual&&cursor&&same(cursor,desired))actual=cursor;
   if(actual){if(actual!==cursor)parent.insertBefore(actual,cursor);patch(actual,desired);cursor=actual.nextSibling;}
   else{actual=desired.cloneNode(true);parent.insertBefore(actual,cursor);}
  }
  while(cursor){const nextNode=cursor.nextSibling;parent.removeChild(cursor);cursor=nextNode;}
 }
 function releaseOutgoing(){if(outgoingTimer!==null){clearTimeout(outgoingTimer);outgoingTimer=null;}const shell=outgoing,entry=outgoingEntry;outgoing=null;outgoingEntry=null;outgoingAnimation?.cancel();outgoingAnimation=null;if(shell&&entry){while(shell.firstChild)entry.nodes.append(shell.firstChild);}for(const [el,id]of outgoingIds)el.id=id;outgoingIds=[];shell?.remove();}
 function stop(){animation?.cancel();animation=null;releaseOutgoing();}
 function snapshot(main){
  if(!currentCacheable||!current||current.startsWith('chat')||!main.firstChild||root.ViewMotion?.reduced()||!main.animate||main.contains(document.activeElement)&&/INPUT|TEXTAREA|SELECT/.test(document.activeElement.tagName))return null;
  const rect=main.getBoundingClientRect();if(rect.width<=0||rect.height<=0)return null;
  const shell=document.createElement(main.tagName);shell.className=main.className;shell.setAttribute('aria-hidden','true');shell.inert=true;shell.classList.add('view-outgoing');const css=root.getComputedStyle(main);
  Object.assign(shell.style,{position:'fixed',left:rect.left+'px',top:rect.top+'px',width:rect.width+'px',height:Math.min(rect.height,root.innerHeight-rect.top)+'px',minHeight:'0',margin:'0',padding:css.padding,overflow:'hidden',pointerEvents:'none',zIndex:'6',background:css.backgroundColor==='rgba(0, 0, 0, 0)'?'var(--bg)':css.backgroundColor});return shell;
 }
 function enter(main,direction){
  if(!main.animate||root.document.hidden||root.matchMedia?.('(prefers-reduced-motion: reduce)').matches){releaseOutgoing();return;}
  // A full-width page cannot translate sideways without extending document scroll bounds.
  // Crossfade retained pages instead; inner row motion remains independently animated.
  animation=main.animate([{opacity:.25},{opacity:1}],{duration:200,easing:'ease-out'});
  if(outgoing){document.body.append(outgoing);outgoingAnimation=outgoing.animate([{opacity:1},{opacity:0}],{duration:180,easing:'ease-out'});const shell=outgoing;outgoingAnimation.onfinish=()=>{if(outgoing===shell)releaseOutgoing();};outgoingTimer=setTimeout(()=>{if(outgoing===shell)releaseOutgoing();},320);}
  animation.onfinish=()=>{animation=null;};
 }
 function render(main,html,view,options={}){
  const changed=current!==view,oldY=options.previousScroll?.y??root.scrollY,oldX=options.previousScroll?.x??root.scrollX;
  let cached=cache.get(view),entry=cache.get(current);
  const positions=!changed&&entry?.html!==html&&options.motion!==false&&options.cache&&options.transition!=='none'?root.ViewMotion?.capture(main):null;
  if(changed){
   root.ViewMotion?.stop('layout');root.ViewMotion?.stop('exit');
   stop();clearPress();if(options.motion!==false)outgoing=snapshot(main);
   if(currentCacheable){entry=entry||{};entry.x=oldX;entry.y=oldY;entry.nodes=document.createDocumentFragment();if(outgoing){outgoingEntry=entry;outgoingIds=[...main.querySelectorAll('[id]')].map(el=>[el,el.id]);for(const [el]of outgoingIds)el.removeAttribute('id');}while(main.firstChild)(outgoing||entry.nodes).append(main.firstChild);cache.delete(current);cache.set(current,entry);}
   else main.textContent='';
   if(cached?.nodes){main.append(cached.nodes);counters.restored++;}else cached=null;
  }
  if(!changed&&options.replace)main.textContent='';
  const fresh=!main.firstChild;let updated=false;
  if(fresh){main.innerHTML=html;counters.created++;}
  else if(cached?.html===html||!changed&&entry?.html===html)counters.skipped++;
  else{const template=document.createElement('template');template.innerHTML=html;children(main,template.content);counters.patched++;updated=true;}
  current=view;currentCacheable=!!options.cache;
  cache.delete(view);cache.set(view,{html,x:changed?cached?.x||0:oldX,y:changed?cached?.y||0:oldY});
  while(cache.size>LIMIT){const oldest=cache.keys().next().value;cache.delete(oldest);}
  // Retained inputs keep their caret naturally. Even setting the same range
  // can commit/cancel Android IME composition, so polling never touches it.
  const x=changed?cached?.x||0:oldX,y=changed?cached?.y||0:oldY;
  if(root.scrollX!==x||root.scrollY!==y)root.scrollTo({left:x,top:y,behavior:'instant'});
  if(changed&&options.motion!==false)enter(main,options.direction);
  else if((updated||fresh)&&positions)root.ViewMotion?.play(main,positions);
  return {changed,fresh,updated,restored:!!cached};
 }
 function clearPress(){if(pressed)pressed.removeAttribute('data-ui-pressed');pressed=null;origin=null;}
 function init(){
  document.documentElement.dataset.inputMode='pointer';
  document.addEventListener('keydown',event=>{if(['Tab','ArrowUp','ArrowDown','ArrowLeft','ArrowRight'].includes(event.key)){clearPress();document.documentElement.dataset.inputMode='keyboard';}},true);
  document.addEventListener('pointerdown',event=>{
   clearPress();document.documentElement.dataset.inputMode='pointer';
   if(event.isPrimary===false||event.button>0)return;
   const button=event.target.closest('button,a,summary,[role="button"]');
   if(!button||button.disabled||button.getAttribute('aria-disabled')==='true'||event.target.closest('input,textarea,[contenteditable="true"]'))return;
   pressed=button;origin={id:event.pointerId,x:event.clientX,y:event.clientY};pressed.setAttribute('data-ui-pressed','');
  },{capture:true,passive:true});
  document.addEventListener('pointermove',event=>{if(origin&&(origin.id!==event.pointerId||Math.hypot(event.clientX-origin.x,event.clientY-origin.y)>10))clearPress();},{capture:true,passive:true});
  for(const type of ['pointerup','pointercancel','lostpointercapture'])document.addEventListener(type,clearPress,{capture:true,passive:true});
  document.addEventListener('visibilitychange',()=>{if(document.hidden){clearPress();stop();root.ViewMotion?.stop();}});
 }
 root.ViewRuntime={init,render,clearPress,stats:()=>({...counters,cached:cache.size}),stop};
})(window);

(function(root){
 'use strict';
 function target(progress,velocity){return velocity>.45?1:velocity<-.45?0:progress>=.42?1:0;}
 function create({surface,dialog,panel,scrim,canOpen,prepare,closed}){
  let p=0,v=0,frame=0,last=0,goal=0,drag=null,width=1,disposed=false,suppress=false;
  const reduced=()=>root.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  const now=()=>root.performance.now(),clamp=n=>Math.max(0,Math.min(1,n));
  // Capture listeners also receive events from top-layer dialogs. The chat
  // surface may stay mounted underneath a reader, but it no longer owns input.
  function available(){return !disposed&&surface.isConnected&&document.body.classList.contains('chat-mode')&&!Array.from(document.querySelectorAll('dialog[open]')).some(node=>node!==dialog);}
  function reset(){stop();drag=null;suppress=false;p=goal=v=0;delete dialog.dataset.dragging;paint();if(dialog.open)dialog.close();}
  function paint(){const x=clamp(p)*width;panel.style.transform=`translate3d(${x-width}px,0,0)`;surface.style.setProperty('--chat-drawer-shift',x+'px');surface.style.setProperty('--chat-drawer-roundness',(clamp(p)*18)+'px');dialog.dataset.drawerProgress=clamp(p).toFixed(4);}
  function stop(){if(frame)root.cancelAnimationFrame(frame);frame=0;last=0;}
  function finish(){p=goal;v=0;paint();if(!goal&&dialog.open){dialog.close();closed?.();}}
  function step(time){frame=0;if(disposed||!surface.isConnected){dispose();return;}if(!available()){reset();return;}const dt=Math.min(.032,Math.max(.001,last?(time-last)/1000:1/60));last=time;v+=(320*(goal-p)-34*v)*dt;p+=v*dt;paint();if(Math.abs(goal-p)<.001&&Math.abs(v)<.012){finish();return;}frame=root.requestAnimationFrame(step);}
  function settle(to,velocity=0){stop();goal=to;v=velocity;if(reduced()){finish();return;}frame=root.requestAnimationFrame(step);}
  function reveal(){if(!available())return false;if(dialog.open)return true;if(!canOpen())return false;prepare();goal=1;width=panel.getBoundingClientRect().width||Math.min(innerWidth*.86,360);paint();dialog.showModal();width=panel.getBoundingClientRect().width;paint();return true;}
  function open(){if(disposed||!reveal())return false;settle(1);return true;}
  function close(){if(!dialog.open)return false;drag=null;settle(0);return true;}
  function down(event){
   if(!available()||drag||event.isPrimary===false||event.button!==0)return;
   if(!(dialog.open?dialog:surface).contains(event.target))return;
   if(event.target.closest('input,textarea,select,[contenteditable=true],pre,.table-scroll,[data-map-preview],[data-route-nav],.composer,.chat-toolbar button,.drawer-top,.drawer-footer,#drawer-new,#drawer-manage,[data-delete-session]')||String(root.getSelection?.()||''))return;
   if(!dialog.open&&(event.clientX<12||!canOpen()))return;
   suppress=false;drag={id:event.pointerId,x:event.clientX,y:event.clientY,at:now(),sampleX:event.clientX,sampleTime:now(),velocity:0,base:p,active:false};
  }
  function move(event){
   if(!drag||event.pointerId!==drag.id)return;
   if(!available()){reset();return;}
   const dx=event.clientX-drag.x,dy=event.clientY-drag.y,time=now();
   if(!drag.active){if(Math.abs(dy)>10&&Math.abs(dy)>=Math.abs(dx)){drag=null;return;}if(Math.abs(dx)<10||Math.abs(dx)<Math.abs(dy)*1.25)return;if(!dialog.open&&dx<=0){drag=null;return;}if(!reveal()){drag=null;return;}stop();drag.base=p;drag.active=true;dialog.dataset.dragging='true';}
   event.preventDefault();
   const dt=time-drag.sampleTime;if(dt>0){drag.velocity=dt>90?0:(event.clientX-drag.sampleX)/dt;drag.sampleX=event.clientX;drag.sampleTime=time;}
   p=clamp(drag.base+dx/width);v=0;paint();
  }
  function up(event){if(!drag||event.pointerId!==drag.id)return;if(!available()){reset();return;}const d=drag;drag=null;delete dialog.dataset.dragging;if(!d.active)return;event.preventDefault();suppress=true;const speed=now()-d.sampleTime>90?0:d.velocity;settle(target(p,speed),speed*1000/width);}
  function cancel(event){if(!drag||event.pointerId!==drag.id)return;const active=drag.active;drag=null;delete dialog.dataset.dragging;if(active)settle(p>=.42?1:0);}
  function click(event){if(!available()){suppress=false;return;}if(!suppress||event.detail===0)return;suppress=false;event.preventDefault();event.stopImmediatePropagation();}
  function escape(event){event.preventDefault();close();}
  function resized(){if(disposed||!dialog.open)return;width=panel.getBoundingClientRect().width;drag=null;delete dialog.dataset.dragging;paint();settle(goal);}
  function dispose(){if(disposed)return;disposed=true;stop();drag=null;for(const [name,fn] of listeners)document.removeEventListener(name,fn,true);dialog.removeEventListener('cancel',escape);root.removeEventListener('resize',resized);if(dialog.open)dialog.close();surface.style.removeProperty('--chat-drawer-shift');surface.style.removeProperty('--chat-drawer-roundness');}
  const listeners=[['pointerdown',down],['pointermove',move],['pointerup',up],['pointercancel',cancel],['click',click]];
  for(const [name,fn] of listeners)document.addEventListener(name,fn,{capture:true,passive:false});
  dialog.addEventListener('cancel',escape);root.addEventListener('resize',resized);scrim.onclick=close;
  return {open,close,dispose,isOpen:()=>dialog.open};
 }
 const api={target,create};if(typeof module==='object'&&module.exports)module.exports=api;else root.ChatDrawer=api;
})(typeof window!=='undefined'?window:globalThis);

const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const {target}=require('../app/src/main/assets/chat-drawer.js');
function harness(reduced=false){
 let time=0,frameId=0,prepared=0,closed=0,overlay=false;const frames=new Map(),listeners=new Map(),styles={};
 const surface={isConnected:true,style:{setProperty:(k,v)=>styles[k]=v,removeProperty:k=>delete styles[k]}},panel={style:{},getBoundingClientRect:()=>({width:320})},scrim={style:{}},dialog={open:false,dataset:{},showModal(){this.open=true},close(){this.open=false},addEventListener(){},removeEventListener(){}};
 surface.contains=dialog.contains=node=>!node.outside;
 const document={querySelectorAll:()=>overlay?[{}]:[],body:{classList:{contains:()=>true}},addEventListener:(n,fn)=>listeners.set(n,fn),removeEventListener:n=>listeners.delete(n)};
 const window={performance:{now:()=>time},getSelection:()=>'',matchMedia:()=>({matches:reduced}),addEventListener(){},removeEventListener(){},requestAnimationFrame:fn=>{frames.set(++frameId,fn);return frameId},cancelAnimationFrame:id=>frames.delete(id)};
 vm.runInNewContext(fs.readFileSync(require.resolve('../app/src/main/assets/chat-drawer.js'),'utf8'),{window,document,innerWidth:400});
 const ui=window.ChatDrawer.create({surface,dialog,panel,scrim,canOpen:()=>true,prepare:()=>prepared++,closed:()=>closed++});
 const tick=(dt=16)=>{time+=dt;const batch=[...frames.values()];frames.clear();batch.forEach(fn=>fn(time))},flush=()=>{for(let i=0;frames.size&&i<200;i++)tick();assert.equal(frames.size,0)};
 const event=(name,x,y=200,excluded=false,outside=false)=>{time+=20;let prevented=false;listeners.get(name)?.({button:0,pointerId:1,isPrimary:true,clientX:x,clientY:y,target:{outside,closest:selectors=>typeof excluded==='string'?selectors.split(',').includes(excluded):excluded},preventDefault(){prevented=true},stopImmediatePropagation(){},detail:1});return prevented};
 return {ui,dialog,panel,scrim,styles,event,tick,flush,frames,listeners,set overlay(value){overlay=value},get prepared(){return prepared},get closed(){return closed},get progress(){return +dialog.dataset.drawerProgress}};
}

test('reader and other modal overlays cannot open history by gesture or button',()=>{const h=harness();h.overlay=true;h.event('pointerdown',30);assert.equal(h.event('pointermove',280),false);h.event('pointerup',280);assert.equal(h.ui.open(),false);assert.equal(h.prepared,0);assert.equal(h.dialog.open,false);h.overlay=false;assert.equal(h.ui.open(),true);h.flush();assert.equal(h.progress,1)});
test('events outside the mounted chat surface never start a drawer gesture',()=>{const h=harness();h.event('pointerdown',30,200,false,true);h.event('pointermove',280);h.event('pointerup',280);assert.equal(h.prepared,0);assert.equal(h.dialog.open,false)});
test('a long press and right drag starting on a map or navigation button cannot reveal history',()=>{
 for(const element of ['[data-map-preview]','[data-route-nav]']){
  const h=harness();h.event('pointerdown',30,200,element);h.tick(600);
  assert.equal(h.event('pointermove',270),false);h.event('pointerup',270);
  assert.equal(h.prepared,0);assert.equal(h.dialog.open,false);
  h.event('pointerdown',30);h.event('pointermove',270);h.event('pointerup',270);h.flush();
  assert.equal(h.progress,1);
 }
});
test('an overlay appearing during drag or animation cancels background motion without stealing focus',()=>{for(const phase of ['pending','drag','spring']){const h=harness();h.event('pointerdown',30);if(phase!=='pending')h.event('pointermove',180);if(phase==='spring')h.event('pointerup',180);h.overlay=true;if(phase==='spring')h.tick();else h.event('pointermove',250);h.event('pointerup',250);h.flush();assert.equal(h.dialog.open,false);assert.equal(h.progress,0);assert.equal(h.closed,0);assert.equal(h.event('click',250),false);h.overlay=false;h.ui.open();h.flush();assert.equal(h.progress,1)}});
test('release uses distance after a pause, but a quick flick follows its direction',()=>{assert.equal(target(.3,0),0);assert.equal(target(.6,0),1);assert.equal(target(.1,.6),1);assert.equal(target(.8,-.6),0)});
test('menu open and close pass through intermediate frames and finish exactly',()=>{const h=harness();h.ui.open();assert.equal(h.prepared,1);assert.equal(h.progress,0);h.tick();assert.ok(h.progress>0&&h.progress<1);h.flush();assert.equal(h.progress,1);h.ui.close();h.tick();assert.ok(h.progress>0&&h.progress<1);assert.equal(h.dialog.open,true);h.flush();assert.equal(h.progress,0);assert.equal(h.dialog.open,false);assert.equal(h.closed,1)});
test('drag tracks the pointer and remains still while the finger is held',()=>{const h=harness();h.event('pointerdown',30);h.event('pointermove',150);assert.equal(h.dialog.open,true);assert.equal(h.progress,.375);h.tick(350);assert.equal(h.progress,.375);assert.equal(h.frames.size,0);h.event('pointerup',150);h.flush();assert.equal(h.dialog.open,false)});
test('left swipe closes from the current open position and suppresses accidental row activation',()=>{const h=harness();h.ui.open();h.flush();h.event('pointerdown',280);h.event('pointermove',60);assert.ok(h.progress>.2&&h.progress<.4);h.tick(160);h.event('pointerup',60);assert.equal(h.event('click',60),true);h.flush();assert.equal(h.dialog.open,false)});
test('vertical scrolling, text entry and system edge do not start history drag',()=>{for(const mode of ['vertical','input','edge']){const h=harness();h.event('pointerdown',mode==='edge'?4:30,200,mode==='input');h.event('pointermove',mode==='edge'?180:35,mode==='vertical'?300:200);assert.equal(h.dialog.open,false);assert.equal(h.prepared,0)}});
test('cancelled gesture settles safely; reduced motion skips the spring only',()=>{const h=harness(true);h.ui.open();assert.equal(h.progress,1);h.event('pointerdown',280);h.event('pointermove',40);h.event('pointercancel',40);assert.equal(h.dialog.open,false);assert.equal(h.progress,0);assert.equal(h.frames.size,0)});
test('interrupted opening continues from its displayed position and disposal stops all work',()=>{const h=harness();h.ui.open();h.tick();const before=h.progress;h.event('pointerdown',40);h.event('pointermove',80);assert.ok(Math.abs(h.progress-before-.125)<.001);h.ui.dispose();assert.equal(h.frames.size,0);assert.equal(h.listeners.size,0);assert.equal(h.dialog.open,false);assert.deepEqual(h.styles,{})});

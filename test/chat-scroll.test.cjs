const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
function harness(){
 const frames=[],cancelled=new Set(),events=[],windowEvents={},nativeCalls=[],observers=[],state={chatSession:{id:'one'},busy:false},classes=new Set(['chat-mode']);let nodes={},frameId=0;
 const doc={activeElement:null,body:{style:{removeProperty(){},setProperty(){}},classList:{contains:x=>classes.has(x),remove:x=>classes.delete(x),toggle:(x,on)=>on?classes.add(x):classes.delete(x)}},getElementById:id=>nodes[id]||(nodes[id]=node(id)),querySelector:sel=>nodes[sel]||(nodes[sel]=node(sel)),querySelectorAll:()=>[]};
 function node(id){let top=0;const listeners={};const n={id,isConnected:true,querySelector:sel=>doc.querySelector(id+' '+sel),getBoundingClientRect:()=>({left:0,right:400,top:['.chat-shell','.chat-surface'].includes(id)?0:650,bottom:800,width:400,height:id==='.chat-shell'?800:150}),value:'',selectionStart:0,selectionEnd:0,scrollHeight:id==='chat-scroll'?4000:44,clientHeight:500,offsetHeight:70,style:{},classList:{},addEventListener:(type,fn)=>{(listeners[type]||(listeners[type]=[])).push(fn);},setAttribute(){},setSelectionRange(){},focus(){doc.activeElement=n;n.onfocus?.();},emit(type){for(const fn of listeners[type]||[])fn({currentTarget:n});},scrollTo({top:v}){n.scrollTop=v;events.push(()=>n.emit('scroll'));}};Object.defineProperty(n,'scrollTop',{get:()=>top,set:v=>{top=Math.max(0,Math.min(v,Math.max(0,n.scrollHeight-n.clientHeight)));}});return n;}
 const raf=fn=>{const id=++frameId;frames.push({id,fn});return id;};
 const window={getComputedStyle:()=>({lineHeight:"27.2px",paddingTop:"8px",paddingBottom:"8px"}),requestAnimationFrame:raf,cancelAnimationFrame:id=>cancelled.add(id),LifeNative:{chatViewport:a=>nativeCalls.push(a)},ResizeObserver:class{constructor(fn){observers.push(fn);}observe(){}disconnect(){}},ChatDrawer:{create:()=>({dispose(){},isOpen(){return false;},close(){},open(){}})},addEventListener:(name,fn)=>windowEvents[name]=fn};const context={window,document:doc,innerHeight:800,requestAnimationFrame:raf};vm.runInNewContext(fs.readFileSync(__dirname+'/../app/src/main/assets/chat-ui.js','utf8'),context);const ui=window.ChatUI;ui.init({state});
 const box=()=>doc.getElementById('chat-scroll'),frame=()=>{const list=frames.splice(0);for(const {id,fn} of list)if(!cancelled.has(id))fn();},scrollEvents=()=>{const list=events.splice(0);for(const fn of list)fn();};
 function replace(height=4000){for(const n of Object.values(nodes))n.isConnected=false;nodes={};box().scrollHeight=height;ui.bind();}
 ui.bind();frame();scrollEvents();return {ui,state,box,frame,scrollEvents,replace,resize:()=>windowEvents.resize(),doc,nativeCalls,composerResize:()=>observers.at(-1)()};
}
test('queued scroll from a removed container cannot reset a newly rendered chat to the top',()=>{const h=harness(),old=h.box();assert.equal(old.scrollTop,3500);h.ui.sent();h.ui.remember();h.replace(4300);h.scrollEvents();h.frame();assert.equal(h.box().scrollTop,3800);assert.equal(h.doc.getElementById('chat-bottom').hidden,true);});
test('reply appended after send continues at the latest end, even when sending from old history',()=>{const h=harness();h.box().scrollTop=300;h.box().emit('scroll');h.ui.sent();h.ui.remember();h.replace(4500);h.scrollEvents();h.frame();h.ui.remember();h.replace(8000);h.scrollEvents();h.frame();assert.equal(h.box().scrollTop,7500);});
test('actively reading earlier content during a request preserves its position when the reply renders',()=>{const h=harness();h.box().scrollTop=540;h.box().emit('scroll');h.ui.remember();h.replace(10000);h.scrollEvents();h.frame();assert.equal(h.box().scrollTop,540);assert.equal(h.doc.getElementById('chat-bottom').hidden,false);});
test('repeated renders before animation frame retain follow state and discard stale callbacks',()=>{const h=harness();h.ui.remember();h.replace(4300);const obsolete=h.box();h.ui.remember();h.replace(4700);h.scrollEvents();h.frame();assert.equal(obsolete.scrollTop,0);assert.equal(h.box().scrollTop,4200);});
test('keyboard viewport resizing follows bottom only if not reading historical content',()=>{const h=harness();h.box().clientHeight=300;h.resize();h.frame();assert.equal(h.box().scrollTop,3700);h.box().scrollTop=500;h.box().emit('scroll');h.box().clientHeight=250;h.resize();h.frame();assert.equal(h.box().scrollTop,500);});
test('jump to latest restores follow state and preserves draft text',()=>{const h=harness();h.doc.getElementById('chat-input').value='保留草稿';h.box().scrollTop=300;h.box().emit('scroll');h.doc.getElementById('chat-bottom').onclick();h.scrollEvents();h.ui.remember();h.replace(6000);h.frame();assert.equal(h.doc.getElementById('chat-input').value,'保留草稿');assert.equal(h.box().scrollTop,5500);});

test('send settles the native viewport after multiline collapse without losing a subsequent composing draft',()=>{
 const h=harness(),input=h.doc.getElementById('chat-input');h.doc.activeElement=input;input.value='长文\n'.repeat(80);input.scrollTop=2000;
 h.ui.sent();assert.equal(input.value,'');assert.equal(input.scrollTop,0);
 const before=h.nativeCalls.length;input.value='下一轮组合文字';h.composerResize();h.composerResize();input.oncompositionend();
 assert.equal(h.nativeCalls.length,before);h.frame();assert.deepEqual(h.nativeCalls.slice(before),[true]);
 assert.equal(h.doc.activeElement,input);assert.equal(input.value,'下一轮组合文字');
 h.frame();assert.equal(h.nativeCalls.length,before+1);
});

test('composer size changes keep the historical reading position and are cancelled on leaving chat',()=>{
 const h=harness();h.box().scrollTop=345;h.box().emit('scroll');h.composerResize();h.frame();assert.equal(h.box().scrollTop,345);
 h.composerResize();h.ui.leave();const count=h.nativeCalls.length;h.frame();assert.equal(h.nativeCalls.length,count);assert.equal(h.nativeCalls.at(-1),false);
});

test('rapid typing, composition and resize notifications share one viewport pass per frame',()=>{
 const h=harness(),input=h.doc.getElementById('chat-input'),before=h.nativeCalls.length;
 for(let i=0;i<30;i++){input.value='组合输入'.repeat(i+1);input.oninput();h.resize();h.composerResize();}
 input.oncompositionend();assert.equal(h.nativeCalls.length,before);h.frame();assert.equal(h.nativeCalls.length,before+1);
 assert.equal(input.value,'组合输入'.repeat(30));h.frame();assert.equal(h.nativeCalls.length,before+1);
});

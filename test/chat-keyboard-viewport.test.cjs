const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
function fixture(native){
 const events={},visualEvents={},documentEvents={},classes=new Set(['chat-mode']),rootClasses=new Set(),style=new Map(),nativeCalls=[];
 const input={id:'chat-input',value:'中文草稿',style:{},scrollHeight:44},box={isConnected:true,scrollTop:200,clientHeight:400,scrollHeight:2000,scrollTo({top}){this.scrollTop=top;}};
 const button={style:{}},composer={getBoundingClientRect:()=>({top:400})},surface={getBoundingClientRect:()=>({bottom:480}),querySelector:()=>composer},send={};
 const body={style:{setProperty:(k,v)=>style.set(k,v),removeProperty:k=>style.delete(k)},classList:{contains:k=>classes.has(k),toggle:(k,v)=>v?classes.add(k):classes.delete(k),remove:(...ks)=>ks.forEach(k=>classes.delete(k))}};
 const document={body,documentElement:{classList:{toggle:(k,v)=>v?rootClasses.add(k):rootClasses.delete(k),remove:k=>rootClasses.delete(k)}},addEventListener:(n,f)=>documentEvents[n]=f,activeElement:input,getElementById:id=>({'chat-input':input,'chat-scroll':box,'chat-bottom':button}[id]),querySelector:s=>s==='.chat-send'?send:surface};
 const window={__lifeViewport:native,visualViewport:{height:480,offsetTop:0,addEventListener:(n,f)=>visualEvents[n]=f},addEventListener:(n,f)=>events[n]=f,scrollY:0,scrollTo(){this.scrollY=0;}};
 if(native)window.LifeNative={chatViewport:active=>nativeCalls.push(active)};
 const ctx={window,document,innerHeight:480};vm.runInNewContext(fs.readFileSync(__dirname+'/../app/src/main/assets/chat-ui.js','utf8'),ctx);window.ChatUI.init({state:{busy:false,chatSession:{id:''}}});
 return {window,ctx,input,box,style,classes,rootClasses,nativeCalls,documentEvents,resize:()=>events.resize({type:'resize'}),host:()=>events.lifeviewportchange({type:'lifeviewportchange'}),visual:()=>visualEvents.resize({type:'resize'})};
}
test('Android uses native content box even when visual viewport is temporarily smaller',()=>{
 const h=fixture({resizesContent:true,keyboard:true});h.window.visualViewport.height=350;h.style.set('--chat-visible-height','350px');h.visual();
 assert.equal(h.classes.has('chat-native-viewport'),true);assert.equal(h.classes.has('chat-keyboard'),true);assert.equal(h.style.has('--chat-visible-height'),false);
});
test('IME visibility comes from system insets even if current focus is on an attachment button',()=>{
 const h=fixture({resizesContent:true,keyboard:true});h.host();h.ctx.document.activeElement={id:'attach'};h.window.__lifeViewport.keyboard=false;h.host();
 assert.equal(h.classes.has('chat-keyboard'),false);assert.equal(h.style.has('--chat-visible-height'),false);
});
test('stale visual viewport cannot leave a gap on closing keyboard or returning to app',()=>{
 const h=fixture({resizesContent:true,keyboard:true});h.host();h.ctx.innerHeight=800;h.window.__lifeViewport.keyboard=false;h.window.visualViewport.height=330;h.host();h.visual();
 assert.equal(h.classes.has('chat-keyboard'),false);assert.equal(h.style.has('--chat-visible-height'),false);
});
test('viewport changes preserve the textarea, composition draft and historical reading position',()=>{
 const h=fixture({resizesContent:true,keyboard:true}),input=h.input;h.window.ChatUI.remember();for(let i=0;i<8;i++){h.window.visualViewport.height=350+i*5;h.visual();h.host();}
 assert.equal(h.input,input);assert.equal(input.value,'中文草稿');assert.equal(h.ctx.document.activeElement,input);assert.equal(h.box.scrollTop,200);
});
test('browser overlay keyboard retains visual viewport fallback without native host',()=>{
 const h=fixture();h.ctx.innerHeight=800;h.resize();assert.equal(h.style.get('--chat-visible-height'),'480px');assert.equal(h.classes.has('chat-keyboard'),true);
 h.window.visualViewport.height=800;h.resize();assert.equal(h.classes.has('chat-keyboard'),false);
});
test('browser resize uses current orientation rather than an old maximum height',()=>{
 const h=fixture();h.ctx.innerHeight=900;h.window.visualViewport.height=900;h.resize();h.ctx.innerHeight=480;h.window.visualViewport.height=480;h.resize();assert.equal(h.classes.has('chat-keyboard'),false);
});
test('leaving chat clears layout flags and height override',()=>{
 const h=fixture({resizesContent:true,keyboard:true});h.host();h.window.ChatUI.leave();assert.equal(h.classes.has('chat-keyboard'),false);assert.equal(h.classes.has('chat-native-viewport'),false);assert.equal(h.style.has('--chat-visible-height'),false);
});
test('resume uses measured native size while both CSS viewports are stale',()=>{
 const h=fixture({resizesContent:true,keyboard:true,width:1080,height:1395});h.window.innerWidth=360;h.ctx.innerHeight=728;h.window.visualViewport.height=728;h.host();assert.equal(h.style.get('--chat-visible-height'),'465px');
 h.window.__lifeViewport.height=2184;h.window.__lifeViewport.keyboard=false;h.ctx.innerHeight=465;h.host();assert.equal(h.style.get('--chat-visible-height'),'728px');
});

test('focus and resume request current native bounds; native acknowledgement does not loop',()=>{
 const h=fixture({resizesContent:true,keyboard:false,width:1080,height:2184});
 h.documentEvents.focusin({type:'focusin'});h.resize();assert.deepEqual(h.nativeCalls,[true,true]);assert.equal(h.rootClasses.has('chat-viewport'),true);
 h.host();h.host();assert.deepEqual(h.nativeCalls,[true,true]);
 h.window.ChatUI.leave();assert.equal(h.nativeCalls.at(-1),false);assert.equal(h.rootClasses.has('chat-viewport'),false);
});

test('opening an editor releases native page pinning, closing it restores chat without touching the draft',()=>{
 const h=fixture({resizesContent:true,keyboard:false});h.resize();h.classes.add('document-open');h.documentEvents.focusin({type:'focusin'});
 assert.equal(h.nativeCalls.at(-1),false);assert.equal(h.rootClasses.has('chat-viewport'),false);
 h.classes.delete('document-open');h.documentEvents.visibilitychange();assert.equal(h.nativeCalls.at(-1),true);assert.equal(h.rootClasses.has('chat-viewport'),true);assert.equal(h.input.value,'中文草稿');
});

test('IME caret reveal cannot retain a nested chrome pan, transcript and editor scrolling stay independent',()=>{
 const h=fixture({resizesContent:true,keyboard:true}),chrome={scrollTop:160,scrollLeft:8,matches:()=>true},transcript={scrollTop:700,matches:()=>false};
 h.documentEvents.scroll({target:chrome});assert.equal(chrome.scrollTop,0);assert.equal(chrome.scrollLeft,0);
 h.documentEvents.scroll({target:transcript});assert.equal(transcript.scrollTop,700);
 h.classes.add('document-open');chrome.scrollTop=80;h.documentEvents.scroll({target:chrome});assert.equal(chrome.scrollTop,80);
 assert.equal(h.input.value,'中文草稿');assert.equal(h.ctx.document.activeElement,h.input);
});

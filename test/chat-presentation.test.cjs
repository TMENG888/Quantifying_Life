const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const D=require('../app/src/main/assets/domain.js');
function fixture(){const state={messages:[],records:[],candidates:[],changes:[],chatSession:{id:'qa'},chatSessions:[],wikiPages:[],busy:false};
 const nodes={};const c={window:{ChatDrawer:{create:()=>({dispose(){},isOpen(){return false;},close(){},open(){}})},RecordMountUI:{imageHTML:img=>`<img class="mounted-image" alt="${img.name||'聊天图片'}">`,strip:()=>'',card:()=>''},addEventListener(){}},ChatMarkdown:{render:s=>s},document:{querySelector:s=>nodes[s]}};
 vm.runInNewContext(fs.readFileSync(__dirname+'/../app/src/main/assets/chat-ui.js','utf8'),c);
 const ui=c.window.ChatUI;ui.init({state,profile:()=>({model:'deepseek-flash'}),esc:s=>String(s??'').replace(/[<>&"]/g,v=>({'<':'&lt;','>':'&gt;','&':'&amp;','"':'&quot;'}[v]))});return{state,nodes,ui};}
test('turn metadata stays accessible without a centered timeline or repeated reply status',()=>{const {state,ui}=fixture();state.messages=[{id:'user',role:'user',text:'今天学习了哪些知识？',createdAt:Date.now()},{id:'answer',role:'assistant',text:'这里是本轮回答。',followUps:['这几个要点之间有什么关系？','如何实践今天学到的方法？']}];const html=ui.page();assert.match(html,/chat-turn-time sr-only/);assert.match(html,/assistant-mark/);assert.ok(!html.includes('已回复'));assert.match(html,/chat-followups/);assert.match(html,/data-followup="如何实践/);assert.match(html,/composer-main/);assert.ok(html.indexOf('id="chat-input"')<html.indexOf('data-action="attach"'));});
test('uploaded images use a separate media row and attachment annotations are not rendered',()=>{
 const {state,ui}=fixture();
 state.messages=[{id:'img',role:'user',text:'你看下\n[附件：Screenshot.jpg]',chatImage:{id:'a'.repeat(64),name:'Screenshot.jpg'},createdAt:Date.now()}];
 const html=ui.page();
 assert.match(html,/chat-user-media"><img class="mounted-image"/);
 assert.match(html,/<\/div><div class="message-content plain">你看下<\/div>/);
 assert.doesNotMatch(html.replace(/<[^>]*>/g,''),/\[附件：|Screenshot\.jpg/);
 state.messages=[];state.attachment={kind:'image',name:'Screenshot-annotation.png',data:'data:image/jpeg;base64,AA'};
 const composer=ui.page();
 assert.match(composer,/class="attachment attachment-image"><img/);
 assert.doesNotMatch(composer,/Screenshot-annotation\.png/);
});
test('the composer shows each mixed attachment with its own remove button',()=>{
 const {state,ui}=fixture();
 state.attachment=[{kind:'image',data:'data:image/jpeg;base64,AA',name:'第一张.jpg'},{kind:'document',name:'报告 <终稿>.pdf'},{kind:'image',data:'data:image/jpeg;base64,BB',name:'第二张.jpg'}];
 const html=ui.page();
 assert.equal((html.match(/data-attachment-index=/g)||[]).length,3);
 assert.equal((html.match(/attachment attachment-image/g)||[]).length,2);
 assert.match(html,/报告 &lt;终稿&gt;\.pdf/);
 assert.doesNotMatch(html,/第一张\.jpg|第二张\.jpg/);
});
test('place search offers one route action and the map stays inline',()=>{const {state,ui}=fixture();state.messages=[{id:'map',role:'assistant',text:'找到图书馆。',mapResult:{operation:'search_poi',pois:[{name:'图书馆',address:'北京市',location:'116.397,39.908'}]}}];const html=ui.page();assert.match(html,/chat-map-card/);assert.match(html,/data-map-select-place="0"/);assert.match(html,/<div class="chat-map-preview"/);assert.doesNotMatch(html,/打开地图|data-map-open|data-map-route/);});
test('travel reply shows the station map and independent routes even when one mode fails',()=>{
 const {state,ui}=fixture();
 const mapResult={operation:'route_options',place:{name:'广州东站',location:'113.324964,23.150588'},routes:[
  {mode:'walking',distance:'963',duration:'770',directions:['沿林和西路步行']},
  {mode:'bicycling',unavailable:true},
  {mode:'driving',distance:'1570',duration:'607'}
 ]};
 state.messages=[{id:'travel',role:'assistant',text:'公交16元，打车13元，向前走200米。',mapResult}];
 const html=ui.page();
 assert.match(html,/data-map-preview="113.324964,23.150588"/);
 assert.match(html,/约 13 分钟 · 963 米/);
 assert.match(html,/暂无可用路线/);
 assert.match(html,/约 11 分钟 · 1\.6 公里/);
 assert.doesNotMatch(html,/沿林和西路步行|公交16元|打车13元|向前走200米/);
 state.messages[0].mapResult={...mapResult,routes:undefined,needsOrigin:true};
 assert.match(ui.page(),/填写出发地点后可查看路线/);
});
test('map card pairs each travel mode with its own geometry and defaults to the requested mode',()=>{
 const {state,ui}=fixture();
 const place={name:'广州东站',location:'113.324964,23.150588'};
 const routes=[
  {mode:'driving',distance:'1570',geometry:['113.323140,23.146140;113.324964,23.150588']},
  {mode:'transit',distance:'1990',walkingDistance:'320',geometry:['113.323140,23.146140;113.324100,23.147100']},
  {mode:'bicycling',alternatives:[
   {distance:'1015',geometry:['113.323140,23.146140;113.324000,23.149000;113.324964,23.150588']},
   {distance:'1120',geometry:['113.323140,23.146140;113.321000,23.149000;113.324964,23.150588']}
  ]},
  {mode:'walking',distance:'963',geometry:['113.323140,23.146140;113.322100,23.149100;113.324964,23.150588']}
 ];
 state.messages=[{id:'map',role:'assistant',text:'骑行方案',mapProgress:['正在搜索目的地','正在规划骑行路线'],mapResult:{operation:'route_options',place,routes,preferredMode:'bicycling'}}];
 const html=ui.page();
 assert.match(html,/data-route-mode="bicycling" aria-pressed="true"/);
 assert.match(html,/data-route-mode="transit" aria-pressed="false"/);
 assert.match(html,/data-route-option="driving" hidden/);
 assert.match(html,/data-map-geometry="\[&quot;113.323140,23.146140;113.324000,23.149000;113.324964,23.150588&quot;\]"/);
 assert.match(html,/data-route-choice="1" aria-pressed="false"/);
 assert.match(html,/data-route-choice="1"[^]*?aria-label="骑行导航"/);
 assert.match(html,/data-route-path="1" hidden[^]*?113\.321000,23\.149000/);
 assert.doesNotMatch(html,/方案 3/);
 assert.match(html,/工具调用过程[\s\S]*规划骑行路线/);
 assert.doesNotMatch(html,/uri\.amap\.com|data-map-open/);
});
test('the route card preserves metro segments and hides old combination and taxi controls',()=>{
 const {state,ui}=fixture();
 const place={name:'体育发展中心',location:'113.31,23.10'};
 state.messages=[{id:'trip',role:'assistant',text:'前往体育发展中心的路线',mapResult:{operation:'route_options',place,
  routes:[{mode:'transit',alternatives:[{duration:'800',distance:'1600',legs:[{mode:'transit',line:'244路'}]},
   {duration:'900',distance:'1600',hasMetro:true,legs:[{mode:'walking'},{mode:'metro',line:'地铁8号线'},{mode:'walking'}]}]},
   {mode:'bicycling',alternatives:[{duration:'700',distance:'1700'}]},
   {mode:'taxi',alternatives:[{duration:'600',distance:'2200'}]},
   {mode:'mixed',modes:['bicycling','taxi'],alternatives:[{transfer:'公共停车场',transferLocation:'113.30,23.11',duration:'820',distance:'2100',legs:[{mode:'bicycling'},{mode:'taxi'}]}]}],
  preferredMode:'taxi'}}];
 const html=ui.page();
 assert.equal((html.match(/<section class="chat-map-card"/g)||[]).length,1);
 assert.match(html,/data-route-mode="driving" aria-pressed="true"/);
 assert.match(html,/data-route-mode="transit"[^>]*>公交/);
 assert.match(html,/data-route-mode="metro"[^>]*>地铁/);
 assert.match(html,/data-route-option="transit"[\s\S]*?244路/);
 assert.match(html,/data-route-option="metro"[\s\S]*?地铁8号线/);
 assert.match(html,/驾车导航/);
 assert.doesNotMatch(html,/打开地图|chat-map-viewer|data-trip-mix|公共停车场|data-route-mode="(?:mixed|taxi)"/);
});
test('a metro tab with no results does not offer a bus route or navigation in that panel',()=>{
 const {state,ui}=fixture();
 state.messages=[{id:'trip',role:'assistant',mapResult:{operation:'route_options',place:{name:'终点',location:'113.31,23.10'},
  preferredMode:'metro',routes:[{mode:'metro',alternatives:[]},{mode:'transit',alternatives:[{duration:'800',legs:[{mode:'transit',line:'244路'}]}]}]}}];
 const html=ui.page();
 assert.match(html,/高德当前未返回地铁方案/);
 assert.match(html,/244路/);
 assert.match(html,/data-route-mode="metro" aria-pressed="true"/);
 assert.doesNotMatch(html,/aria-label="地铁导航"/);
});
test('suggestions are optional, bounded plain text and hidden while busy, attaching or awaiting confirmation',()=>{const {state,ui}=fixture();assert.equal(ui.followUps(['相同问题如何处理？','相同问题如何处理？',null,'短','x'.repeat(65)]).length,1);state.messages=[{id:'a',role:'assistant',text:'回答',followUps:['<img src=x onerror=evil()>']}];assert.match(ui.page(),/data-followup="&lt;img/);state.busy=true;assert.ok(!ui.page().includes('data-followup='));state.busy=false;state.attachment={kind:'text',name:'attachment.txt'};assert.ok(!ui.page().includes('data-followup='));state.attachment=null;state.candidates=[{}];state.candidates.map=()=>[];assert.ok(!ui.page().includes('data-followup='));});
test('progress reports actual stages without replacing the input or fabricating percent progress',()=>{const {state,nodes,ui}=fixture();nodes['[data-chat-stage]']={};nodes['[data-chat-progress]']={};ui.progress('正在读取链接内容');assert.equal(nodes['[data-chat-stage]'].textContent,'查阅相关资料');assert.equal(nodes['[data-chat-progress]'].textContent,'正在读取链接内容');state.busy=true;state.busyLabel='正在压缩旧会话';assert.match(ui.page(),/整理对话上下文/);});
test('follow-up fields survive structured parsing but cannot bypass record validation',()=>{const r=D.parseAI(JSON.stringify({answer:'回答',records:[],citations:[],followUps:['下一步如何实践？',{}]}),false);assert.deepEqual(r.followUps,['下一步如何实践？']);assert.throws(()=>D.parseAI(JSON.stringify({answer:'a',records:[{type:'invalid'}],citations:[],followUps:['继续呢？']})));});

function interactive(send){
 const nodes={},buttons=[{dataset:{followup:'如何实践今天学到的方法？'}},{dataset:{followup:'这些知识之间有什么联系？'}}],state={chatSession:{id:'synthetic'},busy:false},classes={contains:()=>true,toggle(){},remove(){}};
 const node=id=>nodes[id]||(nodes[id]={id,value:'',style:{},scrollHeight:44,clientHeight:400,scrollTop:0,isConnected:true,classList:classes,selectionStart:0,selectionEnd:0,querySelector:selector=>node(id+' '+selector),getBoundingClientRect:()=>({top:650,bottom:800}),addEventListener(){},scrollTo(){},setSelectionRange(start,end){this.selectionStart=start;this.selectionEnd=end;},dispatchEvent(){this.oninput?.();},focus(){throw Error('A follow-up must not summon the keyboard');}});
 const document={activeElement:null,getElementById:node,body:{classList:classes},querySelector:node,querySelectorAll:selector=>selector==='[data-followup]'?buttons:[]};
 const context={window:{requestAnimationFrame:fn=>{queueMicrotask(fn);return 1;},ChatDrawer:{create:()=>({dispose(){},isOpen(){return false;},close(){},open(){}})},addEventListener(){}},document,innerHeight:800,Event,requestAnimationFrame:fn=>fn()};vm.runInNewContext(fs.readFileSync(__dirname+'/../app/src/main/assets/chat-ui.js','utf8'),context);
 const ui=context.window.ChatUI;let count=0;ui.init({state,safe:fn=>fn(),send:()=>{count++;return send(node('chat-input').value);}});ui.bind();return{ui,state,buttons,input:node('chat-input'),count:()=>count};
}
test('tapping a suggested question sends once through the normal path without replacing the input or opening keyboard',async()=>{
 let finish;const sent=[],h=interactive(text=>{sent.push(text);return new Promise(resolve=>finish=resolve);}),input=h.input;
 const first=h.buttons[0].onclick();await h.buttons[1].onclick();assert.equal(h.count(),1);assert.deepEqual(sent,['如何实践今天学到的方法？']);assert.ok(h.buttons.every(b=>b.disabled));assert.equal(h.input,input);finish();await first;assert.ok(h.buttons.every(b=>!b.disabled));
});
test('failed follow-up releases the tap lock and keeps the attempted text available for retry',async()=>{
 const h=interactive(async()=>{throw Error('network unavailable');});await assert.rejects(h.buttons[0].onclick(),/network unavailable/);assert.equal(h.input.value,h.buttons[0].dataset.followup);assert.ok(h.buttons.every(b=>!b.disabled));await assert.rejects(h.buttons[0].onclick(),/network unavailable/);assert.equal(h.count(),2);
});
test('stale suggestions cannot send while a request or attachment is active',async()=>{
 const h=interactive(async()=>{});h.state.busy=true;await h.buttons[0].onclick();h.state.busy=false;h.state.attachment={};await h.buttons[0].onclick();assert.equal(h.count(),0);
});
test('quick follow-up immediately restores the previous draft and selection after normal send acknowledgement',async()=>{
 let finish;const sent=[],h=interactive(text=>{sent.push(text);h.ui.sent();return new Promise(resolve=>finish=resolve);});h.input.value='尚未发送的另一个问题';h.input.setSelectionRange(2,5);
 const pending=h.buttons[0].onclick();assert.deepEqual(sent,['如何实践今天学到的方法？']);assert.equal(h.input.value,'尚未发送的另一个问题');assert.equal(h.input.selectionStart,2);assert.equal(h.input.selectionEnd,5);
 h.input.value='继续修改原草稿';finish();await pending;assert.equal(h.input.value,'继续修改原草稿');
});
test('pre-send failure restores an unrelated draft without leaving the composer locked',async()=>{
 const h=interactive(async()=>{throw Error('save failed');});h.input.value='保留我的原草稿';h.input.setSelectionRange(1,3);await assert.rejects(h.buttons[0].onclick(),/save failed/);assert.equal(h.input.value,'保留我的原草稿');assert.equal(h.input.selectionStart,1);assert.equal(h.input.selectionEnd,3);assert.ok(h.buttons.every(b=>!b.disabled));
});

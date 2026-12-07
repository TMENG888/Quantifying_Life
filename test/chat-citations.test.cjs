const test=require('node:test'),assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const C=require('../app/src/main/assets/chat-citations.js'),M=require('../app/src/main/assets/chat-markdown.js');
const citation=(number=1,extra={})=>({number,blockId:'block-'+number,recordId:'r'+number,title:'原始记录',sourceVersion:123,start:0,end:8,text:'这是原始记录内容',...extra});
const message=(extra={})=>({id:'m1',role:'assistant',text:'记录说过这一点[1]，另一个观点[2]。',knowledgeCitations:[citation(),citation(2)],...extra});
test('only mapped citation numbers become inline buttons and repeats retain the same mapping',()=>{
 const html=C.decorate(M.render('观点[1]，补充[2]，再提[1]，无来源[3]。[01] [0]'),message());
 assert.equal((html.match(/data-knowledge-citation="1"/g)||[]).length,2);assert.match(html,/data-knowledge-citation="2"/);assert.match(html,/无来源\[3\]/);assert.match(html,/\[01\] \[0\]/);
});
test('code fences, inline code, links, attributes and existing buttons are not decorated',()=>{
 const html=C.decorate(M.render('`[1]`\n\n```txt\n[1]\n```\n\n[原文](https://example.com/[1])\n\n正文[1]'),message());
 assert.match(html,/<code>\[1\]<\/code>/);assert.match(html,/<pre[^>]*><code>\[1\]<\/code><\/pre>/);
 assert.equal((html.match(/data-knowledge-citation/g)||[]).length,1);
 const raw='<a href="https://example.com/[1]">[1]</a><button data-x="[1]">[1]</button><p title="[1]">[1]</p>';
 const decorated=C.decorate(raw,message());assert.equal((decorated.match(/data-knowledge-citation/g)||[]).length,1);assert.match(decorated,/title="\[1\]"/);
});
test('citation titles and source identifiers cannot inject markup or event handlers',()=>{
 const bad=citation(1,{title:'"><img src=x onerror=alert(1)>',recordId:'r"><svg/onload=alert(2)>',blockId:'b" onclick="bad'});
 const html=C.decorate(M.render('<img src=x onerror=alert(3)> [1]'),message({knowledgeCitations:[bad]}));
 assert.doesNotMatch(html,/<img|<svg|onclick=/);assert.match(html,/&lt;img/);assert.equal((html.match(/<button/g)||[]).length,1);
});
test('ambiguous or malformed metadata stays plain instead of linking an incorrect source',()=>{
 for(const entries of [[citation(),citation()], [citation(0)], [citation(1,{start:-1})], [citation(1,{end:99})], [citation(1,{sourceVersion:'123'})], [citation(1,{recordId:''})]])assert.equal(C.decorate('<p>[1]</p>',message({knowledgeCitations:entries})),'<p>[1]</p>');
});
test('binding resolves fresh message metadata, calls only the mapped source and stops bubbling',async()=>{
 let rows=[message()],opened=[],prevented=0,stopped=0;
 const b={dataset:{knowledgeCitation:'1'},closest:()=>({dataset:{messageId:'m1'}})},root={querySelectorAll:()=>[b]};
 C.bind(root,{messages:()=>rows,open:(...args)=>opened.push(args)});
 const event={preventDefault(){prevented++;},stopPropagation(){stopped++;}};await b.onclick(event);
 assert.equal(opened[0][0].recordId,'r1');assert.equal(opened[0][1].id,'m1');assert.equal(prevented,1);assert.equal(stopped,1);
 rows=[];await b.onclick(event);assert.equal(opened.length,1,'deleted or stale message must not route');
});
function uiFixture(){
 const frames=[],calls=[],state={page:'chat',chatSession:{id:'s'},messages:[message()],records:[{id:'r1',title:'原记录'}],candidates:[],changes:[]};
 const box={scrollTop:345,scrollHeight:1800,clientHeight:500,getBoundingClientRect:()=>({top:20})},input={value:'草稿',selectionStart:2,selectionEnd:2};
 let contentY=410;const b={dataset:{knowledgeCitation:'1'},closest:()=>({dataset:{messageId:'m1'}}),blur(){},focus(o){calls.push(['focus',o]);}};
 const n={dataset:{messageId:'m1'},getBoundingClientRect:()=>({top:contentY-box.scrollTop+20}),querySelectorAll:()=>[b]};
 const nodes={'chat-scroll':box,'chat-input':input,'chat-messages':{children:[n],querySelectorAll:()=>[b]},'chat-bottom':{hidden:false}};
 const root={ChatCitations:C,addEventListener(){},requestAnimationFrame:fn=>frames.push(fn)},document={getElementById:id=>nodes[id],querySelectorAll:()=>[],addEventListener(){},activeElement:null};
 vm.runInNewContext(fs.readFileSync(require.resolve('../app/src/main/assets/chat-ui.js'),'utf8'),{window:root,document,ChatMarkdown:M});
 const env={state,profile:()=>({}),esc:s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])),showRecord:async(...args)=>calls.push(['open',...args])},ui=root.ChatUI;ui.init(env);
 return {ui,env,state,root,box,b,n,nodes,calls,frames,move:y=>contentY=y,flush(){while(frames.length)frames.shift()();},captureOpen(){let open;const sentinel=Error('stop after citation wiring');root.ChatCitations={...C,bind:(container,o)=>{open=o.open;throw sentinel;}};assert.throws(()=>ui.bind(),error=>error===sentinel);assert.equal(typeof open,'function');return open;}};
}
test('new messages suppress legacy footer while old citations retain their original buttons',()=>{
 const f=uiFixture();let html=f.ui.page();assert.match(html,/chat-citation-number/);assert.doesNotMatch(html,/<footer>/);
 f.state.messages=[message({knowledgeCitations:undefined,citations:['r1']})];html=f.ui.page();assert.match(html,/<footer>/);assert.match(html,/data-record="r1"/);assert.doesNotMatch(html,/chat-citation-number/);
});
test('citation mapping changes invalidate the cached rendered message',()=>{
 const f=uiFixture();assert.match(f.ui.page(),/查看引用 1：原始记录/);
 f.state.messages[0].knowledgeCitations[0].title='更新后的标题';assert.match(f.ui.page(),/查看引用 1：更新后的标题/);
});
test('ChatUI captures citation scroll and message anchor, restores after reader closes',async()=>{
 // Stop mounting after citation binding; unrelated keyboard and drawer DOM
 // is covered in existing chat UI tests.
 const f=uiFixture(),open=f.captureOpen();
 await open(f.state.messages[0].knowledgeCitations[0],f.state.messages[0],f.b);
 assert.equal(f.calls[0][0],'open');assert.equal(f.calls[0][1],'r1');
 f.box.scrollTop=0;f.move(470);assert.equal(f.ui.restoreCitationPosition(),true);f.flush();assert.equal(f.box.scrollTop,405);
 assert.equal(f.ui.restoreCitationPosition(),false);assert.equal(f.calls.at(-1)[0],'focus');assert.equal(f.calls.at(-1)[1].preventScroll,true);
});

test('closing a citation cannot restore the old position into another conversation',async()=>{
 const f=uiFixture(),open=f.captureOpen();await open(citation(),f.state.messages[0],f.b);
 f.state.chatSession.id='other';f.box.scrollTop=10;assert.equal(f.ui.restoreCitationPosition(),false);f.flush();assert.equal(f.box.scrollTop,10);
});

test('missing message anchor falls back to saved scroll and read failures restore the chat',async()=>{
 const f=uiFixture(),open=f.captureOpen();await open(citation(),f.state.messages[0],f.b);f.nodes['chat-messages'].children=[];f.box.scrollTop=0;
 f.ui.restoreCitationPosition();f.flush();assert.equal(f.box.scrollTop,345);
 const g=uiFixture(),fail=g.captureOpen();g.env.showRecord=async()=>{g.box.scrollTop=0;throw Error('原记录已删除');};
 await assert.rejects(fail(citation(),g.state.messages[0],g.b),/已删除/);g.flush();assert.equal(g.box.scrollTop,345);
});

test('pure number extraction matches rendered references and ignores code and link URLs',()=>{
 assert.deepEqual(C.numbers('正文[3][1] 再次[3]\n\n`[2]`\n\n```js\n[4]\n```\n\n[原文](https://example.com/[5])'),[3,1]);
});

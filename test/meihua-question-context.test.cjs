const test=require('node:test'),assert=require('node:assert/strict'),A=require('../app/src/main/assets/meihua-assistant'),O=require('../app/src/main/assets/meihua-options'),M=require('../app/src/main/assets/meihua');
global.LifeDomain={uid:(()=>{let i=0;return()=>`question-context-${++i}`;})()};global.LifeWiki={parseJSON:JSON.parse};
const now=Date.parse('2026-11-19T09:00:00+08:00'),question='我准备明天和合作方谈合同，想知道需要注意什么。';
function setup(messages=[]){const state={chatSession:{id:'context'},messages:structuredClone(messages),busy:false},requests=[];A.init({state,render(){},progress(){},profile:()=>({keyConfigured:true}),api:async(action,p)=>{if(action==='saveMessage')return true;if(action==='meihuaTime')return M.previewTime(p.timestamp);if(action==='ask'){requests.push(p);if(p.tool.name==='select_meihua_method')throw Error('Method is already chosen');return {text:JSON.stringify({present:'结合合同问题。',process:'核实合作条款。',outcome:'象征性分析。',advice:'核实合同责任。'})};}throw Error(action);}});return {state,requests,async send(text){const route=A.route(text,state.messages);assert.ok(route,'Casting request recognized');const user={id:'u'+state.messages.length,sessionId:'context',role:'user',text,createdAt:now};state.messages.push(user);await A.reply(text,route,user);return [...state.messages].reverse().find(m=>m.role==='assistant');}};}
test('a casting request after a normal conversation carries the existing event forward',async()=>{
 const s=setup([{id:'event',sessionId:'context',role:'user',text:question},{id:'reply',sessionId:'context',role:'assistant',text:'我们可以结合合同的责任条款分析。'}]);const m=await s.send('帮我起卦');assert.equal(m.divination.status,'needs_method');assert.ok(m.divination.question.includes(question));assert.equal(s.requests.length,0);
});
test('text-method alias uses existing event without requiring new casting characters',async()=>{
 const s=setup([{id:'event',sessionId:'context',role:'user',text:question},{id:'reply',sessionId:'context',role:'assistant',text:'请继续。'}]);const m=await s.send('用字占');assert.equal(m.divination.status,'needs_method');assert.equal(m.divination.selectedMethodId,'text');assert.ok(m.divination.question.includes(question));assert.equal(s.requests.length,0);
});
test('typed text choice immediately casts the original question and survives restart',async()=>{
 let s=setup();const first=await s.send('帮我起卦，想问这次合作');const q=first.divination.question,at=first.divination.requestedAt;const m=await s.send('字占');assert.equal(m.id,first.id);assert.equal(m.divination.methodConfirmed,'text');assert.equal(m.divination.status,'complete');assert.equal(m.divination.method.characters,'帮我起卦想问这次合作');assert.equal(s.requests.length,1);assert.equal(JSON.parse(s.requests[0].messages[1].content).question,q);
 s=setup(JSON.parse(JSON.stringify(s.state.messages)));await A.confirmMethod(m.id,'text','春风');const complete=s.state.messages.find(x=>x.id===m.id);assert.equal(complete.divination.status,'complete');assert.equal(complete.divination.question,q);assert.equal(complete.divination.requestedAt,at);assert.equal(complete.divination.method.characters,'帮我起卦想问这次合作');assert.equal(s.requests.length,0);
});
test('choice card separates saved event from the additional casting material',async()=>{
 const s=setup();const m=await s.send('帮我起卦，想问这次合作');const html=M.card(m.divination);assert.match(html,/本次问题/);assert.match(html,/想问这次合作/);assert.match(html,/无需重复描述/);
});
test('a fresh bare request never borrows a completed cast or another session',async()=>{
 const old={role:'assistant',sessionId:'context',divination:{version:1,status:'complete',question:'旧事情',result:{}}};const s=setup([{id:'foreign',role:'user',sessionId:'elsewhere',text:question},old]);const m=await s.send('帮我起卦');assert.equal(m.divination.status,'needs_input');assert.ok(!m.divination.question.includes(question));assert.ok(!m.divination.question.includes('旧事情'));
});
test('new concrete question wins over old conversation context',async()=>{
 const s=setup([{role:'user',sessionId:'context',text:question}]);const m=await s.send('帮我起卦，想问面试');assert.equal(m.divination.question,'帮我起卦，想问面试');
});
test('method aliases match only a choice, without swallowing ordinary questions',()=>{
 const options=[{id:'text',label:'文字笔画起卦'},{id:'numbers3',label:'三数起卦'}];assert.equal(O.match('字占',options)?.id,'text');assert.equal(O.match('我选文字笔画起卦',options)?.id,'text');assert.equal(O.match('字占是什么意思',options),null);
});
test('only a genuinely missing event is requested once and the selected method survives',async()=>{
 const s=setup();const missing=await s.send('用字占');assert.equal(missing.divination.status,'needs_input');assert.equal(missing.divination.pendingPreferredMethod,'text');const ready=await s.send(question);assert.equal(ready.divination.status,'needs_method');assert.equal(ready.divination.selectedMethodId,'text');assert.ok(ready.divination.question.includes(question));assert.equal(s.requests.length,0);
});
test('help messages and foreign sessions cannot become the event for an empty command',async()=>{
 for(const messages of [[{role:'user',sessionId:'elsewhere',text:question}],[{role:'user',sessionId:'context',text:'起卦有哪些方法？'}]]){const s=setup(messages),m=await s.send('帮我起卦');assert.equal(m.divination.status,'needs_input');}
});
test('asking how to cast does not erase a concrete event already supplied in this session',async()=>{
 const s=setup([{role:'user',sessionId:'context',text:question},{role:'assistant',sessionId:'context',text:'可以继续。'},{role:'user',sessionId:'context',text:'起卦有哪些方法？'},{role:'assistant',sessionId:'context',text:'可以选择字占。'}]);const m=await s.send('用字占');assert.equal(m.divination.status,'needs_method');assert.equal(m.divination.question,question);assert.equal(m.divination.selectedMethodId,'text');
});

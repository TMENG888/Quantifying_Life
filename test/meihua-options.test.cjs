const test=require('node:test'),assert=require('node:assert/strict'),O=require('../app/src/main/assets/meihua-options'),F=require('../app/src/main/assets/meihua-methods'),M=require('../app/src/main/assets/meihua'),A=require('../app/src/main/assets/meihua-assistant');
global.LifeDomain={uid:(()=>{let i=0;return()=>`method-choice-${++i}`;})()};global.LifeWiki={parseJSON:JSON.parse};
const now=Date.parse('2026-11-18T09:05:00+08:00');
function env(){const state={chatSession:{id:'choice'},messages:[],busy:false};let times=0,asks=0;A.init({state,render(){},progress(){},profile:()=>({keyConfigured:true}),api:async(a,p)=>{if(a==='saveMessage')return true;if(a==='meihuaTime'){times++;return M.previewTime(p.timestamp);}if(a==='ask'){asks++;return {text:JSON.stringify({present:'本卦象征现状。',process:'互卦只取过程象。',outcome:'变卦象征倾向。',advice:'结合现实核实。'})};}throw Error(a);}});return {state,counts:()=>({times,asks})};}
test('method choice blocks all calendar and interpretation calls until explicit confirmation',async()=>{
 const {state,counts}=env();await A.reply('帮我起卦，想问这次面试如何',{kind:'new'},{id:'u',createdAt:now});let m=state.messages[0];assert.equal(m.divination.status,'needs_method');assert.deepEqual(counts(),{times:0,asks:0});assert.ok(!m.divination.result);assert.ok(M.card(m.divination).includes('type="radio"'));
 state.messages=JSON.parse(JSON.stringify(state.messages));await A.confirmMethod(m.id,'numbers3','10、6、8');m=state.messages[0];assert.equal(m.divination.status,'complete');assert.equal(m.divination.result.base.name,'泽水困');assert.equal(m.divination.result.changed.name,'泽地萃');assert.equal(m.divination.requestedAt,now);assert.equal(m.divination.methodConfirmed,'numbers3');assert.deepEqual(counts(),{times:1,asks:1});
 await A.confirmMethod(m.id,'lunar');assert.deepEqual(counts(),{times:1,asks:1});assert.ok(m.divination.knowledge.pages.some(p=>p.id==='affairs'));
});
test('invalid materials stay uncast; cancellation retires choice and has no tools',async()=>{
 const {state,counts}=env();await A.reply('帮我起卦问合作',{kind:'new'},{id:'u',createdAt:now});const m=state.messages[0];await assert.rejects(()=>A.confirmMethod(m.id,'numbers3','10、6'));assert.equal(state.messages[0].divination.status,'needs_method');await A.confirmMethod(m.id,'','',true);assert.equal(state.messages[0].divination.status,'cancelled');assert.deepEqual(counts(),{times:0,asks:0});
});
test('text reply chooses an existing ready option and respects outer busy state',async()=>{
 const {state,counts}=env();await A.reply('帮我起卦问合作',{kind:'new'},{id:'u',createdAt:now});const route=A.route('1',state.messages);assert.equal(route.kind,'method_reply');state.busy=true;await A.reply('1',route,{id:'u2',createdAt:now+5000});assert.equal(state.messages[0].divination.status,'complete');assert.equal(state.busy,true);assert.equal(state.messages[0].divination.time.timestamp,now);assert.deepEqual(counts(),{times:1,asks:1});
});
test('eligible methods preserve image evidence; selected time uses original question instant',()=>{
 const q='今天上午九点多叶子落在我头上，帮我起卦问工作',preferred=F.select(q,now),options=O.options(q,now,preferred);assert.equal(options[0].id,'image');assert.equal(options[1].id,'lunar');assert.equal(O.plan(options[0],'',q,now).timestamp,preferred.timestamp);assert.equal(O.plan(options[1],'',q,now).timestamp,now);
 assert.deepEqual(O.options('用三数起卦，报数10、6、8',now,{method:'numbers3'}),[]);assert.deepEqual(O.options('按现在时间起卦',now,{method:'lunar'}),[]);
 const text=options.find(x=>x.id==='text');assert.equal(O.plan(text,'春风',q,now).characters,'春风');assert.throws(()=>O.plan(text,'A',q,now));assert.equal(O.match('第三种',options).id,options[2].id);
});

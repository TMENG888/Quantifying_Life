const test=require('node:test'),assert=require('node:assert/strict');
const A=require('../app/src/main/assets/meihua-assistant'),F=require('../app/src/main/assets/meihua-methods'),M=require('../app/src/main/assets/meihua');
const now=Date.parse('2026-11-17T20:00:00+08:00');
require('./helpers/meihua-auto-choice.cjs')(A);

global.LifeDomain={uid:(()=>{let n=0;return()=>`clarification-${++n}`;})()};global.LifeWiki={parseJSON:JSON.parse};
function setup(extract){
 const state={messages:[],chatSession:{id:'clarification'},busy:false},asks=[],times=[],saved=new Map();
 const env={state,render(){},progress(){},profile:()=>({keyConfigured:true}),api:async(action,p)=>{
  if(action==='saveMessage'){saved.set(p.message.id,structuredClone(p.message));return true;}
  if(action==='meihuaTime'){times.push(p.timestamp);return M.previewTime(p.timestamp);}
  if(action==='ask'){asks.push(p);return {model:'synthetic',text:JSON.stringify(p.tool.name==='select_meihua_method'?extract(p):{present:'结合本卦看问题。',process:'结合互卦分析过程。',outcome:'根据变卦给出象征解释。',advice:'结合现实核实。'})};}throw Error(action);
 }};A.init(env);
 const send=async(text)=>{const selection=A.route(text,state.messages);assert.ok(selection);await A.reply(text,selection,{id:'u'+saved.size,createdAt:now+saved.size});return state.messages.at(-1);};
 return {state,env,send,asks,times,saved};
}
test('third number supplied alone completes the existing request, including confirmation UI and restart',async()=>{
 const {state,env,send,asks,times}=setup();
 const first=await send('帮我用三数起卦，报数10、6，想问合作');assert.equal(first.divination.status,'needs_input');
 assert.deepEqual(first.divination.pendingMethod.numbers,['10','6']);
 state.messages=JSON.parse(JSON.stringify(state.messages));A.init(env);
 await A.confirmClarification(first.id,'第三个数是8');
 const last=state.messages.at(-1);assert.equal(last.divination.status,'complete');assert.deepEqual(last.divination.method.numbers,[10,6,8]);assert.equal(last.divination.result.base.name,'泽水困');
 assert.equal(asks.length,1);assert.equal(times.length,1);assert.equal(state.messages[0].divination.status,'answered');
 assert.equal(last.divination.requestedAt,first.divination.requestedAt);assert.match(last.divination.question,/想问合作/);
});
test('explicit “帮我起卦” in an answer retains the pending question and answered card is retired',async()=>{
 const {send,state}=setup();const first=await send('九点多叶子落在我头上，帮我起卦问工作');
 const route=A.route('是上午，帮我起卦',state.messages);assert.equal(route.kind,'continue');
 const last=await send('是上午，帮我起卦');assert.equal(last.divination.status,'complete');assert.equal(last.divination.time.lunar.hourBranch,'巳');assert.match(last.divination.question,/问工作/);assert.equal(state.messages[0].divination.status,'answered');
 assert.equal(A.route('重新起卦，报数2、3、4',state.messages).kind,'new');
});
test('multiple time answers retain the date and AM/PM before a boundary clarification',async()=>{
 const {send,asks}=setup();let m=await send('昨天九点左右叶子落在头上，帮我起卦问工作');
 assert.equal(m.divination.status,'needs_input');assert.match(m.text,/上午还是晚上/);
 m=await send('上午');assert.equal(m.divination.status,'needs_input');assert.match(m.text,/交界/);
 m=await send('九点之后');assert.equal(m.divination.status,'complete');assert.equal(m.divination.time.solarTime,'2026-11-16 09:00:00');assert.equal(asks.length,1);
});
test('one number at a time accumulates; two-number and three-number methods keep their actual values',async()=>{
 let s=setup();let m=await s.send('三数起卦问出行，报数2');assert.equal(m.divination.status,'needs_input');
 m=await s.send('3');assert.equal(m.divination.status,'needs_input');assert.deepEqual(m.divination.pendingMethod.numbers,['2','3']);
 m=await s.send('4');assert.equal(m.divination.status,'complete');assert.deepEqual(m.divination.method.numbers,[2,3,4]);assert.equal(s.asks.length,1);
 s=setup();await s.send('帮我起卦问出行，报数2');m=await s.send('3、4');assert.equal(m.divination.status,'complete');assert.deepEqual(m.divination.method.numbers,[2,3,4]);
 s=setup();await s.send('帮我两数起卦问出行，报数2');m=await s.send('3');assert.equal(m.divination.status,'complete');assert.deepEqual(m.divination.method.numbers,[2,3]);
});
test('complete validated model evidence wins over a redundant model clarification',async()=>{
 const source='上午十点看到父亲从正西走来，帮我起卦问合作';
 const raw={method:'image',upper:'乾',lower:'兑',upperEvidence:'父亲',lowerEvidence:'正西',eventText:source,timeText:'上午十点',clarification:'请问事情发生在几点？'};
 const {send,asks}=setup(()=>raw);const m=await send(source);assert.equal(m.divination.status,'complete');assert.equal(asks.length,2);assert.equal(m.divination.time.solarTime,'2026-11-17 10:00:00');
 assert.throws(()=>F.validate({...raw,upperEvidence:'陌生人'},source,now),/原文/,'evidence checks still apply when model asks a question');
});
test('unresolved imagery is re-extracted with the actual previous question after a supplement',async()=>{
 let selections=0;
 const s=setup(p=>{
  if(++selections===1)return {method:'image',upper:'',lower:'',clarification:'是谁从哪个方向过来？'};
  assert.match(p.messages.at(-2).content,/是谁/);
  const event='上午十点看到父亲从正西走来';return {method:'image',upper:'乾',lower:'兑',upperEvidence:'父亲',lowerEvidence:'正西',eventText:event,timeText:'上午十点'};
 });
 let m=await s.send('帮我起卦问工作，我看到有人走来');assert.equal(m.divination.status,'needs_input');
 m=await s.send('上午十点看到父亲从正西走来');assert.equal(m.divination.status,'complete');assert.equal(selections,2);assert.match(m.divination.question,/问工作/);
});
test('legacy pending messages recover partial inputs; unrelated answers never fabricate missing numbers',async()=>{
 const s=setup();const question='三数起卦，报数10、6，问合作';
 const old={id:'old',sessionId:'clarification',role:'assistant',divination:{version:1,status:'needs_input',question,requestedAt:now,clarification:'第三个数字是什么？'}};s.state.messages.push(old);
 const m=await s.send('8');assert.equal(m.divination.status,'complete');assert.deepEqual(m.divination.method.numbers,[10,6,8]);
 const candidate={method:'numbers3',numbers:['10','6']};assert.equal(F.supplement(candidate,'我今天走了8公里',question+'\n补充：我今天走了8公里',now),null);
 assert.throws(()=>F.supplement(candidate,'8',question,now),/原文/);
});
test('switching method while pending discards old incomplete numbers and uses the requested method',async()=>{
 const s=setup(()=>({method:'lunar',clarification:''}));await s.send('三数起卦，报数10、6，问合作');
 const m=await s.send('不用报数了，改用现在时间起卦');assert.equal(m.divination.status,'complete');assert.equal(m.divination.method.method,'lunar');
});
test('repeated model question is repaired once automatically instead of presented to the user again',async()=>{
 let n=0;
 const s=setup(()=>++n<3?{method:'image',clarification:'是谁从哪个方向走来？'}:{method:'image',upper:'乾',lower:'兑',upperEvidence:'父亲',lowerEvidence:'正西',eventText:'上午十点父亲从正西走来',timeText:'上午十点'});
 await s.send('看到有人走来，帮我起卦问合作');const m=await s.send('上午十点父亲从正西走来');
 assert.equal(m.divination.status,'complete');assert.equal(n,3);assert.equal(s.times.length,1);
});
test('persistently broken extraction stops with a retryable reason and preserves all answers',async()=>{
 let n=0;const s=setup(()=>({method:'image',clarification:++n===1?'是谁从哪个方向走来？':n===2?'请补充对象和来向。':'还需提供物象及方位。'}));
 await s.send('看到有人走来，帮我起卦问合作');const m=await s.send('上午十点父亲从正西走来');
 assert.equal(m.divination.status,'failed');assert.match(m.divination.error,/重复索要同一信息/);assert.match(m.divination.question,/上午十点父亲/);assert.equal(s.times.length,0);assert.equal(s.asks.length,3);
});

const test=require('node:test'),assert=require('node:assert/strict');
const A=require('../app/src/main/assets/meihua-assistant'),M=require('../app/src/main/assets/meihua'),X=require('../app/src/main/assets/xinyi-ui');
const now=Date.parse('2026-11-17T18:50:00+08:00');
const leaf='帮我起卦：早上九点多一片叶子掉我头上，想问工作。';
const girl='有一个我比较喜欢 挺好看的一个女生，从西方向向我走来，我想确定她是不是也喜欢我呢，当时是中午12点多';
require('./helpers/meihua-auto-choice.cjs')(A);

global.LifeDomain={uid:(()=>{let n=0;return()=>`routing-${++n}`;})()};global.LifeWiki={parseJSON:JSON.parse};
function setup(stale=false){
 const state={messages:[],chatSession:{id:'routing'},busy:false},requests=[],calendars=[];
 A.init({state,render(){},progress(){},profile:()=>({keyConfigured:true}),api:async(a,p)=>{
  if(a==='saveMessage')return true;
  if(a==='meihuaTime'){calendars.push(p.timestamp);return M.previewTime(p.timestamp);}
  if(a==='ask'){requests.push(p);if(p.tool.name==='select_meihua_method'){
   const source=p.messages.at(-1).content;assert.ok(!source.includes('叶子'),'new scene cannot contain old leaf material');
   const selected=stale?{method:'image',upper:'巽',lower:'乾',upperEvidence:'叶子',lowerEvidence:'头上',eventText:leaf,timeText:''}:{method:'image',upper:'离',lower:'兑',upperEvidence:'挺好看',lowerEvidence:'西方向',eventText:source,timeText:'中午12点多',reason:'本测试以美丽取离、来向正西取兑；这是解释性选择。'};
   return {text:JSON.stringify(selected),model:'synthetic-selection'};
  }return {text:JSON.stringify({present:'根据本次固定卦解释。',process:'结合本次问题分析。',outcome:'需要结合实际核实。',advice:'核实信息后行动。'}),model:'synthetic'};}throw Error(a);
 }});
 const send=async(text,at=now)=>{const selection=A.route(text,state.messages);assert.ok(selection,'divination request routes through casting');await A.reply(text,selection,{id:'u-'+state.messages.length,createdAt:at});return state.messages.at(-1);};
 return {state,requests,calendars,send};
}
test('ordinary “是不是…当时” question is a new event, not a correction of the prior cast',async()=>{
 const {send,state}=setup();const first=await send(leaf);
 assert.equal(A.route(girl,state.messages).kind,'new');
 for(const text of ['帮我起卦：这事是不是能成功，当时是中午十二点','下午三点父亲从正西走来，想问是不是好兆头','我看到一只鸟飞来，当时上午十点，解释一下这个兆头'])assert.equal(A.route(text,state.messages).kind,'new',text);
 for(const text of ['我说是九点多发生的，不是现在','不是晚上，是早上九点','时间应该是上午九点','改用三数报数10、6、8'])assert.equal(A.route(text,state.messages).kind,'continue',text);
 assert.equal(A.route('继续详细解读这个卦',state.messages).kind,'followup');assert.equal(A.route('帮我记录今天学习',state.messages),null);
 assert.equal(A.route('帮我记录下午三点看到一篇文章',state.messages),null);
 assert.equal(A.route('我说的是今天中午十二点女生从西方向我走来',state.messages).kind,'new');
 assert.equal(first.divination.result.base.name,'风天小畜');
});
test('continuous leaf, woman-direction and reported-number requests each use fresh material and root ID',async()=>{
 const {send,requests}=setup();const first=await send(leaf),before=structuredClone(first),second=await send(girl,now+1000),third=await send('报数10、6、8帮我起卦问合作',now+2000);
 assert.equal(second.divination.question,girl);assert.equal(second.divination.inputKind,'new');assert.equal(second.divination.requestedAt,now+1000);assert.equal(second.divination.method.eventText,girl);
 assert.equal(second.divination.result.base.name,'火泽睽');assert.equal(second.divination.time.solarTime,'2026-11-17 12:00:00');
 assert.ok(!second.divination.method.reason.includes('叶'));assert.ok(!M.card(second.divination).includes('叶在头上'));
 assert.equal(third.divination.method.method,'numbers3');assert.equal(third.divination.result.base.name,'泽水困');
 assert.equal(requests.filter(r=>r.tool.name==='select_meihua_method').length,1);assert.notEqual(X.idFor(first),X.idFor(second));assert.notEqual(X.idFor(second),X.idFor(third));assert.deepEqual(first,before);
 const restored=JSON.parse(JSON.stringify([first,second,third]));assert.deepEqual(restored.map(m=>M.cast(m.divination.time,m.divination.method).base.name),['风天小畜','火泽睽','泽水困']);
});
test('same-cast follow-up and explicit time correction are distinct from a new scene',async()=>{
 const {send,calendars,requests}=setup();const first=await send(leaf),followup=await send('继续解读这个卦',now+1000);
 assert.equal(calendars.length,1);assert.equal(X.idFor(first),X.idFor(followup));assert.deepEqual(first.divination.time,followup.divination.time);
 const corrected=await send('我说的是早上十点多，不是晚上',now+2000);
 assert.equal(corrected.divination.time.solarTime,'2026-11-17 10:00:00');assert.equal(corrected.divination.result.base.name,'风天小畜');assert.equal(requests.filter(r=>r.tool.name==='select_meihua_method').length,0);
});
test('stale model evidence from a previous scene is rejected rather than displayed as a fresh cast',async()=>{
 const {send}=setup(true);await send(leaf);const next=await send(girl);
 assert.equal(next.divination.status,'failed');assert.equal(next.divination.result,undefined);assert.match(next.divination.error,/原文/);assert.ok(!M.card(next.divination).includes('风天小畜'));
});

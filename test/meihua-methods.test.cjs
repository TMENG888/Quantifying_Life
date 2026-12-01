const test=require('node:test'),assert=require('node:assert/strict');
const F=require('../app/src/main/assets/meihua-methods'),M=require('../app/src/main/assets/meihua'),A=require('../app/src/main/assets/meihua-assistant');
const now=Date.parse('2026-11-17T17:30:00+08:00'),pick=s=>F.select(s,now),cast=p=>M.cast(M.previewTime(p.timestamp),p);
test('Zhihu examples use third number alone for line, and clock hours/minutes',()=>{
 const a=cast(pick('帮我起卦问合作，报数10、6、8'));
 assert.deepEqual([a.base.name,a.mutual.name,a.changed.name,a.moving],['泽水困','风火家人','泽地萃',2]);
 const b=cast(pick('帮我按14:20时分起卦问合作'));
 assert.deepEqual([b.base.name,b.mutual.name,b.changed.name,b.moving],['水雷屯','山地剥','泽雷随',4]);
 const c=cast(pick('按12:03时分起卦，问找狗'));
 assert.deepEqual([c.base.name,c.mutual.name,c.changed.name,c.moving],['雷火丰','泽风大过','震为雷',3]);
});
test('two numbers, digit splitting, zero, and first-less odd-length convention',()=>{
 let r=cast(pick('帮我起卦，报数7、5，问出行'));assert.equal(r.base.upper,7);assert.equal(r.base.lower,5);assert.equal(r.moving,6);
 r=cast(pick('帮我起卦，报数0、0、0'));assert.equal(r.base.name,'坤为地');assert.equal(r.moving,6);
 r=cast(pick('报数12345帮我起卦'));assert.equal(r.base.upper,3);assert.equal(r.base.lower,4);assert.equal(r.moving,3);
 assert.throws(()=>pick('三数为10、6，帮我起卦'),/第三个/);
});
test('leaf-over-head uses event hour and spatial order, not submission time',()=>{
 const p=pick('今天上午九点多，一片叶子落在我头上，帮我起卦问有什么启示'),r=cast(p);
 assert.equal(r.base.name,'风天小畜');assert.equal(r.base.upper,5);assert.equal(r.base.lower,1);assert.equal(r.time.lunar.hourNumber,6);assert.equal(r.moving,6);assert.equal(r.changed.name,'水天需');
 assert.notEqual(p.timestamp,now);assert.ok(M.card({time:r.time,method:r.method,status:'complete'}).includes('物象起卦'));
 assert.throws(()=>pick('九点多，一片叶子落在我头上，帮我起卦'),/上午还是晚上/);
 const supplemented=pick('九点多，一片叶子落在我头上，帮我起卦\n补充：是上午');assert.equal(cast(supplemented).moving,6);
 assert.equal(F.timeOf('昨天下午三点半',now).timestamp,Date.parse('2026-11-16T15:30:00+08:00'));
 assert.equal(F.timeOf('昨晚十二点半',now).timestamp,Date.parse('2026-11-17T00:30:00+08:00'));
 assert.throws(()=>F.timeOf('上午九点左右',now),/交界/);
 assert.throws(()=>F.timeOf('2026年2月30日上午九点',now),/日期无效/);
 assert.throws(()=>F.timeOf('上周上午九点',now),/具体日期/);
});
test('future question deadline is not mistaken for observed event; numbers need no clock',()=>{
 assert.equal(F.validate({method:'lunar'},'帮我起卦看看明天9点的面试',now).timestamp,now);
 assert.equal(pick('报数10、6、8问九点之前能完成吗，起卦').timestamp,now);
 assert.equal(F.timeOf('明天9点',now).timestamp,now);
 assert.throws(()=>F.timeOf('上午九点多',now,true),/具体分钟/);
 assert.throws(()=>F.timeOf('25:99',now,true),/范围/);
});
test('stroke text contains only requested words; counts are local and unsupported splits ask',()=>{
 const p=pick('用春风两个字的笔画起卦，问这次出行');assert.equal(p.characters,'春风');assert.deepEqual(p.strokes,[9,4]);
 const r=cast(p);assert.equal(r.base.upper,1);assert.equal(r.base.lower,4);assert.equal(r.moving,1);
 assert.throws(()=>F.validate({method:'text',text:'春'},'用春的笔画起卦',now),/单字/);
 assert.throws(()=>F.validate({method:'text',text:'春风'},'用春风康熙笔画起卦',now),/康熙/);
 assert.throws(()=>F.validate({method:'text',text:'𠮷春'},'用𠮷春起卦',now),/未覆盖/);
 const html=M.card({time:r.time,method:{...r.method,reason:'<img src=x onerror=x>'},status:'complete'});assert.ok(!html.includes('<img'));assert.ok(html.includes('原字形'));
});
test('model extraction is quoted, local-calculated, and supports object-direction imagery',()=>{
 const source='今天上午十点，看见父亲从正西走来，帮我起卦问合作';
 const p=F.validate({method:'image',upper:'乾',lower:'兑',upperEvidence:'父亲',lowerEvidence:'正西',reason:'人取乾、方位取兑',timeText:'今天上午十点'},source,now),r=cast(p);
 assert.equal(r.base.upper,1);assert.equal(r.base.lower,2);assert.equal(r.moving,3);
 assert.throws(()=>F.validate({...p,upper:'离',lower:'兑',upperEvidence:'火',lowerEvidence:'正西'},source,now),/原文/);
 assert.throws(()=>F.validate({method:'numbers3',numbers:['10','6','9']},'报数10、6、8',now),/原文/);
 assert.throws(()=>F.validate({method:'numbers3',numbers:['1','6','8']},'报数10、6、8',now),/原文/);
 assert.throws(()=>F.validate({method:'lunar',timeText:'昨天上午九点'},source,now),/不存在/);
 assert.equal(pick('叶子落在头上，但用上卦乾下卦巽起卦'),null);
 assert.equal(pick('不要按时间起卦，改用取象'),null);
});
test('help and one-question clarification are separate from casting, corrections can recast',()=>{
 for(const s of ['起卦需要怎么描述？','我想起卦，需要准备什么','如何起卦'])assert.equal(A.route(s).kind,'help');
 assert.ok(A.help().includes('报数字'));assert.ok(A.help().includes('上午九点多'));
 const p={id:'a',role:'assistant',divination:{version:1,status:'needs_input',question:'我要起卦'}};
 assert.equal(A.route('这次面试，报数10、6、8',[p]).kind,'continue');
 assert.equal(A.route('帮我记录今天学习',[p]),null);assert.equal(A.route('不用占卜',[p]),null);
 const done={role:'assistant',divination:{version:1,status:'complete',result:{},time:{}}};
 assert.equal(A.route('我说是九点多发生的，不是现在',[done]).kind,'continue');
 assert.equal(A.route('不要按时间起卦，按三数起卦，10、6、8').kind,'new');
});

require('./helpers/meihua-auto-choice.cjs')(A);

global.LifeDomain={uid:(()=>{let id=0;return()=>`method-${++id}`;})()};global.LifeWiki={parseJSON:JSON.parse};
test('full flow: help no call, missing material no fabricated cast, supplement, retry and reload preserve method',async()=>{
 const state={chatSession:{id:'qa'},messages:[],busy:false},saved=new Map();let calls=0,times=0,fail=false;
 A.init({state,profile:()=>({keyConfigured:true}),progress:()=>{},render:()=>{},api:async(a,p)=>{
  if(a==='saveMessage'){saved.set(p.message.id,structuredClone(p.message));return true;}
  if(a==='meihuaTime'){times++;return M.previewTime(p.timestamp);}
  if(a==='ask'){calls++;if(fail)throw Error('测试断网');if(p.tool.name==='select_meihua_method')throw Error('unexpected method selection');return {model:'mock',text:JSON.stringify({present:'现状',process:'过程',outcome:'倾向',advice:'建议'})};}throw Error(a);
 }});
 await A.reply('我要起卦，需要怎么描述', {kind:'help'}, {createdAt:now});assert.equal(calls,0);assert.equal(times,0);
 await A.reply('我要起卦', {kind:'new'}, {id:'u0',createdAt:now});let msg=state.messages.at(-1);assert.equal(msg.divination.status,'needs_input');assert.equal(times,0);assert.equal(calls,0);
 await A.reply('今天九点多一片叶子落在头上，想问出行', {kind:'continue',source:msg}, {id:'u1',createdAt:now+1});msg=state.messages.at(-1);assert.equal(msg.divination.status,'needs_input');assert.ok(msg.text.includes('上午还是晚上'));assert.equal(times,0);
 fail=true;await A.reply('是上午', {kind:'continue',source:msg}, {id:'u2',createdAt:now+2});msg=state.messages.at(-1);assert.equal(msg.divination.status,'failed');assert.equal(msg.divination.result.base.name,'风天小畜');assert.equal(times,1);
 const old=JSON.parse(JSON.stringify(msg));fail=false;await A.retry(msg.id);msg=state.messages.at(-1);assert.equal(times,1);assert.equal(msg.divination.status,'complete');assert.deepEqual(msg.divination.method,old.divination.method);
 await A.reply('继续解读这个卦', {kind:'followup',source:msg},{id:'u3',createdAt:now+86400000});assert.equal(times,1);assert.equal(state.messages.at(-1).divination.result.base.name,'风天小畜');assert.equal(state.messages.at(-1).divination.method.method,'image');
 assert.ok(M.card(JSON.parse(JSON.stringify(msg.divination))).includes('物象起卦'));
});
test('model method identification is stored before interpretation and selection retries retain requested instant',async()=>{
 const state={chatSession:{id:'model'},messages:[],busy:false};let fail=true,selection=0;
 A.init({state,profile:()=>({keyConfigured:true}),progress:()=>{},render:()=>{},api:async(a,p)=>{
  if(a==='saveMessage')return true;if(a==='meihuaTime')return M.previewTime(p.timestamp);
  if(a==='ask'){if(p.tool.name==='select_meihua_method'){selection++;if(fail)throw Error('识别断网');return {text:JSON.stringify({method:'image',upper:'乾',lower:'兑',upperEvidence:'父亲',lowerEvidence:'正西',timeText:'今天上午十点',reason:'对象与方位',clarification:''})};}
   assert.ok(state.messages.at(-1).divination.result);return {text:JSON.stringify({present:'现状',process:'过程',outcome:'倾向',advice:'建议'})};}throw Error(a);
 }});
 await A.reply('今天上午十点父亲从正西来，帮我起卦',{kind:'new'},{id:'u',createdAt:now});let msg=state.messages[0];assert.equal(msg.divination.stage,'selection');assert.equal(msg.divination.status,'failed');assert.equal(msg.divination.time,undefined);
 fail=false;await A.retry(msg.id);assert.equal(selection,2);msg=state.messages[0];assert.equal(msg.divination.status,'complete');assert.equal(msg.divination.requestedAt,now);assert.equal(msg.divination.result.base.upper,1);assert.equal(msg.divination.result.base.lower,2);
});
test('clarification card waits for explicit confirmation, rejects empty and duplicate submits, and can cancel',async()=>{
 const state={chatSession:{id:'card'},messages:[],busy:false};let asks=0,times=0;
 A.init({state,profile:()=>({keyConfigured:true}),progress:()=>{},render:()=>{},api:async(a,p)=>{
  if(a==='saveMessage')return true;if(a==='meihuaTime'){times++;return M.previewTime(p.timestamp);}
  if(a==='ask'){asks++;return {text:JSON.stringify({present:'现状',process:'过程',outcome:'倾向',advice:'建议'})};}throw Error(a);
 }});
 await A.reply('今天九点多叶子落在我头上，帮我起卦问出行',{kind:'new'},{id:'u',createdAt:now});const msg=state.messages[0];
 const html=M.card(msg.divination);assert.ok(html.includes('确认起卦'));assert.ok(html.includes('data-meihua-choice="上午"'));assert.equal((html.match(/<svg/g)||[]).length,0);assert.equal(asks,0);assert.equal(times,0);
 await assert.rejects(()=>A.confirmClarification(msg.id,''),/选择或填写/);assert.equal(asks,0);
 await Promise.all([A.confirmClarification(msg.id,'上午'),A.confirmClarification(msg.id,'上午')]);assert.equal(asks,1);assert.equal(times,1);assert.equal(state.messages.filter(m=>m.role==='user').length,1);assert.equal(state.messages[0].divination.status,'answered');
 assert.equal(state.messages.at(-1).divination.result.base.name,'风天小畜');await A.confirmClarification(msg.id,'晚上');assert.equal(times,1);
 await A.reply('我要起卦',{kind:'new'},{id:'u2',createdAt:now});const cancel=state.messages.at(-1);await A.confirmClarification(cancel.id,'',true);assert.equal(state.messages.at(-1).divination.status,'cancelled');assert.equal(asks,1);
});

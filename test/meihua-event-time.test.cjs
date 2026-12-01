const test=require('node:test'),assert=require('node:assert/strict');
const F=require('../app/src/main/assets/meihua-methods'),M=require('../app/src/main/assets/meihua'),A=require('../app/src/main/assets/meihua-assistant');
const now=Date.parse('2026-11-17T18:34:00+08:00');
const original='帮我起卦：早上九点多的时候，骑单车居然有片叶子掉我头上了，你觉得有可能是什么征兆呢？我当时想的是，这份实习工作是不是快要结束了呢？而且身体有些许不适，因为昨晚一整晚没睡好，都被热醒了';
const morning=Date.parse('2026-11-17T09:00:00+08:00');
test('reported text: primary event morning clock is isolated from last-night background',()=>{
 const p=F.select(original,now),r=M.cast(M.previewTime(p.timestamp),p);
 assert.equal(p.timestamp,morning);assert.equal(r.time.lunar.hourBranch,'巳');assert.equal(r.time.lunar.hourNumber,6);
 assert.equal(r.base.name,'风天小畜');assert.equal(r.moving,6);
 assert.ok(p.eventText.includes('早上九点多'));assert.ok(!p.eventText.includes('昨晚'));assert.ok(p.supportingContext.includes('昨晚一整晚没睡好'));assert.ok(p.supportingContext.includes('实习工作'));
});
test('AM/PM and dates qualify their own clock only, regardless of narrative order',()=>{
 for(const s of ['早上九点多叶子掉头上，因为昨晚没睡好','昨晚没睡好。早上九点多叶子落头上','昨晚没睡好，早上九点多叶子落头上','早晨9点叶子落头上，晚上还得上班','昨天下午很忙，今天早上九点叶子落头上'])assert.equal(F.timeOf(s,now).timestamp,morning,s);
 assert.equal(F.timeOf('昨天下午三点半，今天上午要上班',now).timestamp,Date.parse('2026-11-16T15:30:00+08:00'));
 assert.throws(()=>F.timeOf('九点多叶子落头上，因为昨晚没睡好',now),/上午还是晚上/);
 assert.throws(()=>F.timeOf('昨晚两点醒来，早上九点叶落',now),/多个时间/);
 assert.equal(F.timeOf('今早九点叶落',now).timestamp,morning);
 assert.equal(F.timeOf('昨夜九点叶落',now).timestamp,Date.parse('2026-11-16T21:00:00+08:00'));
 assert.equal(F.timeOf('傍晚六点叶落',now).timestamp,Date.parse('2026-11-17T18:00:00+08:00'));
 assert.equal(F.timeOf('昨天上午九点左右\n补充：上午九点之后',now).timestamp,Date.parse('2026-11-16T09:00:00+08:00'));
});
test('main scene excludes timed supporting events and future question deadlines',()=>{
 assert.equal(F.select('早上九点多叶子掉头上。昨晚两点醒来睡不好，想问实习。',now).timestamp,morning);
 assert.equal(F.select('今天早上九点叶子掉头上，想问明天的面试',now).timestamp,morning);
 assert.throws(()=>F.select('叶子掉头上。昨晚两点睡不好，想问工作',now),/主事件.*日期和时辰/);
 assert.equal(F.select('早上九点叶子掉头上，因为昨晚两点醒来，帮我起卦',now),null,'complex mixed events go through model extraction');
});
test('model selects a quoted main event; cannot bind background time or other-scene evidence',()=>{
 const event='早上九点叶子落头上',source=event+'，因为昨晚两点醒来睡不好，想问工作';
 const raw={method:'image',upper:'巽',lower:'乾',upperEvidence:'叶子',lowerEvidence:'头上',eventText:event,timeText:'九点'};
 assert.equal(F.validate(raw,source,now).timestamp,morning,'truncated model time still recovers original morning qualifier');
 assert.throws(()=>F.validate({...raw,timeText:'昨晚两点'},source,now),/主事件/);
 assert.throws(()=>F.validate({...raw,eventText:'叶子落头上',timeText:''},source,now),/主事件.*日期和时辰/);
 assert.throws(()=>F.validate({...raw,lowerEvidence:'睡不好'},source,now),/主事件/);
 assert.throws(()=>F.validate({...raw,eventText:'昨天晚上九点叶子落头上'},source,now),/原描述/);
});
require('./helpers/meihua-auto-choice.cjs')(A);

global.LifeDomain={uid:(()=>{let n=0;return()=>`event-${++n}`;})()};global.LifeWiki={parseJSON:JSON.parse};
test('interpretation receives supporting context while fixed cast keeps the primary event clock',async()=>{
 const state={chatSession:{id:'event-qa'},messages:[]};let payload,calendar=0;
 A.init({state,render(){},progress(){},profile:()=>({keyConfigured:true}),api:async(action,p)=>{
  if(action==='saveMessage')return true;if(action==='meihuaTime'){calendar++;assert.equal(p.timestamp,morning);return M.previewTime(p.timestamp);}
  if(action==='ask'){assert.equal(p.tool.name,'prepare_meihua_interpretation');payload=JSON.parse(p.messages.at(-1).content);return {model:'synthetic',text:JSON.stringify({present:'结合工作问题看当前状态。',process:'辅助背景仅用于解释。',outcome:'结果需结合实际核实。',advice:'先休息并确认实习安排。'})};}throw Error(action);
 }});
 await A.reply(original,{kind:'new'},{id:'user',createdAt:now});
 assert.equal(state.messages.at(-1).divination.status,'complete');assert.equal(calendar,1);assert.equal(payload.fixedCast.time.lunar.hourBranch,'巳');assert.equal(payload.question,original);
 assert.ok(!payload.castingEvent.includes('昨晚'));assert.ok(payload.supportingContext.includes('昨晚'));assert.ok(payload.supportingContext.includes('实习工作'));
 const prior=state.messages.at(-1);await A.reply('继续解读这个卦',{kind:'followup',source:prior},{id:'followup',createdAt:now+1000});assert.equal(calendar,1);assert.ok(payload.supportingContext.includes('昨晚'));
});

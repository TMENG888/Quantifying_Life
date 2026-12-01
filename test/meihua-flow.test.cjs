const test=require('node:test'),assert=require('node:assert/strict'),M=require('../app/src/main/assets/meihua'),A=require('../app/src/main/assets/meihua-assistant');
require('./helpers/meihua-auto-choice.cjs')(A);

global.LifeDomain={uid:(()=>{let id=0;return()=>`cast-${++id}`;})()};global.LifeWiki={parseJSON:JSON.parse};
test('offline cast persists before model reply; failure, retry, follow-up and history preserve the instant',async()=>{
 const instant=Date.parse('2025-01-16T15:30:00+08:00'),saved=new Map(),state={chatSession:{id:'test'},messages:[],busy:false};let configured=false,fail=false,calendarCalls=0,asks=[];
 const env={state,profile:()=>({keyConfigured:configured}),progress:()=>{},render:()=>{},api:async(action,p)=>{
  if(action==='meihuaTime'){calendarCalls++;assert.equal(p.timestamp,instant);return M.previewTime(p.timestamp);}
  if(action==='saveMessage'){saved.set(p.message.id,structuredClone(p.message));return true;}
  if(action==='ask'){asks.push(p);assert.ok(saved.size>0);if(fail)throw Error('网络不可用');return {model:'mock',text:JSON.stringify({present:'结合革卦看面试，先准备清楚的自我介绍。',process:'姤卦提示重视沟通。',outcome:'咸卦可象征彼此感应。',advice:'核实岗位要求。'})};}
  throw Error(action);
 }};A.init(env);
 await A.reply('用梅花易数起卦：这次面试如何？',{kind:'new'},{id:'u1',createdAt:instant});
 let message=state.messages[0];assert.equal(message.divination.status,'failed');assert.equal(message.divination.result.base.name,'泽火革');assert.equal(asks.length,0);assert.equal(calendarCalls,1);
 configured=true;fail=true;await A.retry(message.id);message=state.messages[0];assert.equal(message.divination.error,'网络不可用');assert.equal(calendarCalls,1);
 fail=false;await A.retry(message.id);message=state.messages[0];assert.equal(message.divination.status,'complete');assert.equal(state.messages.length,1);assert.equal(message.divination.time.timestamp,instant);assert.ok(message.text.includes('面试'));assert.equal(calendarCalls,1);
 assert.ok(asks.at(-1).messages[1].content.includes('己日乃孚'));assert.ok(asks.at(-1).messages[1].content.includes('这次面试'));
 assert.match(asks.at(-1).messages[0].content,/现代白话断解/);assert.match(asks.at(-1).messages[0].content,/依据是什么—放到这件事中是什么意思/);
 assert.ok(JSON.parse(asks.at(-1).messages[1].content).referenceWiki.pages.some(p=>p.id==='book-interpretation'));
 const restored=JSON.parse(JSON.stringify(message));assert.ok(M.card(restored.divination).includes('泽山咸'));
 await A.reply('详细解释这个卦的过程',{kind:'followup',source:restored},{id:'u2',createdAt:instant+86400000});
 assert.equal(state.messages.length,2);assert.equal(state.messages[1].divination.time.timestamp,instant);assert.equal(calendarCalls,1);assert.equal(state.messages[1].divination.sourceMessageId,message.id);
 assert.match(asks.at(-1).messages[0].content,/重点回答追问的疑点/);assert.match(asks.at(-1).messages[0].content,/不能每次套成先难后易/);assert.match(asks.at(-1).messages[0].content,/禁止重新起卦/);
});

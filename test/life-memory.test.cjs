const test=require('node:test'),assert=require('node:assert/strict');
const M=require('../app/src/main/assets/life-memory.js');

test('record memory panel shows people, timed events, facts, observations and an empty relation state',()=>{
 const evidence=[{recordId:'r1',sourceVersion:2,start:0,end:5,text:'和小王吃饭',linkId:'l1',targetType:'event',targetId:'e1'}];
 const html=M.renderRecordDetails({
  status:{status:'completed'},
  entities:[{id:'p1',name:'小王'}],
  events:[{id:'e1',title:'和小王吃饭',description:'吃饭',localDate:'2026-12-31',localEndDate:'2026-12-31',timePrecision:'day',status:'completed',modality:'user_explicit',confirmation:'source_explicit',evidence}],
  facts:[{id:'f1',predicate:'正在换工作',objectText:'正在换工作',modality:'ai_inference',confirmation:'ai_candidate',evidence}],
  observations:[{id:'o1',label:'看起来疲惫',localFrom:'2026-12-31',localTo:'2026-12-31',timePrecision:'day',modality:'user_observation',confirmation:'observed',evidence}],
  relations:[],evidence
 });
 assert.match(html,/小王/);assert.match(html,/2026-12-31/);assert.match(html,/AI 推断 · 待确认/);assert.match(html,/你的观察/);
 assert.match(html,/记录没有涉及人际关系信息，未生成关系/);assert.match(html,/查看原文/);
 assert.doesNotMatch(html,/data-memory-correct|data-memory-revoke|data-memory-confirm|撤销关联|确认这条信息/);
});

test('person profile renders reverse record trace and graph renders no forced relationship',()=>{
 const profile=M.renderPerson({id:'p1',name:'小王',aliases:['王哥'],facts:[],events:[],relations:[],observations:[],records:[{recordId:'r1',recordTitle:'2026-12-31 · 吃饭',sourceVersion:2,start:0,end:5,text:'和小王吃饭'}]});
 assert.match(profile,/相关记录/);assert.match(profile,/2026-12-31/);assert.match(profile,/和小王吃饭/);assert.match(profile,/王哥/);
 assert.doesNotMatch(profile,/人物档案|别名：|暂无事实|暂无事件|暂无关系|暂无观察/);
 assert.match(M.renderGraph({nodes:[],edges:[]}),/没有关系信息时不会生成关系/);
 const graph=M.renderGraph({nodes:[{id:'p1',name:'小王',kind:'person',evidenceCount:2},{id:'p2',name:'老师',kind:'person',evidenceCount:3}],edges:[{kind:'relation',fromEntityId:'p1',toEntityId:'p2',predicate:'师生'}]});
 assert.match(graph,/memory-network-canvas/);assert.match(graph,/<svg/);assert.match(graph,/memory-network-relation/);assert.match(graph,/data-memory-person="p1"/);assert.match(graph,/data-memory-person="p2"/);
});

test('temporal labels preserve date ranges and unknown precision',()=>{
 assert.equal(M.timeText({localDate:'2026-12-01',localEndDate:'2026-12-31',timePrecision:'month'}),'2026-12-01 至 2026-12-31 · 月');
 assert.equal(M.timeText({rawTimeText:'某天',timePrecision:'unknown'}),'某天 · 时间未知');
});

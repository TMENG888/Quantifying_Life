const test = require('node:test');
const assert = require('node:assert/strict');
const A = require('../app/src/main/assets/wiki-agent.js');

// Synthetic fixtures only: no user backup, model credentials or network access.
const body = '帮助别人解决问题，钱只是副产品。知识方法可以学习，但不能执着。';
const source = {id:'record-a',type:'idea',title:'习惯与收获',date:'2026-12-01',createdAt:100,updatedAt:200};
const read = (text=body,version=200) => ({...source,version,start:0,end:text.length,text,bodyCharacters:text.length,hasMore:false,nextOffset:text.length});
const catalogArgs = {query:'',offset:0,limit:20};
const readArgs = {id:source.id,offset:0,limit:6000,version:0};
const finishArgs = (selections=[{evidenceId:'read-1',start:0,end:body.length}]) => ({resolvedQuestion:'我对于财富的看法是什么？',selections,scopeId:'',missingInformation:[]});
const call = (id,name,args,reasoning) => ({role:'assistant',content:null,...(reasoning?{reasoning_content:reasoning}:{}),tool_calls:[{id,type:'function',function:{name,arguments:JSON.stringify(args)}}]});
const baseSteps = () => [call('c1','browse_knowledge_catalog',catalogArgs),call('c2','read_knowledge_page',{id:'wiki-a',offset:0,limit:20}),call('c3','read_original_record',readArgs),call('c4','finish_evidence_selection',finishArgs())];
const goodAnswer = () => ({answer:'你把赚钱理解为帮助别人解决问题后的副产品。[1]',basis:'records',citations:['block-1'],followUps:[]});
const options = api => ({api,question:'还有吗',messages:[{sessionId:'s',role:'user',text:'我对于财富的看法是什么？'}],sessionId:'s',plan:{needsEvidence:true},now:new Date('2026-12-06T12:00:00+08:00')});
function mock({steps=baseSteps(),answers=[goodAnswer()],audits=[{verdict:'supported',issues:[]}],verify=()=>true,lifeRead=null}={}) {
  const seen=[];let round=0,answerIndex=0,auditIndex=0;
  const api=async(action,payload)=>{
    seen.push({action,payload:structuredClone(payload)});
    if(action==='verifyWikiSources') return verify();
    if(action==='verifyLifeSources') return verify();
    if(action==='searchLifeContext') return lifeRead?{query:payload.query,families:{knowledge:1,memory:0,wiki:0,records:0},knowledge:[{sourceType:'knowledge_card',sourceId:'card-1',title:'沟通方法',text:'先说事实，再说感受。'}],memory:[],wiki:[],records:[],coverage:{searched:['cards','memory','wiki','records']}}:{query:payload.query,families:{knowledge:0,memory:0,wiki:0,records:0},knowledge:[],memory:[],wiki:[],records:[],coverage:{searched:['cards','memory','wiki','records']}};
    if(action==='readLifeSource') return structuredClone(lifeRead);
    if(action==='wikiBrowse') {
      if(payload.command==='catalog')return {items:[{id:'wiki-a',topic:'习惯与财富',summary:'导航摘要',sourceCount:1}],total:1,hasMore:false};
      if(payload.command==='page')return {page:{id:'wiki-a',topic:'习惯与财富'},items:[source],total:1,hasMore:false};
      if(payload.command==='read')return {...read(),id:payload.id};
      if(payload.command==='records')return {items:[source],total:1,hasMore:false};
    }
    if(action==='ask') {
      if(payload.purpose==='knowledge-navigator') {assert.ok(round<steps.length,'unexpected navigator request');return {model:'synthetic-deepseek',message:steps[round++]};}
      if(payload.purpose==='knowledge-answer'||payload.purpose==='knowledge-answer-repair')return {model:'synthetic-deepseek',text:JSON.stringify(answers[Math.min(answerIndex++,answers.length-1)])};
      if(payload.purpose==='knowledge-verifier')return {model:'synthetic-deepseek',text:JSON.stringify(audits[Math.min(auditIndex++,audits.length-1)])};
    }
    throw Error('unexpected API '+action+' '+JSON.stringify(payload));
  };
  return {api,seen};
}
function pack(text=body) {const s=A.state();A.addRead(s,read(text));return A.select(s,finishArgs([{evidenceId:'read-1',start:0,end:text.length}]));}

test('directory → knowledge page → original read → selected evidence → answer and audit',async()=>{
  const m=mock(),result=await A.run(options(m.api));
  assert.equal(result.answer,goodAnswer().answer);
  assert.deepEqual(m.seen.filter(x=>x.action==='wikiBrowse').map(x=>x.payload.command),['catalog','page','read']);
  assert.deepEqual(m.seen.filter(x=>x.action==='ask').map(x=>x.payload.purpose),['knowledge-navigator','knowledge-navigator','knowledge-navigator','knowledge-navigator','knowledge-answer','knowledge-verifier']);
  assert.deepEqual(result.grounding.sourceVersions,[{id:source.id,updatedAt:200}]);
  assert.equal(result.knowledgeAgent.navigatorEffort,'high');assert.equal(result.knowledgeAgent.answerEffort,'high');
  const answerRequest=m.seen.find(x=>x.payload?.purpose==='knowledge-answer');
  assert.match(answerRequest.payload.messages[0].content,/像和熟人面对面聊天/);
  assert.match(answerRequest.payload.messages[0].content,/禁止用“先说明一个限制/);
  assert.doesNotMatch(answerRequest.payload.messages[0].content,/默认约300至600字/);
  const verifierRequest=m.seen.find(x=>x.payload?.purpose==='knowledge-verifier');
  assert.match(verifierRequest.payload.messages[0].content,/模板腔、报告腔/);
  assert.match(verifierRequest.payload.messages[0].content,/不得为了自然口吻删除必要的事实/);
  assert.equal(result.verification.effort,'high');
});

test('personal mind maps, cards and SOPs are searched and cited with their source type',async()=>{
 const text='先说事实，再说感受。';
 const doc={id:'knowledge:card:card-1',sourceType:'knowledge_card',sourceId:'card-1',title:'沟通方法',text,version:4};
 const steps=[
  call('life1','search_life_context',{query:'沟通方法',keywords:['沟通'],limit:6,dateStart:'',dateEnd:''}),
  call('life2','read_life_source',{sourceType:'knowledge_card',sourceId:'card-1'}),
  call('life3','finish_evidence_selection',{resolvedQuestion:'我整理的沟通方法是什么？',selections:[{evidenceId:'read-1',start:0,end:text.length}],scopeId:'',missingInformation:[]})
 ];
 const answer={answer:'你整理的沟通方法就是先说事实，再说感受。[1]',basis:'records',citations:['block-1'],followUps:[]};
 const m=mock({steps,lifeRead:doc,answers:[answer]});
 const result=await A.run(options(m.api));
 assert.equal(result.answer,answer.answer);
 assert.equal(result.knowledgeCitations[0].sourceType,'knowledge_card');
 assert.equal(result.knowledgeCitations[0].recordId,'knowledge:card:card-1');
 assert.equal(result.knowledgeCitations[0].sourceVersion,4);
 const navigator=m.seen.filter(x=>x.payload?.purpose==='knowledge-navigator');
 assert.deepEqual(navigator[0].payload.tools.map(x=>x.function.name).includes('search_life_context'),true);
 assert.match(navigator[0].payload.messages[0].content,/不能只看Wiki后宣布找不到/);
 const firstInput=JSON.parse(navigator[0].payload.messages[1].content);
 assert.equal(firstInput.initialLifeContext.knowledge[0].sourceType,'knowledge_card');
 assert.equal(firstInput.initialLifeSources[0].evidenceId,'read-1');
 assert.match(firstInput.initialLifeSources[0].text,/先说事实/);
 assert.deepEqual(m.seen.filter(x=>x.payload?.purpose==='knowledge-answer').length,1);
});

test('a matching mind map or knowledge card is preloaded into the navigator before it answers',async()=>{
 const text='先复述事实，再说感受。';
 const doc={id:'knowledge:mindmap_branch:theme-1:branch-1',sourceType:'knowledge_mindmap_branch',sourceId:'theme-1:branch-1',title:'沟通 · 汇报结构',text,version:7};
 const steps=[call('finish','finish_evidence_selection',{resolvedQuestion:'毕业汇报怎么说？',selections:[{evidenceId:'read-1',start:0,end:text.length}],scopeId:'',missingInformation:[]})];
 const m=mock({steps,lifeRead:doc,answers:[{answer:'你导图里写的是先复述事实，再说感受。[1]',basis:'records',citations:['block-1'],followUps:[]}]});
 const result=await A.run({...options(m.api),plan:{needsEvidence:true,keywords:['毕业','汇报']}});
 assert.equal(result.knowledgeCitations[0].sourceType,'knowledge_mindmap_branch');
 assert.equal(result.knowledgeCitations[0].recordId,'knowledge:mindmap_branch:theme-1:branch-1');
 const first=m.seen.find(x=>x.action==='ask'&&x.payload?.purpose==='knowledge-navigator');
 const input=JSON.parse(first.payload.messages[1].content);
 assert.equal(input.initialLifeSources[0].evidenceId,'read-1');
 assert.match(input.initialLifeSources[0].text,/先复述事实/);
 assert.deepEqual(m.seen.find(x=>x.action==='searchLifeContext').payload.keywords,['毕业','汇报']);
});

test('applying records can revise a source summary into a grounded recommendation for the current situation',async()=>{
 const question='我准备先定收费，再找人试用，顺序对吗？';
 const summary={...goodAnswer(),answer:'你的笔记说，帮助别人解决问题，钱只是副产品。[1]'};
 const applied={...goodAnswer(),answer:'我会先让一位目标用户试用，再决定怎么收费。先确认他有什么问题、用完后有没有解决，再拿这个结果判断是否值得收费。[1]'};
 const m=mock({answers:[summary,applied],audits:[{verdict:'revise',issues:['还没有回应用户问的先后顺序']},{verdict:'supported',issues:[]}]});
 const result=await A.run({...options(m.api),question,messages:[{role:'user',sessionId:'s',text:'我现在有一个可以试用的原型。'}],plan:{purpose:'record_application',needsEvidence:true}});
 assert.equal(result.answer,applied.answer);
 assert.equal(result.knowledgeCitations[0].recordId,source.id);
 assert.equal(result.grounding.purpose,'record_application');
 const requests=purpose=>m.seen.filter(x=>x.payload.purpose===purpose);
 assert.match(requests('knowledge-navigator')[0].payload.messages[0].content,/可迁移的方法、实践的结果、失败的反例和适用边界/);
 const initial=requests('knowledge-answer')[0];
 const repair=requests('knowledge-answer-repair')[0];
 assert.match(initial.payload.messages[0].content,/直接说你的判断或眼下可执行的做法/);
 assert.match(repair.payload.messages[0].content,/定点修复器/);
 assert.match(repair.payload.messages.at(-1).content,/只处理issues指向的句子/);
 const [audit]=requests('knowledge-verifier');
 const auditInput=JSON.parse(audit.payload.messages[1].content);
 assert.match(audit.payload.messages[0].content,/推导一个原文未写过的具体办法/);
 assert.equal(auditInput.conversation[0].text,'我现在有一个可以试用的原型。');
 assert.equal(auditInput.citationSources[0].text,body);
 assert.equal(result.verification.attempts,2);
});

test('tool errors are returned to the model so corrected arguments can continue',async()=>{
  const steps=[call('bad','browse_knowledge_catalog',{...catalogArgs,limit:21}),...baseSteps()];
  const m=mock({steps}),p=await A.navigate(options(m.api));
  const retry=m.seen.filter(x=>x.payload?.purpose==='knowledge-navigator')[1];
  assert.equal(JSON.parse(retry.payload.messages.filter(x=>x.role==='tool').at(-1).content).error,'KNOWLEDGE_TOOL_ERROR');
  assert.equal(p.records.length,1);assert.equal(p.trace[0].error,true);
});

test('history preserves user attachments and isolates sessions and failed sends',()=>{
  const h=A.history([
    {sessionId:'other',role:'user',text:'OTHER_SESSION_SECRET'},
    {sessionId:'s',role:'user',text:'FAILED_SEND',delivery:'failed'},
    {sessionId:'s',role:'user',promptText:'参考附件',text:'参考附件',attachmentText:'财富来自帮助别人解决问题',contextText:'参考附件\n财富来自帮助别人解决问题'},
    {sessionId:'s',role:'assistant',text:'先前回答',reasoning_content:'PRIVATE_REASONING'},
    {sessionId:'s',role:'user',text:'之前有关的记录'}
  ],'s');
  const raw=JSON.stringify(h);assert.match(raw,/财富来自帮助别人解决问题/);assert.match(raw,/之前有关的记录/);
  assert.doesNotMatch(raw,/OTHER_SESSION_SECRET|FAILED_SEND|PRIVATE_REASONING/);
});

test('unread evidence IDs, invented scope IDs, out-of-range and overlapping excerpts are rejected',()=>{
  const s=A.state();A.addRead(s,read());
  assert.throws(()=>A.select(s,finishArgs([{evidenceId:'invented',start:0,end:8}])),/证据/);
  assert.throws(()=>A.select(s,{...finishArgs(),scopeId:'invented'}),/scopeId/);
  assert.throws(()=>A.select(s,finishArgs([{evidenceId:'read-1',start:0,end:body.length+1}])),/证据/);
  assert.throws(()=>A.select(s,finishArgs([{evidenceId:'read-1',start:0,end:10},{evidenceId:'read-1',start:5,end:15}])),/重叠/);
});

test('block selection permits paraphrase and changed punctuation without copied quotes',()=>{
  const a={...goodAnswer(),answer:'你的记录把收入看作帮助他人之后的收获。[1]'},p=pack();
  const result=A.verifyAnswer(JSON.stringify(a),p);
  assert.equal(result.knowledgeCitations[0].text,body);
  assert.equal(result.knowledgeCitations[0].recordId,source.id);
  assert.equal(result.knowledgeCitations[0].sourceVersion,200);
  assert.equal(result.knowledgeCitations[0].start,0);
  assert.equal(result.knowledgeCitations[0].end,body.length);
  assert.equal(result.evidence,undefined);
  assert.throws(()=>A.verifyAnswer(JSON.stringify({...a,citations:['not-read']}),p),/引用/);
  assert.throws(()=>A.verifyAnswer(JSON.stringify({...a,citations:[]}),p),/引用/);
  assert.throws(()=>A.verifyAnswer(JSON.stringify({...a,answer:'错误编号[2]'}),p),/引用/);
  assert.throws(()=>A.verifyAnswer(JSON.stringify({...a,answer:'没有标记'}),p),/引用/);
});

test('multiple blocks in one record retain separate offsets and stable numbers',()=>{
  const s=A.state();A.addRead(s,read());
  const p=A.select(s,finishArgs([{evidenceId:'read-1',start:0,end:8},{evidenceId:'read-1',start:10,end:body.length}]));
  assert.deepEqual(p.availableCitationIds,['block-1','block-2']);
  const a={...goodAnswer(),answer:'后半段的观点。[1]',citations:['block-2']};
  const result=A.verifyAnswer(JSON.stringify(a),p);
  assert.equal(result.knowledgeCitations[0].number,1);assert.equal(result.knowledgeCitations[0].start,10);
  assert.equal(result.knowledgeCitations[0].text,body.slice(10));
});

test('short originals are valid blocks and literal code/link numbers are not citations',()=>{
  const text='今天好烦。',a={answer:'这条随笔写的是今天烦躁。[1]',basis:'records',citations:['block-1'],followUps:[]};
  assert.equal(A.verifyAnswer(JSON.stringify(a),pack(text)).answer,a.answer);
  assert.deepEqual(A.citationNumbers('正文[1][2] `a[9]` [8](https://example.com)\n```js\nx[7]\n```'),[1,2]);
});

test('the same source cannot mix different versions during reading',()=>{
  const s=A.state();A.addRead(s,read());assert.throws(()=>A.addRead(s,read(body,201)),e=>e.sourceChanged===true);
});

test('version changes before evidence submission prevent the answer call',async()=>{
  const m=mock({verify:()=>false});await assert.rejects(A.run(options(m.api)),e=>e.sourceChanged===true);
  assert.equal(m.seen.some(x=>x.payload?.purpose==='knowledge-answer'),false);
});

test('version changes during answering prevent displaying an otherwise valid answer',async()=>{
  const m=mock({verify:()=>false});await assert.rejects(A.answer(options(m.api),pack()),e=>e.sourceChanged===true);
});

test('real quote with unsupported conclusion is audited, repaired once, then reaudited',async()=>{
  const invented={...goodAnswer(),answer:'你的月收入已经达到十万元。[1]'};
  const m=mock({answers:[invented,goodAnswer()],audits:[{verdict:'revise',issues:['原文没有收入金额，不能推断月收入十万元。']},{verdict:'supported',issues:[]}]});
  const result=await A.answer(options(m.api),pack());assert.equal(result.answer,goodAnswer().answer);
   const asks=m.seen.filter(x=>x.action==='ask');assert.deepEqual(asks.map(x=>x.payload.purpose),['knowledge-answer','knowledge-verifier','knowledge-answer-repair','knowledge-verifier']);
  assert.match(JSON.stringify(asks[2].payload),/没有收入金额/);
   const repairInput=JSON.parse(asks[2].payload.messages[1].content);
   assert.equal(repairInput.issues[0].type,'unsupported_claim');
   assert.equal(repairInput.originalAnswer.answer,invented.answer);
  assert.equal(asks[1].payload.tool.name,'audit_wiki_answer');
});

test('date and attribution findings are passed as targeted repair instructions',async()=>{
 const initial={...goodAnswer(),answer:'你在10月中下旬形成了这条体会，打球后还总结了同样的方法。[1]'};
 const fixed={...goodAnswer(),answer:'10月12日的记录先写了这条体会，另一段是教学笔记里的方法，不把它当成你的打球总结。[1]'};
 const m=mock({answers:[initial,fixed],audits:[{verdict:'revise',issues:[
   {type:'wrong_date_scope',claim:'你在10月中下旬形成了这条体会',reason:'10月12日不能归入10月中下旬',action:'replace'},
   {type:'wrong_attribution',claim:'打球后还总结了同样的方法',reason:'原文是他人的教学笔记',action:'rewrite'}
 ]},{verdict:'supported',issues:[]} ]});
 const result=await A.answer(options(m.api),pack());
 const repair=m.seen.find(x=>x.payload?.purpose==='knowledge-answer-repair');
 const input=JSON.parse(repair.payload.messages[1].content);
 assert.equal(input.issues[0].type,'wrong_date_scope');
 assert.equal(input.issues[1].type,'wrong_attribution');
 assert.match(input.originalAnswer.answer,/10月中下旬/);
 assert.match(result.answer,/10月12日/);
});

test('repeated unsupported conclusions fail closed after a bounded repair attempt',async()=>{
  const m=mock({answers:[{...goodAnswer(),answer:'你的月收入已经达到十万元。[1]'}],audits:[{verdict:'revise',issues:['结论缺乏依据']}]});
  await assert.rejects(A.answer(options(m.api),pack()));
   assert.equal(m.seen.filter(x=>['knowledge-answer','knowledge-answer-repair'].includes(x.payload?.purpose)).length,2);
  assert.equal(m.seen.filter(x=>x.payload?.purpose==='knowledge-verifier').length,2);
});

test('one block reference repair does not consume the independent semantic repair allowance',async()=>{
  const badQuote={...goodAnswer(),citations:['invented']},badMeaning={...goodAnswer(),answer:'你的月收入已经达到十万元。[1]'};
  const m=mock({answers:[badQuote,badMeaning,goodAnswer()],audits:[{verdict:'revise',issues:['原文没有月收入金额']},{verdict:'supported',issues:[]}]});
  const result=await A.answer(options(m.api),pack());assert.equal(result.answer,goodAnswer().answer);assert.equal(result.verification.attempts,3);
   assert.deepEqual(m.seen.filter(x=>x.action==='ask').map(x=>x.payload.purpose),['knowledge-answer','knowledge-answer-repair','knowledge-verifier','knowledge-answer-repair','knowledge-verifier']);
});

test('semantic repair followed by a block reference error still has one format repair',async()=>{
  const badMeaning={...goodAnswer(),answer:'你的月收入已经达到十万元。[1]'},badQuote={...goodAnswer(),citations:['invented']};
  const m=mock({answers:[badMeaning,badQuote,goodAnswer()],audits:[{verdict:'revise',issues:['原文没有月收入金额']},{verdict:'supported',issues:[]}]});
  const result=await A.answer(options(m.api),pack());assert.equal(result.answer,goodAnswer().answer);assert.equal(result.verification.attempts,3);
   assert.deepEqual(m.seen.filter(x=>x.action==='ask').map(x=>x.payload.purpose),['knowledge-answer','knowledge-verifier','knowledge-answer-repair','knowledge-answer-repair','knowledge-verifier']);
});

test('repeated format failures stop after two answers and never reach semantic audit',async()=>{
  const m=mock({answers:[{...goodAnswer(),citations:['invented']}]});await assert.rejects(A.answer(options(m.api),pack()),/引用/);
   assert.equal(m.seen.filter(x=>['knowledge-answer','knowledge-answer-repair'].includes(x.payload?.purpose)).length,2);assert.equal(m.seen.filter(x=>x.payload?.purpose==='knowledge-verifier').length,0);
});

test('mixed failure categories cannot trigger a fourth answer attempt',async()=>{
  const badQuote={...goodAnswer(),citations:['invented']},badMeaning={...goodAnswer(),answer:'你已赚十万元。[1]'};
  const m=mock({answers:[badQuote,badMeaning,badQuote],audits:[{verdict:'revise',issues:['没有金额依据']}]});
   await assert.rejects(A.answer(options(m.api),pack()));assert.equal(m.seen.filter(x=>['knowledge-answer','knowledge-answer-repair'].includes(x.payload?.purpose)).length,3);
});

test('contradictory semantic audit verdict and issues fail validation',async()=>{
  for(const audit of [{verdict:'supported',issues:['缺少依据']},{verdict:'revise',issues:[]}]){
    const m=mock({audits:[audit]});await assert.rejects(A.answer(options(m.api),pack()),/核验格式无效/);
     assert.equal(m.seen.filter(x=>['knowledge-answer','knowledge-answer-repair'].includes(x.payload?.purpose)).length,2);
  }
});

test('malformed semantic audit cannot mark an answer verified',async()=>{
  const m=mock({audits:[{verdict:'maybe',issues:[]}]});await assert.rejects(A.answer(options(m.api),pack()));
});

test('reasoning content is returned in subsequent tool rounds but excluded from persisted result',async()=>{
  const steps=baseSteps();steps[0].reasoning_content='PRIVATE_NAVIGATOR_REASONING';
  const m=mock({steps}),result=await A.run(options(m.api));
  const later=m.seen.filter(x=>x.payload?.purpose==='knowledge-navigator')[1];
  assert.equal(later.payload.messages.find(x=>x.role==='assistant').reasoning_content,'PRIVATE_NAVIGATOR_REASONING');
  assert.doesNotMatch(JSON.stringify(result),/PRIVATE_NAVIGATOR_REASONING/);
  assert.doesNotMatch(JSON.stringify(m.seen.filter(x=>['knowledge-answer','knowledge-verifier'].includes(x.payload?.purpose))),/PRIVATE_NAVIGATOR_REASONING/);
});

test('cannot finish a fabricated evidence package without browsing the actual catalog',async()=>{
  const steps=[call('premature','finish_evidence_selection',finishArgs([])),...baseSteps()];
  const m=mock({steps}),p=await A.navigate(options(m.api));assert.equal(p.trace[0].error,true);
  assert.match(p.trace[0].message,/浏览知识目录/);assert.equal(p.records.length,1);
});

test('sixteen original reads in one batch are allowed and expose accurate remaining budget',async()=>{
  const batch={role:'assistant',content:null,reasoning_content:'PRIVATE_BATCH_REASONING',tool_calls:Array.from({length:16},(_,i)=>call('read-call-'+i,'read_original_record',{...readArgs,id:'record-'+i}).tool_calls[0])};
  const steps=[call('catalog','browse_knowledge_catalog',catalogArgs),batch,call('finish','finish_evidence_selection',finishArgs())];
  const m=mock({steps}),p=await A.navigate(options(m.api));
  assert.equal(p.records[0].id,'record-0');assert.equal(p.coverage.readCalls,16);
  const requests=m.seen.filter(x=>x.payload?.purpose==='knowledge-navigator');
  const afterCatalog=JSON.parse(requests[1].payload.messages.at(-1).content);
  assert.deepEqual(afterCatalog.executionBudget,{remainingCalls:31,remainingRounds:15,remainingReadCharacters:120000,readSources:0});
  const afterReads=JSON.parse(requests[2].payload.messages.at(-1).content);
  assert.deepEqual(afterReads.executionBudget,{remainingCalls:15,remainingRounds:14,remainingReadCharacters:120000-body.length*16,readSources:16});
  assert.match(afterReads.instruction,/足够就提交/);
  assert.equal(requests[2].payload.messages.filter(x=>x.role==='assistant').at(-1).reasoning_content,'PRIVATE_BATCH_REASONING');
  assert.doesNotMatch(JSON.stringify(p),/PRIVATE_BATCH_REASONING/);
});

test('seventeen tool calls in one batch fail before any tool runs',async()=>{
  const batch={role:'assistant',content:null,tool_calls:Array.from({length:17},(_,i)=>call('c-'+i,'browse_knowledge_catalog',catalogArgs).tool_calls[0])};
  const m=mock({steps:[batch]});await assert.rejects(A.navigate(options(m.api)),/单轮知识工具调用过多/);
  assert.equal(m.seen.some(x=>x.action==='wikiBrowse'),false);
});

test('the final 32nd call can submit evidence and budget reminder reserves that call',async()=>{
  const batch=(start,n)=>({role:'assistant',content:null,tool_calls:Array.from({length:n},(_,i)=>call('c-'+(start+i),'browse_knowledge_catalog',catalogArgs).tool_calls[0])});
  const m=mock({steps:[batch(0,16),batch(16,15),call('finish','finish_evidence_selection',finishArgs([]))]});
  const p=await A.navigate(options(m.api));assert.equal(p.records.length,0);assert.equal(p.trace.length,31);
  const last=m.seen.filter(x=>x.payload?.purpose==='knowledge-navigator').at(-1);
  const reminder=JSON.parse(last.payload.messages.at(-1).content);assert.equal(reminder.executionBudget.remainingCalls,1);assert.match(reminder.instruction,/预留1次finish_evidence_selection/);
  const overflow=mock({steps:[batch(0,16),batch(16,16),call('finish','finish_evidence_selection',finishArgs([]))]});
  await assert.rejects(A.navigate(options(overflow.api)),/调用上限/);
});

test('selected block boundaries cannot split emoji surrogate pairs',()=>{
 const s=A.state(),text='甲😀乙';A.addRead(s,read(text));
 for(const [start,end] of [[0,2],[2,4]])assert.throws(()=>A.select(s,finishArgs([{evidenceId:'read-1',start,end}])),/截断字符/);
 const p=A.select(s,finishArgs([{evidenceId:'read-1',start:1,end:3}]));assert.equal(p.records[0].excerpts[0].text,'😀');
});

test('display numbers follow selected citation order rather than source block suffix',()=>{
 const s=A.state();A.addRead(s,read());const p=A.select(s,finishArgs([{evidenceId:'read-1',start:0,end:8},{evidenceId:'read-1',start:10,end:body.length}]));
 const result=A.verifyAnswer(JSON.stringify({...goodAnswer(),answer:'先讲后半段[1]，再讲前半段[2]。',citations:['block-2','block-1']}),p);
 assert.deepEqual(result.knowledgeCitations.map(c=>[c.number,c.blockId,c.start]),[[1,'block-2',10],[2,'block-1',0]]);
});

test('semantic verifier receives sources in displayed number order without ambiguous block suffixes',async()=>{
 const s=A.state();A.addRead(s,read());const p=A.select(s,finishArgs([{evidenceId:'read-1',start:0,end:8},{evidenceId:'read-1',start:10,end:body.length}]));
 const a=A.verifyAnswer(JSON.stringify({...goodAnswer(),answer:'后半段[1]，前半段[2]。',citations:['block-2','block-1']}),p),m=mock();
 await A.auditAnswer(options(m.api),p,a);
 const payload=JSON.parse(m.seen[0].payload.messages[1].content);
 assert.deepEqual(payload.citationSources.map(c=>[c.number,c.text]),[[1,body.slice(10)],[2,body.slice(0,8)]]);
 assert.equal(payload.answer.citations,undefined);assert.equal(payload.evidencePackage,undefined);
});

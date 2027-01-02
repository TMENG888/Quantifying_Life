const {test}=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs');
const A=require('../app/src/main/assets/assistant-intent.js'),W=require('../app/src/main/assets/wiki.js'),C=require('../app/src/main/assets/conversation.js');
const plan=()=>({intent:'general',purpose:'conversation',topic:'',keywords:[],dateStart:'',dateEnd:'',recordTypes:[],recordCollection:'',retrievalMode:'search',needsEvidence:false,allowGeneral:false});
const choice=(action='records',more={})=>({action,destination:'',urls:[],clarification:'',...(action==='records'?{plan:plan()}:{}),...more});
test('personal knowledge and people-memory questions require evidence retrieval instead of an empty-chat answer',()=>{
 assert.match(A.instructions,/思维导图\/知识卡\/知识关系\/SOP/);
 assert.match(A.instructions,/人物、关系、事件、事实、情绪或状态/);
 assert.match(A.instructions,/最近一次、上次、现在/);
 assert.match(A.instructions,/records \+ needsEvidence=true/);
});
test('an uploaded image and the user text are sent together to DeepSeek intent recognition',async()=>{
 let captured;
 const result=await A.run({
  text:'你看下',attachment:{kind:'image',name:'Screenshot.jpg',data:'data:image/jpeg;base64,AAAA'},
  api:async(_op,payload)=>{captured=payload;return {model:'synthetic',text:JSON.stringify(choice('records',{plan:{...plan(),intent:'record',purpose:'record',needsEvidence:false}}))};}
 });
 assert.equal(result.action,'records');
 assert.ok(Array.isArray(captured.messages[1].content));
 assert.deepEqual(captured.messages[1].content.map(x=>x.type),['text','image_url']);
 assert.match(captured.messages[1].content[0].text,/你看下/);
 assert.equal(captured.messages[1].content[1].image_url.url,'data:image/jpeg;base64,AAAA');
 assert.match(A.instructions,/同时收到图片和用户文字/);
});
test('substantive personal disclosures are flagged for background memory even when the current reply needs clarification',()=>{
 const decision=choice('clarify',{clarification:'你希望我帮你分析还是整理成记录？',memorySource:true});
 assert.equal(A.validate(decision,{text:'我在实验室认识了一个同学，后来基本没再联系。'}).memorySource,true);
 assert.equal(A.validate(choice('records',{plan:plan()}),{text:'帮我看看这段代码'}).memorySource,false);
 assert.throws(()=>A.validate(choice('records',{memorySource:'yes'}),{text:'x'}),/生活记忆来源标识/);
 assert.match(A.instructions,/不改变当前回复/);
 assert.match(A.instructions,/不要先追问“记录还是聊聊”/);
});
test('memory corrections use a real candidate option instead of a free-form memory id',()=>{
 const options={text:'把老师那条事件改成见面沟通',memoryOptions:[{id:'event-1',type:'event',label:'向老师展示截图',value:'向老师展示截图'}]};
 const review=choice('memory_review',{memoryReview:{targetType:'event',targetId:'event-1',operation:'correct',value:'见面沟通'}});
 assert.equal(A.validate(review,options).memoryReview.value,'见面沟通');
 assert.throws(()=>A.validate(choice('memory_review',{memoryReview:{targetType:'event',targetId:'invented',operation:'correct',value:'x'}}),options),/记忆选项已变化/);
 assert.throws(()=>A.validate(choice('memory_review',{memoryReview:{targetType:'event',targetId:'event-1',operation:'correct',value:''}}),options),/正确内容/);
 assert.match(A.instructions,/所有纠正统一通过这里完成/);
});
test('a relationship answer only resolves the current question in its own conversation',()=>{
 const question={id:'q',role:'assistant',sessionId:'first',relationshipQuestion:{sourceMessageId:'u',question:'阿兰和你说的姐姐是同一个人吗？',mentions:['阿兰','姐姐']}};
 const messages=[{id:'u',role:'user',sessionId:'first',text:'昨天和我姐姐、阿兰去公园。'},question];
 const followUp=choice('relationship_clarification',{relationshipClarification:{questionId:'q',operation:'answer'}});
 const options={text:'是同一个人',sessionId:'first',messages};
 assert.equal(A.context(options).pendingRelationshipQuestion.id,'q');
 assert.equal(A.validate(followUp,options).action,'relationship_clarification');
 assert.throws(()=>A.validate(followUp,{...options,sessionId:'second'}),/追问已失效/);
 assert.throws(()=>A.validate(followUp,{...options,messages:[...messages,{role:'assistant',sessionId:'first',text:'已收到'}]}),/追问已失效/);
});
test('every input, including links and keywords, goes through the model; no fallback',async()=>{
 for(const text of ['你好','导入 https://mp.weixin.qq.com/s/a','不是随笔，放工作日志','我想起卦','这周一到上上周二的工资']){
  let calls=0;const result=await A.run({text,api:async(op,p)=>{calls++;assert.equal(p.purpose,'assistant-intent');assert.equal(p.tool.name,'route_assistant_intent');return {text:JSON.stringify(choice('clarify',{clarification:'请确认需求'})),model:'deepseek'};}});
  assert.equal(result.action,'clarify');assert.equal(calls,1);
 }
 await assert.rejects(()=>A.run({text:'保存为随笔',api:async()=>{throw Error('HTTP 429');}}),/429/);
});
test('unknown action, missing mount/candidate and bad plan fail closed',()=>{
 for(const c of [choice('unknown'),choice('mounted_record'),choice('candidate_revision'),choice('open_editor'),choice('records',{plan:{...plan(),needsEvidence:undefined}})])assert.throws(()=>A.validate(c,{}));
});
test('schema repair goes back to DeepSeek once and never invents a local intent',async()=>{
 let calls=0;const o={text:'你好',api:async(op,p)=>{calls++;assert.equal(p.purpose,'assistant-intent');if(calls===2)assert.ok(p.messages.at(-1).content.includes('参数校验失败'));return {text:calls===1?'{}':JSON.stringify(choice()),model:'deepseek'};}};
 assert.equal((await A.run(o)).action,'records');assert.equal(calls,2);
 calls=0;await assert.rejects(()=>A.run({...o,api:async()=>{calls++;return {text:'{}'};}}));assert.equal(calls,2);
});

test('record retrieval intents and purposes cannot opt out of original evidence',()=>{
 for(const p of [
  ...['history','topic','insight'].map(intent=>({...plan(),intent})),
  ...['record_evidence','record_overview','record_application'].map(purpose=>({...plan(),purpose}))
 ]){
  const decision=choice('records',{plan:p});
  assert.throws(()=>A.validate(decision,{text:'那6条随笔写了什么？'}),/needsEvidence=true/);
  assert.equal(p.needsEvidence,false,'validation must not silently rewrite the model decision');
  assert.equal(A.validate(choice('records',{plan:{...p,needsEvidence:true}}),{}).plan.needsEvidence,true);
 }
 for(const intent of ['record','update','general']){
  const p={...plan(),intent};
  assert.equal(A.validate(choice('records',{plan:p}),{}).plan.needsEvidence,false);
 }
});

test('applying past records uses evidence search without creating a task or treating advice as a catalog request',async()=>{
 const text='面试复盘我准备把每题都反复背，先练这一点对吗？';
 const response=choice('records',{plan:{...plan(),intent:'insight',purpose:'record_application',topic:'面试复盘',needsEvidence:true}});
 const result=await A.run({text,api:async(action,request)=>{
  assert.equal(action,'ask');
  assert.match(request.messages[0].content,/即使没有说“查知识库”/);
  assert.ok(request.tool.parameters.properties.plan.properties.purpose.enum.includes('record_application'));
  return {text:JSON.stringify(response)};
 }});
 assert.equal(result.plan.purpose,'record_application');
 assert.equal(result.plan.allowGeneral,false);
 assert.throws(()=>A.validate({...response,plan:{...response.plan,retrievalMode:'scope'}},{text}),/retrievalMode=search/);
});

test('six-reflection follow-up returns contradictory routing to the model and keeps the repaired scope',async()=>{
 const bad=choice('records',{plan:{...plan(),intent:'history',purpose:'record_overview',dateStart:'2026-11-22',dateEnd:'2026-11-29',recordTypes:['idea','experience'],retrievalMode:'scope'}});
 const fixed={...bad,plan:{...bad.plan,needsEvidence:true}};let calls=0;
 const result=await A.run({text:'那6条随笔写了什么？',sessionId:'s',messages:[{sessionId:'s',role:'assistant',text:'11月22日至29日有6条随笔。'}],api:async(op,p)=>{
  calls++;assert.equal(p.purpose,'assistant-intent');
  if(calls===2){assert.match(p.messages.at(-1).content,/needsEvidence=true/);assert.equal(JSON.parse(p.messages.at(-2).content).plan.needsEvidence,false);}
  return {model:'synthetic',text:JSON.stringify(calls===1?bad:fixed)};
 }});
 assert.equal(calls,2);assert.equal(result.plan.needsEvidence,true);assert.equal(result.plan.dateStart,'2026-11-22');assert.equal(result.plan.dateEnd,'2026-11-29');assert.deepEqual(result.plan.recordTypes,['idea','experience']);
});

test('persistent evidence contradictions fail after one model repair without a local fallback',async()=>{
 let calls=0;await assert.rejects(A.run({text:'还有吗',api:async()=>{calls++;return {text:JSON.stringify(choice('records',{plan:{...plan(),intent:'topic'}}))};}}),/needsEvidence=true/);assert.equal(calls,2);
});

test('purpose enum and required recordTypes cannot bypass evidence consistency checks',()=>{
 for(const purpose of [undefined,null,'','record_overview_typo'])assert.throws(()=>A.validate(choice('records',{plan:{...plan(),purpose}}),{}),/用途|schema/);
 for(const recordTypes of [undefined,null,'idea',{}])assert.throws(()=>A.validate(choice('records',{plan:{...plan(),recordTypes}}),{}),/类型|schema/);
 assert.equal(A.validate(choice('records',{plan:plan()}),{}).plan.purpose,'conversation');
});

test('record creation and updates cannot be misrouted into read-only evidence answering',()=>{
 for(const intent of ['record','update']){
  assert.throws(()=>A.validate(choice('records',{plan:{...plan(),intent,needsEvidence:true}}),{}));
  assert.equal(A.validate(choice('records',{plan:{...plan(),intent,needsEvidence:false}}),{}).plan.intent,intent);
 }
});
test('only user-supplied HTTPS URLs can be dispatched',()=>{
 const url='https://mp.weixin.qq.com/s/example';
 assert.equal(A.validate(choice('article_import',{urls:[url]}),{text:'导入 '+url}).urls[0],url);
 assert.throws(()=>A.validate(choice('article_import',{urls:[url]}),{messages:[{role:'assistant',text:url}]}));
 assert.throws(()=>A.validate(choice('article_import',{urls:['https://evil.example']}),{text:url}));
 assert.throws(()=>A.validate(choice('article_import',{urls:['http://example.com']}),{text:'http://example.com'}));
});
test('conversation, divination and URLs cannot leak across sessions',()=>{
 const messages=[{id:'old',sessionId:'other',role:'assistant',text:'private',divination:{version:1,time:{},status:'needs_method'}},{id:'mine',sessionId:'here',role:'assistant',text:'current',divination:{version:1,time:{},status:'needs_method'}}];
 const o={messages,sessionId:'here'},d=id=>choice('meihua',{divination:{kind:'method_reply',sourceMessageId:id,correction:false}});
 assert.throws(()=>A.validate(d('old'),o));assert.equal(A.validate(d('mine'),o).selection.source.id,'mine');assert.equal(A.context(o).recentConversation.length,1);
});
test('four record destinations are explicit, mutually exclusive and preserve text',()=>{
 for(const [destination,type,collection] of [['notes','learning','notes'],['learning','learning','learning'],['thoughts','idea',undefined],['work_log','work_note',undefined]]){
  const r=JSON.parse(A.recordReply(JSON.stringify({records:[{destination,type:'wrong',recordCollection:'wrong',note:'原文\n![图片](local://image)'}]}))).records[0];
  assert.equal(r.type,type);assert.equal(r.recordCollection,collection);assert.equal(r.note,'原文\n![图片](local://image)');
 }
 assert.throws(()=>A.recordReply('{"records":[{"type":"idea"}]}'));
 assert.throws(()=>A.recordReply('{"records":[{"destination":"work_log"}]}','thoughts'),/栏目与本轮意图不一致/);
});
test('model retrieval date/type and knowledge permission override old regexes',()=>{
 const p={...plan(),intent:'history',dateStart:'2026-11-01',dateEnd:'2026-11-30',recordTypes:['work_note'],needsEvidence:true,allowGeneral:false,modelRouted:true};
 const rows=[{id:'1',type:'work_note',date:'2026-11-02',title:'日志',note:'工作',tags:[],durationMinutes:0}];
 const context=W.context(rows,[],'今天的学习笔记',p,new Date('2026-12-06T10:00:00'));
 assert.equal(context.records[0].id,'1');assert.equal(C.needsEvidence(p,'你好'),true);
 assert.equal(C.groundedContext({records:[]},p,'可以补充通用知识').allowGeneral,false);
 assert.equal(C.groundedContext({records:[]},{...p,allowGeneral:true},'其他').allowGeneral,true);
});
test('send entry contains no legacy semantic routers or record fallbacks',()=>{
 const s=fs.readFileSync(require.resolve('../app/src/main/assets/app.js'),'utf8').split('async function send(retryMessage=null,edit=null){')[1].split('async function saveCandidate')[0];
 for(const forbidden of ['.intent(text)','openIntent(text)','MeihuaAssistant.route','directPlan(','recordScope(','clockRequest(','workDraft(','learningTimeRequest(','LifeLinks.bare(','LifeLinks.noteRecords(','LifeLinks.guardRecords('])assert.ok(!s.includes(forbidden),forbidden);
 assert.ok(s.includes('AssistantIntent.run('));assert.ok(s.indexOf("await api('saveMessage'")<s.indexOf('AssistantIntent.run('));
});

const essayNote='今天绑鞋带时鞋带忽然断了，我想到事物都会变化。\n这只是我自己的感悟。';
test('a date-only essay keeps the exact text and exposes an optional grounded relationship question',async()=>{
 const note='昨天和我姐姐、阿兰逛了旧书摊，回来觉得很放松。';
 const output={answer:'',records:[{destination:'thoughts',date:'2026-12-05',note,occurredAt:'',timePrecision:'date'}],citations:[],
  relationshipQuestion:{question:'阿兰和你说的姐姐是同一人吗？',mentions:['阿兰','姐姐']}};
 let calls=0;
 const run=()=>A.prepareRecords({request:candidateRequest(),destination:'thoughts',intent:'record',sourceText:note,parse:C.parseReply,
  api:async()=>{calls++;return {text:JSON.stringify(output)};}});
 const result=await run();
 assert.equal(calls,1);
 assert.equal(result.parsed.records[0].note,note);
 assert.equal(result.parsed.records[0].date,'2026-12-05');
 assert.equal(result.parsed.records[0].occurredAt,'');
 assert.equal(result.parsed.records[0].timePrecision,'date');
 assert.deepEqual(result.relationshipQuestion,output.relationshipQuestion);
 output.relationshipQuestion.mentions=['阿兰','凭空出现的人'];
 assert.equal((await run()).relationshipQuestion,undefined);
});
const essayCandidate=(extra={})=>({destination:'thoughts',date:'2026-12-06',title:'鞋带与变化',note:essayNote,...extra});
const candidateResponse=record=>({model:'synthetic',text:JSON.stringify({answer:'请确认这条随笔。',records:[record],citations:[]})});
const candidateRequest=()=>({purpose:'assistant-record',messages:[{role:'system',content:'当前手机本地时间 2026-12-06T17:00:33；栏目 thoughts。'},{role:'user',content:essayNote},{role:'user',content:'对，记成随笔'}],tool:{name:'prepare_life_records',description:'仅准备候选，不保存',parameters:{type:'object'}}});

test('missing essay occurrence time is repaired by the model without rewriting user note or original request',async()=>{
 const request=candidateRequest(),original=structuredClone(request),calls=[];
 const result=await A.prepareRecords({request,destination:'thoughts',intent:'record',parse:C.parseReply,api:async(action,p)=>{
  assert.equal(action,'ask');calls.push(structuredClone(p));
  return candidateResponse(essayCandidate(calls.length===1?{}:{occurredAt:'2026-12-06T17:00:33'}));
 }});
 assert.equal(calls.length,2);assert.match(calls[1].messages.at(-1).content,/发生时间无效/);
 assert.match(calls[1].messages.at(-1).content,/保留用户要保存的逐字原文和指定栏目/);
 assert.equal(JSON.parse(calls[1].messages.at(-2).content).records[0].occurredAt,undefined,'retry keeps the actual invalid response, not a locally invented timestamp');
 assert.deepEqual(request,original);assert.deepEqual(calls[1].messages.slice(0,original.messages.length),original.messages);assert.deepEqual(calls[1].tool,original.tool);
 const record=result.parsed.records[0];assert.equal(record.occurredAt,'2026-12-06T17:00:33');assert.equal(record.date,'2026-12-06');assert.equal(record.type,'idea');assert.equal(record.note,essayNote);
});

test('two malformed essay candidates fail without a third generation or database writes',async()=>{
 let calls=0;await assert.rejects(A.prepareRecords({request:candidateRequest(),destination:'thoughts',intent:'record',parse:C.parseReply,api:async(action)=>{
  assert.equal(action,'ask');calls++;return candidateResponse(essayCandidate(calls===1?{}:{occurredAt:'2026-12-05T17:00:33'}));
 }}),/发生时间无效/);assert.equal(calls,2);
});

test('candidate transport failures are not retried and do not invoke parsing or persistence',async()=>{
 let calls=0,parses=0;const request=candidateRequest(),before=structuredClone(request);
 await assert.rejects(A.prepareRecords({request,destination:'thoughts',intent:'record',parse(){parses++;},api:async(action)=>{assert.equal(action,'ask');calls++;throw Error('HTTP 429');}}),/429/);
 assert.equal(calls,1);assert.equal(parses,0);assert.deepEqual(request,before);
});

test('format repair cannot silently change the selected record destination',async()=>{
 let calls=0;await assert.rejects(A.prepareRecords({request:candidateRequest(),destination:'thoughts',intent:'record',parse:C.parseReply,api:async(action)=>{
  assert.equal(action,'ask');calls++;return candidateResponse(essayCandidate(calls===1?{}:{destination:'work_log',occurredAt:'2026-12-06T17:00:33'}));
 }}),/栏目与本轮意图不一致/);assert.equal(calls,2);
});

test('genuinely missing past occurrence time can return a clarification instead of inventing a time',async()=>{
 let calls=0;const request=candidateRequest();request.messages.at(-1).content='那是昨天的感想，具体几点我没说。';
 const result=await A.prepareRecords({request,destination:'thoughts',intent:'record',parse:C.parseReply,api:async(action)=>{
  assert.equal(action,'ask');calls++;return calls===1?candidateResponse(essayCandidate({date:'2026-12-05'})):{model:'synthetic',text:JSON.stringify({answer:'这条感想大约发生在几点？',records:[],citations:[]})};
 }});
 assert.equal(calls,2);assert.equal(result.parsed.records.length,0);assert.match(result.parsed.answer,/几点/);
});

test('credentials intent selects an allowed metadata id instead of free-form platform text',()=>{
 const options={text:'我在哪里看 QQ 个人的密码？',credentialOptions:[{id:'qq-personal',label:'QQ 个人'},{id:'wechat-main',label:'微信'}]};
 const valid=A.validate(choice('credential_vault',{credentialId:'qq-personal'}),options);
 assert.equal(valid.credentialId,'qq-personal');
 assert.throws(()=>A.validate(choice('credential_vault',{credentialId:'other-account'}),options),/选项/);
 assert.deepEqual(A.routedSchema(options).properties.credentialId.enum,['','qq-personal','wechat-main']);
});
test('map intent validates a structured operation and rejects missing native parameters',()=>{
 const base={action:'map',destination:'',urls:[],clarification:''};
 const search={...base,map:{operation:'search_poi',query:'图书馆',city:'北京',address:'',location:'',origin:'',destination:'',mode:''}};
 assert.equal(A.validate(search,{}).map.operation,'search_poi');
 const route={...base,map:{operation:'route',query:'',city:'北京',address:'',location:'',origin:'116.397,39.908',destination:'116.407,39.914',mode:'walking'}};
 assert.equal(A.validate(route,{}).map.mode,'walking');
 assert.throws(()=>A.validate({...base,map:{...search.map,operation:'route'}},{}),/缺少destination/);
 assert.equal(A.validate({...base,map:{...route.map,origin:''}},{}).map.origin,'');
 assert.equal(A.validate(choice('map',{map:{operation:'route_options',destination:'广州东站'}}),{}).map.destination,'广州东站');
 assert.throws(()=>A.validate(choice('map',{map:{operation:'route_options',destination:''}}),{}),/缺少destination/);
});

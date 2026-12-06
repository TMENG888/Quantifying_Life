const {test}=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs');
const A=require('../app/src/main/assets/assistant-intent.js'),W=require('../app/src/main/assets/wiki.js'),C=require('../app/src/main/assets/conversation.js');
const plan=()=>({intent:'general',purpose:'conversation',topic:'',keywords:[],dateStart:'',dateEnd:'',recordTypes:[],recordCollection:'',retrievalMode:'search',needsEvidence:false,allowGeneral:false});
const choice=(action='records',more={})=>({action,destination:'',urls:[],clarification:'',...(action==='records'?{plan:plan()}:{}),...more});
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
 const s=fs.readFileSync(require.resolve('../app/src/main/assets/app.js'),'utf8').split('async function send(retryMessage=null){')[1].split('async function saveCandidate')[0];
 for(const forbidden of ['.intent(text)','openIntent(text)','MeihuaAssistant.route','directPlan(','recordScope(','clockRequest(','workDraft(','learningTimeRequest(','LifeLinks.bare(','LifeLinks.noteRecords(','LifeLinks.guardRecords('])assert.ok(!s.includes(forbidden),forbidden);
 assert.ok(s.includes('AssistantIntent.run('));assert.ok(s.indexOf("await api('saveMessage'")<s.indexOf('AssistantIntent.run('));
});

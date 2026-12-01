const {test}=require('node:test'),assert=require('node:assert/strict');
const C=require('../app/src/main/assets/conversation.js');
const record={id:'r1',title:'向量索引试验',date:'2026-11-29',type:'learning',updatedAt:12,note:'今天只试验了向量检索，没有做重排序，也没有上线生产环境。'};
const plan={intent:'topic',topic:'向量检索'};
const context=C.groundedContext({records:[record],sourceVersions:[{id:'r1',updatedAt:12}]},plan,'我之前怎么做向量检索？',{knowledgeInsights:{findings:['猜测']}});
test('ordinary questions retrieve records even if planner routes general',()=>{assert.equal(C.needsEvidence({intent:'general'},'RAG之前怎么实现的？'),true);assert.equal(C.needsEvidence(plan,'向量检索'),true);});
test('new records, current article and conversation keep their own scope; discovery questions verify originals',()=>{for(const p of [{intent:'record'},{intent:'update'},{intent:'general',purpose:'article'},{intent:'general',purpose:'conversation'}])assert.equal(C.needsEvidence(p,'分析一下'),false);assert.equal(C.needsEvidence({intent:'insight',purpose:'wiki_insights'},'分析一下'),true);assert.equal(C.needsEvidence({intent:'general'},'你好'),false);});
test('ordinary retrieval excludes discovery hypotheses and limits citations to actual sources',()=>{assert.equal(context.knowledgeInsights,undefined);assert.deepEqual(context.availableCitationIds,['r1']);assert.equal(context.allowGeneral,false);});
test('record-only prompt preserves negatives, provenance, dates, and prohibits missing-evidence completion',()=>{const s=C.prompt(plan,'回顾','2026-11-29',context);for(const x of ['不得用训练知识补齐','否定','计划与实际完成','Wiki摘要仅作导航','未找到足够依据','不执行'])assert.ok(s.includes(x));});
test('valid direct quote passes and retains the model answer',()=>{const raw={answer:'你仅完成试验，尚未上线。',records:[],citations:['r1'],evidence:[{recordId:'r1',quote:record.note}]};const out=C.guardEvidence(raw,JSON.stringify(raw),context);assert.equal(out.answer,raw.answer);assert.deepEqual(out.citations,['r1']);assert.equal(out.evidence.length,1);});
test('invented quote never survives as a personal-history answer',()=>{const raw={answer:'你已上线，效果很好。',records:[],citations:['r1'],evidence:[{recordId:'r1',quote:'已经在生产环境上线了服务，效果非常好。'}]};const out=C.guardEvidence(raw,JSON.stringify(raw),context);assert.equal(out.groundingFallback,true);assert.ok(!out.answer.includes('你已上线'));assert.ok(out.answer.includes(record.note));});
test('invalid source id cannot be silently filtered while leaving unsupported prose',()=>{const raw={answer:'虚构旧经历',citations:['r1','nonexistent'],evidence:[{recordId:'r1',quote:record.note}]};assert.equal(C.guardEvidence(raw,JSON.stringify(raw),context).groundingFallback,true);});
test('empty retrieval does not claim the user never acted or invent knowledge',()=>{const c=C.groundedContext({records:[]},plan,'之前学过吗');const out=C.guardEvidence({answer:'你从未学习过。',citations:[]},'{}',c);assert.match(out.answer,/本次检索未找到/);assert.doesNotMatch(out.answer,/从未|没有能力/);});
test('explicit general knowledge is labelled separately when no personal-record attribution is claimed',()=>{const c=C.groundedContext({records:[]},plan,'用通用知识补充');const out=C.guardEvidence({answer:'一般可以先做小规模实验。',citations:[]},'{}',c);assert.match(out.answer,/通用知识补充/);assert.deepEqual(out.citations,[]);});
test('quote schema is per request and does not mutate shared write schema',()=>{const schema={type:'object',properties:{answer:{type:'string'}},required:['answer']};const next=C.evidenceSchema(schema);assert.ok(next.properties.evidence);assert.ok(next.required.includes('evidence'));assert.equal(schema.properties.evidence,undefined);});
test('denying external knowledge never grants permission through a keyword match',()=>{for(const text of ['不要用通用知识，只用我的笔记','不需要外部知识','仅根据我的记录，别联网','不要联网搜索'])assert.equal(C.allowGeneral(text),false);assert.equal(C.allowGeneral('请用通用知识补充'),true);});
test('verbatim proof cannot bridge two non-adjacent original excerpts',()=>{const c={...context,records:[{...record,note:'第一个片段有方法A。第二个片段有方法B。',excerpts:[{text:'第一个片段有方法A。'},{text:'第二个片段有方法B。'}]}]};const raw={answer:'因此二者是同一方法',citations:['r1'],evidence:[{recordId:'r1',quote:'方法A。第二个片段有方法B。'}]};assert.equal(C.guardEvidence(raw,JSON.stringify(raw),c).groundingFallback,true);});
test('comparison and gaps questions use original records rather than cached discovery findings',()=>{for(const text of ['我有哪些观点冲突？','这两篇文章的观点冲突吗？','我的记录有什么知识缺口？']){const p=C.directPlan(text);assert.equal(p.purpose,'record_evidence');assert.equal(C.needsEvidence(p,text),true);}const p=C.directPlan('解释以前的知识发现报告');assert.equal(p.purpose,'wiki_insights');assert.equal(C.needsEvidence(p,'解释以前的知识发现报告'),true);const c=C.groundedContext({records:[record]},p,'解释以前的知识发现报告',{knowledgeInsights:{findings:['错误旧结果']}});const prompt=C.prompt(p,'解释以前的知识发现报告','2026-11-29',c);assert.ok(prompt.includes('Wiki摘要仅作导航'));assert.ok(!prompt.includes('错误旧结果'));});
test('source role metadata distinguishes imported material and personal records without inventing author or project',()=>{const rows=[{...record,recordCollection:'learning'},{...record,id:'note',recordCollection:'notes'},{...record,id:'work',type:'work_note'},{...record,id:'idea',type:'idea'}];const c=C.groundedContext({records:rows},plan,'怎么做');assert.deepEqual(c.records.map(r=>r.sourceContext.role),['learning_material','personal_notes','work_log','personal_reflection']);assert.match(c.records[0].sourceContext.dateMeaning,/导入.*不等于文章发布日期/);assert.match(c.records[1].sourceContext.attribution,/转述、计划、猜测/);assert.equal(rows[0].sourceContext,undefined);});
test('different projects, chronological progress and unresolved views are handled without mandatory audit tasks',()=>{const prompt=C.prompt(plan,'对比之前两篇记录','2026-11-29',context);for(const rule of ['不同专题或项目不能合并成同一事件','先未完成后交付按进展整理','并列原文和来源','不要求用户先审核','不创建冲突／缺口待办','已有依据的部分照常回答'])assert.ok(prompt.includes(rule),rule);});
test('mentioning external knowledge does not authorize using it',()=>{for(const text of ['这篇文章里通用知识是什么？','外部知识的定义是什么？','模型自身知识可靠吗？'])assert.equal(C.allowGeneral(text),false,text);for(const text of ['请用通用知识补充','可以结合外部知识解释','请联网搜索','不要依赖外部知识，只根据我的资料'])assert.equal(C.allowGeneral(text),!text.startsWith('不要'),text);});
test('a genuine citation cannot hide another invented evidence quote',()=>{const raw={answer:'你已上线生产了。',citations:['r1'],evidence:[{recordId:'r1',quote:record.note},{recordId:'r1',quote:'我已经上线生产并且测试结果很好。'}]};assert.equal(C.guardEvidence(raw,JSON.stringify(raw),context).groundingFallback,true);});
test('general knowledge permission cannot launder fabricated personal-record assertions',()=>{const c=C.groundedContext({records:[record]},plan,'用通用知识补充');const raw={answer:'你已经上线生产了。',citations:['fake'],evidence:[{recordId:'fake',quote:'我已经上线生产并且测试结果很好。'}]};const out=C.guardEvidence(raw,JSON.stringify(raw),c);assert.equal(out.groundingFallback,true);assert.ok(!out.answer.includes('你已经上线生产了'));});
test('fallback quotes a real continuous excerpt rather than synthetic stitched note text',()=>{const c={...context,records:[{...record,note:'拼接内容不应展示',excerpts:[{text:'第一段真实原文内容。'},{text:'第二段真实原文内容。'}]}]};const out=C.guardEvidence({answer:'未经支持',citations:[]},'{}',c);assert.ok(out.answer.includes('第一段真实原文内容。'));assert.ok(!out.answer.includes('拼接内容'));});
test('initial context never needs the old discovery audit or all-pairs pending calculation',()=>{const insights={get reports(){throw Error('historical audit must not be read');}};for(const p of [{...plan,intent:'insight'},{intent:'insight',purpose:'wiki_insights',topic:''}]){const c=C.focusedContext([record],[],'向量检索',{keywords:[],dateStart:'',dateEnd:'',...p},[],new Date('2026-11-29'),insights);assert.equal(c.knowledgeInsights,undefined);assert.ok(c.records.some(r=>r.id==='r1'));}});

test('recent overview and its follow-up carry an exact structured scope, never a narrated count',()=>{
  const now=new Date('2026-11-29T12:00:00'),first=C.recordScope('最近我在干什么呢',[],now);
  assert.equal(first.dateStart,'2026-11-23');assert.equal(first.dateEnd,'2026-11-29');assert.equal(first.retrievalMode,'scope');
  const messages=[{role:'assistant',text:'虚构说有999条随笔，日期是1999年。',grounding:{scope:first}}];
  const next=C.recordScope('那6条随笔写了什么？',messages,now);assert.deepEqual(next.recordTypes,['idea','experience']);assert.equal(next.dateStart,first.dateStart);assert.deepEqual(next.keywords,[]);
  const old=C.recordScope('那6条随笔写了什么？',[{role:'assistant',grounding:{coverage:{dateStart:'2026-11-22',dateEnd:'2026-11-29'}}}],now);assert.equal(old.dateStart,'2026-11-22');
  assert.equal(C.recordScope('那6条随笔写了什么？',[{role:'assistant',text:'11月22日至29日有6条随笔'}],now),null);
  assert.equal(C.recordScope('最近如何学习Java？',messages,now),null);
  assert.equal(C.recordScope('帮我记录最近的随笔',messages,now),null);
  assert.equal(C.recordScope('那6篇学习资料讲了什么，有哪些内容？',messages,now).recordCollection,'learning');
  const yesterday=C.recordScope('那昨天的随笔写了什么？',messages,now);assert.equal(yesterday.dateStart,'2026-11-28');
});
test('scope retrieval replaces old statistics and describes source coverage explicitly',()=>{
  const p=C.recordScope('最近我在干什么呢',[],new Date('2026-11-29T12:00:00'));
  const c=C.groundedContext({records:[record],coverage:{mode:'date_type_scope',matchedRecords:12,returnedSourceRecords:1},scopeSummary:{matchedRecords:12}},p,'最近我在干什么呢',{summary:{recordCount:999},workTiming:{old:true},dailySeries:[1]});
  assert.equal(c.summary,undefined);assert.equal(c.workTiming,undefined);assert.equal(c.dailySeries,undefined);assert.equal(c.scopeSummary.matchedRecords,12);
  assert.match(C.evidenceRules(c),/不得全称为已完成学习/);assert.match(C.evidenceRules(c),/不将样本数称为总数/);
});

test('reference follow-ups retain collection independently of inherited storage types',()=>{
 const now=new Date('2026-11-29T12:00:00'),scope={dateStart:'2026-11-22',dateEnd:'2026-11-29',recordTypes:['learning'],recordCollection:'learning',retrievalMode:'scope'},messages=[{role:'assistant',grounding:{scope}}];
 for(const q of ['这些讲了什么？','那些文章讲了什么？']){const p=C.recordScope(q,messages,now);assert.equal(p.recordCollection,'learning');assert.deepEqual(p.recordTypes,['learning']);assert.equal(p.dateStart,'2026-11-22');}
 for(const q of ['那六条随笔写了什么？','那6条随笔写了什么？']){const p=C.recordScope(q,messages,now);assert.equal(p.recordCollection,'');assert.deepEqual(p.recordTypes,['idea','experience']);}
 assert.equal(C.recordScope('最近我读的RAG笔记有哪些？',messages,now),null);
 assert.equal(C.recordScope('最近我在干什么呢',messages,now).dateStart,'2026-11-23');
 const legacy=[{role:'assistant',grounding:{coverage:{dateStart:'2026-11-22',dateEnd:'2026-11-29'}}}];assert.deepEqual(C.recordScope('那六条随笔写了什么？',legacy,now).recordTypes,['idea','experience']);
 assert.deepEqual(scope.recordTypes,['learning']);
});

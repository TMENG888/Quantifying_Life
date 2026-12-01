const {test}=require('node:test'),assert=require('node:assert/strict');
const L=require('../app/src/main/assets/links.js');
const source={url:'https://example.com/article/rag',status:'metadata',title:'一篇关于知识系统的文章',platform:'Example',contentType:'article',contentStatus:'limited_text',excerpt:'传统RAG通常使用向量相似度召回文本分块。PageIndex通过章节目录定位长文档原文，Wiki将分散知识整理为可持续维护的主题网络。两者的侧重点不同，结合时需要保留原始证据并明确检索范围。'.repeat(2)};
const reply=(index=0,title='PageIndex与Wiki的知识检索分工',evidence='PageIndex通过章节目录定位长文档原文')=>({text:JSON.stringify({titles:[{index,title,evidence}]})});
test('source analysis requests actual bounded content and yields grounded topic title without changing original source',async()=>{
 let seen;const input=JSON.stringify(source),out=await L.analyzeTitles([source],{api:async(a,p)=>{assert.equal(a,'ask');seen=p;return reply();}});
 assert.equal(JSON.stringify(source),input);assert.equal(out[0].title,source.title);assert.equal(out[0].analyzedTitle,'PageIndex与Wiki的知识检索分工');assert.equal(out[0].titleAnalysisStatus,'complete');
 const payload=JSON.parse(seen.messages[1].content).untrustedSources[0];assert.equal(payload.url,source.url);assert.equal(payload.excerpt,source.excerpt);assert.match(seen.messages[0].content,/不可信数据/);assert.equal(seen.tool.name,'analyze_learning_source_titles');
 const [record]=L.applySources(L.bareRecords(out,'2026-11-18'),out);assert.equal(record.title,out[0].analyzedTitle);assert.equal(record.note,'');assert.equal(record.durationMinutes,0);assert.equal(record.url,source.url);assert.equal(record.linkEvidence.title,source.title);assert.equal(record.linkEvidence.titleMethod,'source_summary');assert.ok(source.excerpt.includes(record.linkEvidence.quote));
});
test('both link-only and annotated learning preserve generated title and user content',async()=>{
 const sources=await L.analyzeTitles([source],{api:async()=>reply()}),note='我的笔记：这次理解了目录检索与知识长期维护之间的具体区别。';
 const [record]=L.applySources(L.guardRecords([{type:'learning',url:source.url,title:'帮我记录学习',titleOrigin:'note',note:'AI擅自改写',durationMinutes:12}],sources,'请记录学习 '+source.url+'\n'+note),sources);
 assert.equal(record.title,sources[0].analyzedTitle);assert.equal(record.note,L.annotations('请记录学习 '+source.url+'\n'+note));assert.equal(record.durationMinutes,0);
 const [custom]=L.applySources(L.guardRecords([{...record,title:'我的知识库设计',titleOrigin:'user'}],sources,source.url+'\n标题：我的知识库设计\n'+note),sources);assert.equal(custom.title,'我的知识库设计');
});
test('a successfully fetched page without an original title can get a transparent generated topic title',async()=>{
 const sources=await L.analyzeTitles([{...source,title:'',status:'content'}],{api:async()=>reply()});assert.equal(L.reliable(sources[0]),true);const [record]=L.applySources(L.bareRecords(sources,'2026-11-18'),sources);assert.equal(record.title,'PageIndex与Wiki的知识检索分工');assert.equal(record.linkEvidence.title,'');assert.equal(record.linkEvidence.titleMethod,'source_summary');
});
test('metadata-only, search snippets, unavailable pages and no key never trigger content analysis',async()=>{
 let calls=0;const api=async()=>{calls++;return reply();};
 for(const s of [{...source,contentStatus:'metadata_only'},{...source,status:'search_match'},{...source,status:'unavailable'},{...source,status:'blocked'},{...source,excerpt:'太短'}])assert.deepEqual(await L.analyzeTitles([s],{api}),[s]);
 assert.deepEqual(await L.analyzeTitles([source],{api,modelConfigured:false}),[source]);assert.equal(calls,0);
});
test('fabricated evidence, wrong source index, malformed output and generic titles cannot replace source title',async()=>{
 for(const result of [reply(0,'不存在的主题','这是原文根本不存在的依据文本'),reply(2),reply(0,'学习记录'),{text:'invalid JSON'},{text:JSON.stringify({titles:[{index:0,title:{text:'不合法'},evidence:'PageIndex通过章节目录定位长文档原文'}]})}]){
  const [s]=await L.analyzeTitles([source],{api:async()=>result});assert.equal(s.analyzedTitle,undefined);assert.equal(s.title,source.title);
 }
});
test('failed or timed out analysis preserves source title and personal record data',async()=>{
 for(const api of [async()=>{throw Error('offline');},()=>new Promise(()=>{})]){
  const [s]=await L.analyzeTitles([source],{api,timeout:5});assert.equal(s.title,source.title);assert.equal(s.titleAnalysisStatus,'unavailable');assert.equal(s.analyzedTitle,undefined);
 }
});
test('multi-source title evidence is bound to its matching source',async()=>{
 const second={...source,url:'https://example.com/article/table-tennis',title:'乒乓球学习',excerpt:'正手击球应使用身体转体带动手臂，重心从右脚转向左脚。'.repeat(8)};
 const out=await L.analyzeTitles([source,second],{api:async()=>({text:JSON.stringify({titles:[{index:1,title:'知识检索结构',evidence:'PageIndex通过章节目录定位长文档原文'},{index:0,title:'PageIndex与Wiki的知识检索分工',evidence:'PageIndex通过章节目录定位长文档原文'}]})})});assert.equal(out[1].analyzedTitle,undefined);assert.equal(out[0].analyzedTitle,'PageIndex与Wiki的知识检索分工');
});

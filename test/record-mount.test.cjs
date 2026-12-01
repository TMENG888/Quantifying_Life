const test=require('node:test'),assert=require('node:assert/strict'),F=require('../app/src/main/assets/record-mount-domain'),R=require('../app/src/main/assets/document-domain');
const image={id:'a'.repeat(64),name:'架构图'},other={id:'b'.repeat(64),name:'原图'};
const record={id:'record-123',type:'learning',title:'LangGraph 学习',date:'2026-11-24',note:'# 基础\n\nState 保存图状态。\n\n```python\n# 保留空行\n\nx = 1\n```\n\n## 练习\n\n自己搭建工作流。',images:[]};
const part=(quote,style='paragraph',connector='',sourceId='s0')=>({sourceId,quote,style,connector});
const plan=(after,text,ids=[])=>({answer:'待确认',title:'',insertions:[{after,parts:text?[part(text)]:[],imageIds:ids}],refinements:[]});
const prepare=(r,p,images=[],text='节点通过 State 交换数据。')=>F.prepare(r,p,images,F.contentSources(text));
test('source-backed insertion retains old code and places images beside related content',()=>{
 const p=prepare(record,plan('b2','节点通过 State 交换数据。',[image.id]),[image]);assert.ok(p.note.indexOf('节点通过')>p.note.indexOf('State 保存'));assert.ok(p.note.indexOf('节点通过')<p.note.indexOf('```python'));assert.ok(p.note.includes('```python\n# 保留空行\n\nx = 1\n```'));assert.equal(p.title,record.title);assert.deepEqual(p.images,[image]);assert.equal(p.note.replace(p.edits[0].text,''),record.note);
});
test('old images preserved, duplicates suppressed and invented media rejected',()=>{
 const old={...record,note:record.note+'\n\n'+R.imageToken(other),images:[other]},p=prepare(old,plan('end','更多例子',[other.id,image.id,image.id]),[image,other],'更多例子');assert.deepEqual(p.images,[other,image]);assert.equal([...p.note.matchAll(R.imageRE())].length,2);assert.throws(()=>prepare(old,plan('end','',['c'.repeat(64)]),[image]),/未上传/);assert.throws(()=>prepare(old,plan('end','![伪造](https://example.com/a.jpg)'),[image],'![伪造](https://example.com/a.jpg)'),/图片引用/);
});
test('question-only output does not save answer as prose',()=>{const p=F.prepare(record,{answer:'AI自己的解释与观点',title:'',insertions:[],refinements:[]});assert.equal(p.edits.length,0);assert.equal(p.note,record.note);});
test('new title must also be extracted from supplied text',()=>{
 const empty={...record,title:'',note:''},text='今天学习了 State 的作用';assert.throws(()=>prepare(empty,plan('end',text),[],text),/标题/);assert.throws(()=>prepare(empty,{...plan('end',text),title:'AI认为这代表未来'},[],text),/标题/);assert.equal(prepare(empty,{...plan('end',text),title:'State 的作用'},[],text).title,'State 的作用');
});
test('arbitrary free prose and model opinions never become edits',()=>{
 const user='有时我觉得戒色，可以兼修下不净观。',opinion='传统上属九想观中的路径，强度不宜硬练。';assert.throws(()=>prepare(record,{answer:'回复',title:'',insertions:[{after:'end',text:opinion,imageIds:[]}],refinements:[]},[],user),/自由生成/);assert.throws(()=>prepare(record,plan('end',opinion),[],user),/用户原文/);const p=prepare(record,{...plan('end',user),answer:opinion},[],user);assert.ok(p.note.includes(user));assert.ok(!p.note.includes(opinion));
});
test('assistant history is never an eligible source',()=>{
 const history=[{role:'user',content:'我先学习基础。'},{role:'assistant',content:'应当进一步练习，这样效果最好。'}],allowed=F.contentSources('再补充一个例子。',history);assert.equal(allowed.length,2);assert.throws(()=>F.prepare(record,plan('end','应当进一步练习，这样效果最好。'),[],allowed),/用户原文/);assert.deepEqual(F.contentSources('',[{role:'assistant',content:'补充观点'}]),[]);
});
test('provided links expose only actual text, not generated titles or search summaries',()=>{
 const allowed=F.contentSources('请整理链接',[],[{status:'content',contentStatus:'limited_text',excerpt:'网页实际读到的文本。',analyzedTitle:'模型拟题'},{status:'search_match',excerpt:'搜索摘要不是用户笔记。'}]);assert.deepEqual(allowed.map(s=>s.text),['请整理链接','网页实际读到的文本。']);const p=plan('end','网页实际读到的文本。');p.insertions[0].parts[0].sourceId='s1';assert.ok(F.prepare(record,p,[],allowed).note.includes('网页实际读到的文本。'));
});
test('bounded connective words and source headings support layout without new views',()=>{
 const text='输入状态。节点处理状态。',p=plan('end','节点处理状态。');p.insertions[0].parts=[part('输入状态','heading'),part('节点处理状态。','bullet','另外，')];assert.ok(prepare(record,p,[],text).note.includes('## 输入状态\n\n- 另外，节点处理状态。'));p.insertions[0].parts[1].connector='我的建议是每天练习。';assert.throws(()=>prepare(record,p,[],text),/用户原文/);
});
test('source-only path cannot refine or replace the original record',()=>{assert.throws(()=>F.prepare(record,{answer:'整理',title:'',insertions:[],refinements:[{blockId:'b2',before:'保存',after:'管理'}]}),/不能改写/);});
test('preserve mode keeps code literal including stars and blank lines',()=>{
 const code='```python\nvalue = "**literal**"\n\nprint(value)\n```',p=plan('end',code);p.insertions[0].parts[0].style='preserve';assert.ok(prepare(record,p,[],code).note.includes(code));p.insertions[0].parts[0].connector='另外，';assert.throws(()=>prepare(record,p,[],code),/原格式/);
});
test('invalid source, unknown anchor and invented paragraph fail atomically',()=>{
 assert.throws(()=>prepare(record,plan('guess','原文'),[],'原文'),/定位/);assert.throws(()=>F.prepare(record,plan('end','没有提供来源')),/用户原文/);assert.throws(()=>prepare({...record,type:'work'},plan('end','日志')),/格式/);const p=plan('end','第一段');p.insertions.push(plan('end','新造的第二段').insertions[0]);assert.throws(()=>prepare(record,p,[],'第一段'),/用户原文/);assert.ok(!record.note.includes('第一段'));
});
test('request separates material from conversation and exposes no free-body field',()=>{
 const req=F.request(record,'用户原文',[{role:'assistant',content:'不要写进记录的AI观点'}],[image]),body=JSON.parse(req.messages.at(-1).content);assert.deepEqual(body.availableImages,[{id:image.id,name:image.name}]);assert.equal(body.record.blocks.map(b=>b.text).join(''),record.note);assert.deepEqual(body.contentSources,[{id:'s0',kind:'current_user',text:'用户原文'}]);assert.ok(!F.schema.properties.insertions.items.properties.text);assert.match(F.system,/回答永远不是记录素材/);
});

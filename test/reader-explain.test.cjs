const test=require('node:test'),assert=require('node:assert/strict'),R=require('../app/src/main/assets/reader-explain');
test('reader explanation sends bounded selection and context, no whole record or unrelated data',()=>{
 const result=R.request({text:' 不清楚的原文 ',title:'标题',context:'相邻段落',note:'绝不整篇发送',images:['private'],recordId:'local'},'解释原因');
 assert.deepEqual(Object.keys(result).sort(),['context','history','question','scope','text','title']);assert.equal(result.scope,'selection');assert.equal(result.text,'不清楚的原文');assert.ok(!JSON.stringify(result).includes('绝不整篇发送'));
 assert.throws(()=>R.request({text:'x'.repeat(8001)},'解释'));assert.throws(()=>R.request({text:'文'},' '));assert.throws(()=>R.request({text:'文'},'问'.repeat(2001)));
});
test('full record mode includes all text and code without silently truncating long records',()=>{
 const text='全文起始\n```js\nlet x = 1\n```\n'+'知识点。'.repeat(3000)+'全文结尾';
 const p=R.request({scope:'full',text,context:'不应重复上下文',images:['private']},'总结条件和结论');
 assert.equal(p.text,text);assert.equal(p.context,'');assert.equal(p.scope,'full');assert.ok(!('images' in p));
 assert.throws(()=>R.request({scope:'full',text:'字'.repeat(240001)},'解释'),/240000/);
});
test('follow-up keeps only the last three discussion pairs without mutating the original history',()=>{
 const history=Array.from({length:10},(_,i)=>({role:i%2?'assistant':'user',text:String(i)}));const copy=JSON.stringify(history);
 assert.equal(R.request({text:'原文'},'继续',history).history.length,6);assert.equal(JSON.stringify(history),copy);
});
test('citation offsets use Unicode code points and duplicate annotations do not double insert',()=>{
 const result={text:'😀原理解释',sources:[{url:'https://example.com/a'}],annotations:[{start:1,end:3,sourceIndex:0},{start:1,end:3,sourceIndex:0},{end:999,sourceIndex:0},{end:1,sourceIndex:9}]};
 assert.equal(R.decorated(result),'😀原理 [1](https://example.com/a)解释');assert.equal(result.text,'😀原理解释');
});
test('UI distinguishes absent, failed and completed web searches',()=>{
 assert.match(R.searchLabel({attempted:0,completed:0}),/未使用/);assert.match(R.searchLabel({attempted:2,completed:0,failed:2}),/未成功/);assert.match(R.searchLabel({attempted:3,completed:2,failed:1}),/2 项资料.*1 项未成功/);
});

test('stream updates never cross record groups or overwrite a newer checkpoint',()=>{
 const turns=[{id:'a',recordId:'note1',requestId:'r1',seq:5,createdAt:1,result:{text:'new'}}];
 assert.equal(R.mergeTurn(turns,{id:'b',recordId:'note2',requestId:'r2',seq:6},'note1'),false);
 assert.equal(R.mergeTurn(turns,{id:'a',recordId:'note1',requestId:'r1',seq:4},'note1'),false);
 assert.equal(turns[0].result.text,'new');
 assert.equal(R.mergeTurn(turns,{id:'a',recordId:'note1',requestId:'retry',seq:0,createdAt:1},'note1'),true);
 assert.equal(turns.length,1);
});
test('stream following resumes only at the bottom of the scroll container',()=>{
 assert.equal(R.nearBottom(0,1200,600),false);assert.equal(R.nearBottom(600,1200,600),true);
 assert.equal(R.nearBottom(545,1200,600),true);
});

test('late events from a previous attempt cannot replace a newer retry',()=>{
 const turns=[{id:'a',recordId:'note1',requestId:'retry',attemptAt:20,seq:1,createdAt:1}];
 assert.equal(R.mergeTurn(turns,{id:'a',recordId:'note1',requestId:'old',attemptAt:10,seq:999,createdAt:1},'note1'),false);
 assert.equal(turns[0].requestId,'retry');
});

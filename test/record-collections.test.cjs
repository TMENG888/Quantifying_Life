const test=require('node:test'),assert=require('node:assert/strict');
const C=require('../app/src/main/assets/record-collections'),D=require('../app/src/main/assets/domain'),R=require('../app/src/main/assets/document-domain');
test('old learning becomes notes and creation becomes new learning without loss',()=>{
 for(const type of ['learning','creation']){
  const r={id:'original',type,title:'旧文',note:'正文\n\n![图](zhishi-media:'+'a'.repeat(64)+')',images:[{id:'a'.repeat(64),name:'图'}],date:'2026-11-24',updatedAt:123,createdAt:100,source:'knowflow-zip'};
  const n=C.normalize(r);assert.equal(n.type,'learning');assert.equal(n.recordCollection,type==='creation'?'learning':'notes');
  for(const k of ['id','title','note','images','date','updatedAt','createdAt','source'])assert.deepEqual(n[k],r[k]);
  assert.deepEqual(C.normalize(n),n);assert.equal(r.type,type);
 }
});
test('new backup collections survive repeat normalization and separate duplicates',()=>{
 const r={id:'a',type:'learning',recordCollection:'learning',date:'2026-11-25',title:'同一篇',platform:'知乎'};
 assert.deepEqual(C.normalize(r),r);assert.equal(C.key(r),'learning');assert.equal(C.label(r),'学习');
 assert.equal(D.duplicate({...r,id:'b',recordCollection:'notes'},[r]),undefined);
 assert.equal(D.duplicate({...r,id:'b'},[r]),r);assert.equal(C.label({...r,recordCollection:'notes'}),'笔记');
});
test('AI candidates keep explicit collection, default personal notes, and editor navigation',()=>{
 const a={type:'learning',date:'2026-11-25',title:'关于框架',note:'学习总结',durationMinutes:0};
 assert.equal(D.aiRecords([a])[0].recordCollection,'notes');assert.equal(D.aiRecords([{...a,recordCollection:'learning'}])[0].recordCollection,'learning');
 assert.equal(R.openIntent('新建一篇笔记'),'notes');assert.equal(R.openIntent('新建学习记录'),'learning');assert.equal(R.openIntent('新建自媒体创作'),null);
});

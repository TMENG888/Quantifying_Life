const test=require('node:test'),assert=require('node:assert/strict'),R=require('../app/src/main/assets/document-domain.js');
const record={id:'note-1',updatedAt:7,note:'# 标题\n\n引用😀所在的段落。\n\n其他段落。'},start=record.note.indexOf('引用'),end=record.note.indexOf('\n\n其他');
const citation={recordId:record.id,sourceVersion:7,start,end,text:record.note.slice(start,end),blockId:'block-1'};
test('current-version citation uses trusted block offsets without quote checking',()=>{
 assert.deepEqual(R.citationPosition(record,{...citation,text:'模型改写文字不参与回答验证'}),{status:'located',start,end,blockId:'block-1'});
});
test('changed original relocates only a unique exact saved block',()=>{
 const changed={...record,updatedAt:8,note:'新增开头。\n\n'+record.note};const pos=R.citationPosition(changed,citation);
 assert.equal(pos.status,'relocated');assert.equal(changed.note.slice(pos.start,pos.end),citation.text);assert.ok(pos.start>start);
 for(const note of ['内容已删除',citation.text+'\n\n'+citation.text])assert.equal(R.citationPosition({...changed,note},citation).status,'changed');
});
test('wrong record, blank text and invalid UTF-16 bounds never mislocate',()=>{
 assert.equal(R.citationPosition({...record,id:'other'},citation).status,'unavailable');
 for(const bad of [{start:-1},{end:99999},{start:1.5},{end:start},{start:record.note.indexOf('😀')+1},{sourceVersion:6}])assert.equal(R.citationPosition(record,{...citation,...bad,text:''}).status,'changed');
 assert.equal(R.citationPosition({...record,updatedAt:8},{...citation,text:'   '}).status,'changed');
});
